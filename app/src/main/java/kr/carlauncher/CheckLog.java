package kr.carlauncher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 자동 점검에서 모은 글. QR에 담아야 해서 바뀐 것만, 정해진 양까지만 적는다. 한 스레드에서만 쓴다. */
final class CheckLog {
    static final int SAMPLES = 120, EVENTS_EACH = 12, OLD = 12000;

    private final StringBuilder steps = new StringBuilder();
    private final Map<String, String> last = new HashMap<>();
    private String old = ""; // 앱이 다시 켜지기 전의 주행 기록
    private final List<String> samples = new ArrayList<>(), events = new ArrayList<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();
    private int stride = 1, seen;

    void clearSteps() {
        steps.setLength(0);
        last.clear();
    }

    /** 처음에는 모든 값, 다음부터는 앞 단계와 달라진 값만. */
    void step(String name, Map<String, String> values) {
        steps.append("## ").append(name).append('\n');
        for (Map.Entry<String, String> e : values.entrySet())
            if (!e.getValue().equals(last.put(e.getKey(), e.getValue()))) steps.append(e.getKey()).append('=').append(e.getValue()).append('\n');
    }

    void note(String line) { steps.append(line).append('\n'); }

    void startDrive(boolean resume) {
        old = resume ? drive() : "";
        if (old.length() > OLD) old = old.substring(0, OLD);
        if (old.length() > 0) old += "(앱이 다시 켜짐)\n";
        samples.clear();
        events.clear();
        counts.clear();
        stride = 1;
        seen = 0;
    }

    /** 일정한 간격으로 부른다. 오래 달리면 간격을 두 배로 벌려 처음부터 끝까지 고르게 남긴다. */
    void sample(String line) {
        if (seen++ % stride != 0) return;
        samples.add(line);
        if (samples.size() < SAMPLES) return;
        for (int i = samples.size() - 1; i > 0; i -= 2) samples.remove(i);
        stride *= 2;
    }

    void change(int second, String key, String value) {
        Integer n = counts.get(key);
        n = n == null ? 1 : n + 1;
        counts.put(key, n);
        if (n <= EVENTS_EACH) events.add(second + " " + key + "=" + value);
    }

    String steps() { return steps.toString(); }

    String drive() {
        StringBuilder s = new StringBuilder(old);
        for (String line : samples) s.append(line).append('\n');
        for (String line : events) s.append(line).append('\n');
        for (Map.Entry<String, Integer> e : counts.entrySet())
            if (e.getValue() > EVENTS_EACH) s.append(e.getKey()).append(" 모두 ").append(e.getValue()).append("번\n");
        return s.toString();
    }

    void restore(String steps, String drive) {
        clearSteps();
        this.steps.append(steps);
        startDrive(false);
        old = drive;
    }
}
