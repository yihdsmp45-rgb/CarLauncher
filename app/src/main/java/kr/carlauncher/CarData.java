package kr.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 차에서 읽은 값을 모은다. 읽기는 모두 작업 스레드 하나에서 하고 화면은 마지막 값만 본다. */
final class CarData {
    private static final long FAST_MS = 400, SLOW_MS = 3000, SAMPLE_MS = 2000, KEEP_MS = 10000;
    private static final int LONGEST_DRIVE = 3600; // 초. 끝내기를 잊어도 이만큼만 기록한다
    private static final Class<?>[] BYTE = {byte.class};
    /** 속도로 볼 수 있는 값들과, GPS와 견주기 전에 쓸 배율. */
    static final String[] SPEED_NAMES = {"통신", "차량 정보 1", "차량 정보 2", "차체", "텔레매틱스"};
    private static final float[] SPEED_GUESS = {1, 1, 1, .5f, 1};

    private static CarData instance;

    static synchronized CarData get(Context context) {
        if (instance == null) instance = new CarData(context.getApplicationContext());
        return instance;
    }

    final CarApi api;
    final Climate climate = new Climate();
    final CarSongs songs;
    final CarKeys keys;
    final Covers covers = new Covers();
    final Recorder recorder;
    final Speedometer gps;
    final Handler worker;
    /** 자동 점검 기록. 작업 스레드에서만 쓴다. */
    final CheckLog log = new CheckLog();
    volatile int driveSeconds;

    /** 점검 화면용: 읽은 그대로. */
    volatile CarApi.Reading[] speeds = new CarApi.Reading[0];
    volatile CarApi.Reading hscanFuel, tmuFuel, gearRaw, gearPark, gearNeutral, systemBrake, bcmBrake, driverSeat, passengerSeat, mode, battery12;
    volatile int fuel = -1;          // %, 모르면 -1
    volatile int battery = -1;       // 12V 배터리 %, 모르면 -1
    volatile char gear;              // P R N D, 모르면 0
    volatile Boolean parkingBrake;   // 모르면 null

    static volatile int micomGear = -1; // GearListener가 넣는다

