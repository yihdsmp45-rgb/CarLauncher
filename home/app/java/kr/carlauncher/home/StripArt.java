package kr.carlauncher.home;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** 안드로이드 오토·카플레이 화면 위쪽에 띄우는 띠의 그림. SETUP의 미리 보기도 이것으로 그린다. */
final class StripArt {
    static final float HEIGHT = 88;
    private static final int WHITE = 0xFFEEF6F4, DIM = 0xFF9DB0B4, RED = 0xFFFF8A7C;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), normal = Typeface.SANS_SERIF;
    /** 그릴 것. limit이 0이면 단속 칸이 없다. meters와 average는 모르면 -1. */
    String economy = "--", energyName = "", energy = "", energyUnit = "", mode = "", low = "";
    int limit, meters = -1, average = -1, accent, modeColor;
    boolean pressed;

    StripArt() { line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND); }

    void set(Car car, Look look) {
        accent = look.accent;
        economy = car.economy("drive_fuel");
        boolean hybrid = look.fuel == Look.HYBRID;
        int n = hybrid ? car.battery() : car.fuel();
        energyName = hybrid ? "배터리" : Look.LABELS[look.fuel];
        energy = n < 0 ? "--" : "" + n;
        energyUnit = hybrid ? "칸" : "%";
        mode = car.driveMode();
        modeColor = mode.equals("에코") ? 0xFF3DDC84 : mode.equals("스포츠") ? 0xFFFF6B5E : mode.equals("스마트") ? 0xFFB58CFF : 0xFF6DB3F8;
        low = car.lowTires();
        Integer l = car.whole("cam.limit"), m = car.whole("cam.dist"), a = car.whole("cam.avg");
        limit = l == null ? 0 : l;
        meters = m == null ? -1 : m;
        average = a == null ? -1 : a;
    }

    /** 달라졌는지 견줄 때 쓰는 글. */
    String key() { return economy + energyName + energy + mode + low + limit + "/" + meters + "/" + average + "/" + accent + pressed; }

    private boolean camera() { return limit > 0 && (meters >= 0 || average > 0); }

    static String distance(int m) { return m < 1000 ? m + " m" : m / 1000 + "." + m % 1000 / 100 + " km"; }

    private float wide(String s, float size, Typeface face) { text.setTypeface(face); text.setTextSize(size); return text.measureText(s); }

    private String state() { return low.isEmpty() ? mode : low; }

    private float stateWidth() { return state().isEmpty() ? 0 : wide(state(), 26, bold) + (low.isEmpty() ? 72 : 40); }

    float width() { return (camera() ? 224 : 0) + 20 + 170 + 130 + stateWidth() + homeWidth(); }

    /** '차량 홈' 단추의 폭. 오른쪽 끝에 있다. */
    float homeWidth() { return 196; }

    void draw(Canvas c) {
        float w = width(), x = 0;
        int edge = !low.isEmpty() ? RED : mode.isEmpty() ? accent : modeColor;
        RectF r = new RectF(1, 1, w - 1, HEIGHT - 1);
        fill.setColor(0xF0101919);
        c.drawRoundRect(r, 22, 22, fill);
        if (pressed) {
            fill.setColor(Look.alpha(accent, .25f));
            c.drawRoundRect(new RectF(w - homeWidth() + 6, 7, w - 7, HEIGHT - 7), 16, 16, fill);
        }
        line.setColor(Look.alpha(edge, .7f));
        line.setStrokeWidth(2);
        c.drawRoundRect(r, 22, 22, line);
        if (camera()) {
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(52, 44, 31, fill);
            line.setColor(0xFFE53935);
            line.setStrokeWidth(6);
            c.drawCircle(52, 44, 30, line);
            write(c, "" + limit, 52, limit > 99 ? 53 : 54, limit > 99 ? 25 : 30, 0xFF111111, bold, Paint.Align.CENTER);
            boolean section = average > 0;
            write(c, section ? "평균 " + average : distance(meters), 152, 42, 29, WHITE, bold, Paint.Align.CENTER);
            write(c, !section ? "단속 카메라" : meters < 0 ? "구간 단속" : "구간 " + distance(meters), 152, 70, 20, DIM, normal, Paint.Align.CENTER);
            bar(c, 222);
            x = 224;
        }
        x += 20;
        item(c, "이번 주행", economy, "km/L", x + 85);
        item(c, energyName, energy, energyUnit, x + 170 + 65);
        x += 300;
        if (!low.isEmpty()) write(c, low, x + 20, 53, 26, RED, bold, Paint.Align.LEFT);
        else if (!mode.isEmpty()) {
            fill.setColor(modeColor);
            c.drawCircle(x + 27, 44, 7, fill);
            write(c, mode, x + 44, 53, 26, modeColor, bold, Paint.Align.LEFT);
        }
        float h = w - homeWidth();
        bar(c, h);
        line.setColor(accent);
        line.setStrokeWidth(3);
        Path p = new Path();
        p.moveTo(h + 32, 45); p.lineTo(h + 47, 30); p.lineTo(h + 62, 45);
        p.moveTo(h + 36, 42); p.lineTo(h + 36, 58); p.lineTo(h + 58, 58); p.lineTo(h + 58, 42);
        c.drawPath(p, line);
        write(c, "차량 홈", h + 78, 53, 26, WHITE, bold, Paint.Align.LEFT);
    }

    private void bar(Canvas c, float x) { fill.setColor(0xFF2F4441); c.drawRect(x, 20, x + 2, HEIGHT - 20, fill); }

    private void item(Canvas c, String name, String value, String unit, float x) {
        write(c, name, x, 31, 20, DIM, normal, Paint.Align.CENTER);
        float v = wide(value, 36, bold), u = wide(unit, 20, normal), l = x - (v + 6 + u) / 2;
        write(c, value, l, 70, 36, WHITE, bold, Paint.Align.LEFT);
        write(c, unit, l + v + 6, 70, 20, DIM, normal, Paint.Align.LEFT);
    }

    private void write(Canvas c, String s, float x, float y, float size, int color, Typeface face, Paint.Align side) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(side);
        c.drawText(s, x, y, text);
        text.setTextAlign(Paint.Align.LEFT);
    }
}
