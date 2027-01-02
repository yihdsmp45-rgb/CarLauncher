package kr.carlauncher.home.svc;

import android.content.ComponentName;
import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.SystemClock;
import android.util.Base64;

import kr.carlauncher.home.ipc.TemperatureNormalizer;
import kr.carlauncher.home.ipc.VehicleQueryClient;
import kr.carlauncher.home.ipc.WarmPlan;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Root Dalvik service started by hmgapid after Android boots (sys.boot_completed=1).
 * Manages preferred HOME switching and enforces all 5 failsafe layers:
 *   1. USB Kill-Switch (REVERT_LAUNCHER.txt / SAFE_MODE.txt)
 *   2. Persistent boot-strike breaker (strikes >= 2)
 *   3. 10s cold-boot grace window before activation
 *   4. 60s rolling PID crash watchdog (3+ crashes -> auto revert)
 *   5. 45s Deadman's Switch on manual activation
 */
public final class HomeSwitcher {
    static final String SOCKET_NAME = "carhome_ctl";
    private static final String CUSTOM_PKG = "kr.carlauncher.home";
    private static final int EXPECTED_APP_VERSION_CODE = 23;
    /** 화면에 있는 버튼의 명령만 받는다. 문·창문·트렁크 등 나머지는 원본 코드에 있어도 막는다. */
    private static final Set<String> ALLOWED_CAR_CMDS = new HashSet<String>(Arrays.asList(
            "climate_auto_power_toggle", "climate_ac_toggle", "rear_defrost_toggle", "wheel_heat_toggle",
            "seat_heat_driver_set", "seat_heat_passenger_set", "seat_vent_driver_set", "seat_vent_passenger_set",
            "climate_driver_temp_up", "climate_driver_temp_down", "climate_passenger_temp_up", "climate_passenger_temp_down",
            "media_prev", "media_next", "media_play_pause", "volume_mute_toggle"));
    private static final int MAX_IPC_LINE_BYTES = 16384;
    private static final long LOOP_TICK_MS = 2_000L;
    private static final long BOOT_GRACE_MS = 4_000L;
    private static final long HEALTH_CONFIRM_MS = 25_000L;
    private static final long DEADMAN_TIMEOUT_MS = 45_000L;
    private static final long FAST_VEHICLE_POLL_MS = 200L;
    private static final long EXTENDED_VEHICLE_POLL_MS = 400L;
    private static final long HMG_VEHICLE_POLL_MS = 1200L;
    private static final long IDLE_VEHICLE_POLL_MS = 2000L;
    private static final long VEHICLE_DEMAND_WINDOW_MS = 5000L;
    private static final long CAR_CMD_TIMEOUT_MS = 1800L;

