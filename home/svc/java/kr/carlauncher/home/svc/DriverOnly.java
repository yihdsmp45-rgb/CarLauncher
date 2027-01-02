package kr.carlauncher.home.svc;

import java.util.Map;

/**
 * 공조의 Driver Only를 조수석 벨트에 맞춘다. 매면 끄고, 1분 동안 매지 않으면 켜고 조수석 열선·통풍을 끈다.
 * 벨트가 바뀔 때 한 번만 맞추므로, 그 사이에 차 버튼으로 바꾼 것은 그대로 둔다. tick은 한 스레드에서만 부른다.
 */
final class DriverOnly {
    static final long LOOSE_MS = 60_000L;
    private static final long SETTLE_MS = 10_000L, CHECK_MS = 3_000L;

    private final Warmer.CarLink car;
    private final Runnable left; // 비어 있는 조수석의 시트를 껐을 때
    private long startAt, looseAt, nextAt, lastSlept = -1;
    private Boolean applied, trying; // 이번 벨트 상태에 이미 맞춘 것, 맞추는 중인 것
    private boolean fresh;
    private int tries, seatTries;
    private boolean seatDone; // 이번에 비운 조수석의 시트를 이미 봤음

    DriverOnly(Warmer.CarLink car, Runnable left) { this.car = car; this.left = left; }

    void tick(long t, long slept, boolean on) {
        boolean woke = lastSlept >= 0 && slept - lastSlept > 5_000L;
        lastSlept = slept;
        if (woke || !on || Boolean.FALSE.equals(car.ready()) || !car.allowed()) { startAt = 0; return; }
        if (startAt == 0) { // 시동을 켰거나 기능을 켰다
            startAt = t;
            looseAt = nextAt = 0;
            applied = trying = null;
            seatDone = false;
            seatTries = 0;
        }
        if (t - startAt < SETTLE_MS || t < nextAt) return;
        nextAt = t + CHECK_MS;
        Boolean belt = car.passengerBelt();
        if (belt == null) return;
        if (belt) { looseAt = 0; seatDone = false; seatTries = 0; } else if (looseAt == 0) looseAt = t;
        if (!belt && t - looseAt < LOOSE_MS) return;
        Boolean want = !belt;
        if (want.equals(applied) && (belt || seatDone)) return;
        if (!want.equals(applied) && !want.equals(trying)) { trying = want; tries = 0; fresh = false; }
        car.wake();
        if (!fresh) { fresh = true; return; } // 새로 읽은 값은 다음에 본다
        Map<String, String> v = car.values();
        if (!belt && !seatDone) seatOff(v);
        if (want.equals(applied)) return;
        String now = v.get("climate.driver_only");
        // 공조가 꺼져 있거나 앞유리 서리를 없애는 중이면 끝날 때까지 기다린다
        if (!"1".equals(v.get("climate.on")) || "1".equals(v.get("climate.front_defrost")) || !"0".equals(now) && !"1".equals(now)) return;
        if (now.equals(want ? "1" : "0")) { done(tries == 0 ? "이미 " + name(want) : name(want) + " 확인"); return; }
        if (tries >= 3) { done(name(want) + " 안 됨"); return; }
        log("벨트 " + (belt ? "맴" : "안 맴") + " → " + name(want));
        car.send(want ? "climate_driver_only_on" : "climate_driver_only_off", "");
        tries++;
    }

    /** 공조가 꺼져 있어도 시트는 켜져 있을 수 있어 따로 본다. */
    private void seatOff(Map<String, String> v) {
        boolean heat = on(v.get("seat_heat.passenger")), vent = on(v.get("seat_vent.passenger"));
        if (!heat && !vent || seatTries >= 3) {
            seatDone = true;
            if (heat || vent) log("조수석 시트 끄기 안 됨"); else if (seatTries > 0) left.run();
            return;
        }
        log("벨트 안 맴 → 조수석 " + (heat ? "열선" : "통풍") + " 끄기");
        car.send(heat ? "seat_heat_passenger_set" : "seat_vent_passenger_set", "0");
        seatTries++;
    }

    private static boolean on(String level) {
        try { return level != null && Float.parseFloat(level) > 0; } catch (NumberFormatException e) { return false; }
    }

    private void done(String why) {
        applied = trying;
        trying = null;
        log(why);
    }

    private static String name(boolean on) { return on ? "켜기" : "끄기"; }

    private static void log(String s) { System.out.println("[DriverOnly] " + s); }
}
