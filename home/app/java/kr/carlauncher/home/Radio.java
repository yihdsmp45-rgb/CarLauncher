package kr.carlauncher.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kr.carlauncher.home.ipc.MediaInfoStore;

/**
 * 라디오 켜기와 채널 넘기기. 켜는 것은 라디오 앱에 소리만 바꾸라고 알리고, 안 되면 순정 위젯이 쓰는 ModeManager로 켠다.
 * 둘 다 순정 화면을 띄우지 않는다(gen5w-ccnc-home-theme에서 알았다). 핸들의 SEEK 신호는 주파수를 훑기만 해서, 순정 홈의 라디오 위젯처럼 라디오 앱에 직접 말한다.
 * 서비스 이름과 번호(5 다음, 6 이전)는 gen5w-ccnc-home-theme에서 알았다. 화면 스레드에서 부른다.
 */
final class Radio {
    private static final String API = "com.hkmc.remote.media.IRemoteRadioService";
    private static final String PACKAGE = "com.hkmc.av.app.radioge";
    private static final int FM = 2, FM2 = 3, AM = 4; // ModeManager의 번호

    interface Say { void say(String text); }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable failed;
    private final Runnable late = () -> { Notes.add(app(), "라디오 앱이 6초 동안 답하지 않음"); fail(); };
    private IBinder radio;
    private boolean bound;
    private int waiting;
    private long askedUntil; // 켜 달라고 한 지 얼마 안 됨. 이때 또 누르면 켜졌는지와 상관없이 연다
    private Object modes;    // ModeManager. worker에서만 쓴다

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            radio = b;
            main.removeCallbacks(late);
            int code = waiting;
            waiting = 0;
            if (code != 0) send(code);
        }
        @Override public void onServiceDisconnected(ComponentName n) { radio = null; }
    };

    Radio(Context c, Runnable failed) { app = c.getApplicationContext(); this.failed = failed; }

    private Context app() { return app; }

    /** 라디오가 꺼져 있으면 지금 화면에서 켜고, 이미 켜져 있으면 순정 라디오 화면을 연다. */
    void press(Runnable open, Say say) {
        if (SystemClock.elapsedRealtime() < askedUntil || !installed()) { askedUntil = 0; open.run(); return; }
        askedUntil = SystemClock.elapsedRealtime() + 12000;
        worker.execute(() -> {
            int was = mode();
            if (on(was)) { main.post(() -> { if (askedUntil > 0) { askedUntil = 0; open.run(); } }); return; }
            int band = number("getLastRadioMode") == AM ? AM : FM;
            try {
                app.sendBroadcast(new Intent("android.intent.action.VIT_NOTI_AV_MODE_CHANGE").setPackage(PACKAGE)
                        .putExtra("Value1", band == AM ? 2 : 1).putExtra("Value2", 0).putExtra("DealerMode", 1));
            } catch (RuntimeException e) {
                Notes.add(app, "라디오 켜기 방송 실패 " + e);
            }
            SystemClock.sleep(700);
            int then = mode();
            if (!on(then)) widget(band);
            for (int i = 0; i < 6 && !on(mode()); i++) SystemClock.sleep(400);
            int end = mode();
            Notes.add(app, "라디오 켜기: " + was + " → " + then + " → " + end + ", " + now());
            main.post(() -> say.say(on(end) ? "라디오를 켰습니다. 한 번 더 누르면 순정 라디오가 열립니다" : "라디오가 켜지지 않았습니다. 한 번 더 누르면 순정 라디오가 열립니다"));
        });
    }

    private boolean installed() {
        try { app.getPackageManager().getPackageInfo(PACKAGE, 0); return true; } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    /** 지금 소리의 번호를 모르면(-1) 곡 정보로 본다. */
    private static boolean on(int mode) {
        return mode < 0 ? "radio".equals(MediaInfoStore.currentSource()) : mode == FM || mode == FM2 || mode == AM;
    }

    private int mode() { return number("getCurrentMode"); }

    private int number(String name) {
        try { return ((Number) manager().getClass().getMethod(name).invoke(modes)).intValue(); } catch (Exception | LinkageError e) { return -1; }
    }

    private void widget(int band) {
        try {
            manager().getClass().getMethod("launchModeByWidget", int.class, boolean.class).invoke(modes, band, false);
        } catch (Exception | LinkageError e) {
            Notes.add(app, "라디오 켜기 실패 " + (e.getCause() != null ? e.getCause() : e));
        }
    }

    private Object manager() throws Exception {
        if (modes == null) modes = Class.forName("com.hkmc.mode.ModeManager").getConstructor(Context.class).newInstance(app);
        return modes;
    }

    void skip(boolean next) {
        int code = next ? 5 : 6;
        if (radio != null) { send(code); return; }
        waiting = code; // 이어지는 동안 여러 번 눌러도 마지막 한 번만
        main.removeCallbacks(late);
        main.postDelayed(late, 6000);
        if (bound) return;
        try {
            bound = app.bindService(new Intent("android.intent.action.REMOTE_RADIO_SERVICE")
                    .setClassName(PACKAGE, "com.hkmc.av.app.radioge.services.RadioAppService"), link, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException e) {
            Notes.add(app, "라디오 연결 실패 " + e);
        }
        if (!bound) { Notes.add(app, "라디오 연결 안 됨"); fail(); }
    }

    private void send(int code) {
        IBinder b = radio;
        String was = now();
        worker.execute(() -> {
            try {
                Class<?> api = Class.forName(API);
                Method as = Class.forName(API + "$Stub").getMethod("asInterface", IBinder.class);
                api.getMethod("sendCommand", int.class, int.class).invoke(as.invoke(null, b), code, 0);
                main.postDelayed(() -> Notes.add(app, "라디오 " + (code == 5 ? "다음" : "이전") + ": " + was + " → " + now()), 3000);
            } catch (Exception | LinkageError e) {
                Notes.add(app, "라디오 명령 실패 " + (e.getCause() != null ? e.getCause() : e));
                main.post(this::fail);
            }
        });
    }

    private static String now() { return MediaInfoStore.radioNow(); }

    private void fail() {
        close();
        failed.run();
    }

    void close() {
        main.removeCallbacksAndMessages(null);
        waiting = 0;
        radio = null;
        if (!bound) return;
        bound = false;
        try { app.unbindService(link); } catch (RuntimeException e) { /* 이미 끊김 */ }
    }
}