    private final Object vehiclePollLock = new Object();
    private final Object liveVehicleLock = new Object();
    private final Set<String> extraVehicleKeys = new LinkedHashSet<String>();
    private final Set<String> inFlightCarCmds = Collections.synchronizedSet(new HashSet<String>());
    private final ExecutorService ipcClientPool = new ThreadPoolExecutor(
            2, 6, 30L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(32),
            new DaemonThreadFactory("carhome-svc-client-"),
            new RejectedExecutionHandler() {
                @Override
                public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
                    if (r instanceof ClientTask) {
                        ((ClientTask) r).closeQuietly();
                    }
                }
            });
    private volatile ThreadPoolExecutor carCmdPool = createCarCmdPool();
    private final AtomicInteger carCmdPoolReplacements = new AtomicInteger(0);

    private static ThreadPoolExecutor createCarCmdPool() {
        return new ThreadPoolExecutor(
                1, 6, 30L, TimeUnit.SECONDS,
                new SynchronousQueue<Runnable>(),
                new DaemonThreadFactory("carhome-svc-carcmd-"));
    }

    private final VehicleQueryClient vehicleClient = new VehicleQueryClient();
    private final DirectCarServiceBridge directCar = new DirectCarServiceBridge();
    private final Map<String, String> hmgCachedValues = new LinkedHashMap<String, String>();
    private long lastSpeedMs;
    private final Map<String, String> directFastValues = new LinkedHashMap<String, String>();
    private final Map<String, String> directExtValues = new LinkedHashMap<String, String>();
    private final Map<String, String> mergedVehicleValues = new LinkedHashMap<String, String>();
    private Map<String, String> published;
    private volatile JSONObject cachedVehicleJson;
    private volatile long lastVehicleDemandMs = 0L;
    private volatile long lastVehiclePollMs = 0L;
    private volatile String lastHmgErr = "";

    private final SwitcherStateStore store;
    private final PreferredHomeHelper pmHelper = new PreferredHomeHelper();
    private final ProcessWatchHelper procWatch = new ProcessWatchHelper();
    private final UsbSafetyMonitor usbMon = new UsbSafetyMonitor();
    private final File modDir;

    private SwitcherStateStore.State state;
    private volatile boolean running = true;

    private volatile long bootGraceDeadlineMs;
    private boolean bootAutoChecked;
    private volatile long healthConfirmDeadlineMs;
    private volatile long deadmanDeadlineMs;
    private volatile UsbSafetyMonitor.Signal lastUsbSignal = UsbSafetyMonitor.Signal.NONE;
    private volatile String lastError = "";
    private volatile LocalServerSocket serverSocket;
    private volatile boolean apkSyncInProgress = false;
    private long lastPreferredReassertMs = 0L;
    private boolean hotRestartPendingBringFront = false;
    private boolean startedAsColdBoot = true;
    private boolean coldBootStrikeRecorded = false;
    private boolean chooserArmed = false;
    /** true once Android really shows the chooser (preferred HOME cleared); only then is STOCK a user choice */
    private boolean chooserReady = false;
    private int chooserRetries = 0;
    private long lastChooserRetryMs = 0L;

    /** 우리 앱 추가: 이때까지 순정 홈이 앞에 있으면 차량 홈으로 바꾼다. 시동을 걸거나 잠들었다 깨면 새로 연다. */
    private static final long RAISE_MS = 60_000L;
    private static final long RAISE_GAP_MS = 2_000L; // 앱이 뜰 틈을 주고 다시 부른다
    private long raiseUntilMs, lastRaiseMs = -RAISE_GAP_MS;
    private int raises;
    private String lastTop = "";
    private long lastSleptMs = -1L;
    private Boolean lastReady;
    private long stockAskedMs = -60_000L;

    /** 오토워머가 차를 보고 시키는 길. */
    private final Warmer.CarLink carLink = new Warmer.CarLink() {
        @Override public Boolean ready() { return directCar.ready(); }
        @Override public Boolean passengerBelt() { // 오토워머와 Driver Only가 함께 물어도 한 번만 듣는다
            if (SystemClock.elapsedRealtime() - beltAt > 2_000L) {
                belt = directCar.passengerBelt();
                beltAt = SystemClock.elapsedRealtime();
            }
            return belt;
        }
        @Override public void wake() {
            synchronized (vehiclePollLock) {
                lastVehicleDemandMs = SystemClock.elapsedRealtime();
                vehiclePollLock.notifyAll();
            }
        }
        @Override public Map<String, String> values() {
            synchronized (liveVehicleLock) { return new LinkedHashMap<String, String>(mergedVehicleValues); }
        }
        @Override public boolean send(String cmd, String arg) {
            Map<String, String> snap = values();
            if (cmd.startsWith("wheel_heat_")) { // 누를 때마다 바뀌는 명령이라, 지금 반대라고 알려 원하는 쪽으로만 가게 한다
                snap.put("wheel_heat", cmd.endsWith("_on") ? "0" : "1");
                cmd = "wheel_heat_toggle";
            }
            DirectCarServiceBridge.CommandReply r = directCar.executeCommand(cmd, arg, snap);
            System.out.println("[Warmer] " + cmd + " " + arg + " → " + r.ok + " " + r.message);
            return r.ok;
        }
        @Override public boolean allowed() { return state.homeEnabled && !state.userChoseStock && !isModDisabled(); }
    };
    private volatile Boolean belt;
    private volatile long beltAt = -60_000L;
    private final Warmer warmer = new Warmer(carLink);
    private final DriverOnly driverOnly = new DriverOnly(carLink, new Runnable() {
        @Override public void run() { warmer.passengerLeft(); }
    });
    private final Object warmerLock = new Object();
    private final File warmerFile, warmerBoot;

    private final StripFeed strip = new StripFeed(new StripFeed.Car() {
        @Override public String top() { return procWatch.topActivity(); }
        @Override public Integer rear() { return directCar.rear(); }
        @Override public Integer driveMode() { return directCar.driveMode(); }
        @Override public long asked() { return lastVehicleDemandMs; }
        @Override public void launch() {
            if (state.homeEnabled) PreferredHomeHelper.runCommandCapture(new String[] {"/system/bin/am", "startservice", "-n", "kr.carlauncher.home/.Strip"}, 4000L);
        }
    });

    private void startStrip() {
        Thread t = new Thread("carhome-svc-strip") {
            @Override public void run() {
                while (running) {
                    long rest = 1000L;
                    try {
                        if (serverSocket != null) rest = strip.tick(SystemClock.elapsedRealtime());
                    } catch (Throwable e) {
                        System.err.println("[Strip] " + e);
                    }
                    try { Thread.sleep(rest); } catch (InterruptedException e) { return; }
                }
            }
        };
        t.setDaemon(true);
        t.start();
    }

    private void startWarmer() {
        try {
            WarmPlan p = warmerFile.isFile() ? WarmPlan.parse(readTextFileLimited(warmerFile, 200)) : null;
            if (p != null) warmer.plan = p;
        } catch (IOException e) {
            System.err.println("[Warmer] " + e);
        }
        final long start = SystemClock.elapsedRealtime();
        final String boot = bootId();
        Thread t = new Thread("carhome-svc-warmer") {
            @Override public void run() {
                // 서비스만 다시 켜진 것이면 시동을 켠 것이 아니다
                boolean first = startedAsColdBoot && !boot.equals(readBoot());
                while (running) {
                    try {
                        if (serverSocket != null) { // 바꾸는 중이라 옛 서비스가 남아 있으면 둘이 함께 켜지 않는다
                            long now = SystemClock.elapsedRealtime();
                            if (first) { first = false; writeText(warmerBoot, boot); warmer.arm(now, "시동"); }
                            long slept = now - SystemClock.uptimeMillis();
                            warmer.tick(now, slept);
                            driverOnly.tick(now, slept, warmer.plan.only);
                        }
                        synchronized (warmerLock) { warmerLock.wait(1000L); }
                    } catch (InterruptedException e) {
                        return;
                    } catch (Throwable e) {
                        System.err.println("[Warmer] " + e);
                        SystemClock.sleep(1000L);
                    }
                }
            }
        };
        t.setDaemon(true);
        t.start();
    }

    private String readBoot() {
        try { return warmerBoot.isFile() ? readTextFileLimited(warmerBoot, 200) : ""; } catch (IOException e) { return ""; }
    }

    private static String bootId() {
        try { return readTextFileLimited(new File("/proc/sys/kernel/random/boot_id"), 200).trim(); } catch (IOException e) { return "?"; }
    }

    private static boolean writeText(File f, String text) {
        File tmp = new File(f.getPath() + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
            out.write(text.getBytes("UTF-8"));
            out.getFD().sync();
        } catch (IOException e) {
            System.err.println("[Warmer] " + e);
            return false;
        }
        return tmp.renameTo(f);
    }

    public static void main(String[] args) {
        String dataPath = System.getenv("HOMELAUNCHER_DATA");
        if (dataPath == null || dataPath.trim().isEmpty()) {
            dataPath = System.getenv("HMGAPI_DATA");
        }
        if (dataPath == null || dataPath.trim().isEmpty()) {
            dataPath = "/data/carhome";
        }
        String modDirPath = (args != null && args.length > 0 && args[0] != null && !args[0].trim().isEmpty())
                ? args[0].trim()
                : System.getenv("HOMELAUNCHER_DIR");
        if (modDirPath == null || modDirPath.trim().isEmpty()) {
            modDirPath = System.getenv("HMGAPI_MOD_DIR");
        }
        if (modDirPath == null || modDirPath.trim().isEmpty()) {
            modDirPath = "/data/nemesis/apps/carlauncher.home";
        }
        File modDir = new File(modDirPath);
        HomeSwitcher svc = new HomeSwitcher(new File(dataPath), modDir);
        svc.run();
    }

    private HomeSwitcher(File dataDir, File modDir) {
        this.store = new SwitcherStateStore(dataDir);
        this.directCar.initDriveFuel(dataDir);
        this.modDir = modDir;
        this.warmerFile = new File(dataDir, "warmer.txt");
        this.warmerBoot = new File(dataDir, "warmer-boot.txt");
        this.state = store.load();
        // 1.13: 설치했으면 차량 홈을 기본으로 쓴다. 고르는 창을 기다리지 않는다. 그 전에 잘못 남았을 수 있는 선택은 한 번 지운다.
        boolean first = state.schemaVersion < 5;
        // 거듭 멈춰서 되돌린 것은 그 시동 동안만. 다음 시동에는 다시 해 본다.
        boolean retry = "boot_strikes".equals(state.trippedReason) || "watchdog_crashes".equals(state.trippedReason);
        if (first || retry || !state.homeEnabled && !state.userChoseStock && state.trippedReason.isEmpty()) {
            System.out.println("[HomeSwitcher] enabling custom home; before: homeEnabled=" + state.homeEnabled + " userChoseStock=" + state.userChoseStock
                    + " strikes=" + state.strikes + " tripped=" + state.trippedReason + " last=" + state.lastEvent);
            state.schemaVersion = 5;
            state.homeEnabled = true;
            state.userChoseStock = false;
            state.strikes = 0;
            state.trippedReason = "";
            state.lastEvent = first ? "enabled_by_install" : "enabled_again";
            store.save(state);
        }
    }

    private void run() {
        long startElapsedMs = SystemClock.elapsedRealtime();
        boolean isColdBoot = startElapsedMs < 90_000L;
        startedAsColdBoot = isColdBoot;
        bootGraceDeadlineMs = startElapsedMs + (isColdBoot ? BOOT_GRACE_MS : 2_500L);
        hotRestartPendingBringFront = !isColdBoot;

        String bootMsg = "started (isColdBoot=" + isColdBoot + " elapsed=" + startElapsedMs
                + "ms); homeEnabled=" + state.homeEnabled + " userChoseStock=" + state.userChoseStock
                + " strikes=" + state.strikes + " tripped=" + state.trippedReason;
        System.out.println("[HomeSwitcher] " + bootMsg);

        // Layer 2 on cold boot: NEVER blindly overwrite packages.xml with STOCK_HOME (doing so suppresses
        // Android's native Home chooser and erases the user's native "Always" selection). Instead, track
        // cold-boot strikes when Custom Home is active and only revert if 2+ consecutive unconfirmed resets occur.
        if (isColdBoot) {
            synchronized (this) {
                boolean customPreferred = isCustomHomePreferred();
                if (!isAutoActivateAllowedByModSetting()) {
                    if (customPreferred) {
                        System.out.println("[HomeSwitcher] auto_activate_on_boot=false in HMG-API settings; restoring STOCK_HOME");
                        pmHelper.setPreferredHome(PreferredHomeHelper.STOCK_HOME);
                        pmHelper.bringHomeToFront(PreferredHomeHelper.STOCK_HOME);
                    }
                } else if (customPreferred || (state.homeEnabled && !state.userChoseStock && state.trippedReason.isEmpty())) {
                    if (state.strikes >= 2) {
                        revertLocked("boot_strikes", true, "차량 홈이 거듭 멈춰 순정 홈으로 되돌렸습니다");
                    } else {
                        coldBootStrikeRecorded = true;
                        state.strikes += 1;
                        state.lastEvent = "cold_boot_strike_" + state.strikes;
                        store.save(state);
                        healthConfirmDeadlineMs = startElapsedMs + HEALTH_CONFIRM_MS;
                        procWatch.resetWatch();
                    }
                }
            }
        }

        registerShutdownHook();
        startIpcServer();
        syncModApkIfNeededAsync();
        startVehiclePoller();
        startWarmer();
        startStrip();

        try {
            while (running) {
                long nowElapsed = SystemClock.elapsedRealtime();
                tick(nowElapsed);
                if (nowElapsed - lastVehiclePollMs >= 1800L) {
                    directCar.pollDriveFuelBackground(); // no screen polling: keep counting distance
                }
                directCar.pollTires(nowElapsed);
                if (!apkSyncInProgress && nowElapsed - lastApkCheckElapsed > 60000L) {
                    lastApkCheckElapsed = nowElapsed;
                    syncModApkIfNeededAsync(); // picks up a mod update without a head-unit restart
                }
                rest();
            }
        } catch (InterruptedException ignored) {
            // Expected during shutdown
        } catch (Throwable t) {
            lastError = String.valueOf(t);
            System.err.println("[HomeSwitcher] loop error: " + t);
            t.printStackTrace(System.err);
        } finally {
            closeSocketQuietly();
        }
    }

    /** 다음 차례까지 쉰다. 시동 직후에는 첫 차례를 제때 하고, 그 뒤 1분은 0.5초마다 순정 홈이 앞인지만 본다. */
    private void rest() throws InterruptedException {
        long now = SystemClock.elapsedRealtime(), end = now + LOOP_TICK_MS;
        if (!bootAutoChecked && bootGraceDeadlineMs < end) end = Math.max(now + 50L, bootGraceDeadlineMs);
        while (running && (now = SystemClock.elapsedRealtime()) < end) {
            Thread.sleep(Math.min(end - now, 500L));
            now = SystemClock.elapsedRealtime();
            if (now >= end) return;
            synchronized (this) {
                if (bootAutoChecked && !apkSyncInProgress && now < raiseUntilMs) raiseIfStock(now);
            }
        }
    }

    private void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread("carhome-svc-shutdown") {
            @Override
            public void run() {
                running = false;
                directCar.flushDriveFuel();
                closeSocketQuietly();
                boolean disabled = isModDisabled();
                synchronized (HomeSwitcher.this) {
                    if (disabled) {
                        // Only restore STOCK_HOME when the mod is disabled/uninstalled; NEVER lock STOCK_HOME
                        // on normal power-off or live NEMESIS updates so Android's native Home choice/chooser stays intact.
                        pmHelper.setPreferredHome(PreferredHomeHelper.STOCK_HOME);
                        state.homeEnabled = false;
                        state.userChoseStock = false;
                        state.strikes = 0;
                        state.trippedReason = "";
                        state.lastEvent = "mod_disabled_restored_stock";
                        store.save(state);
                        if (isBootCompleted()) {
                            pmHelper.bringHomeToFront(PreferredHomeHelper.STOCK_HOME);
                        }
                    } else {
                        System.out.println("[HomeSwitcher] shutdown: preserving PackageManager HOME preference (homeEnabled="
                                + state.homeEnabled + ", userChoseStock=" + state.userChoseStock + ")");
                    }
                }
            }
        });
    }

    private synchronized void tick(long now) {
        UsbSafetyMonitor.Signal usb = usbMon.scan();
        lastUsbSignal = usb;
        if (usb == UsbSafetyMonitor.Signal.REVERT) {
            if (isCustomHomePreferred() || state.homeEnabled) {
                revertLocked("usb_kill_switch", true, "USB 요청으로 순정 홈으로 되돌렸습니다");
            }
            bootAutoChecked = true;
            return;
        }
        if (usb == UsbSafetyMonitor.Signal.SAFE_MODE) {
            if (isCustomHomePreferred()) {
                revertLocked("usb_safe_mode", false, "안전 모드: 순정 홈을 씁니다");
            }
            bootAutoChecked = true;
            return;
        }
        if ("usb_safe_mode".equals(state.trippedReason) && usb == UsbSafetyMonitor.Signal.NONE) {
            state.trippedReason = "";
        }

        if (isModDisabled()) {
            if (isCustomHomePreferred()) {
                revertLocked("mod_disabled", true, "차량 홈이 꺼져 순정 홈으로 되돌렸습니다");
            }
            return;
        }

        // Layer 5: Deadman timer enforcement
        if (deadmanDeadlineMs > 0L && now >= deadmanDeadlineMs) {
            revertLocked("deadman_timeout", true, "확인이 없어 순정 홈으로 되돌렸습니다");
            return;
        }

        // Wait for any in-flight APK replacement (pm install -r) to finish before switching preferred HOME
        // or sampling crash loops, since Android clears PreferredActivity and kills the old PID during install.
        if (apkSyncInProgress) {
            return;
        }

        // Track the user's choice in Android's native Home Picker ("Select a Home app" -> Always).
        ComponentName currentHome = pmHelper.resolveCurrentHome();
        if (PreferredHomeHelper.CUSTOM_HOME.equals(currentHome) && deadmanDeadlineMs == 0L) {
            chooserArmed = false;
            if (!state.homeEnabled || state.userChoseStock || !state.trippedReason.isEmpty()) {
                state.homeEnabled = true;
                state.userChoseStock = false;
                state.strikes = 0;
                state.trippedReason = "";
                state.lastEvent = "user_selected_custom_home";
                store.save(state);
                procWatch.resetWatch();
                System.out.println("[HomeSwitcher] User selected Gen5W Home as default launcher; persisted homeEnabled=true");
            }
        } else if (!state.homeEnabled && pmHelper.isResolverComponent(currentHome)) {
            chooserArmed = true;
            chooserReady = true;
        } else if (chooserArmed && !chooserReady && PreferredHomeHelper.STOCK_HOME.equals(currentHome)) {
            // clearing the preferred HOME did not take: stock is still Android's choice, not the user's.
            // Try again a few times instead of recording "user chose stock".
            if (chooserRetries < 6 && now - lastChooserRetryMs >= 10_000L) {
                chooserRetries++;
                lastChooserRetryMs = now;
                chooserReady = pmHelper.clearHomePreferredActivities();
                System.out.println("[HomeSwitcher] chooser re-arm attempt " + chooserRetries + " ready=" + chooserReady);
            }
        } else if (chooserArmed && chooserReady && PreferredHomeHelper.STOCK_HOME.equals(currentHome)) {
            chooserArmed = false;
            state.userChoseStock = true;
            state.homeEnabled = false;
            state.lastEvent = "user_selected_stock_home";
            store.save(state);
            System.out.println("[HomeSwitcher] User selected Stock Launcher in Android chooser; respecting choice");
        }

        // Layer 3: Cold-boot / service-start grace window
        if (!bootAutoChecked && now >= bootGraceDeadlineMs) {
            bootAutoChecked = true;
            maybeActivateAfterGrace(now);
            startRaising(now, "시동");
            currentHome = pmHelper.resolveCurrentHome();
        }

        // Self-heal PreferredActivity if Android PackageManager cleared CATEGORY_HOME preference
        // (e.g. when NEMESIS/hmgapid updated Gen5WLauncher.apk or another launcher mod at runtime)
        // ONLY after the user has already chosen Gen5W Home (state.homeEnabled == true).
        if (bootAutoChecked
                && deadmanDeadlineMs == 0L
                && state.homeEnabled
                && !state.userChoseStock
                && !chooserArmed
                && state.trippedReason.isEmpty()
                && state.strikes < 2
                && (now - lastPreferredReassertMs) >= 6_000L
                && !PreferredHomeHelper.CUSTOM_HOME.equals(currentHome)
                && isAutoActivateAllowedByModSetting()) {
            lastPreferredReassertMs = now;
            if (pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME)) {
                procWatch.resetWatch();
                state.lastEvent = "reasserted_custom_home";
                store.save(state);
                currentHome = PreferredHomeHelper.CUSTOM_HOME;
                if (hotRestartPendingBringFront) {
                    hotRestartPendingBringFront = false;
                    pmHelper.bringHomeToFront(PreferredHomeHelper.CUSTOM_HOME);
                }
            }
        }

        if (bootAutoChecked) raiseIfStock(now);

        // Layer 2: Clear boot strikes once custom Home stays healthy past HEALTH_CONFIRM_MS
        if (healthConfirmDeadlineMs > 0L && now >= healthConfirmDeadlineMs) {
            healthConfirmDeadlineMs = 0L;
            if (PreferredHomeHelper.CUSTOM_HOME.equals(currentHome) && state.strikes > 0) {
                state.strikes = 0;
                state.lastEvent = "boot_health_verified";
                store.save(state);
                System.out.println("[HomeSwitcher] custom HOME healthy after grace verification; strikes reset to 0");
            }
        }

        // Layer 4: 60s crash watchdog
        boolean customActive = PreferredHomeHelper.CUSTOM_HOME.equals(currentHome);
        if (procWatch.sampleAndCheckCrashLoop(now, customActive)) {
            revertLocked("watchdog_crashes", true, "차량 홈이 거듭 멈춰 순정 홈으로 되돌렸습니다");
        }
    }

    private void maybeActivateAfterGrace(long now) {
        if (!state.homeEnabled || state.userChoseStock) {
            return;
        }
        if (!isAutoActivateAllowedByModSetting()) {
            System.out.println("[HomeSwitcher] auto_activate_on_boot=false in HMG-API settings; staying on stock HOME");
            return;
        }
        if (!state.trippedReason.isEmpty()) {
            System.out.println("[HomeSwitcher] auto-activation blocked by trippedReason=" + state.trippedReason);
            return;
        }
        if (isCustomHomePreferred()) {
            hotRestartPendingBringFront = false;
            if (healthConfirmDeadlineMs == 0L && state.strikes > 0) {
                healthConfirmDeadlineMs = now + HEALTH_CONFIRM_MS;
            }
            return;
        }
        if (startedAsColdBoot && !coldBootStrikeRecorded) {
            if (state.strikes >= 2) {
                revertLocked("boot_strikes", true, "차량 홈이 거듭 멈춰 순정 홈으로 되돌렸습니다");
                return;
            }
            coldBootStrikeRecorded = true;
            state.strikes += 1;
            state.lastEvent = "boot_activating_strike_" + state.strikes;
            store.save(state);
        } else if (!startedAsColdBoot) {
            state.lastEvent = "hot_restart_activating";
            store.save(state);
        }

        if (pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME)) {
            procWatch.resetWatch();
            chooserArmed = false;
            hotRestartPendingBringFront = false;
            lastPreferredReassertMs = now;
            healthConfirmDeadlineMs = now + HEALTH_CONFIRM_MS;
        } else {
            lastError = "replacePreferredActivity failed on boot activation";
        }
    }

    private void startRaising(long now, String why) {
        raiseUntilMs = now + RAISE_MS;
        raises = 0;
        lastTop = "";
        System.out.println("[HomeSwitcher] raise window: " + why + " elapsed=" + now);
    }

    /**
     * 이 차는 시동을 걸 때 기본 홈과 상관없이 순정 홈을 켠다(12-30 실차 기록). 순정 홈이 앞에 있을 때만 바꾼다.
     * 내비처럼 끄기 전에 보던 화면이 되살아난 것이나 후방 카메라는 건드리지 않는다.
     */
    private void raiseIfStock(long now) {
        long slept = now - SystemClock.uptimeMillis();
        if (lastSleptMs >= 0L && slept - lastSleptMs > 5_000L) startRaising(now, "잠들었다 깸");
        lastSleptMs = slept;
        Boolean ready = directCar.ready();
        if (Boolean.TRUE.equals(ready) && Boolean.FALSE.equals(lastReady)) startRaising(now, "READY 켜짐");
        if (ready != null) lastReady = ready;
        if (now >= raiseUntilMs || !state.homeEnabled || state.userChoseStock || !state.trippedReason.isEmpty()) return;
        String top = procWatch.topActivity();
        if (!top.equals(lastTop)) {
            lastTop = top;
            System.out.println("[HomeSwitcher] top=" + top + " elapsed=" + now);
        }
        boolean stock = top.startsWith(PreferredHomeHelper.STOCK_HOME.getPackageName() + "/") || top.contains("ResolverActivity");
        if (!stock || raises >= 5 || now - lastRaiseMs < RAISE_GAP_MS) return;
        lastRaiseMs = now;
        raises++;
        boolean ok = pmHelper.bringHomeToFront(PreferredHomeHelper.CUSTOM_HOME);
        System.out.println("[HomeSwitcher] raise " + raises + " ok=" + ok);
    }

    /** 점검 기록에 넣는 홈 전환 상태와 서비스 기록의 끝부분. */
    /** 순정 화면의 ⌂가 막혔다는 방송을 받았을 때. 차량 홈을 열어도 되면 빈 글, 아니면 그 까닭. */
    private String homeButton() throws InterruptedException {
        if (!state.homeEnabled) return "순정 홈을 쓰는 중";
        String before = pack(procWatch.topActivity());
        Thread.sleep(StripFeed.projection(before + "/") ? 300L : 200L); // 순정이 스스로 화면을 바꿀 틈
        String after = pack(procWatch.topActivity());
        if (after.equals("kr.carlauncher.home")) return "이미 차량 홈";
        if (!after.equals(before)) return "순정이 바꿈 " + before + " → " + after;
        Integer rear = directCar.rear();
        return rear != null && rear == 0 ? "" : "후방 카메라 " + rear;
    }

    private static String pack(String top) { int i = top.indexOf('/'); return i < 0 ? top : top.substring(0, i); }

    private String homeLog() {
        StringBuilder s = new StringBuilder("\n[홈 전환]\n");
        s.append("기본 홈 ").append(pmHelper.resolveCurrentHome()).append("\n후보 ").append(Arrays.toString(pmHelper.queryHomeSet(null)))
                .append("\nhomeEnabled=").append(state.homeEnabled).append(" userChoseStock=").append(state.userChoseStock).append(" strikes=").append(state.strikes)
                .append(" tripped=").append(state.trippedReason).append(" last=").append(state.lastEvent).append(" elapsed=").append(SystemClock.elapsedRealtime()).append('\n');
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile("/data/local/tmp/carhome.log", "r")) {
            byte[] b = new byte[(int) Math.min(f.length(), 40_000L)];
            f.seek(f.length() - b.length);
            f.readFully(b);
            s.append(new String(b, "UTF-8"));
        } catch (IOException e) {
            s.append(e).append('\n');
        }
        s.append(WidgetLog.text());
        s.append("\n[앱 기록]\n");
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile("/data/data/kr.carlauncher.home/files/notes.log", "r")) { // 앱의 Notes가 쓴다
            byte[] b = new byte[(int) Math.min(f.length(), 40_000L)];
            f.readFully(b);
            s.append(new String(b, "UTF-8"));
        } catch (IOException e) {
            s.append(e).append('\n');
        }
        return s.toString();
    }

    private void revertLocked(String reason, boolean persistDisable, String toastMsg) {
        deadmanDeadlineMs = 0L;
        healthConfirmDeadlineMs = 0L;
        chooserArmed = false;
        raiseUntilMs = 0L;
        if (persistDisable) {
            state.homeEnabled = false;
            state.strikes = 0;
        }
        state.trippedReason = reason;
        state.lastEvent = "reverted:" + reason;
        store.save(state);
        if (!pmHelper.setPreferredHome(PreferredHomeHelper.STOCK_HOME)) {
            pmHelper.clearHomePreferredActivities(); // 우리 앱 추가: 순정 홈 이름이 다른 차면 고르는 창이라도 뜨게 한다
        }
        pmHelper.bringHomeToFront(PreferredHomeHelper.STOCK_HOME);
        pmHelper.showToast(toastMsg);
        System.out.println("[HomeSwitcher] reverted to stock HOME: reason=" + reason);
    }

    private synchronized JSONObject handleCommand(String line) throws Exception {
        String cmd = line == null ? "" : line.trim();
        long now = SystemClock.elapsedRealtime();
        if ("TOGGLE_HOME".equals(cmd)) {
            if (usbMon.scan() != UsbSafetyMonitor.Signal.NONE) {
                return buildStatusJson(now, false, "꽂혀 있는 복구 USB를 먼저 빼 주세요");
            }
            if (state.homeEnabled && !state.userChoseStock && state.trippedReason.isEmpty()) {
                if (now - stockAskedMs > 8_000L) { // 잘못 눌러 바뀌지 않게 한 번 더 묻는다
                    stockAskedMs = now;
                    return buildStatusJson(now, true, "한 번 더 길게 누르면 시동 때 순정 홈이 나옵니다");
                }
                stockAskedMs = -60_000L;
                state.userChoseStock = true;
                revertLocked("manual_revert", true, "이제 시동을 걸면 순정 홈이 나옵니다");
                return buildStatusJson(now, true, "");
            }
            state.homeEnabled = true;
            state.userChoseStock = false;
            state.strikes = 0;
            state.trippedReason = "";
            state.lastEvent = "toggled_custom";
            store.save(state);
            chooserArmed = false;
            procWatch.resetWatch();
            lastPreferredReassertMs = now;
            pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME); // 안 되면 tick이 다시 한다
            return buildStatusJson(now, true, "이제 시동을 걸면 차량 홈이 나옵니다");
        } else if ("STAY_STOCK".equals(cmd)) {
            raiseUntilMs = 0L; // 사용자가 '순정 홈'을 눌렀으니 다시 덮지 않는다
            return buildStatusJson(now, true, "ok");
        } else if ("ACTIVATE_TEST".equals(cmd)) {
            UsbSafetyMonitor.Signal usb = usbMon.scan();
            if (usb != UsbSafetyMonitor.Signal.NONE) {
                lastError = "USB safety file (" + usb.name() + ") prevents activation";
                return buildStatusJson(now, false, lastError);
            }
            if (!pmHelper.isPackageInstalled(CUSTOM_PKG)) {
                lastError = "kr.carlauncher.home is not installed";
                return buildStatusJson(now, false, lastError);
            }
            chooserArmed = false;
            state.userChoseStock = false;
            state.trippedReason = "";
            state.strikes = 0;
            state.lastEvent = "deadman_test_started";
            store.save(state);
            procWatch.resetWatch();
            if (!pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME)) {
                lastError = "IPackageManager.replacePreferredActivity failed";
                return buildStatusJson(now, false, lastError);
            }
            procWatch.resetWatch();
            deadmanDeadlineMs = now + DEADMAN_TIMEOUT_MS;
            lastPreferredReassertMs = now;
            lastError = "";
            pmHelper.bringHomeToFront(PreferredHomeHelper.CUSTOM_HOME);
            return buildStatusJson(now, true, "Test active (45s): tap Confirm to keep");
        } else if ("CONFIRM".equals(cmd)) {
            UsbSafetyMonitor.Signal usb = usbMon.scan();
            if (usb != UsbSafetyMonitor.Signal.NONE) {
                lastError = "USB safety file (" + usb.name() + ") prevents activation";
                return buildStatusJson(now, false, lastError);
            }
            chooserArmed = false;
            if (!isCustomHomePreferred()) {
                if (!pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME)) {
                    lastError = "IPackageManager.replacePreferredActivity failed";
                    return buildStatusJson(now, false, lastError);
                }
                procWatch.resetWatch();
                pmHelper.bringHomeToFront(PreferredHomeHelper.CUSTOM_HOME);
            }
            deadmanDeadlineMs = 0L;
            lastPreferredReassertMs = now;
            state.homeEnabled = true;
            state.userChoseStock = false;
            state.strikes = 0;
            state.trippedReason = "";
            state.lastEvent = "confirmed_default_home";
            store.save(state);
            lastError = "";
            return buildStatusJson(now, true, "Custom HOME confirmed and saved");
        } else if ("REVERT".equals(cmd)) {
            state.userChoseStock = true;
            revertLocked("manual_revert", true, "순정 홈으로 되돌렸습니다");
            return buildStatusJson(now, true, "Reverted to stock Launcher3");
        } else if ("CLEAR_STRIKES".equals(cmd)) {
            state.strikes = 0;
            state.trippedReason = "";
            state.userChoseStock = false;
            state.lastEvent = "strikes_cleared";
            store.save(state);
            if (!state.homeEnabled) {
                chooserReady = pmHelper.clearHomePreferredActivities();
                chooserRetries = 0;
                lastChooserRetryMs = now;
                chooserArmed = true;
            }
            lastError = "";
            return buildStatusJson(now, true,
                    state.homeEnabled ? "Failsafe state cleared" : "Failsafe cleared — press HOME to pick launcher");
        } else if ("LAUNCH_STOCK".equals(cmd)) {
            boolean ok = pmHelper.bringHomeToFront(PreferredHomeHelper.STOCK_HOME);
            return buildStatusJson(now, ok, ok ? "Launched stock Launcher3" : "Failed to launch Launcher3");
        } else {
            // STATUS or unknown defaults to non-mutating status read
            return buildStatusJson(now, true, "ok");
        }
    }

    private JSONObject buildStatusJson(long now, boolean ok, String message) throws Exception {
        ComponentName active = pmHelper.resolveCurrentHome();
        JSONObject j = new JSONObject();
        j.put("ok", ok);
        j.put("message", message);
        j.put("activeHome", active == null ? "none" : active.flattenToShortString());
        j.put("isCustomHome", PreferredHomeHelper.CUSTOM_HOME.equals(active));
        j.put("homeEnabled", state.homeEnabled);
        j.put("strikes", state.strikes);
        j.put("trippedReason", state.trippedReason);
        j.put("lastEvent", state.lastEvent);
        j.put("lastError", lastError);
        j.put("usbSignal", lastUsbSignal.name());
        j.put("graceRemainingSec", Math.max(0L, (bootGraceDeadlineMs - now + 999L) / 1000L));
        j.put("deadmanRemainingSec", deadmanDeadlineMs > 0L ? Math.max(0L, (deadmanDeadlineMs - now + 999L) / 1000L) : 0L);
        j.put("healthConfirmRemainingSec", healthConfirmDeadlineMs > 0L ? Math.max(0L, (healthConfirmDeadlineMs - now + 999L) / 1000L) : 0L);
        j.put("appPid", procWatch.findProcessPid(CUSTOM_PKG));
        j.put("crashesIn60s", procWatch.getCrashCountInWindow(now));
        j.put("appVersionCode", pmHelper.getPackageVersionCode(CUSTOM_PKG));
        j.put("appVersionName", pmHelper.getPackageVersionName(CUSTOM_PKG));
        return j;
    }

    private JSONObject dispatchCommand(String line) throws Exception {
        String cmd = line == null ? "" : line.trim();
        if ("VEHICLE".equals(cmd)) {
            return buildVehicleResponse();
        }
        if ("HOME_BUTTON".equals(cmd)) {
            String why = homeButton();
            return new JSONObject().put("ok", why.isEmpty()).put("message", why);
        }
        if ("SAVE_CHECK".equals(cmd)) {
            Map<String, String> now;
            directCar.everything = true;
            try { Thread.sleep(1500); } finally { directCar.everything = false; }
            synchronized (liveVehicleLock) {
                now = new LinkedHashMap<String, String>(mergedVehicleValues);
            }
            String why = CheckFile.save(directCar.describe(now) + homeLog());
            return new JSONObject().put("ok", why.isEmpty()).put("message", why.isEmpty() ? "USB에 저장했습니다" : why);
        }
        if (cmd.startsWith("WARMER|")) {
            WarmPlan p = WarmPlan.parse(cmd.substring(7));
            boolean ok = p != null && (p.toString().equals(warmer.plan.toString()) && warmerFile.isFile() || writeText(warmerFile, p.toString()));
            if (ok) warmer.plan = p;
            return new JSONObject().put("ok", ok).put("message", ok ? "warmer" : "저장하지 못했습니다");
        }
        if ("WARMER_OFF".equals(cmd)) {
            warmer.off();
            synchronized (warmerLock) { warmerLock.notifyAll(); }
            return new JSONObject().put("ok", true).put("message", "warmer");
        }
        if ("HMGAPI_MODS".equals(cmd)) {
            return handleListHmgApiLauncherEntries();
        }
        if (cmd.startsWith("SET_KEYS|")) {
            return handleSetVehicleKeysCommand(cmd.substring("SET_KEYS|".length()));
        }
        if (cmd.startsWith("ROOT_AM|")) {
            return handleRootAmCommand(cmd);
        }
        if (cmd.startsWith("CAR_CMD|")) {
            return handleCarCmdCommand(cmd);
        }
        return handleCommand(cmd);
    }

    private JSONObject handleCarCmdCommand(String raw) throws Exception {
        String[] parts = raw.split("\\|", 3);
        final String carCmd = parts.length > 1 ? parts[1].trim() : "";
        final String carArg = parts.length > 2 ? parts[2].trim() : "";
        ThreadPoolExecutor pool = carCmdPool;
        if (carCmd.isEmpty()) {
            return buildCarCmdJson(false, "Empty car command");
        }
        if (!ALLOWED_CAR_CMDS.contains(carCmd)) {
            return buildCarCmdJson(false, "Not allowed: " + carCmd);
        }
        warmer.touched(carCmd);
        if (!inFlightCarCmds.add(carCmd)) {
            return buildCarCmdJson(false, "Busy / timed out on this vehicle: " + carCmd);
        }
        final Map<String, String> snap;
        synchronized (liveVehicleLock) {
            snap = new LinkedHashMap<String, String>(mergedVehicleValues);
        }
        Callable<DirectCarServiceBridge.CommandReply> task = new Callable<DirectCarServiceBridge.CommandReply>() {
            @Override
            public DirectCarServiceBridge.CommandReply call() {
                try {
                    return directCar.executeCommand(carCmd, carArg, snap);
                } finally {
                    inFlightCarCmds.remove(carCmd);
                }
            }
        };
        Future<DirectCarServiceBridge.CommandReply> future;
        try {
            future = pool.submit(task);
        } catch (RejectedExecutionException rej) {
            if (carCmdPoolReplacements.get() < 2 && carCmdPoolReplacements.incrementAndGet() <= 2) {
                ThreadPoolExecutor fresh = createCarCmdPool();
                carCmdPool = fresh;
                try {
                    future = fresh.submit(task);
                } catch (RejectedExecutionException rej2) {
                    inFlightCarCmds.remove(carCmd);
                    return buildCarCmdJson(false, "Car control workers busy; previous commands still blocked");
                }
            } else {
                inFlightCarCmds.remove(carCmd);
                return buildCarCmdJson(false, "Car control workers busy; previous commands still blocked");
            }
        }

        DirectCarServiceBridge.CommandReply reply;
        try {
            reply = future.get(CAR_CMD_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            future.cancel(true);
            System.err.println("[HomeSwitcher] CAR_CMD timed out after " + CAR_CMD_TIMEOUT_MS + "ms: " + carCmd);
            return buildCarCmdJson(false, "Timed out (1.8s): " + carCmd + " did not respond on this vehicle");
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause();
            String errMsg = cause == null ? ee.getMessage() : cause.getMessage();
            return buildCarCmdJson(false, "Error executing " + carCmd + ": " + errMsg);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return buildCarCmdJson(false, "Interrupted: " + carCmd);
        }

        synchronized (vehiclePollLock) {
            lastVehicleDemandMs = SystemClock.elapsedRealtime();
            vehiclePollLock.notifyAll();
        }
        return buildCarCmdJson(reply.ok, reply.message);
    }

    private JSONObject buildCarCmdJson(boolean ok, String message) throws Exception {
        JSONObject j = new JSONObject();
        j.put("ok", ok);
        j.put("message", message == null ? "" : message);
        JSONObject cached = cachedVehicleJson;
        if (cached != null && cached.optJSONObject("values") != null) {
            j.put("values", cached.optJSONObject("values"));
        }
        return j;
    }

    private JSONObject handleSetVehicleKeysCommand(String raw) throws Exception {
        Set<String> hmgFiltered = new LinkedHashSet<String>();
        int validInputCount = 0;
        if (raw != null && !raw.trim().isEmpty()) {
            String[] parts = raw.split(",");
            for (String p : parts) {
                String k = p.trim();
                if (!VehicleQueryClient.isValidKey(k)) {
                    continue;
                }
                validInputCount++;
                if (VehicleQueryClient.isHmgApiDeclaredKey(k) && hmgFiltered.size() < 64) {
                    hmgFiltered.add(k);
                }
            }
        }
        boolean changed;
        synchronized (vehiclePollLock) {
            changed = !extraVehicleKeys.equals(hmgFiltered);
            if (changed) {
                extraVehicleKeys.clear();
                extraVehicleKeys.addAll(hmgFiltered);
                vehicleClient.clearQuarantine();
                if (lastVehicleDemandMs > 0L) {
                    vehiclePollLock.notifyAll();
                }
            }
        }
        JSONObject j = new JSONObject();
        j.put("ok", true);
        j.put("changed", changed);
        j.put("count", validInputCount);
        j.put("hmgCount", hmgFiltered.size());
        return j;
    }

    private JSONObject buildVehicleResponse() throws Exception {
        long now = SystemClock.elapsedRealtime();
        synchronized (vehiclePollLock) {
            lastVehicleDemandMs = now;
            if (cachedVehicleJson == null || (now - lastVehiclePollMs) > 400L) {
                vehiclePollLock.notifyAll();
            }
        }
        JSONObject cached = cachedVehicleJson;
        if (cached != null) {
            return cached;
        }
        JSONObject j = new JSONObject();
        j.put("ok", false);
        j.put("code", -1);
        j.put("error", "vehicle cache warming up");
        j.put("values", new JSONObject());
        j.put("updatedMs", 0L);
        return j;
    }

    private void publishMergedVehicleLocked() throws Exception {
        mergedVehicleValues.clear();
        for (Map.Entry<String, String> e : hmgCachedValues.entrySet()) {
            String v = e.getValue();
            if (v != null && !v.isEmpty() && !"-".equals(v)) {
                mergedVehicleValues.put(e.getKey(), v);
            }
        }
        for (Map.Entry<String, String> e : directExtValues.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (v == null || v.isEmpty() || "-".equals(v)) {
                continue;
            }
            if ("hv.soc".equals(k) || "odometer".equals(k)) {
                String existing = mergedVehicleValues.get(k);
                if (existing != null && !existing.isEmpty() && !"-".equals(existing)) {
                    continue;
                }
            }
            mergedVehicleValues.put(k, v);
        }
        for (Map.Entry<String, String> e : directFastValues.entrySet()) {
            String v = e.getValue();
            if (v != null && !v.isEmpty() && !"-".equals(v)) {
                mergedVehicleValues.put(e.getKey(), v);
            }
        }
        TemperatureNormalizer.normalizeVehicleMap(mergedVehicleValues);
        String warm = warmer.note(SystemClock.elapsedRealtime());
        if (!warm.isEmpty()) mergedVehicleValues.put("warmer.note", warm);
        strip.put(mergedVehicleValues);
        Boolean fastened = belt;
        if (fastened != null && SystemClock.elapsedRealtime() - beltAt < 15_000L) mergedVehicleValues.put("belt.passenger", fastened ? "1" : "0");
        if (cachedVehicleJson != null && mergedVehicleValues.equals(published)) return; // 그대로면 답도 글자까지 같게 두어 앱이 다시 풀지 않는다
        published = new LinkedHashMap<String, String>(mergedVehicleValues);

        JSONObject vals = new JSONObject();
        for (Map.Entry<String, String> entry : mergedVehicleValues.entrySet()) {
            vals.put(entry.getKey(), entry.getValue());
        }
        boolean valid = vals.length() > 0;
        JSONObject snap = new JSONObject();
        snap.put("ok", valid);
        snap.put("code", valid ? 0 : -1);
        snap.put("error", valid ? "" : "waiting for vehicle data");
        snap.put("values", vals);
        snap.put("updatedMs", System.currentTimeMillis());
        cachedVehicleJson = snap;
    }

    private JSONObject handleListHmgApiLauncherEntries() throws Exception {
        JSONObject resp = new JSONObject();
        JSONArray out = new JSONArray();
        File modsRoot = (modDir != null && modDir.getParentFile() != null)
                ? modDir.getParentFile()
                : new File("/data/hmgapi/mods");
        File[] children = modsRoot.listFiles();
        if (children != null) {
            Arrays.sort(children);
            for (File dir : children) {
                if (!dir.isDirectory()) {
                    continue;
                }
                if (new File(dir, ".disabled").exists()) {
                    continue;
                }
                File manifest = new File(dir, "mod.json");
                if (!manifest.isFile() || manifest.length() > 524288L) {
                    continue;
                }
                try {
                    String raw = readTextFileLimited(manifest, 524288);
                    if (raw == null || raw.isEmpty()) continue;
                    JSONObject modJson = new JSONObject(raw);
                    String modId = modJson.optString("id", dir.getName());
                    JSONObject provides = modJson.optJSONObject("provides");
                    JSONArray entries = provides == null ? null : provides.optJSONArray("launcher");
                    if (entries == null) continue;
                    String modRootCanon = dir.getCanonicalPath() + File.separator;
                    for (int i = 0; i < entries.length(); i++) {
                        JSONObject e = entries.optJSONObject(i);
                        if (e == null) continue;
                        String pkg = e.optString("package", "").trim();
                        String cls = e.optString("class", "").trim();
                        if (pkg.isEmpty() || cls.isEmpty()) continue;
                        if (cls.startsWith(".")) cls = pkg + cls;
                        String title = e.optString("title", "").trim();
                        String iconRel = e.optString("icon", "").trim();
                        String iconB64 = "";
                        if (!iconRel.isEmpty()) {
                            File iconFile = new File(dir, iconRel);
                            if (iconFile.isFile()
                                    && iconFile.getCanonicalPath().startsWith(modRootCanon)
                                    && iconFile.length() > 0L
                                    && iconFile.length() <= 262144L) {
                                byte[] png = readBytesLimited(iconFile, 262144);
                                if (png != null && png.length > 0) {
                                    iconB64 = Base64.encodeToString(png, Base64.NO_WRAP);
                                }
                            }
                        }
                        JSONObject item = new JSONObject();
                        item.put("mod", modId);
                        item.put("package", pkg);
                        item.put("class", cls);
                        item.put("title", title);
                        item.put("iconBase64", iconB64);
                        out.put(item);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        resp.put("ok", true);
        resp.put("entries", out);
        return resp;
    }

    private static String readTextFileLimited(File file, int maxBytes) throws IOException {
        byte[] raw = readBytesLimited(file, maxBytes);
        return raw == null ? null : new String(raw, "UTF-8");
    }

    private static byte[] readBytesLimited(File file, int maxBytes) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = fis.read(buf)) >= 0) {
                total += n;
                if (total > maxBytes) {
                    return null;
                }
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        } finally {
            fis.close();
        }
    }

    private JSONObject handleRootAmCommand(String raw) throws Exception {
        JSONObject resp = new JSONObject();
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 8) {
            resp.put("ok", false);
            resp.put("message", "bad ROOT_AM syntax");
            return resp;
        }
        String mode = parts[1];
        String pkg = parts[2];
        String cls = parts[3];
        String action = parts[4];
        String extraKey = parts[5];
        String extraType = parts[6];
        String extraVal = parts[7];

        if (!isSafeIdentifier(pkg) || !isSafeIdentifier(cls) || !isSafeIdentifier(action)
                || !isSafeIdentifier(extraKey) || !isSafeValue(extraVal)) {
            resp.put("ok", false);
            resp.put("message", "invalid token in ROOT_AM");
            return resp;
        }

        List<String> cmd = new ArrayList<String>();
        cmd.add("/system/bin/am");
        if ("start".equals(mode)) {
            cmd.add("start");
        } else if ("bcast".equals(mode)) {
            cmd.add("broadcast");
        } else if ("service".equals(mode)) {
            cmd.add("startservice");
        } else {
            resp.put("ok", false);
            resp.put("message", "unsupported ROOT_AM mode: " + mode);
            return resp;
        }

        if (!action.isEmpty()) {
            cmd.add("-a");
            cmd.add(action);
        }
        if (!pkg.isEmpty() && !cls.isEmpty()) {
            String fullCls = cls.startsWith(".") ? (pkg + cls) : cls;
            cmd.add("-n");
            cmd.add(pkg + "/" + fullCls);
        } else if (!pkg.isEmpty() && "bcast".equals(mode)) {
            cmd.add("-p");
            cmd.add(pkg);
        }

        if (!extraKey.isEmpty() && !extraType.isEmpty()) {
            if ("int".equals(extraType)) {
                cmd.add("--ei");
                cmd.add(extraKey);
                cmd.add(String.valueOf(Integer.parseInt(extraVal)));
            } else if ("bool".equals(extraType)) {
                cmd.add("--ez");
                cmd.add(extraKey);
                cmd.add("true".equalsIgnoreCase(extraVal) ? "true" : "false");
            } else if ("str".equals(extraType)) {
                cmd.add("-e");
                cmd.add(extraKey);
                cmd.add(extraVal);
            }
        }

        PreferredHomeHelper.CommandResult res = pmHelper.runRootCommand(cmd.toArray(new String[cmd.size()]));
        boolean ok = res.exitCode == 0 && !res.output.contains("Error:") && !res.output.contains("Exception");
        resp.put("ok", ok);
        resp.put("message", "rc=" + res.exitCode + " " + res.output);
        return resp;
    }

    private static boolean isSafeIdentifier(String s) {
        if (s == null || s.length() > 160) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '$';
            if (!ok) return false;
        }
        return true;
    }

    private static boolean isSafeValue(String s) {
        if (s == null || s.length() > 64) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            if (!ok) return false;
        }
        return true;
    }

    private volatile long lastApkSyncAttemptMtime = -1L;
    private long lastApkCheckElapsed = 0L;

    /**
     * Install the mod's APK when the installed app is older than this service expects, or when
     * an update put a newer APK file in the mod folder while this (older) service kept running:
     * the file is newer than the installed app's last update. One attempt per APK file.
     */
    private boolean needsApkSync(File apk) {
        android.content.pm.PackageInfo pi = pmHelper.getPackageInfo(CUSTOM_PKG);
        if (pi == null || pi.versionCode < EXPECTED_APP_VERSION_CODE) {
            return true;
        }
        long mtime = apk.lastModified();
        return mtime > pi.lastUpdateTime + 5000L && mtime != lastApkSyncAttemptMtime;
    }

    private void syncModApkIfNeededAsync() {
        if (modDir == null) {
            return;
        }
        final File apk = new File(modDir, "app/CarHome.apk");
        if (!apk.isFile()) {
            return;
        }
        if (!needsApkSync(apk)) {
            return;
        }
        lastApkSyncAttemptMtime = apk.lastModified();
        apkSyncInProgress = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    int installed = pmHelper.getPackageVersionCode(CUSTOM_PKG);
                    if (needsApkSync(apk)) {
                        boolean wasCustom = isCustomHomePreferred();
                        System.out.println("[HomeSwitcher] syncing Gen5WLauncher APK (" + installed + " -> " + EXPECTED_APP_VERSION_CODE + ")");
                        if (pmHelper.installApkReplace(apk)) {
                            boolean shouldRestoreCustom;
                            boolean shouldArmChooser;
                            synchronized (HomeSwitcher.this) {
                                procWatch.resetWatch();
                                shouldRestoreCustom = wasCustom
                                        || (state.homeEnabled && !state.userChoseStock && state.trippedReason.isEmpty()
                                        && isAutoActivateAllowedByModSetting());
                                shouldArmChooser = !shouldRestoreCustom
                                        && !state.userChoseStock
                                        && state.trippedReason.isEmpty();
                            }
                            if (shouldRestoreCustom) {
                                if (pmHelper.setPreferredHome(PreferredHomeHelper.CUSTOM_HOME)) {
                                    synchronized (HomeSwitcher.this) {
                                        procWatch.resetWatch();
                                        chooserArmed = false;
                                    }
                                    pmHelper.bringHomeToFront(PreferredHomeHelper.CUSTOM_HOME);
                                }
                            } else if (shouldArmChooser) {
                                boolean ready = pmHelper.clearHomePreferredActivities();
                                synchronized (HomeSwitcher.this) {
                                    chooserReady = ready;
                                    chooserRetries = 0;
                                    lastChooserRetryMs = SystemClock.elapsedRealtime();
                                    chooserArmed = true;
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    System.err.println("[HomeSwitcher] syncModApkIfNeeded error: " + t);
                } finally {
                    apkSyncInProgress = false;
                }
            }
        }, "carhome-svc-apksync");
        t.setDaemon(true);
        t.start();
    }

    private void startVehiclePoller() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                long lastExtMs = -EXTENDED_VEHICLE_POLL_MS;
                while (running) {
                    long checkNow = SystemClock.elapsedRealtime();
                    if (lastVehicleDemandMs <= 0L || (checkNow - lastVehicleDemandMs) > VEHICLE_DEMAND_WINDOW_MS) {
                        synchronized (vehiclePollLock) {
                            if (!running) {
                                break;
                            }
                            checkNow = SystemClock.elapsedRealtime();
                            if (lastVehicleDemandMs <= 0L || (checkNow - lastVehicleDemandMs) > VEHICLE_DEMAND_WINDOW_MS) {
                                try {
                                    vehiclePollLock.wait();
                                } catch (InterruptedException ignored) {
                                    break;
                                }
                                continue;
                            }
                        }
                    }
                    long loopStartMs = SystemClock.elapsedRealtime();
                    try {
                        Map<String, String> fastFresh = new LinkedHashMap<String, String>();
                        directCar.pollFast(fastFresh);
                        Map<String, String> extFresh = null;
                        if ((loopStartMs - lastExtMs) >= EXTENDED_VEHICLE_POLL_MS) {
                            lastExtMs = loopStartMs;
                            extFresh = new LinkedHashMap<String, String>();
                            directCar.pollExtended(extFresh);
                        }
                        synchronized (liveVehicleLock) {
                            // 차가 속도를 더 주지 않으면 마지막 속도를 남기지 않는다(멈췄는데 달리는 것으로 보임)
                            if (fastFresh.containsKey("speed")) {
                                lastSpeedMs = loopStartMs;
                            } else if (loopStartMs - lastSpeedMs > 1500L) {
                                directFastValues.remove("speed");
                                directFastValues.remove("moving");
                            }
                            if (!fastFresh.isEmpty()) {
                                directFastValues.putAll(fastFresh);
                            }
                            if (extFresh != null && !extFresh.isEmpty()) {
                                directExtValues.putAll(extFresh);
                            }
                            publishMergedVehicleLocked();
                        }
                    } catch (Throwable ex) {
                        System.err.println("[HomeSwitcher] direct telemetry error: " + ex);
                    }
                    long nowMs = SystemClock.elapsedRealtime();
                    lastVehiclePollMs = nowMs;
                    long intervalMs = (nowMs - lastVehicleDemandMs) <= VEHICLE_DEMAND_WINDOW_MS
                            ? FAST_VEHICLE_POLL_MS
                            : IDLE_VEHICLE_POLL_MS;
                    long elapsedMs = Math.max(0L, nowMs - loopStartMs);
                    long waitMs = Math.max(25L, intervalMs - elapsedMs);
                    synchronized (vehiclePollLock) {
                        if (!running) {
                            break;
                        }
                        try {
                            vehiclePollLock.wait(waitMs);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                }
            }
        }, "carhome-svc-telemetry");
        t.setDaemon(true);
        t.start();
    }

    private boolean isCustomHomePreferred() {
        return PreferredHomeHelper.CUSTOM_HOME.equals(pmHelper.resolveCurrentHome());
    }

    private boolean isModDisabled() {
        return modDir != null && new File(modDir, ".disabled").exists();
    }

    private boolean isBootCompleted() {
        return "1".equals(procWatch.getProp("sys.boot_completed", "0"));
    }

    private boolean isAutoActivateAllowedByModSetting() {
        try {
            if (modDir == null) return true;
            File f = new File(modDir, "settings.json");
            if (!f.isFile()) return true;
            String raw = readTextFileLimited(f, 8192);
            if (raw == null || raw.isEmpty()) return true;
            JSONObject s = new JSONObject(raw);
            return s.optBoolean("auto_activate_on_boot", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void startIpcServer() {
        Thread ipcThread = new Thread(new Runnable() {
            @Override
            public void run() {
                // 우리 앱 추가: 새 버전으로 바꿀 때 이전 서비스가 아직 자리를 잡고 있으면 비워질 때까지 다시 시도한다
                while (running && serverSocket == null) {
                    try {
                        serverSocket = new LocalServerSocket(SOCKET_NAME);
                        lastError = "";
                        System.out.println("[HomeSwitcher] IPC listening on @" + SOCKET_NAME);
                    } catch (IOException bindErr) {
                        lastError = "IPC socket bind error: " + bindErr.getMessage();
                        System.err.println("[HomeSwitcher] IPC bind error: " + bindErr);
                        SystemClock.sleep(2000L);
                    }
                }
                while (running) {
                    LocalSocket client = null;
                    try {
                        client = serverSocket.accept();
                        ipcClientPool.execute(new ClientTask(client));
                        client = null; // ownership transferred to ClientTask / RejectedExecutionHandler
                    } catch (IOException acceptErr) {
                        closeSocketQuietly(client);
                        if (!running) {
                            break;
                        }
                        lastError = "IPC accept error: " + acceptErr.getMessage();
                        System.err.println("[HomeSwitcher] IPC accept error: " + acceptErr);
                        try {
                            Thread.sleep(100L);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    } catch (Throwable t) {
                        closeSocketQuietly(client);
                        if (!running) {
                            break;
                        }
                        System.err.println("[HomeSwitcher] IPC loop error: " + t);
                        try {
                            Thread.sleep(100L);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                }
            }
        }, "carhome-svc-ipc");
        ipcThread.setDaemon(true);
        ipcThread.start();
    }

    private final class ClientTask implements Runnable {
        private final LocalSocket client;

        ClientTask(LocalSocket client) {
            this.client = client;
        }

        @Override
        public void run() {
            handleClient(client);
        }

        void closeQuietly() {
            closeSocketQuietly(client);
        }
    }

    private static final class DaemonThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicInteger seq = new AtomicInteger(1);

        DaemonThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, prefix + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    }

    private void handleClient(LocalSocket client) {
        try {
            Credentials creds = client.getPeerCredentials();
            int peerUid = creds == null ? -1 : creds.getUid();
            int allowedAppUid = pmHelper.getPackageUid(CUSTOM_PKG);
            if (peerUid != 0 && (allowedAppUid < 0 || peerUid != allowedAppUid)) {
                System.err.println("[HomeSwitcher] rejected unauthorized IPC peer uid=" + peerUid);
                return;
            }
            client.setSoTimeout(2500);
            InputStream in = client.getInputStream();
            String line = readBoundedUtf8Line(in, MAX_IPC_LINE_BYTES);
            JSONObject resp = dispatchCommand(line);
            OutputStream out = client.getOutputStream();
            out.write((resp.toString() + "\n").getBytes("UTF-8"));
            out.flush();
        } catch (Throwable t) {
            System.err.println("[HomeSwitcher] client error: " + t);
        } finally {
            closeSocketQuietly(client);
        }
    }

    private static String readBoundedUtf8Line(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(128);
        int b;
        boolean sawAny = false;
        while ((b = in.read()) != -1) {
            sawAny = true;
            if (b == '\n') {
                break;
            }
            if (b == '\r') {
                continue;
            }
            if (bos.size() >= maxBytes) {
                throw new IOException("IPC request line exceeded " + maxBytes + " bytes");
            }
            bos.write(b);
        }
        if (!sawAny && bos.size() == 0) {
            return null;
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static final Object LIBCORE_OS;
    private static final Method LIBCORE_OS_CLOSE;
    static {
        Object osObj = null;
        Method closeMethod = null;
        try {
            Class<?> libcoreCls = Class.forName("libcore.io.Libcore");
            osObj = libcoreCls.getField("os").get(null);
            if (osObj != null) {
                closeMethod = osObj.getClass().getMethod("close", FileDescriptor.class);
            }
        } catch (Throwable ignored) {
        }
        LIBCORE_OS = osObj;
        LIBCORE_OS_CLOSE = closeMethod;
    }

    /**
     * Closes an accepted LocalSocket without leaking its underlying OS file descriptor on Android 4.4 KitKat.
     * On Gen5W KitKat, LocalServerSocket.accept() never sets ownsFd=true on LocalSocketImpl, so s.close()
     * drops the Java reference while leaving the Unix domain socket FD open until EMFILE kills IPC!
     */
    private static void closeSocketQuietly(LocalSocket s) {
        if (s == null) {
            return;
        }
        try {
            FileDescriptor fd = s.getFileDescriptor();
            if (fd != null && fd.valid() && LIBCORE_OS != null && LIBCORE_OS_CLOSE != null) {
                LIBCORE_OS_CLOSE.invoke(LIBCORE_OS, fd);
            }
        } catch (Throwable ignored) {
        }
        try {
            s.close();
        } catch (Throwable ignored) {
        }
    }

    private void closeSocketQuietly() {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
