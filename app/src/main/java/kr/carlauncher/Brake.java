package kr.carlauncher;

/** 주차 브레이크. 우리 차에서 걸렸을 때 1이 오는 것만 확인했다(12-26). 풀렸을 때 값을 볼 때까지 '풀림'은 짐작하지 않는다. */
final class Brake {
    /** @return 걸림이면 true, 모르면 null. 달리는데 걸림으로 오면 늘 1만 주는 값일 수 있어 믿지 않는다 */
    static Boolean of(Integer value, int kmh) { return value != null && value == 1 && kmh <= 5 ? Boolean.TRUE : null; }

    private Brake() { }
}
