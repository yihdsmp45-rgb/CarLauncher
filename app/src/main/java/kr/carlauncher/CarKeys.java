package kr.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.view.KeyEvent;

/**
 * 순정 재생기에 곡 버튼을 보낸다. 순정 재생기는 안드로이드 미디어 키를 듣지 않아 차의 방식으로 보내야 한다.
 * 방법은 ccnc-gen5w(MIT, Copyright (c) 2026 Jacob Pantuso)의 CarMedia를 참고했다.
 */
final class CarKeys {
    interface Result { void done(String error); }

    private static final int SEEK_UP = 0xe1, SEEK_DOWN = 0xe2, FRONT_PANEL = 1, PLAY_PAUSE = 3;
    /** 순정 홈의 곡 버튼이 쓰는 번호. 블루투스와 카플레이가 서로 다르다. Gen5WLauncher(MIT)에서 알았다. */
    private static final int BLUETOOTH_NEXT = 7, BLUETOOTH_PREVIOUS = 8, CARPLAY_NEXT = 1, CARPLAY_PREVIOUS = 2;
    private static final long EFFECT_MS = 3000;
    private static final Class<?>[] KEY = {int.class, int.class, int.class, int.class, int.class, boolean.class};
    private static final String AVRCP = "com.broadcom.bt.avrcp.IBluetoothAvrcpController";

    /** 점검 화면용: 마지막 버튼의 결과. */
    volatile String last = "아직 안 누름";

    private final Context context;
    private final CarData car;
    private final Handler screen = new Handler(Looper.getMainLooper());
    // 아래 둘은 화면 스레드에서만
    private Runnable check;
    private String before = "";

    CarKeys(Context context, CarData car) {
        this.context = context;
        this.car = car;
    }

    /** 이전·다음. 블루투스와 카플레이는 앞쪽 패널 신호를 듣지 않을 수 있어 곧바로 보내고, 그 길이 없을 때만 패널 신호로 보낸다. */
    void skip(boolean next, Result result) {
        before = songNow();
        Result orSeek = error -> { if (error == null) result.done(null); else seek(next, result); };
        String name = next ? "다음 곡" : "이전 곡";
        if (car.songs.isBluetooth()) bluetooth(next ? BLUETOOTH_NEXT : BLUETOOTH_PREVIOUS, name, orSeek);
        else if (car.songs.isCarPlay()) carPlay(next ? CARPLAY_NEXT : CARPLAY_PREVIOUS, name, orSeek);
        else seek(next, result);
    }

    void bluetoothPlayPause(Result result) { before = songNow(); bluetooth(PLAY_PAUSE, "재생/정지", result); }

    void carPlayPlayPause(Result result) { before = songNow(); carPlay(PLAY_PAUSE, "재생/정지", result); }

    /** 안드로이드 미디어 키로 보낸 것도 효과를 살핀다. 보내기 직전에 부른다. */
    void watchStandard(String name) {
        before = songNow();
        last = name + "(일반 키) 보냄";
        watch(name + "(일반 키)");
    }

    interface Tested { void done(String result); }

    /** 자동 점검: 다음 곡과 재생/정지를 눌러 보고, 멈췄으면 다시 재생한다. 화면 스레드에서 부른다. */
    void test(Tested tested) {
        Result ask = error -> {
            screen.postDelayed(car.songs::ask, 400);
            screen.postDelayed(car.songs::ask, 1500);
        };
        boolean title = songNow().length() > 0;
        skip(true, ask);
        screen.postDelayed(() -> {
            String first = last;
            if (car.songs.isRadio()) {
                tested.done("곡 정보 " + (title ? "있음" : "없음") + "\n" + first + "\n라디오라 재생/정지는 안 누름");
                return;
            }
            playPause(ask);
            screen.postDelayed(() -> {
                String second = last;
                if (second.endsWith("바뀜")) playPause(ask);
                tested.done("곡 정보 " + (title ? "있음" : "없음") + "\n" + first + "\n" + second);
            }, EFFECT_MS + 1500);
        }, EFFECT_MS + 1500);
    }

