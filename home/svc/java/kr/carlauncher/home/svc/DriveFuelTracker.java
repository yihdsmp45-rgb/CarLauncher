package kr.carlauncher.home.svc;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Properties;

/**
 * This drive's fuel economy (hev.drive_fuel).
 *
 * The hybrid service only gives TERM_AVG_FCI: the economy of the last ~2.5 minute segment, with
 * TERM_AVG_FCI_INDEX changing each time a segment closes. Distance comes from integrating
 * the car speed; when a segment closes, its distance and fuel (distance / km-per-L) are added
 * to the drive totals. A drive ends after 3 minutes with the car off, like the cluster.
 * Between segments the open one is estimated: its distance so far, and fuel from engine-on time
 * at this drive's fuel per engine second (12-31 car log: error just before a close 9.8% -> 1.5%).
 * Restored from the build made in Antigravity (2026-12-02); state survives service restarts.
 */
final class DriveFuelTracker {
    private static final long MAX_SPEED_DT_MS = 15000L;
    private static final double MIN_SEG_DIST_KM = 0.05;
    private static final long MIN_VALID_WALL_MS = 1577836800000L; // 2020-01-01: clock is set
    /** 계기판처럼 시동을 끄고 3분이면 새 주행. 시동 여부를 모르는 차는 서 있는 것과 구별이 안 돼 1시간. */
    private static final long RESET_OFF_MS = 180000L, RESET_UNKNOWN_MS = 3600000L;
    private static final long SAVE_ACTIVE_INTERVAL_MS = 30000L;

    /** 서서 엔진만 돈 구간은 차가 연비를 주지 않는다. 그때의 초당 연료 L: 01-02 기록에서 계기판과의 차이 0.06L / 200초. */
    private static final double IDLE_L_PER_MS = 0.00031 / 1000;

    private final File stateFile;
    private final File tmpFile;
    private double totalDistKm;
    private double totalFuelL;
    private double idleFuelL; // totalFuelL 가운데 서서 쓴 것으로 어림한 양
    private double segDistKm;
    /** 마지막으로 본 주행거리와, 마지막 구간이 끝났을 때의 주행거리. 화면이 켜지기 전에 달린 거리도 이것으로 안다. */
    private double odo = -1, closeOdo = -1;
    private boolean knowsReady, ready;
    /** 지금 구간에 엔진이 돈 시간과, 합계에 든 구간들에서 돈 시간. 구간 사이의 연료를 이것으로 어림한다. */
    private long lastHevMs, engineMs, totalEngineMs;
    /** 구간마다 읽은 값. 점검 기록에 적어 계기판과 견준다. */
    private final java.util.LinkedList<String> log = new java.util.LinkedList<String>();
    private int segmentCount;
    private boolean hasBaselineSlot;
    private int lastSlot = -1;
    private float lastSpeedKmh;
    private long lastSpeedElapsedMs;
    private boolean wasActive;
    private long lastActiveWallMs;
    private long lastSavedWallMs;

    DriveFuelTracker(File dir) {
        if (dir != null && !dir.isDirectory()) {
            dir.mkdirs();
        }
        stateFile = dir != null ? new File(dir, "drive-fuel.properties") : null;
        tmpFile = dir != null ? new File(dir, "drive-fuel.properties.tmp") : null;
        load(System.currentTimeMillis());
    }

    /** One fast-poll sample: car on (EV ready) and speed in km/h (NaN when unknown). */
    synchronized void onIgnitionAndSpeed(boolean evReady, float speedKmh, long elapsedMs, long wallMs) {
        boolean speedOk = !Float.isNaN(speedKmh) && speedKmh >= 0f && speedKmh < 300f;
        boolean active = evReady || ready || (speedOk && speedKmh > 0.5f);
        if (active) {
            if (wallMs >= MIN_VALID_WALL_MS) {
                if (lastActiveWallMs >= MIN_VALID_WALL_MS && wallMs - lastActiveWallMs > offMs()) {
                    resetLocked(); // off for over an hour: a new drive
                    lastActiveWallMs = wallMs;
                    saveLocked(wallMs);
                } else {
                    lastActiveWallMs = wallMs;
                    if (lastSavedWallMs == 0L || wallMs - lastSavedWallMs >= SAVE_ACTIVE_INTERVAL_MS) {
                        saveLocked(wallMs);
                    }
                }
            }
            wasActive = true;
        } else if (wasActive) {
            wasActive = false;
            saveLocked(wallMs);
        }
        if (speedOk) {
            if (lastSpeedElapsedMs > 0L) {
                long dt = elapsedMs - lastSpeedElapsedMs;
                if (dt > 0L && dt <= MAX_SPEED_DT_MS && active) {
                    double avg = (lastSpeedKmh + speedKmh) * 0.5;
                    if (avg >= 0.5) {
                        segDistKm += avg * dt / 3600000.0;
                    }
                }
            }
            lastSpeedKmh = speedKmh;
            lastSpeedElapsedMs = elapsedMs;
        }
    }

