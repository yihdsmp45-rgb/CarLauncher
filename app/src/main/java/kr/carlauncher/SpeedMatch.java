package kr.carlauncher;

/**
 * 차가 주는 속도 값 가운데 진짜 km/h를 GPS와 견줘 찾는다. 같은 이름의 값도 차에 따라 두 배로 오거나 늘 0이어서,
 * 속도가 10km/h 넘게 달라지는 동안 계속 맞은 값만 쓴다. 정한 뒤에도 계속 견줘 어긋나면 다시 찾는다.
 */
final class SpeedMatch {
    private static final float[] FACTORS = {1f, .5f};
    private static final int NEEDED = 8, WRONG = 10;
    private static final float MIN_KMH = 20, SPREAD = 10, STEADY = 3;

    int source = -1;
    float factor = 1;

    private final int[][] hits;
    private final float[][] low, high;
    private float lastGps = -1;
    private int wrong;

    SpeedMatch(int sources) {
        hits = new int[sources][FACTORS.length];
        low = new float[sources][FACTORS.length];
        high = new float[sources][FACTORS.length];
    }

    /** GPS 속도가 새로 올 때마다 한 번. 고른 값이 바뀌면 true. */
    boolean learn(float gps, Float[] raw) {
        boolean steady = lastGps >= 0 && Math.abs(gps - lastGps) <= STEADY; // 급가속·급감속은 GPS가 늦어 견주지 않는다
        lastGps = gps;
        if (!steady || gps < MIN_KMH) return false;
        if (source >= 0) {
            if (raw[source] == null) return false;
            wrong = near(raw[source] * factor, gps) ? 0 : wrong + 1;
            if (wrong < WRONG) return false;
            source = -1;
            wrong = 0;
            for (int[] h : hits) java.util.Arrays.fill(h, 0);
            return true;
        }
        for (int i = 0; i < raw.length; i++) for (int f = 0; f < FACTORS.length; f++) {
            if (raw[i] == null || !near(raw[i] * FACTORS[f], gps)) {
                hits[i][f] = 0;
                continue;
            }
            low[i][f] = hits[i][f] == 0 ? gps : Math.min(low[i][f], gps);
            high[i][f] = hits[i][f] == 0 ? gps : Math.max(high[i][f], gps);
            if (++hits[i][f] >= NEEDED && high[i][f] - low[i][f] >= SPREAD) {
                source = i;
                factor = FACTORS[f];
                return true;
            }
        }
        return false;
    }

    private static boolean near(float value, float gps) { return Math.abs(value - gps) <= Math.max(3, gps * .1f); }
}
