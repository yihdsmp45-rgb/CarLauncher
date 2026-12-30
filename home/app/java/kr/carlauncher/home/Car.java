package kr.carlauncher.home;

import kr.carlauncher.home.ipc.TelemetryModel;
import java.util.Locale;

/** 서비스가 준 값을 화면에 쓸 글로 바꾼다. 모르는 값은 지어내지 않고 "--"나 null로 둔다. */
final class Car {
    private final TelemetryModel.Snapshot s;
    /** 서비스와 이어져 있는지. 끊기면 곡 말고는 모두 모르는 것으로 본다(멈춘 속도가 남지 않게). */
    private final boolean linked;

    Car(TelemetryModel.Snapshot s, boolean linked) { this.s = s; this.linked = linked; }

    String raw(String key) {
        if (!linked && !key.startsWith("media.")) return "--";
        return s.getRaw(key);
    }

    /** 숫자. 모르면 null. */
    Float number(String key) {
        try {
            float f = Float.parseFloat(raw(key));
            return Float.isNaN(f) || Float.isInfinite(f) ? null : f;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    Integer whole(String key) {
        Float f = number(key);
        return f == null ? null : Math.round(f);
    }

    /** 켜짐/꺼짐. 모르면 null. */
    Boolean flag(String key) {
        String v = raw(key);
        return "1".equals(v) ? Boolean.TRUE : "0".equals(v) ? Boolean.FALSE : null;
    }

    boolean on(String key) { return Boolean.TRUE.equals(flag(key)); }

    /** km/h. 모르면 -1. */
    int kmh() {
        Float f = number("speed");
        return f == null || f < 0 ? -1 : Math.round(f);
    }

    boolean moving() { return kmh() > 3 && !on("gear.park"); }

    char gear() { return Gear.of(null, whole("gear.raw"), flag("gear.park"), null, kmh()); }

    /** 연료 %. 모르면 -1. 0은 '아직 값 없음'으로도 오므로 부족 경고가 함께 올 때만 믿는다. */
    int fuel() {
        Integer f = whole("fuel.level");
        return f == null || f < 0 || f > 100 || (f == 0 && !on("fuel.low")) ? -1 : f;
    }

    /** 하이브리드 배터리 칸(0~12). 차는 0~8로 주고 계기판은 12칸으로 그린다(실차: 4 → 6칸). 모르면 -1. */
    int battery() {
        Integer s = whole("hev.battery_soc"); // 0.5% 단위. 계기판은 20~80%를 12칸으로 나눈다. 실차: 92 → 5칸, 101 → 6칸, 132 → 9칸
        if (s != null && s > 0 && s <= 200) return Math.max(0, Math.min(12, (s - 40) / 10));
        Integer b = whole("hev.battery_level");
        return b == null || b < 0 || b > 8 ? -1 : Math.round(b * 1.5f);
    }

    String power() {
        switch (raw("hev.mode_name")) {
            case "ev": return "EV";
            case "hybrid": return "함께 주행";
            case "engine": return "엔진 주행";
            case "regen": return "충전 중";
            case "idle": // 신호 대기처럼 멈춰 있을 때도 계기판은 EV. 멈춘 채 엔진이 돌면 EV가 꺼진다
                Integer rpm = whole("hev.rpm");
                return !on("hev.ready") ? "대기" : rpm != null && rpm > 300 ? "엔진 켜짐" : "EV";
            default: return "";
        }
    }

    String temp(boolean driver) {
        if (Boolean.FALSE.equals(flag("climate.on"))) return "꺼짐";
        String v = raw(driver ? "climate.driver_temp" : "climate.passenger_temp");
        if ("OFF".equalsIgnoreCase(v)) return "꺼짐";
        Float f = number(driver ? "climate.driver_temp" : "climate.passenger_temp");
        if (f == null) return v;
        return "F".equals(raw("climate.temp_unit")) ? Math.round(f) + "°" : String.format(Locale.US, "%.1f°", f);
    }

    String outside() {
        Float f = number("outside_temp");
        return f == null || f <= -40 ? "바깥 --" : String.format(Locale.US, "바깥 %.1f°", f);
    }

    /** 시트 열선·통풍 단수. 꺼졌거나 모르면 0. */
    int seat(boolean driver, boolean vent) {
        Integer v = whole((vent ? "seat_vent." : "seat_heat.") + (driver ? "driver" : "passenger"));
        return v == null || v < 0 ? 0 : v;
    }

    boolean seatKnown(boolean driver) { return whole("seat_heat." + (driver ? "driver" : "passenger")) != null; }

    /** 공기압 psi. fl fr rl rr. 달리기 전에는 차가 알려 주지 않는다. */
    String tire(String wheel) {
        Integer v = whole("tire." + wheel);
        return v == null || v <= 0 ? "--" : String.valueOf(v);
    }

    /** 주행 가능 거리 km. */
    String range() {
        Integer km = whole("fuel.dte");
        return km == null || km < 0 || km > 2000 ? "--" : String.valueOf(km);
    }

    /** 연비 km/L. drive_fuel 이번 주행, avg_fuel 주유 후. */
    String economy(String key) {
        Float f = number("hev." + key);
        if (f == null && key.equals("avg_fuel")) f = number("fuel.avg"); // 하이브리드가 아닌 차
        return f == null || f <= 0 ? "--" : String.format(Locale.US, "%.1f", f);
    }

    String climate() {
        Boolean on = flag("climate.on");
        return on == null ? "공조" : !on ? "공조 꺼짐" : on("climate.auto") ? "자동" : "공조 켜짐";
    }

    boolean hasSong() { return !"--".equals(raw("media.source")); }

    String title() {
        String t = raw("media.now");
        return !"--".equals(t) ? t : hasSong() ? "제목 없음" : "재생 중인 곡 없음";
    }

    String artist() {
        String t = raw("media.sub");
        return "--".equals(t) ? "" : t;
    }

    String source() {
        String src = raw("media.source"), name;
        switch (src) {
            case "bt": name = "블루투스"; break;
            case "usb": name = "USB"; break;
            case "radio": name = "라디오"; break;
            case "aa": name = "안드로이드 오토"; break;
            case "carplay": name = "카플레이"; break;
            default: return "음악";
        }
        boolean playing = on("media.playing");
        return name + ("radio".equals(src) ? playing ? " · 듣는 중" : " · 음소거" : playing ? " · 재생 중" : " · 멈춤");
    }

    /** 0~1. 길이를 모르면 -1. */
    float progress() {
        Float p = number("media.progress");
        return p == null || !raw("media.time").contains("/") ? -1 : Math.max(0, Math.min(1, p / 1000));
    }

    String time(int part) {
        String[] t = raw("media.time").split("/");
        return t.length == 2 ? t[part].trim() : "";
    }
}