    private long offMs() { return knowsReady ? RESET_OFF_MS : RESET_UNKNOWN_MS; }

    /** 1초쯤마다: 시동(READY), 엔진이 도는지, 주행거리(모르면 -1). onIgnitionAndSpeed와 구간 확인보다 먼저 부른다. */
    synchronized void onHev(boolean on, boolean engine, double odoKm, long elapsedMs, long wallMs) {
        if (on) knowsReady = true;
        ready = on;
        // 새 주행이면 거리의 시작은 지난번에 마지막으로 본 주행거리다. 새 값을 넣기 전에 가른다
        if (on && wallMs >= MIN_VALID_WALL_MS && lastActiveWallMs >= MIN_VALID_WALL_MS && wallMs - lastActiveWallMs > offMs()) {
            resetLocked();
            lastActiveWallMs = wallMs;
        }
        if (odoKm > 0 && odoKm < 1000000) {
            odo = odoKm;
            if (closeOdo < 0 || closeOdo > odo) closeOdo = odo;
        }
        long dt = elapsedMs - lastHevMs;
        if (engine && lastHevMs > 0 && dt > 0 && dt <= MAX_SPEED_DT_MS) engineMs += dt;
        lastHevMs = elapsedMs;
    }

    synchronized String log() {
        StringBuilder s = new StringBuilder(String.format(Locale.US, "보인 값 " + getDriveFuelFormatted() + ", 합계 %.2fkm %.3fL(서서 %.3fL), 지금 구간 %.2fkm, 주행거리 %.1f(구간 시작 %.1f)\n", totalDistKm, totalFuelL, idleFuelL, segDistKm, odo, closeOdo));
        for (String l : log) s.append(l).append('\n');
        return s.toString();
    }

    /** TERM_AVG_FCI_INDEX (slot) and TERM_AVG_FCI (km/L x10) from the hybrid service. */
    synchronized void onHevSegmentSample(int slot, int termFci, long wallMs) {
        if (slot < 0 || slot >= 255) return;
        if (!hasBaselineSlot) {
            lastSlot = slot;
            hasBaselineSlot = true;
            return;
        }
        if (slot == lastSlot) return;
        // a segment closed: its economy is the new TERM_AVG_FCI
        double speedKm = segDistKm, odoKm = closeOdo >= 0 ? odo - closeOdo : -1;
        if (odoKm >= 0 && odoKm <= 10) segDistKm = odoKm; // 주행거리는 0.1km 단위지만 이어 더하면 오차가 쌓이지 않는다
        log.add(String.format(Locale.US, "%tT 번호 %d 연비 %d 속도로 %.2fkm 주행거리로 %.1fkm 엔진 %d초", wallMs, slot, termFci, speedKm, odoKm, engineMs / 1000));
        if (log.size() > 60) log.removeFirst();
        long engine = engineMs;
        engineMs = 0;
        // 999는 끝까지 찬 값: 거의 전기로만 달린 구간이라 거리만 는다
        if (termFci > 0 && termFci <= 999 && segDistKm >= MIN_SEG_DIST_KM) {
            double kmPerL = termFci / 10.0;
            totalDistKm += segDistKm;
            totalFuelL += segDistKm / kmPerL;
            totalEngineMs += engine;
            segmentCount++;
        } else if (segDistKm < MIN_SEG_DIST_KM) {
            totalDistKm += segDistKm;
            totalFuelL += engine * IDLE_L_PER_MS;
            idleFuelL += engine * IDLE_L_PER_MS;
        }
        segDistKm = 0;
        if (odo >= 0) closeOdo = odo;
        lastSlot = slot;
        if (wasActive && wallMs >= MIN_VALID_WALL_MS) {
            lastActiveWallMs = wallMs;
        }
        saveLocked(wallMs);
    }

