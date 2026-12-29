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
 * to the drive totals. A drive ends after an hour with the car off.
 * Restored from the build made in Antigravity (2026-12-02); state survives service restarts.
 */
final class DriveFuelTracker {
    private static final long MAX_SPEED_DT_MS = 15000L;
    private static final double MIN_SEG_DIST_KM = 0.05;
    private static final long MIN_VALID_WALL_MS = 1577836800000L; // 2020-01-01: clock is set
    private static final long RESET_OFF_MS = 3600000L;
    private static final long SAVE_ACTIVE_INTERVAL_MS = 30000L;

    private final File stateFile;
    private final File tmpFile;
    private double totalDistKm;
    private double totalFuelL;
    /** 우리 앱 추가: 설치한 뒤 모든 주행의 합. 주행이 바뀌어도 지우지 않는다. */
    private double allDistKm, allFuelL;
    /** 계기판 누적 정보에서 이어받았는지. */
    private boolean seeded;
    /** 2026-12-29 계기판: 주행거리 73389.5km일 때 누적 63602km, 18.8km/L. */
    private static final double SEED_ODO = 73389.5, SEED_KM = 63602, SEED_KMPL = 18.8;
    private double segDistKm;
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
        boolean active = evReady || (speedOk && speedKmh > 0.5f);
        if (active) {
            if (wallMs >= MIN_VALID_WALL_MS) {
                if (lastActiveWallMs >= MIN_VALID_WALL_MS && wallMs - lastActiveWallMs > RESET_OFF_MS) {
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

    /** TERM_AVG_FCI_INDEX (slot) and TERM_AVG_FCI (km/L x10) from the hybrid service. */
    synchronized void onHevSegmentSample(int slot, int termFci, long wallMs) {
        if (slot < 0 || slot >= 255) return;
        if (!hasBaselineSlot) {
            lastSlot = slot;
            hasBaselineSlot = true;
            segDistKm = 0;
            return;
        }
        if (slot == lastSlot) return;
        // a segment closed: its economy is the new TERM_AVG_FCI
        if (termFci > 0 && termFci < 999 && segDistKm >= MIN_SEG_DIST_KM) {
            double kmPerL = termFci / 10.0;
            totalDistKm += segDistKm;
            totalFuelL += segDistKm / kmPerL;
            allDistKm += segDistKm;
            allFuelL += segDistKm / kmPerL;
            segmentCount++;
        }
        segDistKm = 0;
        lastSlot = slot;
        if (wasActive && wallMs >= MIN_VALID_WALL_MS) {
            lastActiveWallMs = wallMs;
        }
        saveLocked(wallMs);
    }

    synchronized String getDriveFuelFormatted() {
        if (totalDistKm < MIN_SEG_DIST_KM || totalFuelL <= 0) return "--";
        double v = Math.min(totalDistKm / totalFuelL, 99.9);
        return String.format(Locale.US, "%.1f", v);
    }

    /** 총 누적을 계기판 값에서 한 번만 이어받는다. 다른 차이거나 너무 늦게 깔면 앱이 쌓은 값만 쓴다. */
    synchronized void startFromCluster(double odoKm) {
        if (seeded || odoKm < SEED_ODO || odoKm > SEED_ODO + 2000) return;
        allDistKm = SEED_KM + odoKm - SEED_ODO;
        allFuelL = allDistKm / SEED_KMPL;
        seeded = true;
        saveLocked(System.currentTimeMillis());
    }

    synchronized String getAllFuelFormatted() {
        if (allDistKm < MIN_SEG_DIST_KM || allFuelL <= 0) return "--";
        return String.format(Locale.US, "%.1f", Math.min(allDistKm / allFuelL, 99.9));
    }

    synchronized void flush() {
        saveLocked(System.currentTimeMillis());
    }

    private void resetLocked() {
        totalDistKm = 0;
        totalFuelL = 0;
        segDistKm = 0;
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
            allDistKm = parseDouble(p.getProperty("allDistKm"), totalDistKm); // 1.4까지는 없던 값: 지금 주행부터 쌓는다
            allFuelL = parseDouble(p.getProperty("allFuelL"), totalFuelL);
            seeded = "1".equals(p.getProperty("seeded"));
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
        if (!(allDistKm >= 0) || !(allFuelL >= 0) || Double.isInfinite(allDistKm) || Double.isInfinite(allFuelL)) {
            allDistKm = allFuelL = 0;
            seeded = false;
        }
        if (wallMs >= MIN_VALID_WALL_MS && lastActiveWallMs >= MIN_VALID_WALL_MS
                && wallMs - lastActiveWallMs > RESET_OFF_MS) {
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
        p.setProperty("allDistKm", String.format(Locale.US, "%.6f", allDistKm));
        p.setProperty("allFuelL", String.format(Locale.US, "%.6f", allFuelL));
        p.setProperty("seeded", seeded ? "1" : "0");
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
