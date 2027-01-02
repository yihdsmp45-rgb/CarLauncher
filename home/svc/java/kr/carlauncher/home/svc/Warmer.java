package kr.carlauncher.home.svc;

import java.util.Locale;
import java.util.Map;
import kr.carlauncher.home.ipc.WarmPlan;

/**
 * 오토워머. 시동을 켤 때 한 번 바깥 온도에 맞춰 열선·통풍·핸들 열선을 켜고, 10분 뒤 설정대로 낮춘다. 조수석은 벨트를 맬 때 켠다.
 * 이미 켜져 있던 시트와 사람이 직접 누른 것은 건드리지 않는다. tick은 한 스레드에서만 부른다.
 */
final class Warmer {
    interface CarLink {
        /** 하이브리드의 READY. 모르는 차면 null. */
        Boolean ready();
        /** 조수석 벨트. 모르면 null. */
        Boolean passengerBelt();
        /** 차 값을 새로 읽게 한다. 2~3초 뒤 values에 나온다. */
        void wake();
        Map<String, String> values();
        boolean send(String cmd, String arg);
        /** 차량 홈을 쓰고 있는지. 순정 홈으로 되돌렸으면 아무것도 하지 않는다. */
        boolean allowed();
    }

    static final long FOLLOW_MS = 600_000L;
    private static final long SETTLE_MS = 6_000L, NO_READY_MS = 20_000L, GIVE_UP_MS = 180_000L, UNKNOWN_MS = 60_000L;
    private static final long CHECK_MS = 3_000L, KEEP_MS = 60_000L, NOTE_MS = 60_000L, NO_BELT_MS = 300_000L;
    private static final int IDLE = 0, WAIT = 1, RUN = 2;
    /** 하나하나의 단계. DONE은 이번 시동에 더 할 일이 없음. */
    private static final int DONE = 0, BELT = 1, TURN = 2, FOLLOW = 3, KEEPING = 4;
    private static final int WHEEL = 2;
    private static final String[] WHO = {"driver", "passenger", "wheel"}, NAME = {"운전석", "조수석", "핸들"};

    /** 운전석, 조수석, 핸들 하나씩. */
    private static final class Item {
        volatile boolean touched; // 사람이 직접 눌렀다
        int step, tries, want, mine; // 켜려는 단수, 우리가 켠 단수(0은 우리 것이 아님). 핸들은 1
        long since, nextAt, sampleAt;
        boolean raised, fresh, noted; // 다시 올렸음, 막 켜져 아직 알리지 않음, 지금 알림에 나옴
    }

    volatile WarmPlan plan = new WarmPlan();
    private final CarLink car;
    private final Item[] items = {new Item(), new Item(), new Item()};
    private volatile boolean offAsked;
    private volatile String note = "";
    private volatile long noteUntil;

    private int phase = IDLE;
    private long lastTick, armedAt, readyAt, lastSlept = -1;
    private Boolean lastReady;
    private WarmPlan now; // 이번 시동에 쓰는 설정
    private boolean vent;
    private float temp;

    Warmer(CarLink car) { this.car = car; }

    /** 앱에서 시트나 핸들 버튼을 눌렀다. */
    void touched(String cmd) {
        if (cmd.startsWith("seat_")) items[cmd.contains("driver") ? 0 : 1].touched = true;
        else if (cmd.equals("wheel_heat_toggle")) items[WHEEL].touched = true;
    }

    /** 조수석이 비어 시트를 껐다. 이번 시동에 켜려던 좌석이면 다시 타서 벨트를 맬 때 또 켠다. tick과 같은 스레드에서 부른다. */
    void passengerLeft() {
        Item m = items[1];
        if (phase == WAIT || m.want == 0) return;
        m.touched = m.raised = m.fresh = m.noted = false;
        m.step = BELT;
        m.tries = m.mine = 0;
        m.since = lastTick;
        m.nextAt = m.sampleAt = 0;
        phase = RUN;
        log("조수석: 내림, 다시 타면 켬");
    }

    /** 알림의 '끄기'. 다음 tick에서 끈다. */
    void off() { offAsked = true; note = ""; }

    /** 앱에 보일 알림. "번호|글", 없으면 빈 글. */
    String note(long t) { return t < noteUntil ? note : ""; }