    synchronized String getDriveFuelFormatted() {
        if (totalDistKm < MIN_SEG_DIST_KM || totalFuelL <= 0) return "--";
        double km = totalDistKm, l = totalFuelL;
        if (totalEngineMs > 0) {
            double seg = segDistKm, byOdo = odo - closeOdo;
            if (closeOdo >= 0 && byOdo >= 0 && byOdo <= 10) seg = Math.max(byOdo, Math.min(seg, byOdo + 0.1)); // 주행거리는 0.1km씩 는다
            km += seg;
            l += seg < MIN_SEG_DIST_KM ? engineMs * IDLE_L_PER_MS : (totalFuelL - idleFuelL) * engineMs / totalEngineMs;
        }
        double v = Math.min(km / l, 99.9);
        return String.format(Locale.US, "%.1f", v);
    }

    synchronized void flush() {
        saveLocked(System.currentTimeMillis());
    }

    private void resetLocked() {
        totalDistKm = 0;
        totalFuelL = idleFuelL = 0;
        segDistKm = 0;
        if (odo >= 0) closeOdo = odo;
        log.clear();
        engineMs = totalEngineMs = 0;
        segmentCount = 0;
        hasBaselineSlot = false;
        lastSlot = -1;
    }

    private synchronized void load(long wallMs) {
        if (stateFile == null || !stateFile.isFile()) return;
        Properties p = new Properties();
        FileInputStream in = null;
        try {
            in = new FileInputStream(stateFile);
            p.load(in);
            totalDistKm = parseDouble(p.getProperty("totalDistKm"), 0);
            totalFuelL = parseDouble(p.getProperty("totalFuelL"), 0);
            idleFuelL = Math.max(0, Math.min(totalFuelL, parseDouble(p.getProperty("idleFuelL"), 0)));
            odo = parseDouble(p.getProperty("odo"), -1);
            closeOdo = parseDouble(p.getProperty("closeOdo"), -1);
            knowsReady = "1".equals(p.getProperty("knowsReady"));
            engineMs = Math.max(0, parseLong(p.getProperty("engineMs"), 0));
            totalEngineMs = Math.max(0, parseLong(p.getProperty("totalEngineMs"), 0));
            segmentCount = (int) parseLong(p.getProperty("segmentCount"), 0);
            lastActiveWallMs = parseLong(p.getProperty("lastActiveWallMs"), 0);
        } catch (IOException e) {
            resetLocked();
            return;
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) { }
            }
        }
        if (totalDistKm < 0 || totalFuelL < 0 || Double.isNaN(totalDistKm) || Double.isNaN(totalFuelL)) {
            resetLocked();
        }
        if (wallMs >= MIN_VALID_WALL_MS && lastActiveWallMs >= MIN_VALID_WALL_MS
                && wallMs - lastActiveWallMs > offMs()) {
            resetLocked();
            lastActiveWallMs = 0;
            saveLocked(wallMs);
        }
    }

    private void saveLocked(long wallMs) {
        if (stateFile == null || tmpFile == null) return;
        Properties p = new Properties();
        p.setProperty("totalDistKm", String.format(Locale.US, "%.6f", totalDistKm));
        p.setProperty("totalFuelL", String.format(Locale.US, "%.6f", totalFuelL));
        p.setProperty("idleFuelL", String.format(Locale.US, "%.6f", idleFuelL));
        p.setProperty("odo", String.format(Locale.US, "%.1f", odo));
        p.setProperty("closeOdo", String.format(Locale.US, "%.1f", closeOdo));
        p.setProperty("knowsReady", knowsReady ? "1" : "0");
        p.setProperty("engineMs", Long.toString(engineMs));
        p.setProperty("totalEngineMs", Long.toString(totalEngineMs));
        p.setProperty("segmentCount", Integer.toString(segmentCount));
        p.setProperty("lastActiveWallMs", Long.toString(lastActiveWallMs));
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmpFile);
            p.store(out, "Gen5WLauncher Drive Fuel Tracker");
            out.flush();
            out.getFD().sync();
            out.close();
            out = null;
            if (!tmpFile.renameTo(stateFile)) {
                if (stateFile.exists()) stateFile.delete();
                tmpFile.renameTo(stateFile);
            }
            lastSavedWallMs = wallMs;
        } catch (IOException ignored) {
        } finally {
            if (out != null) {
                try { out.close(); } catch (IOException ignored) { }
            }
        }
    }

    private static double parseDouble(String s, double def) {
        if (s == null) return def;
        try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static long parseLong(String s, long def) {
        if (s == null) return def;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return def; }
    }
}
