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

    /** 힘이 흐르는 길. 엔진→바퀴, 바퀴→모터, 엔진→모터, 모터→배터리 차례로 1이면 그 방향, -1이면 거꾸로, 0이면 안 흐름. */
    private static final int[][] FLOW = { // HEV_SYSTEM_MODE 번호 순서. K8에서 알려진 표이고 스포티지는 1(멈춤)과 8(83km/h, 엔진 1509rpm)만 확인
        {0, 0, 0, 0}, {0, 0, 0, 0}, {0, -1, 0, -1}, {1, -1, 0, -1}, {1, 0, 0, 0}, {0, 0, 1, 1},
        {0, 1, 0, 1}, {-1, 0, 0, 0}, {1, 0, 1, 1}, {0, -1, 1, 1}, {0, 1, 1, 1}, {-1, 1, 0, 1}};
    private static final String[] FLOWS = {"대기", "대기", "EV 주행", "함께 주행", "엔진 주행", "엔진으로 충전", "감속 충전", "감속 중", "주행하며 충전", "주행하며 충전", "감속 충전", "감속 충전"};

    /** 하이브리드 상태 번호 0~11. 모르면 -1. */
    int mode() {
        Integer m = whole("hev.mode");
        return m == null || m < 0 || m >= FLOW.length ? -1 : m;
    }

    int[] flow() { return FLOW[Math.max(0, mode())]; }

    /** 멈춘 채 엔진이 도는 중. */
    boolean idling() { return mode() >= 0 && mode() < 2 && power().equals("엔진 켜짐"); }

    String flowName() { return mode() < 0 ? "에너지 흐름" : idling() ? "엔진 켜짐" : FLOWS[mode()]; }

    private static final String[][] OPENS = {{"door.fl", "운전석 문"}, {"door.fr", "조수석 문"}, {"door.rl", "뒤 왼쪽 문"}, {"door.rr", "뒤 오른쪽 문"}, {"trunk.open", "트렁크"}, {"hood.open", "보닛"},
        {"window.fl", "운전석 창문"}, {"window.fr", "조수석 창문"}, {"window.rl", "뒤 왼쪽 창문"}, {"window.rr", "뒤 오른쪽 창문"}, {"sunroof.open", "선루프"}};

    /** 열린 곳을 한 줄로. 없으면 빈 글. windows가 거짓이면 창문과 선루프는 뺀다. */
    String opened(boolean windows) {
        String first = null;
        int n = 0;
        for (int i = 0; i < (windows ? OPENS.length : 6); i++) if (on(OPENS[i][0])) { if (first == null) first = OPENS[i][1]; n++; }
        return n == 0 ? "" : n == 1 ? first + " 열림" : first + " 외 " + (n - 1) + "곳 열림";
    }

    /** 모두 닫힌 것을 아는지. 선루프는 없는 차가 있어 몰라도 된다. */
    boolean closed() {
        for (int i = 0; i < 10; i++) if (!Boolean.FALSE.equals(flag(OPENS[i][0]))) return false;
        return !on("sunroof.open");
    }

    /** 다시 그릴지 견줄 때 쓰는 글. */
    String openKey() {
        StringBuilder s = new StringBuilder();
        for (String[] o : OPENS) s.append(raw(o[0]));
        return s.toString();
    }

    String power() {
        if (mode() == 7) return "감속 중";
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
        if (!driver && on("climate.driver_only")) return "운전석만";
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

    private static final String[][] WHEELS = {{"fl", "앞 왼쪽"}, {"fr", "앞 오른쪽"}, {"rl", "뒤 왼쪽"}, {"rr", "뒤 오른쪽"}};

    /** 순정이 저압이라고 알린 바퀴. */
    boolean low(String wheel) { return on("tire.low." + wheel); }

    /** 저압인 바퀴를 한 줄로. 없으면 빈 글. */
    String lowTires() {
        String first = null;
        int n = 0;
        for (String[] w : WHEELS) if (low(w[0])) { if (first == null) first = w[1]; n++; }
        return n == 0 ? "" : n == 4 ? "타이어 모두 저압" : n == 1 ? first + " 타이어 저압" : first + " 외 " + (n - 1) + "곳 타이어 저압";
    }

    /** 저압이 달라졌는지 견줄 때 쓰는 글. */
    String lowKey() {
        StringBuilder s = new StringBuilder();
        for (String[] w : WHEELS) s.append(low(w[0]) ? 1 : 0);
        return s.toString();
    }

    /** 드라이브 모드 이름. 번호는 팰리세이드에서 알려진 것. 모르는 번호면 빈 글. */
    String driveMode() {
        Integer m = whole("drive_mode");
        return m == null ? "" : m == 0 ? "컴포트" : m == 1 ? "스포츠" : m == 2 ? "에코" : m == 5 ? "스마트" : "";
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
