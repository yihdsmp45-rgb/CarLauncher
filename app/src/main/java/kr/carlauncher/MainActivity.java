package kr.carlauncher;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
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

/** 한 화면 런처: 속도·기어·연료 / 재생 중인 곡 / 시계·바로가기 / 공조 상태. */
public class MainActivity extends Activity {
    private static final long TICK_MS = 500;
    private static final long NOTICE_MS = 3500;
    private static final int ASK_AT_START = 1, ASK_BY_TAP = 2;
    private static final String UNKNOWN = "--", GEARS = "PRND";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private final Runnable hideNotice = () -> this.notice.setVisibility(View.GONE);

    private FrameLayout root;
    private CarData car;
    private Speedometer speedometer;
    private Shortcuts shortcuts;
    private MediaSessions sessions; // 안드로이드 5.0 미만이면 null
    private boolean askedLocation;

    private TextView speed, speedNote, source, title, artist, elapsed, duration, clock, date, outside, notice, fuel, brake;
    private TextView driverTemp, driverSeat, ac, fan, auto, passengerSeat, passengerTemp, battery, check;
    private final TextView[] gears = new TextView[GEARS.length()];
    private Bar progress, fuelBar;
    private Icon playIcon;
    private CoverView cover;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        car = CarData.get(this);
        speedometer = car.gps;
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
        car.start();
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
        car.stop();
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
        speed = ui.text(UNKNOWN, 160, Ui.TEXT, true);
        speed.setGravity(Gravity.CENTER);
        p.addView(speed, ui.at(Ui.FILL, Ui.WRAP, 0));
        speedNote = ui.text("km/h", 30, Ui.DIM, false);
        speedNote.setGravity(Gravity.CENTER);
        p.addView(speedNote, ui.at(Ui.FILL, Ui.WRAP, 0));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        LinearLayout gear = ui.box(false);
        for (int i = 0; i < gears.length; i++) {
            gears[i] = ui.text(GEARS.substring(i, i + 1), 48, Ui.OFF, true);
            gears[i].setGravity(Gravity.CENTER);
            gear.addView(gears[i], ui.at(0, Ui.WRAP, 1));
        }
        p.addView(gear, ui.at(Ui.FILL, Ui.WRAP, 0));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        brake = line(ui, p, "주차 브레이크");
        p.addView(ui.space(), ui.at(Ui.FILL, 12, 0));
        fuel = line(ui, p, "연료");
        fuelBar = new Bar(this, Ui.GREEN);
        p.addView(fuelBar, ui.top(ui.at(Ui.FILL, 18, 0), 12));
        p.setOnClickListener(v -> fixLocation());
        return p;
    }

    /** 왼쪽 이름, 오른쪽 값 한 줄. 값 칸을 돌려준다. */
    private static TextView line(Ui ui, LinearLayout p, String name) {
        LinearLayout line = ui.box(false);
        TextView value = ui.text(UNKNOWN, 30, Ui.OFF, false);
        line.addView(ui.text(name, 30, Ui.DIM, false), ui.at(0, Ui.WRAP, 1));
        line.addView(value, ui.at(Ui.WRAP, Ui.WRAP, 0));
        p.addView(line, ui.at(Ui.FILL, Ui.WRAP, 0));
        return value;
    }

    private View media(Ui ui) {
        LinearLayout p = ui.panel(true, 32, 28);
        LinearLayout head = ui.box(false), words = ui.box(true);
        head.setGravity(Gravity.CENTER_VERTICAL);
        cover = new CoverView(ui);
        cover.setOnClickListener(v -> askMediaAccess());
        head.addView(cover, ui.at(168, 168, 0));
        head.addView(words, ui.left(ui.at(0, Ui.WRAP, 1), 28));
        p.addView(head, ui.at(Ui.FILL, Ui.WRAP, 0));
        source = ui.text("", 30, Ui.DIM, false);
        words.addView(source, ui.at(Ui.FILL, Ui.WRAP, 0));
        title = ui.text("", 54, Ui.TEXT, true);
        words.addView(title, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 12));
        artist = ui.text("", 30, Ui.DIM, false);
        words.addView(artist, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 10));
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
        // 시계 옆 두 줄: 바깥 온도, 날짜. 오른쪽 끝을 맞춘다
        LinearLayout beside = ui.box(true);
        beside.setPadding(0, 0, 0, ui.px(12));
        outside = ui.text("", 28, Ui.OFF, false);
        outside.setGravity(Gravity.RIGHT);
        date = ui.text("", 28, Ui.DIM, false);
        date.setGravity(Gravity.RIGHT);
        beside.addView(outside, ui.at(Ui.FILL, Ui.WRAP, 0));
        beside.addView(date, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 8));
        now.addView(clock, ui.at(Ui.WRAP, Ui.WRAP, 0));
        now.addView(ui.space(), ui.at(0, 1, 1));
        now.addView(beside, ui.at(Ui.WRAP, Ui.WRAP, 0));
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

    /** 공조는 지금 상태만 보여 준다. 조작은 차의 버튼으로 한다. */
    private View climate(Ui ui) {
        LinearLayout p = ui.panel(false, 28, 24);
        driverTemp = tile(ui, p, "운전석 온도");
        driverSeat = tile(ui, p, "운전석 시트");
        ac = tile(ui, p, "A/C");
        fan = tile(ui, p, "바람");
        auto = tile(ui, p, "자동");
        passengerSeat = tile(ui, p, "조수석 시트");
        passengerTemp = tile(ui, p, "조수석 온도");
        battery = tile(ui, p, "12V 배터리");
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY_DOWN, "차량 점검");
        check = ui.text("", 32, Ui.TEXT, false);
        key.addView(check, ui.at(Ui.WRAP, Ui.WRAP, 0));
        key.setOnClickListener(v -> startActivity(new Intent(this, AutoCheckActivity.class)));
        p.addView(key, ui.left(ui.at(0, Ui.FILL, 1), 16));
        return p;
    }

    private static TextView tile(Ui ui, LinearLayout p, String name) {
        LinearLayout tile = ui.box(true);
        tile.setGravity(Gravity.CENTER);
        tile.addView(ui.text(name, 26, Ui.DIM, false), ui.at(Ui.WRAP, Ui.WRAP, 0));
        TextView value = ui.text(UNKNOWN, 40, Ui.OFF, true);
        tile.addView(value, ui.top(ui.at(Ui.WRAP, Ui.WRAP, 0), 12));
        p.addView(tile, p.getChildCount() == 0 ? ui.at(0, Ui.FILL, 1) : ui.left(ui.at(0, Ui.FILL, 1), 16));
        return value;
    }

    private void control(int action) {
        if (!car.hasStockPlayer() || !controlStock(action)) controlStandard(action);
    }

    /** 안드로이드 표준 방식: 재생 앱에 직접, 안 되면 미디어 키. */
    private void controlStandard(int action) {
        try {
            if (sessions != null && sessions.control(action)) {
                handler.postDelayed(this::refresh, 150);
                return;
            }
        } catch (SecurityException e) {
            // 알림 접근이 꺼져 있으면 아래 미디어 키로 보낸다
        }
        car.keys.watchStandard(action == MediaKeys.PLAY_PAUSE ? "재생/정지" : action == MediaKeys.NEXT ? "다음 곡" : "이전 곡");
        MediaKeys.send(this, action);
    }

    /** 차의 방식으로 보낼 수 있으면 보내고 true. */
    private boolean controlStock(int action) {
        CarKeys.Result result = error -> {
            if (error != null) {
                say("차의 방식이 안 되어(" + error + ") 일반 재생 버튼으로 보냈습니다");
                controlStandard(action);
            }
            handler.postDelayed(car.songs::ask, 400);
            handler.postDelayed(car.songs::ask, 1500);
        };
        if (action != MediaKeys.PLAY_PAUSE) car.keys.skip(action == MediaKeys.NEXT, result);
        else if (car.songs.isRadio()) say("라디오는 여기서 멈출 수 없습니다. 이전·다음으로 방송을 바꿉니다.");
        else if (car.songs.isBluetooth()) car.keys.bluetoothPlayPause(result);
        else if (car.songs.isCarPlay()) car.keys.carPlayPlayPause(result);
        else return false;
        return true;
    }

    private void askMediaAccess() {
        if (Build.VERSION.SDK_INT < 19 || car.songs.read() != null || mediaAllowed()) return;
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

        int kmh = car.kmh();
        put(speed, kmh < 0 ? UNKNOWN : String.valueOf(kmh));
        speed.setTextColor(kmh < 0 ? Ui.OFF : Ui.TEXT);
        put(speedNote, kmh >= 0 ? (car.guessing() ? "km/h · 확인 전" : "km/h") : !speedometer.allowed() ? "위치 권한이 필요합니다" : !speedometer.enabled() ? "위치(GPS)가 꺼져 있습니다" : "GPS 신호 기다리는 중");
        for (int i = 0; i < gears.length; i++) gears[i].setTextColor(car.gear == GEARS.charAt(i) ? Ui.GREEN : Ui.OFF);
        Boolean parked = car.parkingBrake;
        put(brake, parked == null ? UNKNOWN : parked ? "걸림" : "풀림", parked == null ? Ui.OFF : parked ? Ui.AMBER : Ui.TEXT);
        int left = car.fuel;
        put(fuel, left < 0 ? UNKNOWN : left + "%", left < 0 ? Ui.OFF : Ui.TEXT);
        fuelBar.set(Math.max(0, left) / 100f);
        float out = car.climate.outside;
        put(outside, Float.isNaN(out) ? "바깥 " + UNKNOWN : "바깥 " + Math.round(out * 10) / 10f + "°", Float.isNaN(out) ? Ui.OFF : Ui.TEXT);
        int charge = car.battery;
        put(battery, charge < 0 ? UNKNOWN : charge + "%", charge < 0 ? Ui.OFF : Ui.TEXT);
        refreshClimate();
        put(check, car.recorder.recording ? "기록 중" : "차량 점검", car.recorder.recording ? Ui.AMBER : Ui.TEXT);
        refreshMedia();
    }

    private void refreshClimate() {
        Climate c = car.climate;
        boolean on = c.known && c.on;
        putTemp(driverTemp, c.driver, c.known, on);
        putTemp(passengerTemp, c.passenger, c.known, on);
        putOn(ac, c.known, on && c.ac);
        putOn(auto, c.known, on && c.auto);
        put(fan, !c.known ? UNKNOWN : !on || c.fan == 0 ? "꺼짐" : c.fan + "단", on && c.fan > 0 ? Ui.TEXT : Ui.OFF);
        putSeat(driverSeat, car.driverSeat);
        putSeat(passengerSeat, car.passengerSeat);
    }

    private static void putOn(TextView view, boolean known, boolean on) {
        put(view, !known ? UNKNOWN : on ? "켜짐" : "꺼짐", on ? Ui.GREEN : Ui.OFF);
    }

    /** 공조가 꺼져 있으면 온도는 흐리게. 설정 범위(17~32도) 밖은 순정 화면처럼 LO·HI다. */
    private static void putTemp(TextView view, float t, boolean known, boolean on) {
        put(view, !known || Float.isNaN(t) ? UNKNOWN : t < 17 ? "LO" : t > 32 ? "HI" : String.format(Locale.US, "%.1f°", t), on ? Ui.TEXT : Ui.OFF);
    }

    /** 2 꺼짐, 3~5 통풍 1~3단, 6~8 열선 1~3단. */
    private static void putSeat(TextView view, CarApi.Reading r) {
        Integer v = r == null ? null : r.whole();
        if (v == null || v < 2 || v > 8) put(view, UNKNOWN, Ui.OFF);
        else if (v == 2) put(view, "꺼짐", Ui.OFF);
        else put(view, v < 6 ? "통풍 " + (v - 2) + "단" : "열선 " + (v - 5) + "단", v < 6 ? Ui.GREEN : Ui.AMBER);
    }

    private void refreshMedia() {
        NowPlaying now = car.songs.read();
        Bitmap art = null;
        String empty = "재생 중인 곡이 없습니다", hint = "";
        if (now != null) {
            // 순정 재생기가 알려 준 곡
            if (car.songs.isBluetooth()) art = car.covers.bitmap;
        } else if (Build.VERSION.SDK_INT < 19) {
            empty = "곡 정보를 읽을 수 없습니다";
            hint = "아래 버튼은 사용할 수 있습니다";
        } else if (!mediaAllowed()) {
            empty = "곡 정보 권한이 필요합니다";
            hint = "여기를 눌러 '차량 런처'를 허용해 주세요";
        } else {
            now = sessions != null ? sessions.read() : MediaAccessService.read();
        }
        cover.set(art);
        boolean playing = now != null && now.playing;
        put(source, now == null ? "미디어" : (now.source == null ? "미디어" : now.source) + (playing ? now.live ? "" : " 재생 중" : " 멈춤"));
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

    private static void put(TextView view, String value, int color) {
        put(view, value);
        if (view.getCurrentTextColor() != color) view.setTextColor(color);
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
