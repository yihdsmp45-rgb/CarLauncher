package kr.carlauncher.home.svc;

import java.util.Locale;
import java.util.Map;
import kr.carlauncher.home.ipc.WarmPlan;

/**
 * 오토워머. 시동을 켤 때 한 번 바깥 온도에 맞춰 열선·통풍·핸들 열선을 켜고, 10분 뒤 설정대로 낮춘다.
 * 이미 켜져 있던 시트와 사람이 직접 누른 것은 건드리지 않는다. tick은 한 스레드에서만 부른다.
 */
final class Warmer {
    interface CarLink {
        /** 하이브리드의 READY. 모르는 차면 null. */
        Boolean ready();
        /** 차 값을 새로 읽게 한다. 2~3초 뒤 values에 나온다. */
        void wake();
        Map<String, String> values();
        boolean send(String cmd, String arg);
        /** 차량 홈을 쓰고 있는지. 순정 홈으로 되돌렸으면 아무것도 하지 않는다. */
        boolean allowed();
    }

    static final long FOLLOW_MS = 600_000L;
    private static final long SETTLE_MS = 6_000L, NO_READY_MS = 20_000L, GIVE_UP_MS = 180_000L, UNKNOWN_MS = 60_000L;
    private static final long CHECK_MS = 3_000L, KEEP_MS = 60_000L, NOTE_MS = 60_000L;
    private static final int IDLE = 0, WAIT = 1, TURN = 2, FOLLOW = 3, KEEPING = 4;
    private static final String[] WHO = {"driver", "passenger"};

    volatile WarmPlan plan = new WarmPlan();
    private final CarLink car;
    /** 사람이 직접 누른 것: 운전석, 조수석, 핸들. */
    private volatile boolean touchedDriver, touchedPassenger, touchedWheel;
    private volatile boolean offAsked;
    private volatile String note = "";
    private volatile long noteUntil;

    private int phase = IDLE, tries;
    private long armedAt, readyAt, nextAt, sampleAt, lastSlept = -1;
    private Boolean lastReady;
    private WarmPlan now; // 이번 시동에 쓰는 설정
    private boolean vent, wheel, wheelOn;
    private float temp;
    private final int[] want = new int[2], mine = new int[2]; // 켜려는 단수, 우리가 켠 단수(0은 우리 것이 아님)
    private final boolean[] raised = new boolean[2];

    Warmer(CarLink car) { this.car = car; }

    /** 앱에서 시트나 핸들 버튼을 눌렀다. */
    void touched(String cmd) {
        if (cmd.startsWith("seat_")) { if (cmd.contains("driver")) touchedDriver = true; else touchedPassenger = true; }
        else if (cmd.equals("wheel_heat_toggle")) touchedWheel = true;
    }

    /** 알림의 '끄기'. 다음 tick에서 끈다. */
    void off() { offAsked = true; note = ""; }

    /** 앱에 보일 알림. "번호|글", 없으면 빈 글. */
    String note(long t) { return t < noteUntil ? note : ""; }

    void arm(long t, String why) {
        phase = WAIT;
        armedAt = t;
        readyAt = 0;
        touchedDriver = touchedPassenger = touchedWheel = offAsked = false;
        note = "";
        mine[0] = mine[1] = 0;
        wheelOn = false;
        log("준비: " + why);
    }

    void tick(long t, long slept) {
        if (lastSlept >= 0 && slept - lastSlept > 5_000L) arm(t, "잠들었다 깸");
        lastSlept = slept;
        Boolean ready = car.ready();
        if (Boolean.TRUE.equals(ready) && Boolean.FALSE.equals(lastReady)) arm(t, "READY 켜짐");
        if (ready != null) lastReady = ready;
        if (Boolean.FALSE.equals(ready)) { // 시동을 껐거나 아직 켜지 않았다
            readyAt = 0;
            if (phase > WAIT) stop("시동 꺼짐");
        }
        if (offAsked) { offAsked = false; turnOff(); }
        switch (phase) {
            case WAIT: waiting(t, ready); break;
            case TURN: turning(t); break;
            case FOLLOW: following(t); break;
            case KEEPING: keeping(t); break;
            default: break;
        }
    }

    private void waiting(long t, Boolean ready) {
        if (!plan.on || !car.allowed()) { stop("꺼 둠"); return; }
        if (Boolean.FALSE.equals(ready)) { armedAt = t; return; }
        if (t - armedAt > GIVE_UP_MS) { stop("바깥 온도를 읽지 못함"); return; }
        car.wake();
        if (readyAt == 0) readyAt = t;
        if (t - readyAt < (ready == null ? NO_READY_MS : SETTLE_MS)) return;
        Map<String, String> v = car.values();
        Float c = number(v.get("outside_temp"));
        if (c == null || c <= -40 || c > 60) return;
        now = plan;
        int row = now.row(c);
        if (row < 0) { stop("켜지 않는 온도 " + c); return; }
        temp = c;
        vent = row == 2;
        for (int i = 0; i < 2; i++) {
            want[i] = now.seat[row][i];
            if (want[i] == 0) continue;
            int level = level(v, i, false), other = level(v, i, true);
            if (level < 0 && t - armedAt < UNKNOWN_MS) return; // 시트 상태를 아직 모른다
            if (level != 0 || other > 0) want[i] = 0; // 이미 켜져 있거나 끝내 모르면 두고 본다
            raised[i] = false;
        }
        wheel = !vent && now.wheel[row];
        tries = 0;
        nextAt = t;
        phase = TURN;
        log("바깥 " + c + " → 운전석 " + want[0] + " 조수석 " + want[1] + (vent ? " 통풍" : " 열선") + " 핸들 " + wheel);
        turning(t);
    }