    private final Context context;
    private final Handler screen = new Handler(Looper.getMainLooper());
    private final SharedPreferences saved, check;
    private long driveFrom, sampledAt, keptAt;
    private final SpeedMatch match = new SpeedMatch(SPEED_NAMES.length);
    private volatile String speedName = "";
    private volatile float carKmh = -1;
    private volatile boolean carSpeedSure;
    private int gpsFixes, users;
    private long slowAt;
    private boolean gearListening;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (users > 0) {
                fast();
                if (SystemClock.elapsedRealtime() - slowAt >= SLOW_MS || slowAt == 0) {
                    slowAt = SystemClock.elapsedRealtime();
                    slow();
                }
            }
            recorder.poll();
            if (recorder.recording) drive();
            if (users > 0 || recorder.recording) worker.postDelayed(this, FAST_MS);
        }
    };

    private CarData(Context context) {
        this.context = context;
        HandlerThread thread = new HandlerThread("car");
        thread.start();
        worker = new Handler(thread.getLooper());
        api = new CarApi(context);
        gps = new Speedometer(context);
        songs = new CarSongs(context);
        keys = new CarKeys(context, this);
        recorder = new Recorder(context, api);
        saved = context.getSharedPreferences("speed", Context.MODE_PRIVATE);
        int source = saved.getInt("source", -1);
        if (source >= 0 && source < SPEED_NAMES.length) {
            match.source = source;
            match.factor = saved.getFloat("factor", 1);
        }
        check = context.getSharedPreferences("check", Context.MODE_PRIVATE);
        log.restore(check.getString("steps", ""), check.getString("drive", ""));
        driveSeconds = check.getInt("seconds", 0);
        recorder.onChange = (item, value) -> log.change(second(), item, value);
        if (check.getBoolean("on", false)) screen.post(() -> record(true, true)); // 기록 중에 앱이 꺼졌다 켜진 경우
    }

    /** 화면이 보일 때 start, 가려질 때 stop. */
    void start() {
        gps.start();
        songs.start();
        worker.post(() -> { users++; slowAt = 0; wake(); });
    }

    void stop() {
        gps.stop();
        songs.stop();
        worker.post(() -> {
            if (--users > 0) return;
            climate.disconnect();
            carKmh = -1;
            gear = 0;
        });
    }

    /** 주행 기록 켜고 끄기. 다른 화면으로 가도 이어지게 화면 하나가 더 보이는 것처럼 센다. 화면 스레드에서만. */
    void record(boolean on) { record(on, false); }

    private void record(boolean on, boolean resume) {
        if (on == recorder.recording) return;
        if (on) {
            if (!resume) driveSeconds = 0;
            int before = driveSeconds;
            worker.post(() -> {
                log.startDrive(resume);
                driveFrom = SystemClock.elapsedRealtime() - before * 1000L;
                sampledAt = 0;
                keep(true);
                recorder.recording = true;
            });
            recorder.recording = true;
            start();
        } else {
            recorder.recording = false;
            stop();
            worker.post(() -> keep(false));
        }
    }

    private int second() { return (int) ((SystemClock.elapsedRealtime() - driveFrom) / 1000); }

    private void drive() {
        long now = SystemClock.elapsedRealtime();
        driveSeconds = second();
        if (now - sampledAt >= SAMPLE_MS) {
            sampledAt = now;
            StringBuilder s = new StringBuilder().append(driveSeconds).append(' ').append(gps.kmh());
            for (CarApi.Reading r : speeds) s.append(' ').append(brief(r));
            log.sample(s.append(' ').append(brief(gearRaw)).append(' ').append(micomGear).append(' ').append(brief(systemBrake)).toString());
        }
        if (now - keptAt >= KEEP_MS) keep(true);
        if (driveSeconds >= LONGEST_DRIVE) screen.post(() -> record(false));
    }

    private static String brief(CarApi.Reading r) { return r == null || r.value == null ? "-" : r.toString(); }

    private void keep(boolean on) {
        keptAt = SystemClock.elapsedRealtime();
        check.edit().putString("steps", log.steps()).putString("drive", log.drive()).putInt("seconds", driveSeconds).putBoolean("on", on).apply();
    }

    void clearSteps() {
        log.clearSteps();
        keep(recorder.recording);
    }

    /** 지금 값을 모두 새로 읽어 한 단계로 적는다. extra는 함께 남길 글, done은 화면 스레드에서. */
    void capture(String name, String extra, Runnable done) {
        worker.post(() -> {
            fast();
            slow();
            recorder.poll();
            Map<String, String> values = new LinkedHashMap<>();
            for (String[] row : Values.of(this)) values.put(row[0], row[1]);
            for (Recorder.Item i : recorder.items) values.put(i.target + "." + i.method, i.value);
            log.step(name, values);
            if (extra != null) log.note(extra);
            keep(recorder.recording);
            screen.post(done);
        });
    }

    interface Reported { void done(boolean usb, String why, List<String> pieces); }

    /** 모은 것을 USB에 저장하고 QR 글로도 만든다. 긴 이름 목록은 맨 뒤에 둬 앞의 QR만 있어도 나머지를 읽을 수 있다. */
    void report(String size, Reported done) {
        worker.post(() -> {
            java.util.Date now = new java.util.Date();
            StringBuilder s = new StringBuilder("차량 런처 점검 ").append(version()).append(" · ")
                    .append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(now))
                    .append(" · 안드로이드 ").append(Build.VERSION.RELEASE).append(" · ").append(size).append('\n');
            s.append("# 지금\n");
            for (String[] row : Values.of(this)) s.append(row[0]).append('=').append(row[1]).append('\n');
            s.append("# 주차 점검\n").append(log.steps());
            s.append("# 주행 ").append(driveSeconds).append("초 (초 GPS 통신 정보1 정보2 차체 텔레 기어 알림 브레이크)\n").append(log.drive());
            StringBuilder names = new StringBuilder("# 이름\n");
            if (CarNames.found != null) for (String n : CarNames.found) names.append(n).append('\n');
            Usb usb = Usb.save(context, new java.text.SimpleDateFormat("'check-'yyyyMMdd-HHmmss'.txt'", Locale.US).format(now), s.toString() + names);
            s.append("# USB ").append(usb.saved != null ? "저장 " + usb.saved : usb.why).append('\n');
            for (String m : Usb.mounts()) if (m.toLowerCase(Locale.US).contains("usb") || !Usb.roots(java.util.Collections.singletonList(m)).isEmpty()) s.append(m).append('\n');
            List<String> pieces = Pieces.of(s.toString() + names);
            screen.post(() -> done.done(usb.saved != null, usb.why, pieces));
        });
    }

    private String version() {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    void wake() {
        worker.removeCallbacks(tick);
        worker.post(tick);
    }

    /** km/h. 모르면 -1. GPS와 맞춰 본 차 속도, GPS, 아직 맞춰 보지 못한 차 속도 순서. */
    int kmh() {
        if (carSpeedSure && carKmh >= 0) return Math.round(carKmh);
        int g = gps.kmh();
        return g >= 0 ? g : carKmh >= 0 ? Math.round(carKmh) : -1;
    }

    /** 지금 보여 주는 속도가 GPS로 확인된 적 없는 값인지. */
    boolean guessing() { return !carSpeedSure && gps.kmh() < 0 && carKmh >= 0; }

    /** 점검 화면용: 지금 어느 속도를 보여 주는지. */
    String speedInUse() {
        if (carSpeedSure && carKmh >= 0) return speedName + " (GPS와 맞음)";
        return gps.kmh() >= 0 ? "GPS" : carKmh >= 0 ? "차 (GPS와 견주기 전)" : "없음";
    }

    /** 순정 재생기가 있는 차인지. 읽기가 막혀도 버튼은 될 수 있어 기능이 아예 없을 때만 아니라고 본다. */
    boolean hasStockPlayer() { return mode != null && !"기능 없음".equals(mode.error); }

    int modeNow() {
        Integer m = mode == null ? null : mode.whole();
        return m == null ? -1 : m;
    }

    private void fast() {
        CarApi.Reading[] s = {
            api.call(CarApi.HSCAN, "getCarSpeed", BYTE, (byte) 0),
            api.read(CarApi.MICOM, "getVehicleSpeed"),
            api.read(CarApi.VEHICLE, "getVehicleSpeed"),
            api.read(CarApi.BCM, "getSpeed_KMHUnit"),
            api.read(CarApi.TMU, "getCarSpeed"),
        };
        speeds = s;
        speed(s);
        listenGear();
        gearRaw = api.read(CarApi.HSCAN, "getGearPosition");
        gearPark = api.read(CarApi.PGS, "getGearPStatus");
        if (gearPark.flag() == null) gearPark = api.read(CarApi.SYSTEM, "getGearPStatus");
        gearNeutral = api.read(CarApi.PGS, "isGearNState");
        gear = Gear.of(micomGear < 0 ? null : micomGear, gearRaw.whole(), gearPark.flag(), gearNeutral.flag(), kmh());
        systemBrake = api.read(CarApi.SYSTEM, "getEPBStatus");
        parkingBrake = Brake.of(systemBrake.whole(), kmh());
        mode = api.read(CarApi.MODE, "getCurrentMode");
        songs.mode = modeNow();
        covers.poll(songs.bluetoothTitle);
    }

    private void speed(CarApi.Reading[] s) {
        Float[] raw = new Float[s.length];
        for (int i = 0; i < raw.length; i++) {
            Float v = s[i].number();
            raw[i] = v != null && v >= 0 && v < 600 ? v : null;
        }
        int fixes = gps.fixes;
        if (fixes != gpsFixes) {
            gpsFixes = fixes;
            float g = gps.exact();
            if (g >= 0 && match.learn(g, raw))
                saved.edit().putInt("source", match.source).putFloat("factor", match.factor).apply();
        }
        boolean sure = match.source >= 0 && raw[match.source] != null;
        float next = -1;
        if (sure) {
            next = raw[match.source] * match.factor;
        } else {
            for (int i = 0; i < raw.length; i++) // 늘 0만 주는 값이 섞일 수 있어 0이 아닌 것을 먼저 쓴다
                if (raw[i] != null && (next < 0 || (next == 0 && raw[i] > 0))) next = raw[i] * SPEED_GUESS[i];
        }
        carKmh = next;
        carSpeedSure = sure;
        speedName = sure ? SPEED_NAMES[match.source] + (match.factor == 1 ? "" : " × 0.5") : "";
    }

    private void slow() {
        hscanFuel = api.read(CarApi.HSCAN, "getFuelLevel");
        tmuFuel = api.read(CarApi.TMU, "getFuelTankRatio");
        int f = percent(hscanFuel);
        fuel = f >= 0 ? f : percent(tmuFuel);
        battery12 = api.read(CarApi.HSCAN, "getBatSoc");
        battery = percent(battery12);
        bcmBrake = api.read(CarApi.BCM, "getEpbStatus");
        driverSeat = seat("getFrontSeatHeat_DrvState", "getDrvSeatHeatState");
        passengerSeat = seat("getFrontSeatHeat_AstState", "getAstSeatHeatState");
        climate.connect();
    }

    private CarApi.Reading seat(String usm, String bcm) {
        CarApi.Reading r = api.read(CarApi.USM, usm);
        return r.whole() != null && r.whole() >= 2 ? r : api.read(CarApi.BCM, bcm);
    }

    /** 0은 '아직 값 없음'으로도 오므로 모르는 것으로 본다. */
    private static int percent(CarApi.Reading r) {
        Float v = r.number();
        return v == null || v < 1 || v > 100 ? -1 : Math.round(v);
    }

    /** 순정 기어 알림. 받는 클래스가 순정 클래스를 이어받아야 해서 차에 그 클래스가 있을 때만 불러온다. */
    private void listenGear() {
        if (gearListening) return;
        Class<?> manager = api.type(CarApi.MICOM);
        if (manager == null) return;
        gearListening = true;
        try {
            Object listener = Class.forName("kr.carlauncher.GearListener").newInstance();
            api.call(CarApi.MICOM, "addListener", new Class<?>[] {Class.forName("com.hkmc.micom.VehicleInfoListener")}, listener);
        } catch (Throwable e) {
            // 알림이 없어도 직접 읽는 값으로 판단한다
        }
    }
}
