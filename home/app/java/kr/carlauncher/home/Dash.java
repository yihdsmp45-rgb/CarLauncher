package kr.carlauncher.home;

import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import kr.carlauncher.home.ipc.WarmPlan;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 홈 화면 전체를 1920×720 자리에 직접 그린다(design/home의 '나' 시안). 바뀐 구역만 다시 그린다. */
final class Dash extends View {
    interface Listener {
        void tap(String id);
        void hold(String id);
        /** 꾸미기에서 값이 바뀜. 다시 칠하는 것은 Dash가 한다. */
        void photo();
    }

    static final RectF LEFT = new RectF(40, 24, 500, 556), MID = new RectF(520, 24, 1400, 556), RIGHT = new RectF(1420, 24, 1880, 556),
            STRIP = new RectF(40, 572, 1880, 696), PANEL = new RectF(520, 24, 1880, 556), MAP = new RectF(521, 25, 1399, 421);
    /** 가운데 카드: 곡 정보, 지도를 기다리는 중, 지도. */
    static final int SONG = 0, LOADING = 1, LIVE = 2;
    private static final int GRAY = 0xFFB4C2C6, DIM = 0xFF9DB0B4, WHITE = 0xFFFFFFFF, RED = 0xFFFF8A7C, GREEN = 0xFF3DDC84;
    private static final float CX = 270, CY = 215.7f, K = .875f; // 속도계 가운데와 시안(400칸) 대비 크기

    private static final class Button {
        final String id, icon, name;
        final RectF box;
        Button(String id, String icon, String name, float l, float t, float r, float b) { this.id = id; this.icon = icon; this.name = name; box = new RectF(l, t, r, b); }
    }

