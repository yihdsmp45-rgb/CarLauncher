package kr.carlauncher;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

/** 자동 점검: 안내대로 따라 하면 값을 앱이 적고, 끝나면 USB에 저장하고 QR로도 보여 준다. */
public class AutoCheckActivity extends Activity {
    private static final int HOME = 0, STEPS = 1, RESULT = 2, ACROSS = 3, PARKED_KMH = 5;
    private static final long TICK_MS = 500, NOTICE_MS = 4000;
    private static final String PEDAL = "브레이크 페달을 꽉 밟은 채로 하세요";
    /** 기록에 남길 이름, 할 일, 덧붙이는 말. */
    private static final String[][] STEP = {
        {"P·브레이크 걸림", "기어를 P에 두고 주차 브레이크를 거세요", "시동은 켜 둡니다"},
        {"R", "기어를 R에 넣으세요", PEDAL},
        {"N", "기어를 N에 넣으세요", PEDAL},
        {"D", "기어를 D에 넣으세요", PEDAL},
        {"다시 P", "기어를 다시 P에 넣으세요", PEDAL},
        {"브레이크 풀림", "P에 둔 채 주차 브레이크를 푸세요", "평평한 곳에서, 페달을 꽉 밟은 채로 하세요"},
        {"브레이크 다시 걸림", "주차 브레이크를 다시 거세요", "걸린 뒤에는 페달에서 발을 떼도 됩니다"},
        {"오토홀드 켬", "오토홀드 버튼을 눌러 켜세요", "안전벨트를 매야 켜질 수 있습니다"},
        {"오토홀드 끔", "오토홀드 버튼을 다시 눌러 끄세요", "계기판의 표시가 꺼지면 됩니다"},
        {"곡 버튼", "휴대폰으로 노래를 틀어 주세요", "누르면 앱이 다음 곡과 재생/정지를 직접 눌러 봅니다"},
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private final Runnable hideNotice = () -> this.notice.setVisibility(View.GONE);

    private FrameLayout root;
    private CarData car;
    private int state = HOME, step, page;
    private boolean busy, parkedDone;
    private String usb = "";
    private List<String> pieces = Collections.emptyList();

    private TextView title, notice, driveTitle, driveNote, next;
    private final QrView[] codes = new QrView[ACROSS];

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        car = CarData.get(this);
        CarNames.start();
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BACK);
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) handler.post(this::build);
        });
    }

    @Override protected void onResume() {
        super.onResume();
        car.recorder.watching = true;
        car.start();
        handler.post(tick);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        car.recorder.watching = false;
        car.stop();
        car.wake();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (busy) return;
        if (state == HOME) super.onBackPressed();
        else show(HOME);
    }

    private void show(int to) {
        state = to;
        build();
    }

    private void build() {
        if (root.getWidth() == 0 || root.getHeight() == 0) return;
        Ui ui = new Ui(this, root.getWidth(), root.getHeight());
        LinearLayout screen = ui.box(true);
        screen.setPadding(ui.px(24), ui.px(20), ui.px(24), ui.px(20));
        LinearLayout top = ui.box(false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        title = ui.text("", 32, Ui.TEXT, false);
        top.addView(title, ui.at(0, Ui.WRAP, 1));
        next = null;
        if (state == HOME) button(ui, top, "자세히 보기", 250, () -> startActivity(new Intent(this, CheckActivity.class)));
        if (state == RESULT && pages() > 1) next = button(ui, top, "", 250, () -> { page = (page + 1) % pages(); turn(); });
        button(ui, top, state == HOME ? "닫기" : "뒤로", 150, this::onBackPressed);
        screen.addView(top, ui.at(Ui.FILL, 72, 0));
        screen.addView(state == HOME ? home(ui) : state == STEPS ? step(ui) : result(ui), ui.top(ui.at(Ui.FILL, 0, 1), 14));
        root.removeAllViews();
        root.addView(screen);
        notice = ui.notice();
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = ui.px(220);
        root.addView(notice, at);
        refresh();
        if (state == RESULT) turn();
    }

    private TextView button(Ui ui, LinearLayout row, String label, int width, Runnable action) {
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY_DOWN, label);
        TextView text = ui.text(label, 28, Ui.TEXT, false);
        key.addView(text, ui.at(Ui.WRAP, Ui.WRAP, 0));
        key.setOnClickListener(v -> action.run());
        row.addView(key, ui.left(ui.at(width, Ui.FILL, 0), 12));
        return text;
    }

    private View home(Ui ui) {
        LinearLayout row = ui.box(false);
        card(ui, row, "1. 주차 점검", "주차한 채 안내대로 따라 합니다", () -> {
            if (moving()) return;
            car.worker.post(car::clearSteps);
            step = 0;
            show(STEPS);
        });
        TextView[] drive = card(ui, row, "", "", () -> { car.record(!car.recorder.recording); refresh(); });
        driveTitle = drive[0];
        driveNote = drive[1];
        card(ui, row, "3. 결과 보기", "USB에 저장하고 QR로 보여 줍니다", this::finishCheck);
        return row;
    }

    private static TextView[] card(Ui ui, LinearLayout row, String name, String note, Runnable action) {
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY_DOWN, name);
        TextView a = ui.text(name, 48, Ui.TEXT, true), b = ui.text(note, 28, Ui.DIM, false);
        key.addView(a, ui.at(Ui.WRAP, Ui.WRAP, 0));
        key.addView(b, ui.top(ui.at(Ui.WRAP, Ui.WRAP, 0), 24));
        key.setOnClickListener(v -> action.run());
        row.addView(key, row.getChildCount() == 0 ? ui.at(0, Ui.FILL, 1) : ui.left(ui.at(0, Ui.FILL, 1), 20));
        return new TextView[] {a, b};
    }

    private View step(Ui ui) {
        LinearLayout p = ui.panel(true, 32, 28);
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        TextView what = ui.text(busy ? "곡 버튼을 눌러 보는 중입니다" : STEP[step][1], 72, Ui.TEXT, true);
        what.setGravity(Gravity.CENTER);
        p.addView(what, ui.at(Ui.FILL, Ui.WRAP, 0));
        TextView note = ui.text(busy ? "약 10초 걸립니다. 노래가 넘어가고 잠깐 멈출 수 있습니다" : STEP[step][2], 36, Ui.AMBER, false);
        note.setGravity(Gravity.CENTER);
        p.addView(note, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 28));
        p.addView(ui.space(), ui.at(Ui.FILL, 0, 1));
        LinearLayout keys = ui.box(false);
        keys.setVisibility(busy ? View.INVISIBLE : View.VISIBLE);
        LinearLayout skip = ui.key(Ui.KEY, Ui.KEY_DOWN, "건너뛰기"), done = ui.key(Ui.GREEN, Ui.GREEN_DOWN, "했습니다");
        skip.addView(ui.text("건너뛰기", 40, Ui.TEXT, false), ui.at(Ui.WRAP, Ui.WRAP, 0));
        done.addView(ui.text("했습니다", 40, Ui.BACK, true), ui.at(Ui.WRAP, Ui.WRAP, 0));
        skip.setOnClickListener(v -> {
            if (busy) return;
            String name = STEP[step][0];
            car.worker.post(() -> car.log.note("## " + name + " 건너뜀"));
            forward();
        });
        done.setOnClickListener(v -> did());
        keys.addView(skip, ui.at(0, Ui.FILL, 1));
        keys.addView(done, ui.left(ui.at(0, Ui.FILL, 2), 20));
        p.addView(keys, ui.at(Ui.FILL, 140, 0));
        return p;
    }

    private void did() {
        if (busy || moving()) return;
        busy = true;
        String name = STEP[step][0];
        if (step < STEP.length - 1) {
            car.capture(name, null, () -> { busy = false; forward(); });
            return;
        }
        build();
        car.keys.test(result -> car.capture(name, result, () -> { busy = false; forward(); }));
    }

    private void forward() {
        if (++step < STEP.length) {
            build();
            return;
        }
        parkedDone = true;
        show(HOME);
    }

    private boolean moving() {
        if (car.kmh() <= PARKED_KMH) return false;
        say("주차한 뒤에 할 수 있습니다");
        return true;
    }

    private void finishCheck() {
        if (busy || moving()) return;
        if (car.recorder.recording) car.record(false);
        if (CarNames.found == null) { say("순정 파일을 찾는 중입니다. 잠시 뒤 다시 눌러 주세요"); return; }
        busy = true;
        say("결과를 모으는 중입니다");
        car.report(root.getWidth() + "x" + root.getHeight(), (saved, why, list) -> {
            busy = false;
            usb = saved ? "USB에 저장했습니다. QR은 찍지 않아도 됩니다" : why + ". QR을 사진으로 찍어 주세요";
            pieces = list;
            page = 0;
            show(RESULT);
        });
    }

    private View result(Ui ui) {
        LinearLayout row = ui.box(false);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < ACROSS; i++) {
            codes[i] = new QrView(this);
            row.addView(codes[i], i == 0 ? ui.at(584, 584, 0) : ui.left(ui.at(584, 584, 0), 40));
        }
        return row;
    }

    private int pages() { return (pieces.size() + ACROSS - 1) / ACROSS; }

    private void turn() {
        for (int i = 0; i < ACROSS; i++) codes[i].set(page * ACROSS + i < pieces.size() ? pieces.get(page * ACROSS + i) : null);
        if (next != null) next.setText("다음 장 " + (page + 1) + "/" + pages());
    }

    private void refresh() {
        if (title == null) return;
        if (state == STEPS) title.setText("주차 점검 " + (step + 1) + " / " + STEP.length);
        else if (state == RESULT) title.setText(usb);
        else {
            title.setText(parkedDone ? "주차 점검을 마쳤습니다. 이어서 주행 기록을 시작하거나 결과를 보세요" : "차량 점검");
            boolean on = car.recorder.recording;
            driveTitle.setText(on ? "2. 주행 기록 끝내기" : "2. 주행 기록 시작");
            driveTitle.setTextColor(on ? Ui.AMBER : Ui.TEXT);
            int minutes = car.driveSeconds / 60;
            driveNote.setText(on ? "기록 중 · " + minutes + "분" : car.driveSeconds > 0 ? "기록해 둔 주행 " + minutes + "분 · 누르면 새로 시작" : "출발 전에 누르고 그냥 달립니다");
        }
    }

    private void say(String message) {
        notice.setText(message);
        notice.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideNotice);
        handler.postDelayed(hideNotice, NOTICE_MS);
    }
}