    void arm(long t, String why) {
        phase = WAIT;
        armedAt = t;
        readyAt = 0;
        offAsked = false;
        note = "";
        for (Item m : items) { m.touched = m.raised = m.fresh = m.noted = false; m.step = DONE; m.want = m.mine = 0; }
        log("준비: " + why);
    }

    void tick(long t, long slept) {
        lastTick = t;
        if (lastSlept >= 0 && slept - lastSlept > 5_000L) arm(t, "잠들었다 깸");
        lastSlept = slept;
        Boolean ready = car.ready();
        if (Boolean.TRUE.equals(ready) && Boolean.FALSE.equals(lastReady)) arm(t, "READY 켜짐");
        if (ready != null) lastReady = ready;
        if (Boolean.FALSE.equals(ready)) { // 시동을 껐거나 아직 켜지 않았다
            readyAt = 0;
            if (phase == RUN) stop("시동 꺼짐");
        }
        if (offAsked) { offAsked = false; turnOff(); }
        if (phase == WAIT) waiting(t, ready);
        else if (phase == RUN) running(t);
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
        for (int i = 0; i < 3; i++) {
            Item m = items[i];
            m.want = i < WHEEL ? now.seat[row][i] : !vent && now.wheel[row] ? 1 : 0;
            m.step = m.want == 0 ? DONE : i == 1 ? BELT : TURN;
            m.tries = 0;
            m.since = m.nextAt = t;
            m.sampleAt = 0;
        }
        phase = RUN;
        log("바깥 " + c + " → 운전석 " + items[0].want + " 조수석 " + items[1].want + (vent ? " 통풍" : " 열선") + " 핸들 " + items[WHEEL].want);
        running(t);
    }

    private void running(long t) {
        boolean busy = false, turning = false, fresh = false;
        for (int i = 0; i < 3; i++) {
            Item m = items[i];
            if (m.step != DONE && m.touched) done(i, "직접 누름");
            if (m.step == BELT) belt(t, m);
            if (m.step == TURN) { if (i == WHEEL) turnWheel(t, m); else turnSeat(t, i, m); }
            else if (m.step == FOLLOW) follow(t, i, m);
            else if (m.step == KEEPING) keep(t, i, m);
            busy |= m.step != DONE;
            turning |= m.step == TURN;
            fresh |= m.fresh;
        }
        if (fresh && !turning) say(t);
        if (!busy) stop("끝");
    }

    /** 조수석: 벨트를 맬 때까지 기다린다. 시동이 켜져 있는 동안은 늦게 타도 된다. */
    private void belt(long t, Item m) {
        if (t < m.nextAt) return;
        m.nextAt = t + CHECK_MS;
        if (!plan.on || !car.allowed()) { done(1, "꺼 둠"); return; }
        Boolean on = car.passengerBelt();
        if (on == null) { if (t - m.since > NO_BELT_MS) done(1, "벨트 신호 없음"); return; }
        m.since = t;
        if (!on) return;
        log("조수석 벨트 맴");
        car.wake();
        m.step = TURN;
        m.nextAt = t + CHECK_MS; // 시트 상태를 새로 읽을 틈
    }

    private void turnSeat(long t, int i, Item m) {
        car.wake();
        if (t < m.nextAt) return;
        Map<String, String> v = car.values();
        int level = level(v, i, vent);
        if (m.tries == 0) {
            int other = level(v, i, !vent);
            if (level < 0 && t - m.since < UNKNOWN_MS) return; // 시트 상태를 아직 모른다
            if (level != 0 || other > 0) { done(i, level < 0 ? "시트 상태를 모름" : "이미 켜져 있음"); return; }
        } else if (level > 0) { // 2단까지만 있는 차는 3단이 2단으로 온다
            on(t, m, level);
            return;
        }
        if (m.tries >= 3) { done(i, "켜지지 않음"); return; }
        car.send(seat(i), String.valueOf(m.want));
        m.tries++;
        m.nextAt = t + CHECK_MS;
    }

    private void turnWheel(long t, Item m) {
        if (t < m.nextAt) return;
        if (m.tries >= 3) { done(WHEEL, "켜지지 않음"); return; }
        if (car.send("wheel_heat_on", "")) { on(t, m, 1); return; }
        m.tries++;
        m.nextAt = t + CHECK_MS;
    }

    private void on(long t, Item m, int level) {
        m.mine = level;
        m.fresh = true;
        m.step = FOLLOW;
        m.nextAt = t + FOLLOW_MS;
        m.sampleAt = 0;
    }

