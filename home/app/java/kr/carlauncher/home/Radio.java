package kr.carlauncher.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kr.carlauncher.home.ipc.MediaInfoStore;

/**
 * 라디오 채널 넘기기. 핸들의 SEEK 신호는 주파수를 훑기만 해서, 순정 홈의 라디오 위젯처럼 라디오 앱에 직접 말한다.
 * 서비스 이름과 번호(5 다음, 6 이전)는 gen5w-ccnc-home-theme에서 알았다. 화면 스레드에서 부른다.
 */
final class Radio {
    private static final String API = "com.hkmc.remote.media.IRemoteRadioService";
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable failed;
    private final Runnable late = () -> { Notes.add(app(), "라디오 앱이 6초 동안 답하지 않음"); fail(); };
    private IBinder radio;
    private boolean bound;
    private int waiting;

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

    void skip(boolean next) {
        int code = next ? 5 : 6;
        if (radio != null) { send(code); return; }
        waiting = code; // 이어지는 동안 여러 번 눌러도 마지막 한 번만
        main.removeCallbacks(late);
        main.postDelayed(late, 6000);
        if (bound) return;
        try {
            bound = app.bindService(new Intent("android.intent.action.REMOTE_RADIO_SERVICE")
                    .setClassName("com.hkmc.av.app.radioge", "com.hkmc.av.app.radioge.services.RadioAppService"), link, Context.BIND_AUTO_CREATE);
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
