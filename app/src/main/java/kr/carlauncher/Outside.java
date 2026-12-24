package kr.carlauncher;

/** 바깥 온도. 차는 섭씨와 화씨 중 쓰는 쪽만 채우고 나머지는 0으로 둬 -40도로 온다. */
final class Outside {
    /** @return 섭씨. 아직 모르면 NaN. 상태 255(-1)는 그 값이 유효하지 않다는 뜻이다 */
    static float celsius(Float c, Integer stateC, Float f, Integer stateF) {
        if (good(c, stateC, 65)) return c;
        if (good(f, stateF, 149)) return (f - 32) * 5 / 9;
        return Float.NaN;
    }

    /** -40은 섭씨·화씨가 같은 온도이면서 '아직 값 없음'이기도 하다. 우리나라에서는 나올 수 없어 모르는 것으로 본다. */
    private static boolean good(Float t, Integer state, float most) {
        return t != null && (state == null || (state != 255 && state != -1)) && t > -39.5f && t <= most;
    }

    private Outside() { }
}
