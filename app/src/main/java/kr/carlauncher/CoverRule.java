package kr.carlauncher;

/**
 * 앨범 표지가 지금 곡의 것인지 정한다. 차는 표지 파일을 곡 이름과 따로 만들고 어느 곡의 것인지 알려 주지 않는다.
 * 보통은 곡 이름이 바뀐 뒤 표지가 오지만, 표지가 먼저 올 때도 있다.
 */
final class CoverRule {
    private static final long EARLY_MS = 3000, SETTLED_MS = 10000;

    private String title, file;
    private long titleAt, coverAt;
    private int covers; // 지금 곡 이름이 된 뒤로 받은 서로 다른 표지 수
    private boolean early;

    /** 곡 이름이 바뀌었으면 받아 둔 표지를 버려야 하는지. 표지 확인보다 먼저 부른다. */
    boolean dropFor(String next, long now) {
        if (next == null || next.equals(title)) return false;
        boolean keep = early && now - coverAt < EARLY_MS;
        title = next;
        titleAt = now;
        covers = keep ? 1 : 0;
        early = false;
        return !keep;
    }

    /** 새 표지를 받았다. 차는 같은 곡의 표지를 같은 이름으로 다시 받기도 한다. */
    void loaded(String name, long now) {
        if (name.equals(file) && covers > 0) return;
        file = name;
        coverAt = now;
        // 이 곡의 표지를 이미 받았거나 곡이 시작된 지 한참이면 다음 곡의 표지가 먼저 온 것일 수 있다
        early = ++covers > 1 || now - titleAt > SETTLED_MS;
    }
}
