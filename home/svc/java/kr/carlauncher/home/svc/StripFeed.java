package kr.carlauncher.home.svc;

import android.os.SystemClock;
import java.util.Map;

/** 안드로이드 오토·카플레이 위의 띠에 필요한 것: 맨 앞 화면, 후방 카메라, 드라이브 모드, 단속 안내. 그 화면이 앞에 나오면 띠를 켠다. */
final class StripFeed {
    interface Car {
        String top();
        /** 1 켜짐, 0 꺼짐, 모르면 null. */
        Integer rear();
        Integer driveMode();
        void launch();
        /** 앱이 차 값을 마지막으로 달라고 한 때. */
        long asked();
    }

    private final Car car;
    private volatile String front = "";
    private volatile Integer rear, mode;
    private volatile long beat;
    private boolean here;
    private long triedAt;
    private int tries;

    StripFeed(Car car) { this.car = car; }

    static boolean projection(String top) { return top.startsWith("com.google.android.projection.sink/") || top.startsWith("com.daudio.app.dipo/"); }

    /** 다음에 볼 때까지 쉴 시간 ms를 돌려준다. */
    long tick(long now) {
        String top = car.top();
        boolean is = projection(top);
        rear = car.rear();
        mode = car.driveMode();
        front = is ? "projection" : "other";
        beat = is ? now : 0;
        if (is && !here) { tries = 0; triedAt = -10_000L; }
        here = is;
        if (is && tries < 2 && now - triedAt > 5_000L && now - car.asked() > 2_000L) {
            tries++;
            triedAt = now;
            car.launch();
        }
        WidgetLog.car((mode == null ? "모드 모름" : "모드 " + mode) + " 후방 " + rear + " " + top);
        return is ? 250L : 1_000L;
    }

    void put(Map<String, String> out) {
        if (front.isEmpty()) return;
        out.put("front", front);
        Integer r = rear, m = mode; // 앱은 빠진 값을 앞의 값으로 두므로 모를 때도 -1로 알린다
        out.put("rear", r == null ? "-1" : String.valueOf(r));
        out.put("drive_mode", m == null ? "-1" : String.valueOf(m));
        out.put("strip.beat", String.valueOf(beat / 500)); // 앱은 이것이 바뀌는 동안에만 띠를 보인다
        WidgetLog.camera(out, SystemClock.elapsedRealtime());
    }
}
