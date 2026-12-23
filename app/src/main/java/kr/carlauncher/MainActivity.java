package kr.carlauncher;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Locale;

/** 한 화면 런처: 속도·연료 / 재생 중인 곡 / 시계·바로가기 / 공조. 배치는 design/mockup.html과 같다. */
public class MainActivity extends Activity {
    private static final long TICK_MS = 500;
    private static final long NOTICE_MS = 3500;
    private static final int ASK_AT_START = 1, ASK_BY_TAP = 2;
    private static final String UNKNOWN = "--";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private final Runnable hideNotice = () -> this.notice.setVisibility(View.GONE);

    private FrameLayout root;
    private Speedometer speedometer;
    private Shortcuts shortcuts;
    private MediaSessions sessions; // 안드로이드 5.0 미만이면 null
    private boolean askedLocation;

    private TextView speed, speedNote, source, title, artist, elapsed, duration, clock, date, notice;
    private Bar progress;
    private Icon playIcon;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        speedometer = new Speedometer(this);
        shortcuts = new Shortcuts(this);
        if (Build.VERSION.SDK_INT >= 21) sessions = new MediaSessions(this);
        askedLocation = state != null;
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BACK);
        setContentView(root);
        // 실제 크기를 알아야 시안 비율대로 그릴 수 있어 크기가 정해지거나 바뀔 때 다시 만든다
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) handler.post(this::build);
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 23 && !speedometer.allowed() && !askedLocation) {
            askedLocation = true;
            askLocation(ASK_AT_START);
        }
        speedometer.start();
        handler.post(tick);
    }

    /** 속도 칸을 누르면: 권한이 없으면 다시 묻고, 위치가 꺼져 있으면 위치 설정을 연다. */
    private void fixLocation() {
        if (!speedometer.allowed()) {
            if (Build.VERSION.SDK_INT >= 23) askLocation(ASK_BY_TAP);
        } else if (!speedometer.enabled()) {
            openSettings(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        }
    }

    @TargetApi(23)
    private void askLocation(int why) {
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, why);
    }

    @TargetApi(23)
    @Override public void onRequestPermissionsResult(int why, String[] permissions, int[] results) {
        // 여러 번 거절하면 묻는 창이 더는 안 뜬다. 그때는 앱 설정을 연다
        if (why == ASK_BY_TAP && results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION))
            openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    private void openSettings(Intent settings) {
        try {
            startActivity(settings);
        } catch (RuntimeException e) {
            say("이 기기에서는 해당 설정 화면을 열 수 없습니다.");
        }
    }

    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        speedometer.stop();
        super.onPause();
    }

    private void build() {
        if (root.getWidth() == 0 || root.getHeight() == 0) return;
        Ui ui = new Ui(this, root.getWidth(), root.getHeight());
        LinearLayout screen = ui.box(true);
        screen.setPadding(ui.px(24), ui.px(24), ui.px(24), ui.px(24));
        LinearLayout upper = ui.box(false);
        upper.addView(drive(ui), ui.at(0, Ui.FILL, 460));
        upper.addView(media(ui), ui.left(ui.at(0, Ui.FILL, 872), 20));
        upper.addView(right(ui), ui.left(ui.at(0, Ui.FILL, 500), 20));
        screen.addView(upper, ui.at(Ui.FILL, 0, 1));
        screen.addView(climate(ui), ui.top(ui.at(Ui.FILL, 176, 0), 20));
        root.removeAllViews();
        root.addView(screen);
        notice = ui.notice();
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = ui.px(69); // 공조 줄 가운데. 재생 버튼을 가리지 않는다
        root.addView(notice, at);
        refresh();
    }

    private View drive(Ui ui) {
        LinearLayout p = ui.panel(true, 32, 28);
        speed = ui.text(UNKNOWN, 190, Ui.TEXT, true);
        speed.setGravity(Gravity.CENTER);
        p.addView(speed, ui.at(Ui.FILL, Ui.WRAP, 0));
        speedNote = ui.text("km/h", 30, Ui.DIM, false);
        speedNote.setGravity(Gravity.CENTER);
        p.addView(speedNote, ui.at(Ui.FILL, Ui.WRAP, 0));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        LinearLayout fuel = ui.box(false);
        fuel.addView(ui.text("연료", 30, Ui.DIM, false), ui.at(0, Ui.WRAP, 1));
        fuel.addView(ui.text("연결 전", 30, Ui.OFF, false), ui.at(Ui.WRAP, Ui.WRAP, 0)); // 차에서 읽는 방법을 찾으면 연결
        p.addView(fuel, ui.at(Ui.FILL, Ui.WRAP, 0));
        p.addView(new Bar(this, Ui.GREEN), ui.top(ui.at(Ui.FILL, 22, 0), 14));
        p.setOnClickListener(v -> fixLocation());
        return p;
    }

    private View media(Ui ui) {
        LinearLayout p = ui.panel(true, 32, 28);
        source = ui.text("", 30, Ui.DIM, false);
        p.addView(source, ui.at(Ui.FILL, Ui.WRAP, 0));
        title = ui.text("", 54, Ui.TEXT, true);
        p.addView(title, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 12));
        artist = ui.text("", 30, Ui.DIM, false);
        p.addView(artist, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 10));
        source.setOnClickListener(v -> askMediaAccess());
        title.setOnClickListener(v -> askMediaAccess());
        artist.setOnClickListener(v -> askMediaAccess());
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        progress = new Bar(this, Ui.TEXT);
        p.addView(progress, ui.at(Ui.FILL, 8, 0));
        LinearLayout times = ui.box(false);
        elapsed = ui.text("", 24, Ui.DIM, false);
        duration = ui.text("", 24, Ui.DIM, false);
        times.addView(elapsed, ui.at(0, Ui.WRAP, 1));
        times.addView(duration, ui.at(Ui.WRAP, Ui.WRAP, 0));
        p.addView(times, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 10));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));

        LinearLayout keys = ui.box(false);
        keys.addView(mediaKey(ui, MediaKeys.PREVIOUS, "이전 곡"), ui.at(0, Ui.FILL, 10));
        keys.addView(mediaKey(ui, MediaKeys.PLAY_PAUSE, "재생/정지"), ui.left(ui.at(0, Ui.FILL, 13), 16));
        keys.addView(mediaKey(ui, MediaKeys.NEXT, "다음 곡"), ui.left(ui.at(0, Ui.FILL, 10), 16));
        p.addView(keys, ui.at(Ui.FILL, 124, 0));
        return p;
    }

    private View mediaKey(Ui ui, int action, String name) {
        boolean play = action == MediaKeys.PLAY_PAUSE;
        LinearLayout key = play ? ui.key(Ui.GREEN, Ui.GREEN_DOWN, name) : ui.key(Ui.KEY, Ui.KEY_DOWN, name);
        Icon icon = new Icon(this, play ? Icon.PLAY : action == MediaKeys.NEXT ? Icon.NEXT : Icon.PREVIOUS, play ? Ui.BACK : Ui.TEXT);
        if (play) playIcon = icon;
        int size = play ? 72 : 56;
        key.addView(icon, ui.at(size, size, 0));
        key.setOnClickListener(v -> control(action));
        return key;
    }

    private View right(Ui ui) {
        LinearLayout p = ui.panel(true, 32, 28);
        LinearLayout now = ui.box(false);
        now.setGravity(Gravity.BOTTOM);
        clock = ui.text("", 84, Ui.TEXT, true);
        date = ui.text("", 28, Ui.DIM, false);
        date.setPadding(0, 0, 0, ui.px(12));
        now.addView(clock, ui.at(Ui.WRAP, Ui.WRAP, 0));
        now.addView(ui.space(), ui.at(0, 1, 1));
        now.addView(date, ui.at(Ui.WRAP, Ui.WRAP, 0));
        p.addView(now, ui.at(Ui.FILL, Ui.WRAP, 0));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        LinearLayout one = ui.box(false), two = ui.box(false);
        one.addView(shortcut(ui, "navi", "내비", Icon.NAVI), ui.at(0, Ui.FILL, 1));
        one.addView(shortcut(ui, "phone", "전화", Icon.PHONE), ui.left(ui.at(0, Ui.FILL, 1), 16));
        two.addView(shortcut(ui, "radio", "라디오", Icon.RADIO), ui.at(0, Ui.FILL, 1));
        two.addView(shortcut(ui, null, "순정 홈", Icon.HOME), ui.left(ui.at(0, Ui.FILL, 1), 16));
        p.addView(one, ui.at(Ui.FILL, 136, 0));
        p.addView(two, ui.top(ui.at(Ui.FILL, 136, 0), 16));
        return p;
    }

    private View shortcut(Ui ui, String slot, String label, String icon) {
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY_DOWN, label);
        key.addView(new Icon(this, icon, Ui.TEXT), ui.at(48, 48, 0));
        key.addView(ui.text(label, 30, Ui.TEXT, false), ui.top(ui.at(Ui.WRAP, Ui.WRAP, 0), 12));
        if (slot == null) {
            key.setOnClickListener(v -> shortcuts.home());
        } else {
            key.setOnClickListener(v -> shortcuts.open(slot, label));
            key.setOnLongClickListener(v -> { shortcuts.choose(slot, label); return true; });
        }
        return key;
    }

    /** 공조는 자리만 잡아 둔다. 차에서 명령을 보내는 방법을 확인하기 전에는 값도 동작도 없다. */
    private View climate(Ui ui) {
        LinearLayout p = ui.panel(false, 28, 24);
        p.addView(climateStep(ui, "운전석", "온도"), ui.at(0, Ui.FILL, 330));
        p.addView(climateStep(ui, "바람", "세기"), ui.left(ui.at(0, Ui.FILL, 364), 16));
        for (String name : new String[] {"A/C", "자동", "열선", "통풍"})
            p.addView(climateKey(ui, name, 30, name), ui.left(ui.at(0, Ui.FILL, 174), 16));
        p.addView(climateStep(ui, "조수석", "온도"), ui.left(ui.at(0, Ui.FILL, 330), 16));
        return p;
    }

    private View climateStep(Ui ui, String name, String what) {
        LinearLayout step = ui.box(false);
        step.addView(climateKey(ui, "−", 48, name + " " + what + " 내림"), ui.at(92, Ui.FILL, 0));
        LinearLayout value = ui.box(true);
        value.setGravity(Gravity.CENTER);
        value.addView(ui.text(name, 24, Ui.DIM, false), ui.at(Ui.WRAP, Ui.WRAP, 0));
        value.addView(ui.text(UNKNOWN, 46, Ui.OFF, true), ui.top(ui.at(Ui.WRAP, Ui.WRAP, 0), 6));
        step.addView(value, ui.at(0, Ui.FILL, 1));
        step.addView(climateKey(ui, "+", 48, name + " " + what + " 올림"), ui.at(92, Ui.FILL, 0));
        return step;
    }

    private View climateKey(Ui ui, String label, int size, String description) {
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY, description + " (연결 전)");
        key.addView(ui.text(label, size, Ui.OFF, false), ui.at(Ui.WRAP, Ui.WRAP, 0));
        key.setOnClickListener(v -> say("공조는 아직 연결되지 않았습니다. 차에서 확인한 뒤 연결합니다."));
        return key;
    }

    private void control(int action) {
        try {
            if (sessions != null && sessions.control(action)) {
                handler.postDelayed(this::refresh, 150);
                return;
            }
        } catch (SecurityException e) {
            // 알림 접근이 꺼져 있으면 아래 미디어 키로 보낸다
        }
        MediaKeys.send(this, action);
    }

    private void askMediaAccess() {
        if (Build.VERSION.SDK_INT < 19 || mediaAllowed()) return;
        openSettings(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
    }

    private boolean mediaAllowed() {
        if (sessions == null) return MediaAccessService.allowed(this);
        try {
            sessions.read();
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    private void refresh() {
        if (clock == null) return;
        Calendar now = Calendar.getInstance();
        put(clock, String.format(Locale.US, "%02d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)));
        put(date, (now.get(Calendar.MONTH) + 1) + "월 " + now.get(Calendar.DAY_OF_MONTH) + "일 ("
                + "일월화수목금토".charAt(now.get(Calendar.DAY_OF_WEEK) - 1) + ")");

        int kmh = speedometer.kmh();
        put(speed, kmh < 0 ? UNKNOWN : String.valueOf(kmh));
        speed.setTextColor(kmh < 0 ? Ui.OFF : Ui.TEXT);
        put(speedNote, !speedometer.allowed() ? "위치 권한이 필요합니다" : !speedometer.enabled() ? "위치(GPS)가 꺼져 있습니다" : kmh < 0 ? "GPS 신호 기다리는 중" : "km/h");
        refreshMedia();
    }

    private void refreshMedia() {
        NowPlaying now = null;
        String empty = "재생 중인 곡이 없습니다", hint = "";
        if (Build.VERSION.SDK_INT < 19) {
            empty = "곡 정보를 읽을 수 없습니다";
            hint = "아래 버튼은 사용할 수 있습니다";
        } else if (!mediaAllowed()) {
            empty = "곡 정보 권한이 필요합니다";
            hint = "여기를 눌러 '차량 런처'를 허용해 주세요";
        } else {
            now = sessions != null ? sessions.read() : MediaAccessService.read();
        }
        boolean playing = now != null && now.playing;
        put(source, now == null ? "미디어" : (now.source == null ? "미디어" : now.source) + (playing ? " 재생 중" : " 멈춤"));
        put(title, now == null ? empty : now.title == null ? "제목 없음" : now.title);
        put(artist, now == null ? hint : now.artist == null ? "" : now.artist);
        boolean timed = now != null && now.durationMs > 0;
        progress.set(timed ? (float) now.positionMs / now.durationMs : 0);
        put(elapsed, timed ? time(now.positionMs) : "");
        put(duration, timed ? time(now.durationMs) : "");
        playIcon.set(playing ? Icon.PAUSE : Icon.PLAY);
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** 같은 글자면 다시 그리지 않는다. */
    private static void put(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    /** 차량 기기는 토스트를 안 보여 줄 수 있어 화면 안에 직접 띄운다. */
    void say(String message) {
        if (notice == null) return;
        notice.setText(message);
        notice.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideNotice);
        handler.postDelayed(hideNotice, NOTICE_MS);
    }
}
