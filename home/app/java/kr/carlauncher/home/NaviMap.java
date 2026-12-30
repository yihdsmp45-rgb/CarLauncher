package kr.carlauncher.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

/**
 * 순정 내비가 가운데 카드에 지도를 그리게 한다. 순정 홈이 쓰는 내비 서비스에 그릴 자리(Surface)만 건네고, 홈이 가려지면 돌려준다.
 * 서비스 이름과 번호(1 만들기, 2 크기, 3 돌려주기, 7·13 상태)는 mq4_launcher(MIT, minafox-km)와
 * gen5w-ccnc-home-theme(K8 실차에서 씀)에서 알았다.
 * 지도가 안 나오면 곡 정보가 그대로 보인다. 지도를 건넨 직후 내비가 두 번 꺼지면 다시 건네지 않는다. 모두 화면 스레드에서 부른다.
 */
final class NaviMap {
    private static final String NAVI = "com.mnsoft.navi", SERVICE = "com.mnsoft.navi.InterfaceService", TOKEN = "com.mnsoft.navi.IInterfaceService";
    private static final int WAIT_MS = 6000, AGAIN_MS = 20000, TRIES = 6, CRASH_MS = 15000,
            WIDEST = 836, FORMAT = 0x3201; // 내비는 홈 지도를 폭 836까지만 그린다(K8 실측). 작게 받아 카드에 맞게 늘린다

    private final Handler main = new Handler(Looper.getMainLooper()), worker;
    private final HandlerThread thread = new HandlerThread("navi-map");
    private final Context app;
    private final FrameLayout frame;
    private final Dash dash;
    private final SharedPreferences prefs;

    private volatile IBinder navi;
    private boolean bound, running, live, seen;
    private int tries;
    private long handedAt = -CRASH_MS, lookedAt;
    private TextureView view;
    private SurfaceTexture texture;
    private Surface surface;