    /** 막 켜진 것을 함께 알린다. */
    private void say(long t) {
        int d = items[0].fresh ? items[0].mine : 0, p = items[1].fresh ? items[1].mine : 0;
        StringBuilder s = new StringBuilder(String.format(Locale.US, "바깥 %.1f°", temp));
        String kind = vent ? "통풍 " : "열선 ";
        boolean both = d > 0 && p > 0; // 둘 다면 길어서 열선·통풍은 그림으로만 알린다
        if (d > 0) s.append(" · ").append(both ? "운전석 " : kind).append(d).append("단");
        if (p > 0) s.append(" · 조수석 ").append(both ? "" : kind).append(p).append("단");
        if (items[WHEEL].fresh) s.append(both ? " · 핸들" : " · 핸들 열선");
        for (Item m : items) { m.noted = m.fresh; m.fresh = false; }
        note = t + "|" + (vent ? "v" : "h") + s;
        noteUntil = t + NOTE_MS;
        log("켬: " + s);
    }

    /** 값을 새로 읽을 틈을 주고 nextAt이 되었는지 본다. */
    private boolean due(long t, Item m) {
        if (t < m.nextAt) return false;
        if (m.sampleAt == 0) { car.wake(); m.sampleAt = t + CHECK_MS; }
        if (t < m.sampleAt) return false;
        m.sampleAt = 0;
        return true;
    }

    private void follow(long t, int i, Item m) {
        if (m.fresh) return; // 다른 것이 켜지기를 기다려 함께 알린다
        if (now.after == WarmPlan.STAY) { done(i, "그대로 둠"); return; }
        if (!due(t, m)) return;
        if (i == WHEEL) {
            if (now.after == WarmPlan.OFF) car.send("wheel_heat_off", "");
            done(i, "10분 뒤");
            return;
        }
        int level = level(car.values(), i, vent);
        // 껐거나 더 올렸으면 사람이 한 것이다. 낮아진 것은 차가 스스로 낮췄을 수 있어 그대로 이어 간다
        if (level <= 0 || level > m.mine) { done(i, "차 버튼으로 바꿈"); return; }
        int to = now.after == WarmPlan.OFF ? 0 : now.after == WarmPlan.LOW ? 1 : Math.min(m.mine, 2);
        if (level > to) car.send(seat(i), String.valueOf(to));
        m.mine = to;
        if (now.after != WarmPlan.KEEP || vent) { done(i, "10분 뒤 " + to + "단"); return; }
        log(NAME[i] + " 10분 뒤 " + to + "단 유지");
        m.step = KEEPING;
        m.nextAt = t + CHECK_MS;
    }

    /** 차가 2단을 1단으로 낮추면 한 번만 다시 올린다. 저온 화상 때문에 3단은 유지하지 않는다. */
    private void keep(long t, int i, Item m) {
        if (!due(t, m)) return;
        m.nextAt = t + KEEP_MS;
        int level = level(car.values(), i, false);
        if (level == m.mine) return;
        if (level <= 0 || level > m.mine || m.raised) { done(i, "유지 끝"); return; }
        m.raised = true;
        car.send(seat(i), String.valueOf(m.mine));
        log(NAME[i] + " 다시 " + m.mine + "단");
    }

    /** 알림에 나온 것을 끈다. 운전석 알림에서 껐으면 기다리던 조수석도 켜지 않는다. */
    private void turnOff() {
        boolean first = items[0].noted || items[WHEEL].noted;
        for (int i = 0; i < 3; i++) {
            Item m = items[i];
            boolean started = m.noted || m.step == TURN && m.tries > 0;
            if (started && !m.touched) car.send(i == WHEEL ? "wheel_heat_off" : seat(i), i == WHEEL ? "" : "0");
            if (started || first && m.step == BELT || m.step == TURN) done(i, "알림에서 끔");
            m.noted = false;
        }
    }

    private void done(int i, String why) {
        items[i].step = DONE;
        items[i].fresh = false; // noted는 남긴다. 할 일이 끝났어도 알림의 '끄기'는 들어야 한다
        log(NAME[i] + ": " + why);
    }

    private void stop(String why) {
        phase = IDLE;
        for (Item m : items) m.step = DONE;
        log(why);
    }

    private String seat(int i) { return (vent ? "seat_vent_" : "seat_heat_") + WHO[i] + "_set"; }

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
