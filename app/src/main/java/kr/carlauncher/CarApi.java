package kr.carlauncher;

import android.content.Context;
import android.os.IBinder;
import android.os.SystemClock;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * 순정 클래스·서비스를 이름으로 찾아 값을 읽는다. 차마다 있는 것이 달라 컴파일 때 묶지 않고, 없거나 막히면 이유를 남긴다.
 * 한 스레드(CarData의 작업 스레드)에서만 부른다.
 */
final class CarApi {
    static final String HSCAN = "hscan", SYSTEM = "system", USM = "usm", BCM = "bcm", MICOM = "micom", VEHICLE = "vehicle",
            PGS = "pgs", TMU = "tmu", MODE = "mode";
    /** 이름, 클래스, 서비스 이름(null이면 Context를 넣어 만드는 클래스). */
    private static final String[][] TARGETS = {
        {HSCAN, "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService", "tm_hscan_service"},
        {SYSTEM, "com.hkmc.micom.ISystemService", "com.hkmc.micom.system"},
        {USM, "com.hkmc.usm.IUSMService", "com.hkmc.micom.usm"},
        {BCM, "com.hkmc.bcm.BCMManager", null},
        {MICOM, "com.hkmc.micom.VehicleInfoManager", null},
        {VEHICLE, "com.hkmc.VehicleInfoManager", null},
        {PGS, "com.hkmc.pgs.PgsManager", null},
        {TMU, "com.hkmc.tmu.TMUManager", null},
        {MODE, "com.hkmc.mode.ModeManager", null},
    };
    private static final long RETRY_MS = 5000;

    /** 읽은 결과. value가 null이면 error에 이유가 있다. */
    static final class Reading {
        final Object value;
        final String error;

        Reading(Object value, String error) {
            this.value = value;
            this.error = value == null && error == null ? "값 없음" : error;
        }

        Float number() { return value instanceof Number ? Float.valueOf(((Number) value).floatValue()) : null; }
        Integer whole() { return value instanceof Integer ? (Integer) value : null; }

        /** 켜짐/꺼짐. 숫자는 0과 1만 인정한다. */
        Boolean flag() {
            if (value instanceof Boolean) return (Boolean) value;
            if (value instanceof Number) {
                float f = ((Number) value).floatValue();
                if (f == 0 || f == 1) return f == 1;
            }
            return null;
        }

        @Override public String toString() { return value != null ? String.valueOf(value) : error; }
    }

    private static final class Target {
        Class<?> type;
        Object object;
        IBinder binder;
        String error;
        long triedAt;
    }

    private final Context context;
    private final Map<String, Target> targets = new HashMap<>();
    private final Map<String, Method> methods = new HashMap<>();
    private ClassLoader extra;

    CarApi(Context context) { this.context = context.getApplicationContext(); }

    static String[] names() {
        String[] names = new String[TARGETS.length];
        for (int i = 0; i < names.length; i++) names[i] = TARGETS[i][0];
        return names;
    }

    /** 부를 수 있는 메서드가 적힌 클래스. 이 차에 없으면 null. */
    Class<?> type(String name) {
        Target t = target(name);
        return t.object == null ? null : t.type;
    }

    boolean has(String name) { return target(name).object != null; }

    Reading read(String name, String method) { return call(name, method, new Class<?>[0]); }

    Reading call(String name, String method, Class<?>[] types, Object... args) {
        Target t = target(name);
        if (t.object == null) return new Reading(null, t.error);
        try {
            String key = name + "." + method;
            Method m = methods.get(key);
            if (m == null) {
                m = t.type.getMethod(method, types);
                m.setAccessible(true);
                methods.put(key, m);
            }
            return new Reading(m.invoke(t.object, args), null);
        } catch (Throwable e) {
            return new Reading(null, reason(e));
        }
    }

    private Target target(String name) {
        Target t = targets.get(name);
        long now = SystemClock.elapsedRealtime();
        if (t != null) {
            boolean dead = t.binder != null && !t.binder.isBinderAlive();
            if (!dead && (t.object != null || now - t.triedAt < RETRY_MS)) return t;
        }
        t = new Target();
        t.triedAt = now;
        targets.put(name, t);
        for (String[] d : TARGETS) if (d[0].equals(name)) connect(t, d[1], d[2]);
        return t;
    }

    private void connect(Target t, String className, String service) {
        try {
            t.type = load(className);
            if (service != null) {
                t.binder = Services.find(service);
                if (t.binder == null) t.error = "서비스 없음";
                else t.object = load(className + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, t.binder);
            } else {
                try {
                    t.object = t.type.getConstructor(Context.class).newInstance(context);
                } catch (NoSuchMethodException e) {
                    t.object = t.type.getMethod("getInstance", Context.class).invoke(null, context);
                }
            }
        } catch (Throwable e) {
            t.error = reason(e);
        }
        if (t.object == null && t.error == null) t.error = "연결 안 됨";
    }

    /** 앱에 보이지 않는 순정 라이브러리는 파일에서 직접 찾는다. */
    private Class<?> load(String name) throws ClassNotFoundException {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            if (extra == null) {
                StringBuilder path = new StringBuilder();
                for (File f : CarNames.jars()) path.append(path.length() == 0 ? "" : ":").append(f.getPath());
                extra = open(context, path.toString());
            }
            return Class.forName(name, true, extra);
        }
    }

    /** 순정 라이브러리 파일을 연다. 4.4는 미리 변환된 파일(odex)이 없으면 쓸 폴더를 줘야 열린다. */
    static ClassLoader open(Context context, String path) {
        return new dalvik.system.DexClassLoader(path, context.getDir("dex", Context.MODE_PRIVATE).getPath(), null, CarApi.class.getClassLoader());
    }

    static String reason(Throwable e) {
        while (e instanceof InvocationTargetException && e.getCause() != null) e = e.getCause();
        if (e instanceof ClassNotFoundException || e instanceof NoClassDefFoundError) return "기능 없음";
        if (e instanceof NoSuchMethodException) return "항목 없음";
        if (e instanceof SecurityException) return "권한 막힘";
        return "오류 " + e.getClass().getSimpleName();
    }
}
