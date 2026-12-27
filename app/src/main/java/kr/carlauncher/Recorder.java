package kr.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** 기어·변속·홀드·브레이크와 관련된 읽기 항목을 찾아 값이 어떻게 바뀌는지 적어 둔다. */
final class Recorder {
    private static final Pattern READS = Pattern.compile("^(get|is|has)[A-Z_].*");
    private static final Pattern WORDS = Pattern.compile("(?i:gear|shift|trans(m|_)|hold|epb|park|brake|brk)|TCU|Tcu|AVH|Avh");
    /** 읽기처럼 보여도 차에 무엇을 시키거나 관계없는 것. */
    private static final Pattern SKIP = Pattern.compile("(?i)request|set[A-Z]|threshold|parking_?(guid|assist|line)|transaction");
    private static final int LONGEST = 40;
    private static final long SAVE_MS = 10000;

    static final class Item {
        final String target, method;
        String value = "";
        String history = ""; // 0→1→0
        int changes;

        Item(String target, String method) {
            this.target = target;
            this.method = method;
        }
    }

    volatile boolean recording;
    volatile boolean watching; // 점검 화면이 보이는 동안
    /** 화면이 읽는 복사본. 값이 바뀐 항목이 먼저. */
    volatile List<Item> items = Collections.emptyList();

    interface Change { void on(String item, String value); }

    /** 기록 중에 바뀐 값을 바로 넘겨받는다. */
    Change onChange;

    private final CarApi api;
    private final SharedPreferences saved;
    private final TreeMap<String, Item> found = new TreeMap<>();
    private long foundAt = -1, savedAt;
    private boolean dirty;

    Recorder(Context context, CarApi api) {
        this.api = api;
        saved = context.getSharedPreferences("record", Context.MODE_PRIVATE);
    }

    /** 작업 스레드에서만. */
    void clear() {
        saved.edit().clear().apply();
        for (Item i : found.values()) {
            i.history = i.value;
            i.changes = 0;
        }
        publish();
    }

    void poll() {
        if (!recording && !watching) {
            if (dirty) save();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (foundAt < 0 || now - foundAt > 30000) { // 늦게 켜지는 서비스가 있어 가끔 다시 찾는다
            foundAt = now;
            find();
        }
        for (Item i : found.values()) {
            String next = api.read(i.target, i.method).toString();
            if (next.equals(i.value)) continue;
            boolean first = i.value.length() == 0;
            i.value = next;
            if (first && (i.history.length() == 0 || i.history.endsWith("→" + next) || i.history.equals(next))) {
                if (i.history.length() == 0) i.history = next;
                continue;
            }
            i.history += "→" + next;
            while (i.history.length() > LONGEST && i.history.indexOf('→') >= 0) i.history = i.history.substring(i.history.indexOf('→') + 1);
            i.changes++;
            if (recording && onChange != null) onChange.on(i.target + "." + i.method, next);
            dirty = true;
        }
        publish();
        if (dirty && now - savedAt > SAVE_MS) save();
    }

    private void find() {
        for (String target : CarApi.names()) {
            Class<?> type = api.type(target);
            if (type == null) continue;
            for (Method m : type.getMethods()) {
                Class<?> r = m.getReturnType();
                String key = target + "." + m.getName();
                // 돌려주는 값이 없는 get…은 차에 요청을 보내는 것이라 부르지 않는다
                if (m.getParameterTypes().length > 0 || !r.isPrimitive() || r == void.class || Modifier.isStatic(m.getModifiers())
                        || found.containsKey(key) || !READS.matcher(m.getName()).matches()
                        || !WORDS.matcher(m.getName()).find() || SKIP.matcher(m.getName()).find()) continue;
                Item i = new Item(target, m.getName());
                String[] old = saved.getString(key, "").split("\\|", 2);
                if (old.length == 2) {
                    i.changes = Integer.parseInt(old[0]);
                    i.history = old[1];
                }
                found.put(key, i);
            }
        }
    }

    private void publish() {
        List<Item> copy = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) for (Item i : found.values()) {
            if ((i.changes > 0) != (pass == 0)) continue;
            Item c = new Item(i.target, i.method);
            c.value = i.value;
            c.history = i.history;
            c.changes = i.changes;
            copy.add(c);
        }
        items = copy;
    }

    /** 시동을 꺼도 남게 바뀐 항목만 저장한다. */
    private void save() {
        dirty = false;
        savedAt = SystemClock.elapsedRealtime();
        SharedPreferences.Editor e = saved.edit();
        for (Item i : found.values()) if (i.changes > 0) e.putString(i.target + "." + i.method, i.changes + "|" + i.history);
        e.apply();
    }
}
