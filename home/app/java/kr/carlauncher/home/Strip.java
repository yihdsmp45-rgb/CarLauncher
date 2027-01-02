package kr.carlauncher.home;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import kr.carlauncher.home.ipc.TelemetryModel;

/**
 * 안드로이드 오토·카플레이 화면 위쪽의 띠. 그 화면이 앞에 나오면 서비스(carhome-svc)가 켜 주고, 다른 화면으로 가면 스스로 꺼진다.
 * 후방 카메라가 꺼진 것을 아는 동안에만 보인다.
 */
public final class Strip extends Service {
    private static final long STALE_MS = 2500, LEAVE_MS = 4000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TelemetryModel telemetry = new TelemetryModel();
    private final StripArt art = new StripArt();
    private final WindowManager.LayoutParams at = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
    private WindowManager windows;
    private SharedPreferences prefs;
    private Look look;
    private Band band;
    private boolean shown, failed;
    private String drawn = "", beat = "";
    private float scale = 1, right; // right는 1920 기준 오른쪽 끝
    private long updatedAt, awaySince;
    private int lastId;

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            if (now - updatedAt > STALE_MS) { hide(); if (awaySince == 0) awaySince = now; }
            if (awaySince > 0 && now - awaySince > LEAVE_MS) { stopSelf(lastId); return; }
            handler.postDelayed(this, 500);
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = getSharedPreferences("look", MODE_PRIVATE);
        band = new Band();
        at.gravity = Gravity.TOP | Gravity.LEFT;
        telemetry.setListener(this::update);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        lastId = id;
        look = Look.load(prefs);
        if (!look.strip || look.fuel == 0) { stopSelf(id); return START_NOT_STICKY; }
        right = prefs.getFloat("strip.right", 1896);
        scale = getResources().getDisplayMetrics().widthPixels / 1920f;
        updatedAt = SystemClock.elapsedRealtime();
        awaySince = 0;
        beat = "";
        telemetry.start();
        handler.removeCallbacks(watch);
        handler.postDelayed(watch, 500);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        telemetry.setListener(null);
        telemetry.stop();
        hide();
        super.onDestroy();
    }

    private void update(TelemetryModel.Snapshot s) {
        if (look == null) return;
        long now = SystemClock.elapsedRealtime();
        String b = s.getRaw("strip.beat");
        boolean alive = !beat.isEmpty() && !b.equals(beat); // 서비스가 멎으면 옛 값이 그대로 온다
        if (alive) updatedAt = now;
        beat = b;
        boolean here = "projection".equals(s.getRaw("front"));
        if (here) awaySince = 0; else if (awaySince == 0) awaySince = now;
        if (!here || !"0".equals(s.getRaw("rear"))) { hide(); return; }
        if (!shown && !alive) return;
        art.set(new Car(s, true), look);
        show();
    }

    private void show() {
        if (failed) return;
        String key = art.key();
        if (shown && key.equals(drawn)) return;
        drawn = key;
        place();
        try {
            if (shown) windows.updateViewLayout(band, at); else windows.addView(band, at);
            if (!shown) Notes.add(this, "띠: 보임 " + art.width() + " 오른쪽 " + right);
            shown = true;
            band.invalidate();
        } catch (RuntimeException e) {
            failed = true;
            Notes.add(this, "띠: 못 띄움 " + e);
        }
    }

    private void place() {
        float w = art.width();
        right = Math.max(Math.min(w + 24, 1896), Math.min(1896, right));
        at.width = Math.round(w * scale);
        at.height = Math.round(StripArt.HEIGHT * scale);
        at.x = Math.round(Math.max(24, right - w) * scale);
        at.y = Math.round(24 * scale);
    }

    private void hide() {
        if (!shown) return;
        shown = false;
        art.pressed = false;
        band.down = false;
        try { windows.removeViewImmediate(band); } catch (RuntimeException e) { Notes.add(this, "띠: 못 지움 " + e); }
    }

    private void home() {
        HomeButton.open(this);
    }

    /** '차량 홈'은 누르면 돌아가고, 나머지는 좌우로 끌어 옮긴다. */
    private final class Band extends View {
        private float fromX, fromRight;
        boolean down;
        private boolean drag;

        Band() { super(Strip.this); }

        @Override protected void onDraw(Canvas c) { c.scale(scale, scale); art.draw(c); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getRawX() / scale;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = true;
                    drag = false;
                    fromX = x;
                    fromRight = right;
                    art.pressed = e.getX() / scale >= art.width() - art.homeWidth();
                    show();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!down) return true;
                    if (!drag && Math.abs(x - fromX) < 24) return true;
                    drag = true;
                    art.pressed = false;
                    right = fromRight + x - fromX;
                    drawn = "";
                    show();
                    return true;
                default:
                    boolean go = down && art.pressed && e.getActionMasked() == MotionEvent.ACTION_UP;
                    if (down && drag) prefs.edit().putFloat("strip.right", right).apply();
                    down = false;
                    art.pressed = false;
                    if (shown) show();
                    if (go) home();
                    return true;
            }
        }
    }
}
