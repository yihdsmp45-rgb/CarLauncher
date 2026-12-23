package kr.carlauncher;

/** 지금 재생 중인 곡. 모르는 값은 null 또는 0이다. */
final class NowPlaying {
    String source;
    String title;
    String artist;
    boolean playing;
    long positionMs;
    long durationMs;
}
