package kr.carlauncher.home.svc;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 점검 기록용. 안드로이드 오토 위 위젯을 만들기 전에 이 차에서 값이 나오는지 본다: 드라이브 모드, 맨 앞 화면, 후방 카메라, 순정 내비의 단속 안내.
 * 내비 글에서는 아래 숫자만 꺼내고 나머지는 남기지 않는다(길 이름이나 위치가 섞일 수 있다).
 */
final class WidgetLog {
    private static final int KEEP = 150;
    private static final Pattern CALL = Pattern.compile("NaviCluster\\.(\\w+)\\(");
    private static final Pattern NUMBER = Pattern.compile("\\b(speedInfoType|speedLimit|warnDistOverDec|warnDistUnderDec|warnDistScale|rangeAvgSpeed) ?[:=] ?(-?\\d+)");
    private static final ArrayDeque<String> cars = new ArrayDeque<String>(), navi = new ArrayDeque<String>();
    private static final Map<String, Integer> calls = new TreeMap<String, Integer>();
    private static final Map<String, String> last = new TreeMap<String, String>();

    static void car(String now) { put(cars, "car", now); }

    /** logcat의 ClusterService 한 줄. */
    static void cluster(String line) {
        Matcher m = CALL.matcher(line);
        if (!m.find()) return;
        String call = m.group(1);
        synchronized (calls) {
            Integer n = calls.get(call);
            if (n == null && calls.size() >= 100) return;
            calls.put(call, n == null ? 1 : n + 1);
        }
        StringBuilder s = new StringBuilder();
        for (m = NUMBER.matcher(line); m.find(); ) s.append(' ').append(m.group(1)).append('=').append(m.group(2));
        if (s.length() > 0) put(navi, call, call + s);
    }

    private static void put(ArrayDeque<String> to, String key, String v) {
        synchronized (to) {
            synchronized (last) { if (v.equals(last.put(key, v))) return; }
            to.add(String.format(Locale.US, "%tT ", System.currentTimeMillis()) + v);
            if (to.size() > KEEP) to.removeFirst();
        }
    }

    static String text() {
        StringBuilder s = new StringBuilder("\n[위젯 준비] 드라이브 모드, 후방 카메라, 맨 앞 화면\n");
        synchronized (cars) { for (String l : cars) s.append(l).append('\n'); }
        s.append("\n[순정 내비 단속 안내]\n");
        synchronized (calls) { s.append(calls).append('\n'); }
        synchronized (navi) { for (String l : navi) s.append(l).append('\n'); }
        return s.toString();
    }

    private WidgetLog() { }
}
