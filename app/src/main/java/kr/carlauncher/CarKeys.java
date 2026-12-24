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
    private static final Class<?>[] KEY = {int.class, int.class, int.class, int.class, int.class, boolean.class};
    private static final String AVRCP = "com.broadcom.bt.avrcp.IBluetoothAvrcpController";

    /** 점검 화면용: 마지막 버튼의 결과. */
    volatile String last = "아직 안 누름";

    private final Context context;
    private final CarData car;
    private final Handler screen = new Handler(Looper.getMainLooper());

    CarKeys(Context context, CarData car) {
        this.context = context;
        this.car = car;
    }

    /** 이전·다음. 핸들이나 앞쪽 패널의 곡 버튼과 같은 신호라 라디오에서는 방송을 바꾼다. */
    void seek(boolean next, Result result) {
        car.worker.post(() -> {
            int key = next ? SEEK_UP : SEEK_DOWN;
            String error = null;
            for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                CarApi.Reading r = car.api.call(CarApi.MODE, "handleKeyForService", KEY, action, key, 0, FRONT_PANEL, 0, false);
                if (r.value == null && !"값 없음".equals(r.error)) error = r.error; // 돌려주는 값이 없는 것은 정상
            }
            finish(next ? "다음 곡" : "이전 곡", error, result);
        });
    }

    void bluetoothPlayPause(Result result) {
        send(new Intent(AVRCP).setPackage("com.android.bluetooth"), "블루투스 재생/정지", binder -> {
            ClassLoader loader = CarKeys.class.getClassLoader();
            try {
                Class.forName(AVRCP, false, loader);
            } catch (ClassNotFoundException e) {
                loader = CarApi.open(context, "/system/framework/com.broadcom.bt.jar");
            }
            Object service = Class.forName(AVRCP + "$Stub", true, loader).getMethod("asInterface", IBinder.class).invoke(null, binder);
            Class.forName(AVRCP, true, loader).getMethod("sendBTAudioCommand", int.class, int.class).invoke(service, PLAY_PAUSE, 0);
        }, result);
    }

    void carPlayPlayPause(Result result) {
        send(new Intent("android.intent.action.REMOTE_CARPLAY_SERVICE").setPackage("com.daudio.app.dipo"), "카플레이 재생/정지", binder -> {
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken("com.hkmc.remote.media.IRemoteCarPlayService");
                in.writeInt(PLAY_PAUSE);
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
        screen.post(() -> result.done(error));
    }
}