    private void playPause(Result result) {
        if (car.songs.isBluetooth()) bluetoothPlayPause(result);
        else if (car.songs.isCarPlay()) carPlayPlayPause(result);
        else {
            watchStandard("재생/정지");
            MediaKeys.send(context, MediaKeys.PLAY_PAUSE);
            result.done(null);
        }
    }

    /** 앞쪽 패널의 곡 버튼과 같은 신호라 라디오에서는 방송을 바꾼다. */
    private void seek(boolean next, Result result) {
        car.worker.post(() -> {
            int key = next ? SEEK_UP : SEEK_DOWN;
            String error = null;
            for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                CarApi.Reading r = car.api.call(CarApi.MODE, "handleKeyForService", KEY, action, key, 0, FRONT_PANEL, 0, false);
                if (r.value == null && !"값 없음".equals(r.error)) error = r.error; // 돌려주는 값이 없는 것은 정상
            }
            finish((next ? "다음 곡" : "이전 곡") + "(패널)", error, result);
        });
    }

    private void bluetooth(int command, String name, Result result) {
        send(new Intent(AVRCP).setPackage("com.android.bluetooth"), name + "(블루투스)", binder -> {
            ClassLoader loader = CarKeys.class.getClassLoader();
            try {
                Class.forName(AVRCP, false, loader);
            } catch (ClassNotFoundException e) {
                loader = CarApi.open(context, "/system/framework/com.broadcom.bt.jar");
            }
            Object service = Class.forName(AVRCP + "$Stub", true, loader).getMethod("asInterface", IBinder.class).invoke(null, binder);
            Class.forName(AVRCP, true, loader).getMethod("sendBTAudioCommand", int.class, int.class).invoke(service, command, 0);
        }, result);
    }

    private void carPlay(int command, String name, Result result) {
        send(new Intent("android.intent.action.REMOTE_CARPLAY_SERVICE").setPackage("com.daudio.app.dipo"), name + "(카플레이)", binder -> {
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken("com.hkmc.remote.media.IRemoteCarPlayService");
                in.writeInt(command);
                in.writeInt(0);
                binder.transact(1, in, out, 0);
                out.readException();
            } finally {
                in.recycle();
                out.recycle();
            }
        }, result);
    }

    private interface Command { void run(IBinder binder) throws Exception; }

    /** 연결해서 한 번 보내고 끊는다. */
    private void send(Intent service, String name, Command command, Result result) {
        ServiceConnection once = new ServiceConnection() {
            private boolean sent;

            @Override public void onServiceConnected(ComponentName n, IBinder binder) {
                if (sent) return;
                sent = true;
                ServiceConnection self = this;
                car.worker.post(() -> {
                    String error = null;
                    try {
                        command.run(binder);
                    } catch (Throwable e) {
                        error = CarApi.reason(e);
                    }
                    release(self);
                    finish(name, error, result);
                });
            }
            @Override public void onServiceDisconnected(ComponentName n) { }
        };
        boolean bound = false;
        String error = "기능 없음";
        try {
            bound = context.bindService(service, once, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException e) {
            error = CarApi.reason(e);
        }
        if (bound) return;
        release(once); // 실패해도 풀어 줘야 연결이 남지 않는다
        finish(name, error, result);
    }

    private void release(ServiceConnection c) {
        try {
            context.unbindService(c);
        } catch (RuntimeException e) {
            // 연결된 적이 없는 경우
        }
    }

    private void finish(String name, String error, Result result) {
        last = name + " " + (error == null ? "보냄" : error);
        screen.post(() -> {
            if (error == null) watch(name);
            result.done(error);
        });
    }

    /** 차가 신호를 받고도 무시할 수 있어 잠시 뒤 곡이 정말 바뀌었는지 점검 화면에 남긴다. */
    private void watch(String name) {
        String pressed = before; // 차가 빨리 답하면 지금은 이미 바뀐 뒤라 누른 순간의 곡과 견준다
        if (check != null) screen.removeCallbacks(check);
        check = () -> last = name + " → " + (!pressed.equals(songNow()) ? "바뀜" : pressed.length() == 0 ? "곡 정보가 없어 모름" : "그대로");
        screen.postDelayed(check, EFFECT_MS);
    }

    private String songNow() {
        NowPlaying n = car.songs.read();
        return n == null ? "" : n.title + "\n" + n.artist + "\n" + n.playing;
    }
}
