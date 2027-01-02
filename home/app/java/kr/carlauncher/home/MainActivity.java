package kr.carlauncher.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import kr.carlauncher.home.ipc.BtAvrcp;
import kr.carlauncher.home.ipc.CarPlayFix;
import kr.carlauncher.home.ipc.MediaInfoStore;
import kr.carlauncher.home.ipc.SwitcherClient;
import kr.carlauncher.home.ipc.TelemetryModel;
import kr.carlauncher.home.ipc.WarmPlan;

/** 순정 홈 대신 뜨는 화면. 차 값은 서비스(carhome-svc)가 읽어 주고, 여기서는 보여 주고 버튼만 전한다. */
public final class MainActivity extends Activity implements Dash.Listener {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TelemetryModel telemetry = new TelemetryModel();
    private SharedPreferences prefs;
    private Dash dash;
    private NaviMap map;
    private Radio radio;
    private Look before;             // 꾸미기를 열 때의 모습
    private Bitmap photo, trying;    // 저장된 사진, 저장 전 사진
    private BroadcastReceiver songs, modes;
    private int missed = 2;          // 서비스 답을 연달아 못 받은 횟수
    private String artPath = "";
    private WarmPlan planBefore;     // 꾸미기를 열 때의 오토워머 설정
    private int planTries = 5;       // 서비스에 설정을 알려 줄 남은 횟수. 0이면 알렸거나 그만둠
    private String lowSeen = "0000"; // 이미 알린 저압 바퀴
    private String warmSeen = "";    // 이미 보인 오토워머 알림의 번호
    private boolean front;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!front) return;
            SwitcherClient.sendAsync("STATUS", s -> {
                missed = s.serviceReachable ? 0 : missed + 1;
                if (s.serviceReachable && planTries > 0 && !dash.editing) sendPlan("");
                refresh();
            });
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle state) {
        CrashRecorder.install(this);
        super.onCreate(state);
        prefs = getSharedPreferences("look", MODE_PRIVATE);
        BtAvrcp.init(this);
        dash = new Dash(this, Look.load(prefs), new Car(TelemetryModel.Snapshot.EMPTY, false), this);
        String kept = prefs.getString("warmer", "");
        WarmPlan plan = WarmPlan.parse(kept);
        if (plan != null && !plan.toString().equals(kept)) prefs.edit().putString("warmer", plan.toString()).apply(); // 옛 형식
        if (plan != null) dash.plan = plan; else planTries = 0; // 고른 적이 없으면 서비스도 꺼진 채다
        FrameLayout all = new FrameLayout(this);
        all.addView(dash);
        setContentView(all);
        map = new NaviMap(this, all, dash, prefs);
        radio = new Radio(this, () -> Open.say(this, "라디오 채널을 넘기지 못했습니다"));
        fullScreen();
        Photo.waiting(this).delete();
        new Thread(() -> {
            Bitmap b = Photo.saved(this).exists() ? Photo.read(Photo.saved(this)) : null;
            handler.post(() -> { if (photo == null) photo = b; if (trying == null) dash.setPhoto(photo); });
        }).start();
        telemetry.setListener(s -> refresh());
        songs = MediaInfoStore.newReceiver();
        registerReceiver(songs, MediaInfoStore.filter());
        modes = new BroadcastReceiver() { // 점검 기록용: 서비스가 읽은 드라이브 모드 번호와 견준다
            @Override public void onReceive(android.content.Context c, Intent i) {
                Object m = i.getExtras() == null ? null : i.getExtras().get("DriveMode");
                Notes.add(c, "드라이브 모드 방송 " + m);
            }
        };
        registerReceiver(modes, new android.content.IntentFilter("com.hkmc.intent.action.DRIVE_MODE_CHANGED"));
    }

    @Override protected void onResume() {
        super.onResume();
        front = true;
        fullScreen();
        telemetry.start();
        MediaInfoStore.requestRefresh(this);
        CarPlayFix.ensureBound();
        handler.removeCallbacks(tick);
        handler.post(tick);
        map.start();
    }

    @Override protected void onPause() {
        front = false;
        map.stop();
        handler.removeCallbacks(tick);
        telemetry.stop();
        dash.seat("");
        if (dash.editing) cancel();
        super.onPause();
    }

    @Override protected void onDestroy() {
        map.close();
        radio.close();
        telemetry.setListener(null);
        telemetry.stop();
        handler.removeCallbacksAndMessages(null);
        BtAvrcp.release();
        unregisterReceiver(songs);
        unregisterReceiver(modes);
        super.onDestroy();
    }

    /** 이미 떠 있을 때 HOME을 누르면 꾸미기를 닫는다. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        dash.seat("");
        if (dash.editing) cancel();
    }

    /** 홈이라 뒤로 갈 곳이 없다. */
    @Override public void onBackPressed() { dash.seat(""); if (dash.editing) cancel(); }

    @Override public void onWindowFocusChanged(boolean has) { if (has) fullScreen(); }

    private void fullScreen() { getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN); }

    void note(String text) { dash.note(text); }

    private void refresh() {
        TelemetryModel.Snapshot s = telemetry.getLatest();
        boolean linked = missed < 2;
        Car car = new Car(s, linked);
        dash.show(car, linked);
        dash.ask(dash.look.fuel == 0 && !car.moving()); // 유종을 아직 안 골랐으면 멈춰 있을 때 묻는다
        if (dash.editing && car.moving()) {
            cancel();
            Open.say(this, "출발해서 SETUP을 닫았습니다");
        }
        if (linked && !car.lowKey().equals(lowSeen)) {
            boolean more = false;
            for (int i = 0; i < 4; i++) more |= car.lowKey().charAt(i) > lowSeen.charAt(i);
            lowSeen = car.lowKey();
            if (more) Open.say(this, car.lowTires() + ". 안전한 곳에서 확인하세요");
        }
        String warm = linked ? s.getRaw("warmer.note") : "";
        int bar = warm.indexOf('|');
        if (bar > 0 && !warm.substring(0, bar).equals(warmSeen)) {
            warmSeen = warm.substring(0, bar);
            dash.warmed(warm.substring(bar + 1));
        }
        String path = CarPlayFix.art(s, "bt.art", s.getRaw("bt.art"));
        if (!CarPlayFix.show(s, "bt.art", path)) path = "";
        if (path.equals(artPath)) return;
        artPath = path;
        String now = path;
        if (path.isEmpty()) { dash.setArt(null); return; }
        new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(now, o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 420);
            Bitmap b = BitmapFactory.decodeFile(now, o);
            handler.post(() -> { if (now.equals(artPath)) dash.setArt(b); });
        }).start();
    }

    // ---- 버튼 ----

    @Override public void tap(String id) {
        switch (id) {
            case "projection": Open.projection(this, telemetry.getLatest().getRaw("phone.aa")); break;
            case "map": if (!dash.editing) Open.navi(this); break;
            case "navi": Open.navi(this); break;
            case "phone": Open.phone(this); break;
            case "radio": radio.press(() -> { if (front) Open.radio(this); }, text -> Open.say(this, text)); break;
            case "stock":
                SwitcherClient.sendAsync("STAY_STOCK", s -> { }); // 시동 직후라면 서비스가 다시 덮지 않게
                Open.stockHome(this);
                break;
            case "seat_driver": dash.seat("driver"); break;
            case "seat_passenger": dash.seat("passenger"); break;
            case "seat:close": dash.seat(""); break;
            case "palette": open(); break;
            case "speedo": if (!dash.editing) dash.flip(); break;
            case "save": save(); break;
            case "cancel": cancel(); break;
            case "reset":
                if (dash.tab == 0) dash.look = dash.look.first();
                else if (dash.tab == 2) dash.plan.only = false;
                else if (dash.tab == 3) dash.look.strip = true;
                else { boolean only = dash.plan.only; dash.plan = new WarmPlan(); dash.plan.only = only; }
                dash.repaint();
                break;
            case "warm:off":
                dash.warmed("");
                SwitcherClient.sendAsync("WARMER_OFF", s -> Open.say(this, s.serviceReachable ? "오토워머가 켠 것을 껐습니다" : "차량 서비스와 연결되지 않았습니다"));
                break;
            case "ask1": case "ask2": case "ask3": case "ask4":
                dash.look.fuel = id.charAt(3) - '0';
                if (!dash.look.save(prefs)) Open.say(this, "저장하지 못했습니다");
                dash.ask(false);
                break;
            default: send(id);
        }
    }

    /** 순정 홈을 길게 누르면 시동 때 나올 홈을 바꾼다. 나머지는 길게 눌러도 한 번 누른 것과 같다. */
    @Override public void hold(String id) {
        if ("speedo".equals(id)) { // 속도계를 길게 누르면 점검 기록을 USB에
            if (dash.editing) return;
            Open.say(this, "기록하고 있습니다. 15초쯤 걸립니다");
            SwitcherClient.sendAsync("SAVE_CHECK", s -> Open.say(this, !s.serviceReachable ? "차량 서비스와 연결되지 않았습니다" : s.message));
            return;
        }
        if (!"stock".equals(id)) { if (!dash.editing) tap(id); return; }
        SwitcherClient.sendAsync("TOGGLE_HOME", s -> {
            if (!s.serviceReachable) Open.say(this, "차량 서비스와 연결되지 않았습니다");
            else if (!s.message.isEmpty()) Open.say(this, s.message);
        });
    }

    private void send(String id) {
        String cmd = id, arg = "";
        if (id.startsWith("seat:")) { // seat:heat:3. 끄기는 seat:heat:0이고 통풍도 함께 꺼진다
            String[] p = id.split(":");
            cmd = "seat_" + p[1] + "_" + dash.seat + "_set";
            arg = p[2];
            dash.seat("");
        }
        if ("media_center".equals(id)) {
            if (CarPlayFix.handleCenter(id)) return;
            if ("bt".equals(MediaInfoStore.currentSource()) && BtAvrcp.togglePlayPause(MediaInfoStore.isPlayingNow())) return;
            cmd = MediaInfoStore.resolveCarCommand(id);
        }
        if (("media_prev".equals(id) || "media_next".equals(id)) && "radio".equals(MediaInfoStore.currentSource())) {
            radio.skip("media_next".equals(id));
            return;
        }
        SwitcherClient.sendCarCommandAsync(cmd, arg, (ok, message) -> {
            telemetry.requestImmediateRefresh();
            if (ok || message != null && message.startsWith("Busy")) return; // 앞 명령이 아직 가는 중
            android.util.Log.w("CarHome", id + ": " + message);
            Open.say(this, message != null && message.startsWith("IPC") ? "차량 서비스와 연결되지 않았습니다" : "차가 이 버튼에 답하지 않았습니다");
        });
    }

    // ---- SETUP ----

    private void open() {
        if (dash.editing) return;
        if (dash.car.moving()) { Open.say(this, "SETUP은 멈춰 있을 때만 열립니다"); return; }
        before = dash.look.copy();
        planBefore = dash.plan.copy();
        dash.edit(true);
    }

    @Override public void photo() {
        new Thread(() -> {
            Bitmap b = Photo.fromUsb(this);
            handler.post(() -> {
                if (!dash.editing) return;
                if (b != null) {
                    trying = b;
                    dash.look.size = 100;
                    dash.look.lift = 0;
                    dash.look.strength = Photo.cut(b) ? 100 : 60;
                } else if (trying == null && photo == null) {
                    Open.say(this, "USB의 CarLauncher 폴더에 car.png를 넣으세요");
                    return;
                }
                dash.look.car = Look.PHOTO;
                dash.setPhoto(trying != null ? trying : photo);
                dash.repaint();
            });
        }).start();
    }

    private void save() {
        boolean ok = true;
        if (trying != null) {
            ok = Photo.waiting(this).renameTo(Photo.saved(this));
            if (ok) photo = trying;
            trying = null;
        }
        ok &= dash.look.save(prefs);
        boolean plan = !dash.plan.toString().equals(planBefore.toString());
        if (plan) ok &= prefs.edit().putString("warmer", dash.plan.toString()).commit();
        dash.setPhoto(photo);
        dash.edit(false);
        map.stop();
        map.forgive();
        map.start();
        WarmPlan was = planBefore.copy();
        was.only = dash.plan.only;
        if (ok && plan) { planTries = 5; sendPlan(dash.plan.on && !was.toString().equals(dash.plan.toString()) ? "저장했습니다. 다음 시동부터 켭니다" : "저장했습니다"); }
        else Open.say(this, ok ? "저장했습니다" : "저장하지 못했습니다");
    }

    /** 오토워머 설정을 서비스에 알린다. 못 알렸으면 tick이 다시 한다. */
    private void sendPlan(String say) {
        planTries--;
        String sent = dash.plan.toString();
        SwitcherClient.sendAsync("WARMER|" + sent, s -> {
            boolean ok = s.serviceReachable && s.ok && s.message.equals("warmer");
            if (ok && sent.equals(prefs.getString("warmer", ""))) planTries = 0;
            if (!say.isEmpty()) Open.say(this, ok ? say : "저장했지만 차량 서비스에 아직 전하지 못했습니다");
        });
    }

    private void cancel() {
        trying = null;
        Photo.waiting(this).delete();
        dash.look = before;
        dash.plan = planBefore;
        dash.setPhoto(photo);
        dash.edit(false);
        dash.repaint();
    }
}
