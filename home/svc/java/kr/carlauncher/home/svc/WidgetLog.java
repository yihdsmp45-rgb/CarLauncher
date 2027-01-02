package kr.carlauncher.home.svc;

import android.os.SystemClock;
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
        if (s.length() == 0) return;
        String v = s.toString();
        camera(call, v);
        if (call.equals("updateNaviWarnDist")) v = v.contains("=65535") ? " 끝" : " 시작"; // 10 m마다 오므로 처음과 끝만 적는다
        put(navi, call, call + v);
    }

    private static final long KEPT_MS = 180_000L; // 신호 대기로 거리가 그대로일 때도 남아 있게
    private static volatile int limit, type, dist = -1, average;
    private static volatile long distAt, averageAt, quietUntil;

    /** logcat을 새로 열면 지난 줄이 쏟아진다. 그동안의 단속 안내는 쓰지 않는다. */
    static void opened() { quietUntil = SystemClock.elapsedRealtime() + 2_000L; }

    /** 단속 안내. 거리는 끝나면 65535가 온다. 종류 9는 단속이 아닌 그 길의 제한속도(01-02 실차). */
    private static void camera(String call, String v) {
        long now = SystemClock.elapsedRealtime();
        if (now < quietUntil) return;
        if (call.equals("updateTBTTrapInfo")) { limit = number(v, "speedLimit"); type = number(v, "speedInfoType"); }
        else if (call.equals("updateNaviWarnDist")) {
            int over = number(v, "warnDistOverDec"), under = number(v, "warnDistUnderDec"), scale = number(v, "warnDistScale");
            dist = over < 0 || over >= 65535 ? -1 : scale == 0 ? over : scale == 1 && under >= 0 && under < 10 ? over * 1000 + under * 100 : -1;
            distAt = now;
        } else if (v.contains("rangeAvgSpeed")) { average = number(v, "rangeAvgSpeed"); averageAt = now; }
    }

    private static int number(String v, String key) {
        int i = v.indexOf(' ' + key + '=');
        if (i < 0) return -1;
        int from = i + key.length() + 2, to = v.indexOf(' ', from);
        try { return Integer.parseInt(v.substring(from, to < 0 ? v.length() : to)); } catch (NumberFormatException e) { return -1; }
    }

    static void camera(Map<String, String> out, long now) {
        boolean near = dist >= 0 && now - distAt < KEPT_MS, section = average > 0 && average < 250 && now - averageAt < KEPT_MS;
        boolean on = limit > 0 && limit <= 200 && (section || near && type != 9);
        out.put("cam.limit", on ? String.valueOf(limit) : "0");
        out.put("cam.dist", on && near ? String.valueOf(dist) : "-1");
        out.put("cam.avg", on && section ? String.valueOf(average) : "-1");
    }

    static void mode(String fields) { put(cars, "mode", "드라이브 모드 칸: " + fields); }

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