    private final List<Button> home = new ArrayList<>(), panel = new ArrayList<>(), ask = new ArrayList<>(), seats = new ArrayList<>(), songs = new ArrayList<>(), maps = new ArrayList<>(), warm = new ArrayList<>(), air = new ArrayList<>(), band = new ArrayList<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), normal = Typeface.SANS_SERIF, thin = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Map<String, Bitmap> icons = new HashMap<>();
    private final Map<String, String> svg = new HashMap<>();
    private final Listener listener;
    private float scaleX = 1, scaleY = 1;

    Look look;
    Car car;
    boolean linked, editing, asking;
    /** 오토워머 설정. */
    WarmPlan plan = new WarmPlan();
    /** SETUP에서 보고 있는 것: 0 화면 꾸미기, 1 오토워머, 2 공조, 3 위젯. */
    int tab;
    /** 오토워머가 켰다는 알림. 지도 위에 10초. */
    private String warmed = "", airSeen = "";
    private boolean cooled;
    private final Runnable cool = () -> warmed("");
    private final Button warmOff = new Button("warm:off", null, "끄기", 1092, 48, 1208, 104);
    private Bitmap photo, body, lights, scene, art;
    private Shader backdrop;
    private Button pressed;
    private boolean held;
    private int map = SONG;
    /** 왼쪽 카드: 0 속도계, 1 연비, 2 공기압·열림, 3 에너지 흐름(하이브리드만). */
    private int page;
    /** 단수를 고르는 중인 시트. driver·passenger, 아니면 빈 글. */
    String seat = "";
    private final Runnable closeSeat = () -> seat("");
    private String note = "";
    private final Runnable clear = () -> note("");
    private String[] seen = {"", "", "", ""};
    private final Runnable holding = this::hold;

    Dash(Context c, Look look, Car car, Listener listener) {
        super(c);
        this.look = look;
        this.car = car;
        this.listener = listener;
        stroke.setStyle(Paint.Style.STROKE);
        new Thread(() -> { // 화면이 먼저 뜨게 차 사진은 뒤에서 읽는다
            Bitmap b = asset("car/body.png"), l = asset("car/light.png");
            new Handler(Looper.getMainLooper()).post(() -> { lights = l; body = b; scene = null; redraw(LEFT); });
        }).start();
        String[][] go = {{"projection", "안드로이드 오토 &"}, {"navi", "내비"}, {"phone", "전화"}, {"radio", "라디오"}, {"stock", "순정 홈"}, {"palette", "SETUP"}};
        for (int i = 0; i < go.length; i++) {
            float l = 1420 + (i % 2) * 237, t = 128 + (i / 2) * 147.33f;
            home.add(new Button(go[i][0], go[i][0], go[i][1], l, t, l + 223, t + 133.33f));
        }
        songs.add(new Button("media_prev", "prev", "", 548, 412, 789, 532));
        songs.add(new Button("media_center", "playpause", "", 803, 412, 1117, 532));
        songs.add(new Button("media_next", "next", "", 1131, 412, 1372, 532));
        songs.add(new Button("map", null, "", MID.left, MID.top, MID.right, 404)); // 곡 정보 → 내비
        maps.add(new Button("media_prev", "prev", "", 928, 442, 1068, 540));
        maps.add(new Button("media_center", "playpause", "", 1080, 442, 1220, 540));
        maps.add(new Button("media_next", "next", "", 1232, 442, 1372, 540));
        maps.add(new Button("map", null, "", MAP.left, MAP.top, MAP.right, MAP.bottom)); // 지도 → 내비
        String[] climate = {"seat_driver", "wheel_heat_toggle", "climate_auto_power_toggle", "climate_ac_toggle", "rear_defrost_toggle", "seat_passenger"};
        String[] icon = {"seat", "steering", "climate", "ac", "rear_defrost", "seat"};
        for (int i = 0; i < 6; i++) { float l = 354 + i * 204.33f; home.add(new Button(climate[i], icon[i], "", l, 572, l + 190.33f, 696)); }
        String[][] steps = {{"heat:3", "열선 3단"}, {"heat:2", "열선 2단"}, {"heat:1", "열선 1단"}, {"heat:0", "끄기"}, {"vent:1", "통풍 1단"}, {"vent:2", "통풍 2단"}, {"vent:3", "통풍 3단"}, {"close", "닫기"}};
        for (int i = 0; i < 8; i++) { float l = 264 + i * 203.75f; seats.add(new Button("seat:" + steps[i][0], i < 3 ? "seat" : i > 3 && i < 7 ? "seat_vent" : null, steps[i][1], l, 572, l + 189.75f, 696)); }
        home.add(new Button("climate_driver_temp_down", null, "−", 40, 572, 124, 696));
        home.add(new Button("climate_driver_temp_up", null, "+", 256, 572, 340, 696));
        home.add(new Button("climate_passenger_temp_down", null, "−", 1580, 572, 1664, 696));
        home.add(new Button("climate_passenger_temp_up", null, "+", 1796, 572, 1880, 696));
        home.add(new Button("speedo", null, "", LEFT.left, LEFT.top, LEFT.right, LEFT.bottom));
        // 꾸미기: 두 줄기, 한 줄 높이 70
        panel.add(new Button("reset", null, "처음으로", 1250, 46, 1440, 110));
        panel.add(new Button("cancel", null, "취소", 1454, 46, 1644, 110));
        panel.add(new Button("save", null, "저장", 1658, 46, 1848, 110));
        for (int i = 0; i < 10; i++) { float x = 695 + i * 50.4f; panel.add(new Button("swatch" + i, null, "", x - 25, 124, x + 25, 184)); }
        panel.add(new Button("hue", null, "", 650, 194, 1194, 254));
        panel.add(new Button("vivid", null, "", 650, 264, 1194, 324));
        seg("back", 672, 334, "검정", "진회색", "고른 색");
        for (int i = 0; i < 3; i++) { float x = 699 + i * 70; panel.add(new Button("mine" + i, null, "", x - 34, 400, x + 34, 468)); }
        panel.add(new Button("keep", null, "지금 색 담기", 982, 402, 1172, 466));
        seg("map", 672, 474, "지도", "곡 정보");
        seg("car", 1348, 124, "없음", "스포티지", "내 사진");
        panel.add(new Button("size", null, "", 1326, 194, 1870, 254));
        panel.add(new Button("lift", null, "", 1326, 264, 1870, 324));
        panel.add(new Button("strength", null, "", 1326, 334, 1870, 394));
        seg("fuel", 1348, 404, "휘발유", "디젤", "LPG", "하이브리드");
        // 화면 꾸미기, 오토워머, 공조를 오가는 이름표. 오토워머는 온도 세 줄, 줄마다 − + 와 칸 셋
        panel.add(new Button("tab0", null, "화면 꾸미기", 540, 46, 740, 110));
        panel.add(new Button("tab1", null, "오토워머", 752, 46, 902, 110));
        panel.add(new Button("tab2", null, "공조", 924, 46, 1022, 110));
        panel.add(new Button("tab3", null, "위젯", 1044, 46, 1142, 110));
        seg(band, "strip", 1348, 146, "켬", "끔");
        seg(air, "only", 1348, 146, "켬", "끔");
        for (int i = 0; i < 3; i++) {
            float t = 160 + i * 82, b = t + 72;
            warm.add(new Button("at" + i + "-", null, "−", 552, t, 624, b));
            warm.add(new Button("at" + i + "+", null, "+", 828, t, 900, b));
            for (int k = 0; k < (i == 2 ? 2 : 3); k++) warm.add(new Button("cell" + i + k, null, "", 920 + k * 314, t, 1220 + k * 314, b));
        }
        seg(warm, "warm", 672, 414, "켬", "끔");
        seg(warm, "after", 1348, 414, "그대로", "2단 유지", "1단으로", "끄기");
        for (int i = 1; i <= 4; i++) { float l = 552 + (i - 1) * 327.5f; ask.add(new Button("ask" + i, "fuel", Look.FUELS[i], l, 200, l + 313.5f, 440)); }
        repaint();
    }

    private boolean hybrid() { return look.fuel == Look.HYBRID; }

    private void seg(String id, float left, float top, String... names) { seg(panel, id, left, top, names); }

    private static void seg(List<Button> to, String id, float left, float top, String... names) {
        float w = 500f / names.length;
        for (int i = 0; i < names.length; i++) to.add(new Button(id + i, null, names[i], left + i * w, top, left + (i + 1) * w, top + 60));
    }

    // ---- 바뀐 것 알리기 ----

    void show(Car next, boolean linked) {
        car = next;
        this.linked = linked;
        Calendar now = Calendar.getInstance();
        String[] keys = {
            linked + "|" + car.kmh() + car.gear() + car.fuel() + car.on("fuel.low") + (hybrid() ? car.battery() + car.power() : "") + (page == 1 ? car.economy("drive_fuel") + "|" + car.economy("avg_fuel") + "|" + car.range() : page == 2 ? car.tire("fl") + car.tire("fr") + car.tire("rl") + car.tire("rr") : page == 3 ? car.mode() + car.flowName() : "") + car.openKey() + car.lowKey(),
            car.source() + "|" + car.title() + "|" + car.artist() + "|" + car.time(0) + car.time(1) + Math.round(car.progress() * 824),
            clock(now) + date(now) + car.outside() + car.moving(),
            car.raw("climate.driver_only") + car.temp(true) + car.temp(false) + car.seat(true, false) + car.seat(true, true) + car.seat(false, false) + car.seat(false, true) + car.climate() + car.on("wheel_heat") + car.on("climate.ac") + car.on("defogger"),
        };
        RectF[] zones = {LEFT, MID, RIGHT, STRIP};
        for (int i = 0; i < keys.length; i++) if (!keys[i].equals(seen[i])) { seen[i] = keys[i]; redraw(zones[i]); }
        String air = airNow();
        if (!air.equals(airSeen)) { airSeen = air; if (editing && tab == 2) redraw(PANEL); }
    }

    private String airNow() { return car.raw("climate.driver_only") + car.raw("belt.passenger") + car.raw("climate.on"); }

    /** 아래 줄을 그 시트의 단수 고르기로 바꾼다. 빈 글이면 닫는다. 그냥 두면 7초 뒤 닫힌다. */
    void seat(String who) {
        removeCallbacks(closeSeat);
        if (!who.isEmpty()) postDelayed(closeSeat, 7000);
        if (who.equals(seat)) return;
        press(null);
        seat = who;
        redraw(STRIP);
    }

    /** 속도계 → 연비 → 공기압·열림 → 에너지 흐름(하이브리드만). */
    void flip() { page = (page + 1) % (hybrid() ? 4 : 3); redraw(LEFT); }

    /** 짧은 안내를 3초 보인다. 빈 글이면 지운다. */
    void note(String s) {
        removeCallbacks(clear);
        note = s;
        invalidate();
        if (!s.isEmpty()) postDelayed(clear, 3000);
    }

    /** 오토워머가 켠 것을 10초 보인다. 빈 글이면 지운다. */
    void warmed(String s) {
        removeCallbacks(cool);
        if (pressed == warmOff) press(null);
        cooled = s.startsWith("v"); // 첫 글자는 v 통풍, h 열선
        warmed = s.isEmpty() ? s : s.substring(1);
        redraw(MID);
        if (!s.isEmpty()) postDelayed(cool, 10_000);
    }

    void setArt(Bitmap b) { art = b; redraw(MID); }

    void setPhoto(Bitmap b) { photo = b; scene = null; redraw(LEFT); }

    /** 색이나 사진 설정이 바뀌었을 때. */
    void repaint() {
        look.colors();
        icons.clear();
        backdrop = null;
        scene = null;
        invalidate();
    }

    private void redraw(RectF r) {
        invalidate((int) ((r.left - 4) * scaleX), (int) ((r.top - 4) * scaleY), (int) Math.ceil((r.right + 4) * scaleX), (int) Math.ceil((r.bottom + 4) * scaleY));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { scaleX = w / 1920f; scaleY = h / 720f; icons.clear(); }

    // ---- 그리기 ----

    @Override protected void onDraw(Canvas c) {
        c.scale(scaleX, scaleY);
        if (backdrop == null) {
            backdrop = new RadialGradient(0, 0, 1, new int[] {look.glow, look.base}, new float[] {0, .6f}, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(960 * 1.414f, 864 * 1.414f);
            m.postTranslate(960, 864);
            backdrop.setLocalMatrix(m);
        }
        fill.setShader(backdrop);
        c.drawRect(0, 0, 1920, 720, fill);
        fill.setShader(null);
        left(c);
        if (editing) panel(c); else if (asking) ask(c); else { song(c); right(c); if (!warmed.isEmpty()) warmed(c); }
        strip(c);
        if (!note.isEmpty()) note(c);
    }

    private void left(Canvas c) {
        card(c, LEFT, 22, false);
        if (page == 3 && !hybrid()) page = 0; // 꾸미기에서 유종을 바꾼 뒤
        if (page > 0 && !editing) { if (page == 1) eco(c); else if (page == 2) tires(c); else flow(c); kmh(c); energy(c); return; }
        boolean car = look.car == Look.CAR || look.car == Look.PHOTO && photo != null;
        if (car && (body != null || look.car == Look.PHOTO)) {
            if (scene == null) scene = scene();
            c.drawBitmap(scene, 42, 26, null);
        }
        int kmh = this.car.kmh();
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(13 * K);
        RectF ring = new RectF(CX - 184 * K, CY - 184 * K, CX + 184 * K, CY + 184 * K);
        stroke.setColor(look.track);
        c.drawArc(ring, 135, 270, false, stroke);
        if (kmh > 0) { stroke.setColor(look.accent); c.drawArc(ring, 135, Math.min(kmh, 240) / 240f * 270, false, stroke); }
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeWidth(3 * K);
        for (int v = 0; v <= 240; v += 20) {
            double a = Math.toRadians(135 + v / 240f * 270);
            float x = (float) Math.cos(a), y = (float) Math.sin(a);
            stroke.setColor(v >= 180 ? RED : GRAY);
            c.drawLine(CX + x * 168 * K, CY + y * 168 * K, CX + x * 154 * K, CY + y * 154 * K, stroke);
            if (v % 40 != 0) continue;
            float tx = CX + x * 134 * K, ty = CY + y * 134 * K + 5.5f;
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(3.5f);
            write(c, "" + v, tx, ty, 16, 0x99000000, normal, 0);
            text.setStyle(Paint.Style.FILL);
            write(c, "" + v, tx, ty, 16, v >= 180 ? RED : GRAY, normal, 0);
        }
        write(c, kmh < 0 ? "--" : "" + kmh, CX, car ? 172 : 235, car ? 71 : 91, WHITE, bold, 0);
        write(c, "km/h", CX, car ? 193 : 270, 19, GRAY, normal, 0);

        String open = editing ? "" : this.car.opened(false); // 창문은 열고 달릴 때가 많아 여기서는 뺀다
        if (!open.isEmpty()) {
            write(c, open, CX, 404, 26, Look.AMBER, bold, 0);
        } else if (!editing && !this.car.lowTires().isEmpty()) {
            write(c, this.car.lowTires(), CX, 404, 26, RED, bold, 0);
        } else if (linked && look.fuel == Look.GASOLINE) { // DCT인 휘발유만
            char gear = this.car.gear();
            String all = "PRND";
            float[] at = {122, 217, 315, 416};
            for (int i = 0; i < 4; i++) write(c, all.substring(i, i + 1), at[i], 398, 44, all.charAt(i) == gear ? look.accent : 0xFF6B7B81, bold, 0);
        } else if (!linked) {
            write(c, "차량 연결을 기다리는 중", CX, 392, 26, GRAY, normal, 0);
        }
        energy(c);
    }

    private void eco(Canvas c) {
        write(c, "연비", CX, 68, 26, WHITE, bold, 0);
        String[] name = {"이번 주행", "주유 후", "주행 가능"}, value = {car.economy("drive_fuel"), car.economy("avg_fuel"), car.range()};
        for (int i = 0; i < 3; i++) {
            float y = 96 + i * 86;
            fill.setColor(look.line);
            c.drawRect(68, y, 472, y + 2, fill);
            write(c, name[i], 68, y + 53, 28, GRAY, normal, -1);
            write(c, value[i], 404, y + 62, 52, WHITE, bold, 1);
            write(c, i < 2 ? "km/L" : "km", 472, y + 61, 22, DIM, normal, 1);
        }
    }

    private void head(Canvas c, String s, int color) {
        write(c, s, CX, 70, 28, color, bold, 0);
        fill.setColor(look.line);
        c.drawRect(68, 96, 472, 98, fill);
    }

    /** 가운데는 위에서 본 차(열린 곳은 주황), 양옆은 공기압. */
    private void tires(Canvas c) {
        String open = car.opened(true), low = car.lowTires();
        if (!low.isEmpty()) head(c, low, RED); else head(c, !open.isEmpty() ? open : car.closed() ? "공기압 · 모두 닫힘" : "공기압", open.isEmpty() ? WHITE : Look.AMBER);
        c.save();
        c.translate(CX, 226);
        c.scale(.96f, .96f);
        for (int i = 0; i < 4; i++) wheel(c, i, car.low(new String[] {"fl", "fr", "rl", "rr"}[i]) ? RED : 0xFF0B1012);
        shape(c, BODY, 0xFF8D989B, 0xFFC4CDCF, 2);
        shape(c, HOOD, car.on("hood.open") ? Look.AMBER : 0xFF9AA5A8, 0xFF6D787B, 1.5f);
        shape(c, MIRRORS, 0xFF7A8588, 0, 0);
        shape(c, GLASS, 0xFF0B1315, 0, 0);
        fill.setColor(0xFF707C7F);
        c.drawRoundRect(new RectF(-36, -20, 36, 72), 8, 8, fill);
        fill.setColor(car.on("sunroof.open") ? Look.AMBER : 0xFF20292B);
        c.drawRoundRect(new RectF(-29, -13, 29, 37), 6, 6, fill);
        String[] key = {"fl", "fr", "rl", "rr"};
        for (int i = 0; i < 4; i++) {
            float side = i % 2 == 0 ? -1 : 1, y = i < 2 ? -40 : 14, len = i < 2 ? 48 : 46;
            Path w = new Path();
            w.moveTo(side * 47, y); w.lineTo(side * 39, y + 6); w.lineTo(side * 39, y + 45); w.lineTo(side * 47, y + 48); w.close();
            shape(c, w, car.on("window." + key[i]) ? Look.AMBER : 0xFF0B1315, 0, 0);
            if (!car.on("door." + key[i])) continue;
            stroke.setColor(Look.AMBER);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeWidth(7);
            c.drawLine(side * 55, y, side * (55 + len * .72f), y + len * .7f, stroke);
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }
        if (car.on("trunk.open")) shape(c, TRUNK, Look.AMBER, 0, 0);
        c.restore();
        for (int i = 0; i < 4; i++) {
            float x = i % 2 == 0 ? 106 : 434, y = i < 2 ? 160 : 300;
            boolean flat = car.low(key[i]);
            write(c, car.tire(key[i]), x, y, 46, flat ? RED : WHITE, bold, 0);
            write(c, flat ? "저압" : "psi", x, y + 28, 20, flat ? RED : DIM, flat ? bold : normal, 0);
        }
    }

    /** 위에서 본 차의 모양. 가운데가 0,0이고 앞이 위. */
    private static final Path BODY = curve("M -36 -116 Q 0 -127 36 -116 Q 53 -108 54 -86 L 55 88 Q 54 110 40 115 Q 0 121 -40 115 Q -54 110 -55 88 L -54 -86 Q -53 -108 -36 -116"),
            HOOD = curve("M -42 -106 Q 0 -119 42 -106 L 45 -58 Q 0 -72 -45 -58"),
            MIRRORS = curve("M -58 -42 L -71 -37 L -71 -28 L -58 -31 Z M 58 -42 L 71 -37 L 71 -28 L 58 -31"),
            GLASS = curve("M -45 -53 Q 0 -68 45 -53 L 36 -22 Q 0 -30 -36 -22 Z M -36 76 Q 0 82 36 76 L 42 96 Q 0 103 -42 96"),
            TRUNK = curve("M -44 100 Q 0 107 44 100 L 40 121 Q 0 128 -40 121");

    /** M·L·Q·Z만 아는 그림 글. 끝은 닫는다. */
    private static Path curve(String s) {
        Path p = new Path();
        String[] t = s.split(" ");
        float[] v = new float[t.length];
        for (int i = 0; i < t.length; i++) if (!"MLQZ".contains(t[i])) v[i] = Float.parseFloat(t[i]);
        for (int i = 0; i < t.length; i++) {
            switch (t[i]) {
                case "M": p.moveTo(v[i + 1], v[i + 2]); break;
                case "L": p.lineTo(v[i + 1], v[i + 2]); break;
                case "Q": p.quadTo(v[i + 1], v[i + 2], v[i + 3], v[i + 4]); break;
                case "Z": p.close(); break;
            }
        }
        p.close();
        return p;
    }

    private void shape(Canvas c, Path p, int color, int edge, float width) {
        fill.setColor(color);
        c.drawPath(p, fill);
        if (width == 0) return;
        stroke.setColor(edge);
        stroke.setStrokeWidth(width);
        c.drawPath(p, stroke);
    }

    /** 앞왼·앞오·뒤왼·뒤오. */
    private void wheel(Canvas c, int i, int color) {
        float x = i % 2 == 0 ? -55 : 55, y = i < 2 ? -72 : 68;
        fill.setColor(color);
        c.drawRoundRect(new RectF(x - 8, y - 20, x + 8, y + 20), 5, 5, fill);
    }

    /** 위에서 본 차 안에 엔진·모터·배터리와 지금 힘이 흐르는 길. 전기는 초록, 엔진은 주황. */
    private void flow(Canvas c) {
        int[] f = car.flow();
        boolean engine = f[0] > 0 || f[2] > 0 || car.idling(), battery = f[3] != 0, motor = battery || f[1] != 0;
        int wheels = f[1] != 0 ? GREEN : f[0] > 0 ? Look.AMBER : 0xFF0B1012, off = 0xFF6B7B81;
        boolean moving = f[0] > 0 || f[1] != 0;
        head(c, car.flowName(), engine && motor ? look.text : engine ? Look.AMBER : motor ? GREEN : WHITE);
        c.save();
        c.translate(CX, 230);
        c.scale(1.04f, 1.04f);
        for (int i = 0; i < 4; i++) if (i > 1 || !moving) wheel(c, i, 0xFF0B1012);
        shape(c, BODY, look.track, 0xFF6B7B81, 2);
        if (moving) for (int i = 0; i < 2; i++) wheel(c, i, wheels);
        c.restore();
        fill.setColor(off);
        c.drawRect(140, 155, 222, 157, fill);
        c.drawRect(318, 155, 400, 157, fill);
        c.drawRect(318, 283, 378, 285, fill);
        part(c, 226, 135, 260, 177, engine, Look.AMBER);
        part(c, 280, 135, 314, 177, motor, GREEN);
        part(c, 226, 262, 314, 306, battery, GREEN);
        if (f[2] > 0) arrow(c, 270, 156, 1, 0, Look.AMBER);
        for (int i = 0; i < 4; i++) if (battery) arrow(c, 297, 193 + i * 18, 0, f[3], GREEN);
        write(c, "엔진", 132, 165, 26, engine ? WHITE : off, engine ? bold : normal, 1);
        write(c, "모터", 408, 165, 26, motor ? WHITE : off, motor ? bold : normal, -1);
        write(c, "배터리", 386, 293, 26, battery ? WHITE : off, battery ? bold : normal, -1);
    }

    private void part(Canvas c, float l, float t, float r, float b, boolean on, int color) {
        RectF box = new RectF(l, t, r, b);
        fill.setColor(on ? color : look.base);
        c.drawRoundRect(box, 7, 7, fill);
        stroke.setColor(on ? color : 0xFF6B7B81);
        stroke.setStrokeWidth(2);
        c.drawRoundRect(box, 7, 7, stroke);
    }

    /** 화살표 하나. dx·dy는 향하는 쪽. */
    private void arrow(Canvas c, float x, float y, int dx, int dy, int color) {
        Path p = new Path();
        p.moveTo(x - dx * 4 - dy * 9, y - dy * 4 - dx * 9);
        p.lineTo(x + dx * 5, y + dy * 5);
        p.lineTo(x - dx * 4 + dy * 9, y - dy * 4 + dx * 9);
        stroke.setColor(color);
        stroke.setStrokeWidth(4.5f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        c.drawPath(p, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void kmh(Canvas c) {
        int kmh = car.kmh();
        write(c, linked ? (kmh < 0 ? "--" : "" + kmh) + " km/h" : "차량 연결을 기다리는 중", CX, 392, 26, GRAY, normal, 0);
    }

    private void energy(Canvas c) {
        if (hybrid()) {
            fuel(c, 68, 254);
            battery(c, 286, 472);
        } else {
            fuel(c, 68, 472);
        }
    }

    private void fuel(Canvas c, float l, float r) {
        int v = car.fuel();
        boolean low = car.on("fuel.low");
        icon(c, "fuel", l, 430, 34);
        write(c, Look.LABELS[look.fuel], l + 48, 459, hybrid() ? 26 : 30, WHITE, normal, -1);
        write(c, v < 0 ? "--" : v + "%", r, 459, hybrid() ? 27 : 30, low ? Look.AMBER : WHITE, bold, 1);
        bar(c, l, 477, r, 12, v / 100f, low ? Look.AMBER : look.accent);
        write(c, "E", l, 526, 22, DIM, normal, -1);
        write(c, "½", (l + r) / 2, 526, 22, DIM, normal, 0);
        write(c, "F", r, 526, 22, DIM, normal, 1);
    }

    private void battery(Canvas c, float l, float r) {
        int v = car.battery();
        stroke.setColor(look.accent);
        stroke.setStrokeWidth(3);
        c.drawRoundRect(new RectF(l + 2, 439, l + 28, 456), 4, 4, stroke);
        fill.setColor(look.accent);
        c.drawRect(l + 30, 444, l + 34, 451, fill);
        if (v > 0) c.drawRect(l + 6, 443, l + 6 + 18 * v / 12f, 452, fill);
        write(c, "배터리", l + 44, 459, 26, WHITE, normal, -1);
        write(c, v < 0 ? "--" : v + "칸", r, 459, 27, WHITE, bold, 1);
        // 큰 칸 넷, 그 안에 작은 칸 셋씩
        float w = (r - l - 3 * 9 - 8 * 2) / 12;
        for (int i = 0; i < 12; i++) {
            float x = l + i * (w + 2) + i / 3 * 7;
            fill.setColor(i < v ? look.accent : look.track);
            c.drawRoundRect(new RectF(x, 477, x + w, 489), 2, 2, fill);
        }
        String power = car.power();
        boolean ev = power.equals("EV");
        write(c, power, l, 526, ev ? 26 : 22, ev ? GREEN : DIM, ev ? bold : normal, -1);
        write(c, "12칸 중", r, 526, 22, DIM, normal, 1);
    }

    /** 가운데 카드를 곡 정보나 지도로 바꾼다. */
    void map(int now) {
        if (now == map) return;
        if (songs.contains(pressed) || maps.contains(pressed)) press(null);
        map = now;
        setLayerType(now == LIVE ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, null); // 따로 그린 판이라야 뚫은 자리로 아래 지도가 보인다
        invalidate();
    }

    /** 위는 지도(아래에 깔린 NaviMap), 아래는 곡 한 줄과 버튼. */
    private void map(Canvas c) {
        card(c, MID, 22, false);
        float l = MAP.left, t = MAP.top, r = MAP.right, b = MAP.bottom, d = 42;
        Path hole = new Path();
        hole.moveTo(l, b);
        hole.arcTo(new RectF(l, t, l + d, t + d), 180, 90);
        hole.arcTo(new RectF(r - d, t, r, t + d), 270, 90);
        hole.lineTo(r, b);
        hole.close();
        if (map == LIVE) {
            fill.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            c.drawPath(hole, fill);
            fill.setXfermode(null);
        } else {
            fill.setColor(look.base);
            c.drawPath(hole, fill);
            write(c, "지도를 불러오는 중", MID.centerX(), 232, 26, DIM, normal, 0);
        }
        stroke.setColor(look.line);
        stroke.setStrokeWidth(2);
        c.drawRoundRect(new RectF(MID.left + 1, MID.top + 1, MID.right - 1, MID.bottom - 1), 22, 22, stroke);
        boolean down = pressed != null && pressed.id.equals("map");
        fill.setColor(down ? look.on : 0xD00C1416);
        c.drawRoundRect(new RectF(1230, 44, 1380, 90), 23, 23, fill);
        write(c, "내비 열기 ›", 1305, 75, 22, WHITE, normal, 0);
        fill.setColor(look.track);
        c.drawRect(l, 421, r, 426, fill);
        fill.setColor(look.accent);
        c.drawRect(l, 421, l + (r - l) * Math.max(0, Math.min(1, car.progress())), 426, fill);
        String title = cut(car.title(), 356, 30, 30, bold);
        write(c, title, 548, 501, 30, WHITE, bold, -1);
        float x = 548 + text.measureText(title) + 12;
        if (904 - x > 60) write(c, cut(car.artist(), 904 - x, 26, 26, normal), x, 501, 26, DIM, normal, -1);
        media(c, maps);
    }

    private void media(Canvas c, List<Button> all) {
        for (Button b : all) if (b.icon != null) {
            boolean main = b.id.equals("media_center");
            key(c, b, main);
            icon(c, b.icon, b.box.centerX() - (main ? 27 : 23), b.box.centerY() - (main ? 27 : 23), main ? 54 : 46);
        }
    }

    private void song(Canvas c) {
        if (map != SONG) { map(c); return; }
        card(c, MID, 22, false);
        RectF box = new RectF(548, 48, 758, 258);
        if (art != null) {
            BitmapShader s = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max(210f / art.getWidth(), 210f / art.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(box.centerX() - art.getWidth() * k / 2, box.centerY() - art.getHeight() * k / 2);
            s.setLocalMatrix(m);
            picture.setShader(s);
            c.drawRoundRect(box, 18, 18, picture);
            picture.setShader(null);
        } else {
            fill.setColor(look.on);
            c.drawRoundRect(box, 18, 18, fill);
            icon(c, "music", 611, 111, 84);
        }
        write(c, "내비 열기 ›", 1372, 102, 24, pressed != null && pressed.id.equals("map") ? WHITE : DIM, normal, 1);
        write(c, cut(car.source(), 330, 24, 24, normal), 784, 102, 24, look.text, normal, -1);
        String t = car.title();
        float size = fit(t, 588, 52, 38, bold);
        write(c, cut(t, 588, size, size, bold), 784, 172, size, WHITE, bold, -1);
        write(c, cut(car.artist(), 588, 28, 28, normal), 784, 222, 28, DIM, normal, -1);
        float p = car.progress();
        if (p >= 0) {
            bar(c, 548, 349, 1372, 12, p, look.accent);
            write(c, car.time(0), 548, 393, 22, DIM, normal, -1);
            write(c, car.time(1), 1372, 393, 22, DIM, normal, 1);
        }
        media(c, songs);
    }

    private void right(Canvas c) {
        Calendar now = Calendar.getInstance();
        write(c, clock(now), 1420, 103, 80, WHITE, thin, -1);
        write(c, date(now), 1880, 62, 25, look.text, normal, 1);
        write(c, car.outside(), 1880, 97, 25, look.text, normal, 1);
        for (Button b : home.subList(0, 6)) {
            key(c, b, false);
            boolean two = b.id.equals("projection"); // 이름이 길어 두 줄
            icon(c, b.icon, b.box.centerX() - 21, b.box.top + (two ? 14 : 24), 42);
            boolean locked = b.id.equals("palette") && car.moving(); // 달릴 때는 흐리게
            write(c, b.name, b.box.centerX(), b.box.top + (two ? 84 : 102), two ? 23 : fit(b.name, 200, 25, 18, normal), locked ? 0xFF6B7B81 : WHITE, normal, 0);
            if (two) write(c, "애플 카플레이", b.box.centerX(), b.box.top + 114, 23, WHITE, normal, 0);
        }
    }

    private void seats(Canvas c) {
        boolean driver = seat.equals("driver");
        int heat = car.seat(driver, false), vent = car.seat(driver, true);
        write(c, driver ? "운전석" : "조수석", 145, 627, 30, WHITE, bold, 0);
        write(c, "시트", 145, 664, 26, DIM, normal, 0);
        for (Button b : seats) {
            String[] p = b.id.split(":");
            boolean on = p.length == 3 && (p[2].equals("0") ? heat == 0 && vent == 0 && car.seatKnown(driver) : (p[1].equals("heat") ? heat : vent) == p[2].charAt(0) - '0');
            key(c, b, on);
            if (b.icon != null) icon(c, b.icon, b.box.centerX() - 20, 594, 40);
            write(c, b.name, b.box.centerX(), b.icon != null ? 666 : 643, b.icon != null ? 23 : 26, WHITE, normal, 0);
        }
    }

    private void strip(Canvas c) {
        if (!seat.isEmpty()) { seats(c); return; }
        for (Button b : home) {
            if (b.box.top != 572) continue;
            if (b.icon == null) { key(c, b, false); sign(c, b); continue; }
            boolean on;
            String name, icon = b.icon;
            switch (b.id) {
                case "seat_driver": case "seat_passenger":
                    boolean driver = b.id.equals("seat_driver");
                    int heat = car.seat(driver, false), vent = car.seat(driver, true);
                    on = heat > 0 || vent > 0;
                    name = vent > 0 ? "통풍 " + vent + "단" : heat > 0 ? "열선 " + heat + "단" : "열선·통풍";
                    if (vent > 0) icon = "seat_vent";
                    break;
                case "wheel_heat_toggle": on = car.on("wheel_heat"); name = "핸들 열선"; break;
                case "climate_auto_power_toggle": on = car.on("climate.on"); name = car.climate(); break;
                case "climate_ac_toggle": on = car.on("climate.ac"); name = "에어컨"; break;
                default: on = car.on("defogger"); name = "뒷유리(사이드미러)"; break;
            }
            key(c, b, on);
            boolean two = b.id.equals("rear_defrost_toggle"); // 이름이 길어 두 줄
            icon(c, icon, b.box.centerX() - 20, two ? 580 : 594, 40);
            write(c, name, b.box.centerX(), two ? 648 : 666, fit(name, 174, 23, 17, normal), WHITE, normal, 0);
            if (two) write(c, "열선", b.box.centerX(), 678, 21, WHITE, normal, 0);
        }
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? 190 : 1730;
            String t = car.temp(i == 0);
            write(c, i == 0 ? "운전석" : "조수석", x, 613, 22, DIM, normal, 0);
            write(c, t, x, 667, fit(t, 106, 44, 24, bold), WHITE, bold, 0);
        }
    }

    // ---- 꾸미기 ----

    private void panel(Canvas c) {
        card(c, PANEL, 22, false);
        for (Button k : panel) if (common(k)) {
            boolean tab = k.id.startsWith("tab");
            if (!tab) { key(c, k, k.id.equals("save")); write(c, k.name, k.box.centerX(), k.box.centerY() + 9, 25, WHITE, normal, 0); continue; }
            boolean on = k.id.charAt(3) - '0' == this.tab;
            write(c, k.name, k.box.left + 12, 90, 32, on || k == pressed ? WHITE : 0xFF6B7B81, bold, -1);
            fill.setColor(look.accent);
            if (on) c.drawRoundRect(new RectF(k.box.left + 12, 104, k.box.left + 12 + text.measureText(k.name), 108), 2, 2, fill);
        }
        if (tab == 1) { warm(c); return; }
        if (tab == 2) { air(c); return; }
        if (tab == 3) { band(c); return; }
        String[] a = {"전체 색", "색 고르기", "선명하게", "배경", "내 색", "가운데"}, b = {"차량 사진", "크기", "위아래", "진하기", "유종"};
        for (int i = 0; i < a.length; i++) write(c, a[i], 552, 163 + i * 70, 25, GRAY, normal, -1);
        for (int i = 0; i < b.length; i++) write(c, b[i], 1228, 163 + i * 70, 25, GRAY, normal, -1);
        write(c, "지도는 순정 내비 지도입니다. 안 나오면 곡 정보가 보입니다", 1228, 512, 22, DIM, normal, -1);
        for (Button k : panel) {
            if (common(k)) continue;
            float x = k.box.centerX(), y = k.box.centerY();
            if (k.id.startsWith("swatch")) {
                int[] s = Look.SWATCHES[k.id.charAt(6) - '0'];
                dot(c, x, y, 20, Look.accent(s[0], s[1]), s[0] == look.hue && s[1] == look.vivid);
            } else if (k.id.startsWith("mine")) {
                int i = k.id.charAt(4) - '0';
                if (i < look.mine.size()) { int[] s = look.mine.get(i); dot(c, x, y, 24, Look.accent(s[0], s[1]), s[0] == look.hue && s[1] == look.vivid); }
                else {
                    stroke.setColor(0xFF5A6A70);
                    stroke.setStrokeWidth(3);
                    stroke.setPathEffect(new DashPathEffect(new float[] {8, 6}, 0));
                    c.drawCircle(x, y, 25, stroke);
                    stroke.setPathEffect(null);
                }
            } else if (range(k.id) != null) slider(c, k);
            else if (k.id.startsWith("back") || k.id.startsWith("car") || k.id.startsWith("fuel") || k.id.startsWith("map")) {
                option(c, k, k.id.startsWith("back") ? look.back : k.id.startsWith("car") ? look.car : k.id.startsWith("map") ? look.map ? 0 : 1 : look.fuel - 1, k.id.startsWith("fuel") ? 21 : 24);
            } else {
                key(c, k, false);
                write(c, k.name, x, y + 9, 25, WHITE, normal, 0);
            }
        }
    }

    /** 꾸미기와 오토워머에 함께 있는 것: 이름표, 처음으로, 취소, 저장. */
    private static boolean common(Button k) { return k.id.startsWith("tab") || k.id.equals("reset") || k.id.equals("cancel") || k.id.equals("save"); }

    /** 나란한 것 중 하나를 고르는 칸. 이름 끝 숫자가 now면 켜진 것. */
    private void option(Canvas c, Button k, int now, float size) {
        int i = k.id.charAt(k.id.length() - 1) - '0';
        if (i == 0) {
            stroke.setColor(look.line);
            stroke.setStrokeWidth(2);
            c.drawRoundRect(new RectF(k.box.left + 1, k.box.top + 1, k.box.left + 499, k.box.bottom - 1), 16, 16, stroke);
        }
        boolean on = i == now;
        if (on || k == pressed) {
            RectF r = new RectF(k.box.left + 2, k.box.top + 2, k.box.right - 2, k.box.bottom - 2);
            fill.setColor(look.on);
            c.drawRoundRect(r, 14, 14, fill);
            stroke.setColor(look.accent);
            stroke.setStrokeWidth(2);
            if (on) c.drawRoundRect(r, 14, 14, stroke);
        }
        write(c, k.name, k.box.centerX(), k.box.centerY() + 9, size, WHITE, on ? bold : normal, 0);
    }

    // ---- 공조 ----

    private void air(Canvas c) {
        write(c, "Driver Only 자동", 552, 170, 28, WHITE, bold, -1);
        write(c, "조수석 벨트를 매면 끄고, 1분 동안 매지 않으면 켭니다", 552, 204, 22, DIM, normal, -1);
        for (Button k : air) option(c, k, plan.only ? 0 : 1, 24);
        write(c, "지금 상태", 552, 276, 25, GRAY, normal, -1);
        String[] name = {"공조", "Driver Only", "조수석 벨트"}, key = {"climate.on", "climate.driver_only", "belt.passenger"};
        for (int i = 0; i < 3; i++) {
            RectF r = new RectF(552 + i * 437, 296, 974 + i * 437, 416);
            Boolean on = car.flag(key[i]);
            card(c, r, 20, Boolean.TRUE.equals(on));
            write(c, name[i], r.centerX(), 338, 22, DIM, normal, 0);
            write(c, on == null ? "--" : i == 2 ? on ? "맴" : "안 맴" : on ? "켜짐" : "꺼짐", r.centerX(), 387, 34, WHITE, bold, 0);
        }
        write(c, "켤 때 조수석 열선·통풍도 끕니다 · 차 버튼으로 바꾼 것은 벨트가 다시 바뀔 때까지 그대로 둡니다", 552, 470, 22, DIM, normal, -1);
        write(c, "공조가 켜져 있을 때만 바꿉니다 · 조수석 벨트만 보므로 뒷자리에 사람이 있어도 켭니다", 552, 510, 22, DIM, normal, -1);
    }

    // ---- 위젯 ----

    private final StripArt sample = new StripArt();

    private void band(Canvas c) {
        write(c, "안드로이드 오토·카플레이 위의 띠", 552, 170, 28, WHITE, bold, -1);
        write(c, "그 화면을 볼 때 위쪽에 차량 정보를 띄웁니다", 552, 204, 22, DIM, normal, -1);
        for (Button k : band) option(c, k, look.strip ? 0 : 1, 24);
        String[] name = {"평소", "단속 카메라가 있을 때"};
        for (int i = 0; i < 2; i++) {
            write(c, name[i] + " (보기)", 552, 284 + i * 114, 22, GRAY, normal, -1);
            sample.set(car, look);
            sample.economy = "11.5";
            sample.energy = look.fuel == Look.HYBRID ? "6" : "54";
            sample.mode = "에코";
            sample.modeColor = GREEN;
            sample.low = "";
            sample.limit = i == 0 ? 0 : 60;
            sample.meters = 350;
            sample.average = -1;
            c.save();
            c.translate(1848 - sample.width(), 232 + i * 114);
            sample.draw(c);
            c.restore();
        }
        write(c, "'차량 홈'을 누르면 돌아오고, 나머지 자리를 좌우로 끌면 옮겨집니다 · 후진할 때는 숨깁니다", 552, 480, 22, DIM, normal, -1);
        write(c, "단속 안내는 순정 내비가 알려 줄 때만 나옵니다 · 드라이브 모드는 차가 알려 줄 때만 나옵니다", 552, 518, 22, DIM, normal, -1);
    }

    // ---- 오토워머 ----

    private void warm(Canvas c) {
        String[] heads = {"운전석", "조수석", "핸들 열선"};
        write(c, "바깥 온도", 726, 146, 22, DIM, normal, 0);
        for (int i = 0; i < 3; i++) {
            write(c, heads[i], 1070 + i * 314, 146, 22, DIM, normal, 0);
            write(c, plan.at[i] + (i == 2 ? "° 위" : "° 아래"), 726, 206 + i * 82, 30, WHITE, bold, 0);
        }
        write(c, "켜지 않음", 1626, 369, 25, 0xFF6B7B81, normal, -1); // 더울 때 핸들은 고를 것이 없다
        write(c, "오토워머", 552, 453, 25, GRAY, normal, -1);
        write(c, "10분 뒤", 1228, 453, 25, GRAY, normal, -1);
        for (Button k : warm) {
            if (k.id.startsWith("at")) { key(c, k, false); sign(c, k); }
            else if (k.id.startsWith("cell")) cell(c, k);
            else option(c, k, k.id.startsWith("warm") ? plan.on ? 0 : 1 : plan.after, 24);
        }
        write(c, "시동을 켤 때, 조수석은 벨트를 맬 때 한 번 켭니다 · " + plan.at[1] + "~" + plan.at[2] + "°에서는 켜지 않습니다 · 직접 누른 것은 그대로 둡니다", 552, 520, 22, DIM, normal, -1);
    }

    private void cell(Canvas c, Button k) {
        int row = k.id.charAt(4) - '0', who = k.id.charAt(5) - '0', n = who == 2 ? plan.wheel[row] ? 1 : 0 : plan.seat[row][who];
        boolean vent = row == 2;
        key(c, k, n > 0 && plan.on);
        float y = k.box.centerY();
        picture.setAlpha(n > 0 ? 255 : 90);
        icon(c, who == 2 ? "steering" : vent ? "seat_vent" : "seat", k.box.left + 22, y - 20, 40);
        picture.setAlpha(255);
        write(c, n == 0 ? "켜지 않음" : who == 2 ? "켜기" : (vent ? "통풍 " : "열선 ") + n + "단", k.box.left + 78, y + 9, 25, n > 0 ? WHITE : 0xFF6B7B81, n > 0 ? bold : normal, -1);
        if (who == 2) return;
        for (int i = 0; i < 3; i++) {
            float l = k.box.left + 232 + i * 16;
            fill.setColor(i >= n ? look.track : vent ? 0xFF6DB3F8 : Look.AMBER);
            c.drawRoundRect(new RectF(l, y + 3 - i * 9, l + 10, y + 15), 3, 3, fill);
        }
    }

    private boolean chooseWarm(String id) {
        int n = id.charAt(id.length() - 1) - '0';
        if (id.startsWith("at")) plan.move(id.charAt(2) - '0', id.endsWith("+") ? 1 : -1);
        else if (id.startsWith("cell")) {
            int row = id.charAt(4) - '0';
            if (n == 2) plan.wheel[row] = !plan.wheel[row]; else plan.seat[row][n] = (plan.seat[row][n] + 3) % 4; // 3 → 2 → 1 → 켜지 않음
        } else if (id.startsWith("warm")) plan.on = n == 0;
        else if (id.startsWith("after")) plan.after = n;
        else return false;
        redraw(PANEL);
        return true;
    }

    private void warmed(Canvas c) {
        RectF r = new RectF(537, 41, 1215, 111);
        fill.setColor(0xFF142022);
        c.drawRoundRect(r, 18, 18, fill);
        stroke.setColor(look.accent);
        stroke.setStrokeWidth(2);
        c.drawRoundRect(r, 18, 18, stroke);
        icon(c, cooled ? "seat_vent" : "seat", 552, 56, 40);
        float size = fit(warmed, 470, 25, 19, bold);
        write(c, cut(warmed, 470, size, size, bold), 606, 85, size, WHITE, bold, -1);
        key(c, warmOff, false);
        write(c, warmOff.name, warmOff.box.centerX(), 85, 24, WHITE, normal, 0);
    }

    /** 처음 켰을 때 한 번 묻는다. */
    private void ask(Canvas c) {
        card(c, PANEL, 22, false);
        write(c, "내 차의 유종을 고르세요", 1200, 126, 40, WHITE, bold, 0);
        for (Button b : ask) {
            key(c, b, false);
            float x = b.box.centerX();
            icon(c, b.icon, x - 32, 232, 64);
            write(c, b.name, x, 358, 36, WHITE, bold, 0);
            write(c, b.id.equals("ask4") ? "연료 + 배터리" : "연료량", x, 402, 24, DIM, normal, 0);
        }
        write(c, "나중에 'SETUP'에서 바꿀 수 있습니다", 1200, 502, 25, GRAY, normal, 0);
    }

    private static int[] range(String id) {
        switch (id) {
            case "hue": return new int[] {0, 359};
            case "vivid": return new int[] {0, 100};
            case "size": return new int[] {60, 200};
            case "lift": return new int[] {-50, 50};
            case "strength": return new int[] {10, 100};
            default: return null;
        }
    }

    private int value(String id) {
        switch (id) {
            case "hue": return look.hue;
            case "vivid": return look.vivid;
            case "size": return look.size;
            case "lift": return look.lift;
            default: return look.strength;
        }
    }

    private void slider(Canvas c, Button k) {
        int[] r = range(k.id);
        float l = k.box.left + 22, w = 500, y = k.box.centerY();
        if (k.id.equals("hue")) {
            int[] all = new int[7];
            for (int i = 0; i < 7; i++) all[i] = Look.hsl(Math.min(i * 60, 359), 85, 62);
            fill.setShader(new LinearGradient(l, 0, l + w, 0, all, null, Shader.TileMode.CLAMP));
        } else if (k.id.equals("vivid")) {
            fill.setShader(new LinearGradient(l, 0, l + w, 0, Look.hsl(look.hue, 0, 62), Look.hsl(look.hue, 100, 62), Shader.TileMode.CLAMP));
        } else fill.setColor(look.track);
        c.drawRoundRect(new RectF(l, y - 8, l + w, y + 8), 8, 8, fill);
        fill.setShader(null);
        float x = l + 22 + (w - 44) * (value(k.id) - r[0]) / (r[1] - r[0]);
        fill.setColor(look.accent);
        c.drawCircle(x, y, 22, fill);
        fill.setColor(WHITE);
        c.drawCircle(x, y, 16, fill);
    }

    private void slide(Button k, float x) {
        int[] r = range(k.id);
        int v = Look.clamp(Math.round(r[0] + (x - k.box.left - 44) / 456 * (r[1] - r[0])), r[0], r[1]);
        if (v == value(k.id)) return;
        switch (k.id) {
            case "hue": look.hue = v; break;
            case "vivid": look.vivid = v; break;
            case "size": look.size = v; break;
            case "lift": look.lift = v; break;
            default: look.strength = v;
        }
        repaint();
    }

    private void dot(Canvas c, float x, float y, float r, int color, boolean on) {
        fill.setColor(color);
        c.drawCircle(x, y, r, fill);
        if (!on) return;
        stroke.setColor(WHITE);
        stroke.setStrokeWidth(3);
        c.drawCircle(x, y, r + 5, stroke);
    }

    /** 꾸미기 안에서 끝나는 것. 나머지(저장·취소·처음으로·내 사진)는 MainActivity가 한다. */
    private boolean choose(String id) {
        if (id.startsWith("tab")) { tab = id.charAt(3) - '0'; redraw(PANEL); return true; }
        if (id.startsWith("only")) { plan.only = id.equals("only0"); redraw(PANEL); return true; }
        if (id.startsWith("strip")) { look.strip = id.equals("strip0"); redraw(PANEL); return true; }
        if (tab == 1) return chooseWarm(id);
        if (tab > 1) return false;
        int n = id.charAt(id.length() - 1) - '0';
        if (id.startsWith("swatch")) { look.hue = Look.SWATCHES[n][0]; look.vivid = Look.SWATCHES[n][1]; }
        else if (id.startsWith("mine")) {
            if (n >= look.mine.size()) return true;
            look.hue = look.mine.get(n)[0];
            look.vivid = look.mine.get(n)[1];
        } else if (id.startsWith("back")) look.back = n;
        else if (id.equals("car2")) { listener.photo(); return true; }
        else if (id.startsWith("car")) look.car = n;
        else if (id.startsWith("fuel")) look.fuel = n + 1;
        else if (id.startsWith("map")) look.map = n == 0;
        else if (id.equals("keep")) look.keep();
        else return false;
        repaint();
        return true;
    }

    // ---- 누르기 ----

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() / scaleX, y = e.getY() / scaleY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = false;
                press(find(x, y));
                if (pressed != null && editing && range(pressed.id) != null) slide(pressed, x);
                else if (pressed != null) postDelayed(holding, 800);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed == null) return true;
                if (editing && range(pressed.id) != null) slide(pressed, x);
                else if (!pressed.box.contains(x, y)) press(null);
                return true;
            case MotionEvent.ACTION_UP:
                Button b = pressed;
                press(null);
                if (b == null || held || range(b.id) != null) return true;
                if (!editing || !panel.contains(b) && !warm.contains(b) && !air.contains(b) && !band.contains(b) || !choose(b.id)) listener.tap(b.id);
                return true;
            default:
                press(null);
                return true;
        }
    }

    private Button find(float x, float y) {
        if (editing) {
            for (Button b : panel) if ((tab == 0 || common(b)) && b.box.contains(x, y)) return b;
            if (tab > 0) for (Button b : tab == 1 ? warm : tab == 2 ? air : band) if (b.box.contains(x, y)) return b;
        }
        if (!editing && !asking && !warmed.isEmpty() && x >= 536 && x < 1216 && y >= 40 && y < 112) return warmOff.box.contains(x, y) ? warmOff : null;
        if (!editing && asking) for (Button b : ask) if (b.box.contains(x, y)) return b;
        if ((editing || asking) && PANEL.contains(x, y)) return null;
        if (!seat.isEmpty() && STRIP.contains(x, y)) { for (Button b : seats) if (b.box.contains(x, y)) return b; return null; }
        for (Button b : map == SONG ? songs : maps) if (b.box.contains(x, y)) return b;
        for (Button b : home) if (b.box.contains(x, y)) return b;
        return null;
    }

    private void press(Button b) {
        removeCallbacks(holding);
        if (pressed == b) return;
        if (pressed != null) redraw(pressed.box);
        pressed = b;
        if (b != null) redraw(b.box);
    }

    private void hold() {
        if (pressed == null) return;
        held = true;
        String id = pressed.id;
        press(null);
        listener.hold(id);
    }

    void ask(boolean on) {
        if (on == asking) return;
        press(null);
        asking = on;
        invalidate();
    }

    void edit(boolean on) {
        press(null);
        editing = on;
        tab = 0;
        invalidate();
    }

    // ---- 그리기 도구 ----

    /** 곡 카드의 빈 줄 높이에 띄운다. */
    private void note(Canvas c) {
        text.setTypeface(normal);
        text.setTextSize(25);
        float w = text.measureText(note) / 2 + 28;
        float y = map == SONG || editing || asking ? 275 : 350; // 지도에서는 내 차 자리를 피해 아래로
        fill.setColor(0xF02A363C);
        c.drawRoundRect(new RectF(960 - w, y, 960 + w, y + 58), 16, 16, fill);
        write(c, note, 960, y + 38, 25, WHITE, normal, 0);
    }

    private void card(Canvas c, RectF r, float radius, boolean on) {
        fill.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, on ? look.onDark : look.card1, on ? look.on : look.card2, Shader.TileMode.CLAMP));
        RectF in = new RectF(r.left + 1, r.top + 1, r.right - 1, r.bottom - 1);
        c.drawRoundRect(in, radius, radius, fill);
        fill.setShader(null);
        stroke.setColor(on ? look.accent : look.line);
        stroke.setStrokeWidth(2);
        c.drawRoundRect(in, radius, radius, stroke);
    }

    private void key(Canvas c, Button b, boolean on) {
        card(c, b.box, 20, on);
        if (b != pressed) return;
        fill.setColor(Look.alpha(look.accent, .28f));
        c.drawRoundRect(b.box, 20, 20, fill);
    }

    /** 온도 − + 표시. 글꼴마다 굵기와 높이가 달라 선으로 그린다. */
    private void sign(Canvas c, Button b) {
        float x = b.box.centerX(), y = b.box.centerY();
        stroke.setColor(look.text);
        stroke.setStrokeWidth(3);
        c.drawLine(x - 13, y, x + 13, y, stroke);
        if (b.name.equals("+")) c.drawLine(x, y - 13, x, y + 13, stroke);
    }

    private void bar(Canvas c, float l, float t, float r, float h, float part, int color) {
        fill.setColor(look.track);
        c.drawRoundRect(new RectF(l, t, r, t + h), h / 2, h / 2, fill);
        if (part <= 0) return;
        fill.setColor(color);
        c.drawRoundRect(new RectF(l, t, l + Math.max(h, (r - l) * Math.min(1, part)), t + h), h / 2, h / 2, fill);
    }

    /** side: -1 왼쪽 맞춤, 0 가운데, 1 오른쪽. y는 글자 밑선. */
    private void write(Canvas c, String s, float x, float y, float size, int color, Typeface face, int side) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(side < 0 ? Paint.Align.LEFT : side > 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
        c.drawText(s, x, y, text);
    }

    private float fit(String s, float width, float size, float least, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(size);
        float w = text.measureText(s);
        return w <= width ? size : Math.max(least, size * width / w);
    }

    private String cut(String s, float width, float size, float least, Typeface face) {
        text.setTypeface(face);
        text.setTextSize(size);
        return TextUtils.ellipsize(s, text, width, TextUtils.TruncateAt.END).toString();
    }

    /** 안드로이드 4.4는 늘린 선을 흐리게 그려서, 아이콘을 실제 크기의 그림으로 만들어 두고 찍는다. */
    private void icon(Canvas c, String name, float l, float t, int size) {
        Bitmap b = icons.get(name + size);
        if (b == null) {
            try {
                String s = svg.get(name);
                if (s == null) svg.put(name, s = new String(bytes("icons/" + name + ".svg"), "UTF-8"));
                MiniSvgDrawable d = MiniSvgDrawable.parse(tint(s, look));
                b = Bitmap.createBitmap(Math.max(1, Math.round(size * scaleX)), Math.max(1, Math.round(size * scaleY)), Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, b.getWidth(), b.getHeight());
                d.draw(new Canvas(b));
            } catch (Exception e) {
                return;
            }
            icons.put(name + size, b);
        }
        c.drawBitmap(b, null, new RectF(l, t, l + size, t + size), picture);
    }

    /** 아이콘 파일의 색을 고른 색으로. 노란 계열(열·연료)은 어느 색에서나 노랗게 둔다. */
    static String tint(String svg, Look look) {
        StringBuffer out = new StringBuffer();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("#([0-9A-Fa-f]{6})\\b").matcher(svg);
        while (m.find()) {
            String was = m.group(1).toUpperCase(Locale.US);
            int color;
            if ("FBBF24 FDDC87 FEF2D3".contains(was)) color = Look.AMBER;
            else if ("2DD4BF 60A5FA A78BFA 8B5CF6 94A3B8 CBD5E1 E2E8F0".contains(was)) color = look.accent;
            else if ("0E4039 1A1730 1A1D24 1E3A8A 20242C".contains(was)) color = look.on;
            else color = look.light;
            m.appendReplacement(out, String.format(Locale.US, "#%06X", color & 0xFFFFFF));
        }
        return m.appendTail(out).toString();
    }

    /** 속도계 뒤 그림. 설정이 바뀔 때만 만들어 두고 그대로 찍는다. */
    private Bitmap scene() {
        Bitmap out = Bitmap.createBitmap(456, 400, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        boolean own = look.car == Look.PHOTO, cover = own && !Photo.cut(photo);
        RectF box = cover ? new RectF(0, 0, 456, 400) : new RectF(17, own ? 177 : 157, 439, 361); // 내 사진은 지붕이 km/h에 닿지 않게
        c.save();
        c.translate(0, look.lift / 100f * box.height());
        c.scale(look.size / 100f, look.size / 100f, box.centerX(), box.centerY());
        if (!own) {
            RadialGradient g = new RadialGradient(0, 0, 1, Look.alpha(look.accent, .55f), Look.alpha(look.accent, 0), Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(211, 29);
            m.postTranslate(box.centerX(), box.top + box.height() * .88f);
            g.setLocalMatrix(m);
            fill.setShader(g);
            c.drawRect(box, fill);
            fill.setShader(null);
            c.drawBitmap(body, null, box, picture);
            picture.setColorFilter(new PorterDuffColorFilter(look.accent, PorterDuff.Mode.SRC_IN));
            c.drawBitmap(lights, null, box, picture);
            picture.setColorFilter(null);
            picture.setAlpha(128);
            c.drawBitmap(lights, null, box, picture);
            picture.setAlpha(255);
        } else {
            float w = photo.getWidth(), h = photo.getHeight();
            float k = cover ? Math.max(box.width() / w, box.height() / h) : Math.min(box.width() / w, box.height() / h);
            c.drawBitmap(photo, null, new RectF(box.centerX() - w * k / 2, cover ? box.centerY() - h * k / 2 : box.bottom - h * k, box.centerX() + w * k / 2, cover ? box.centerY() + h * k / 2 : box.bottom), picture);
        }
        c.restore();
        int a = Math.round(255 * look.strength / 100f) << 24;
        Paint mask = new Paint();
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        mask.setShader(new LinearGradient(0, 0, 0, 400, new int[] {a, a, 0}, new float[] {0, .72f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 456, 400, mask);
        // 사진이 카드의 둥근 모서리 밖으로 나가지 않게
        mask.setShader(null);
        mask.setAntiAlias(true);
        Bitmap round = Bitmap.createBitmap(456, 400, Bitmap.Config.ALPHA_8);
        new Canvas(round).drawRoundRect(new RectF(0, 0, 456, 440), 20, 20, new Paint(Paint.ANTI_ALIAS_FLAG));
        c.drawBitmap(round, 0, 0, mask);
        return out;
    }

    private Bitmap asset(String name) {
        try (InputStream in = getContext().getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] bytes(String name) throws IOException {
        try (InputStream in = getContext().getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static String clock(Calendar now) { return String.format(Locale.US, "%d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)); }

    private static String date(Calendar now) {
        return (now.get(Calendar.MONTH) + 1) + "월 " + now.get(Calendar.DAY_OF_MONTH) + "일 (" + "일월화수목금토".charAt(now.get(Calendar.DAY_OF_WEEK) - 1) + ")";
    }
}