    private void turning(long t) {
        car.wake();
        if (t < nextAt) return;
        Map<String, String> v = car.values();
        boolean pending = false;
        for (int i = 0; i < 2; i++) {
            if (want[i] == 0 || mine[i] > 0 || touched(i)) continue;
            int level = level(v, i, vent);
            if (tries > 0 && level > 0) { mine[i] = level; continue; } // 2단까지만 있는 차는 3단이 2단으로 온다
            if (tries >= 3) { log(WHO[i] + " 켜지지 않음"); continue; }
            car.send((vent ? "seat_vent_" : "seat_heat_") + WHO[i] + "_set", String.valueOf(want[i]));
            pending = true;
        }
        if (wheel && !wheelOn && !touchedWheel && tries < 3) {
            wheelOn = car.send("wheel_heat_on", "");
            pending |= !wheelOn;
        }
        tries++;
        nextAt = t + CHECK_MS;
        if (pending) return;
        if (mine[0] + mine[1] == 0 && !wheelOn) { stop("켠 것 없음"); return; }
        StringBuilder s = new StringBuilder(String.format(Locale.US, "바깥 %.1f°", temp));
        String kind = vent ? "통풍 " : "열선 ";
        boolean both = mine[0] > 0 && mine[1] > 0; // 둘 다면 길어서 열선·통풍은 그림으로만 알린다
        if (mine[0] > 0) s.append(" · ").append(both ? "운전석 " : kind).append(mine[0]).append("단");
        if (mine[1] > 0) s.append(" · 조수석 ").append(both ? "" : kind).append(mine[1]).append("단");
        if (wheelOn) s.append(both ? " · 핸들" : " · 핸들 열선");
        note = t + "|" + (vent ? "v" : "h") + s;
        noteUntil = t + NOTE_MS;
        log("켬: " + s);
        phase = FOLLOW;
        nextAt = t + FOLLOW_MS;
        sampleAt = 0;
    }

    /** 값을 새로 읽을 틈을 주고 nextAt이 되었는지 본다. */
    private boolean due(long t) {
        if (t < nextAt) return false;
        if (sampleAt == 0) { car.wake(); sampleAt = t + CHECK_MS; }
        if (t < sampleAt) return false;
        sampleAt = 0;
        return true;
    }

    private void following(long t) {
        if (now.after == WarmPlan.STAY) { stop("그대로 둠"); return; }
        if (!due(t)) return;
        Map<String, String> v = car.values();
        for (int i = 0; i < 2; i++) {
            int level = level(v, i, vent);
            // 껐거나 더 올렸으면 사람이 한 것이다. 낮아진 것은 차가 스스로 낮췄을 수 있어 그대로 이어 간다
            if (mine[i] == 0 || touched(i) || level <= 0 || level > mine[i]) { mine[i] = 0; continue; }
            int to = now.after == WarmPlan.OFF ? 0 : now.after == WarmPlan.LOW ? 1 : Math.min(mine[i], 2);
            if (level > to) car.send((vent ? "seat_vent_" : "seat_heat_") + WHO[i] + "_set", String.valueOf(to));
            mine[i] = to;
        }
        if (now.after == WarmPlan.OFF && wheelOn && !touchedWheel) car.send("wheel_heat_off", "");
        log("10분 뒤: 운전석 " + mine[0] + " 조수석 " + mine[1]);
        if (now.after != WarmPlan.KEEP || vent) { stop("끝"); return; }
        phase = KEEPING;
        nextAt = t + CHECK_MS;
    }

    /** 차가 2단을 1단으로 낮추면 한 번만 다시 올린다. 저온 화상 때문에 3단은 유지하지 않는다. */
    private void keeping(long t) {
        if (!due(t)) return;
        nextAt = t + KEEP_MS;
        Map<String, String> v = car.values();
        for (int i = 0; i < 2; i++) {
            if (mine[i] == 0) continue;
            int level = level(v, i, false);
            if (level == mine[i] && !touched(i)) continue;
            if (level > 0 && level < mine[i] && !raised[i] && !touched(i)) {
                raised[i] = true;
                car.send("seat_heat_" + WHO[i] + "_set", String.valueOf(mine[i]));
                log(WHO[i] + " 다시 " + mine[i] + "단");
            } else mine[i] = 0;
        }
        if (mine[0] + mine[1] == 0) stop("유지 끝");
    }

    private void turnOff() {
        if (phase < TURN) return;
        for (int i = 0; i < 2; i++) if ((want[i] > 0 || mine[i] > 0) && !touched(i)) car.send("seat_heat_" + WHO[i] + "_set", "0");
        if (wheelOn && !touchedWheel) car.send("wheel_heat_off", "");
        stop("알림에서 끔");
    }

    private void stop(String why) {
        phase = IDLE;
        log(why);
    }

    private boolean touched(int i) { return i == 0 ? touchedDriver : touchedPassenger; }

    /** 단수. 모르면 -1. */
    private static int level(Map<String, String> v, int i, boolean vent) {
        Float f = number(v.get((vent ? "seat_vent." : "seat_heat.") + WHO[i]));
        return f == null ? -1 : Math.round(f);
    }

    private static Float number(String s) {
        try { return s == null ? null : Float.valueOf(s); } catch (NumberFormatException e) { return null; }
    }

    private static void log(String s) { System.out.println("[Warmer] " + s); }
}