    private final Runnable check = this::check, again = this::connect, look = this::look, open = this::open, calm = this::calm;

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            navi = b;
            note("연결됨");
            open();
        }
        @Override public void onServiceDisconnected(ComponentName n) { // 내비가 꺼짐. 다시 켜지면 위로 온다
            navi = null;
            long after = SystemClock.elapsedRealtime() - handedAt;
            note("내비가 꺼짐, 지도를 건넨 뒤 " + after + "ms");
            if (after < CRASH_MS) prefs.edit().putInt("map_crash", prefs.getInt("map_crash", 0) + 1).commit();
            handedAt = -CRASH_MS;
            drop();
            if (!running) return;
            seen = false;
            dash.map(Dash.SONG);
            if (broken()) stop(); else await(WAIT_MS);
        }
    };

    NaviMap(Context c, FrameLayout frame, Dash dash, SharedPreferences prefs) {
        app = c.getApplicationContext();
        this.frame = frame;
        this.dash = dash;
        this.prefs = prefs;
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    private boolean broken() { return prefs.getInt("map_crash", 0) >= 2; }

    /** 꾸미기에서 다시 저장하면 꺼졌던 기록을 잊고 다시 해 본다. */
    void forgive() { prefs.edit().remove("map_crash").apply(); }

    void start() {
        if (running) return;
        if (!dash.look.map || broken()) { dash.map(Dash.SONG); return; }
        running = true;
        tries = 0;
        dash.map(seen ? Dash.LOADING : Dash.SONG);
        connect();
    }

    void stop() {
        running = false;
        main.removeCallbacksAndMessages(null);
        drop();
        dash.map(seen && dash.look.map && !broken() ? Dash.LOADING : Dash.SONG);
    }

    void close() {
        stop();
        if (bound) unbind();
        worker.post(thread::quit);
    }

    private void await(int ms) {
        main.removeCallbacks(check);
        main.postDelayed(check, ms);
    }

    private void connect() {
        if (!running) return;
        await(WAIT_MS);
        if (navi != null) { open(); return; }
        if (bound) return; // 내비가 켜지기를 기다리는 중
        ComponentName name = new ComponentName(NAVI, SERVICE);
        try {
            ServiceInfo i = app.getPackageManager().getServiceInfo(name, 0);
            note("내비 " + app.getPackageManager().getPackageInfo(NAVI, 0).versionName + ", 밖에서 연결 " + i.exported + ", 권한 " + i.permission);
            bound = app.bindService(new Intent().setComponent(name), link, Context.BIND_AUTO_CREATE | Context.BIND_NOT_FOREGROUND);
            if (!bound) { note("연결 안 됨"); unbind(); }
        } catch (Exception e) { // 내비가 없거나 연결을 막음
            note("연결 실패 " + e);
        }
    }

    private void unbind() {
        bound = false;
        navi = null;
        try { app.unbindService(link); } catch (RuntimeException e) { /* 이어진 적 없음 */ }
    }

    private void open() {
        if (!running || view != null || navi == null) return;
        if (dash.getWidth() == 0) { main.removeCallbacks(open); main.postDelayed(open, 50); return; }
        live = false;
        await(WAIT_MS);
        float x = dash.getWidth() / 1920f, y = dash.getHeight() / 720f;
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.round(Dash.MAP.width() * x), Math.round(Dash.MAP.height() * y));
        p.leftMargin = Math.round(Dash.MAP.left * x);
        p.topMargin = Math.round(Dash.MAP.top * y);
        TextureView v = new TextureView(frame.getContext());
        v.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) {
                if (v != view) return;
                int wide = Math.min(w, WIDEST), high = Math.round(h * wide / (float) w);
                t.setDefaultBufferSize(wide, high);
                texture = t;
                hand(surface = new Surface(t), wide, high);
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) {
                if (v == view) main.post(() -> { if (v == view) { drop(); if (running) connect(); } });
                return false; // 내비가 손을 뗀 다음 drop이 버린다
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {
                if (v != view || live || SystemClock.elapsedRealtime() - lookedAt < 300) return;
                lookedAt = SystemClock.elapsedRealtime();
                main.post(look);
            }
        });
        view = v;
        frame.addView(v, 0, p); // Dash 아래. Dash가 그 자리를 뚫어 보인다
    }

    private void hand(Surface s, int w, int h) {
        handedAt = SystemClock.elapsedRealtime();
        worker.post(() -> {
            String state = call(7) + "/" + call(13);
            note(w + "x" + h + " 상태 " + state + ", 만들기 " + call(1, s) + ", 크기 " + call(2, "", FORMAT, w, h));
        });
    }

    /** 내비에게 자리를 돌려받고 치운다. */
    private void drop() {
        TextureView v = view;
        Surface s = surface;
        SurfaceTexture t = texture;
        view = null;
        surface = null;
        texture = null;
        live = false;
        main.removeCallbacks(calm);
        if (v == null) return;
        frame.removeView(v);
        if (s == null) return;
        worker.post(() -> {
            note("돌려받기 " + call(3, app.getPackageName()));
            s.release();
            t.release();
        });
    }

    private void look() {
        if (view == null || live || blank()) return;
        live = seen = true;
        tries = 0;
        main.removeCallbacks(check);
        note("지도 나옴 " + (SystemClock.elapsedRealtime() - handedAt) + "ms");
        dash.map(Dash.LIVE);
        main.postDelayed(calm, 60000);
    }

    private void calm() { if (prefs.contains("map_crash")) forgive(); }

    /** 아직 한 가지 색뿐인가. */
    private boolean blank() {
        try {
            Bitmap b = view.getBitmap(24, 24);
            int[] p = new int[576];
            b.getPixels(p, 0, 24, 0, 0, 24, 24);
            b.recycle();
            int least = 255, most = 0;
            for (int c : p) {
                int v = ((c >> 16 & 255) + (c >> 8 & 255) * 2 + (c & 255)) / 4;
                least = Math.min(least, v);
                most = Math.max(most, v);
            }
            return most - least < 12;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private void check() {
        look();
        if (live || !running) return;
        note("지도가 안 나옴" + (navi == null ? " (연결 없음)" : ""));
        drop();
        seen = false;
        dash.map(Dash.SONG);
        if (++tries <= TRIES) main.postDelayed(again, AGAIN_MS);
    }

    /** 내비 서비스에 묻는다. 내비가 늦게 답할 수 있어 worker에서만 부른다. */
    private String call(int code, Object... args) {
        IBinder b = navi;
        if (b == null) return "-";
        Parcel in = Parcel.obtain(), out = Parcel.obtain();
        try {
            in.writeInterfaceToken(TOKEN);
            for (Object a : args) {
                if (a instanceof Surface) { in.writeInt(1); ((Surface) a).writeToParcel(in, 0); }
                else if (a instanceof String) in.writeString((String) a);
                else in.writeInt((Integer) a);
            }
            if (!b.transact(code, in, out, 0)) return "모름";
            out.readException();
            return out.dataAvail() >= 4 ? "" + out.readInt() : "ok";
        } catch (Exception e) {
            return e.toString();
        } finally {
            in.recycle();
            out.recycle();
        }
    }

    private void note(String text) { Notes.add(app, "지도: " + text); }
}
