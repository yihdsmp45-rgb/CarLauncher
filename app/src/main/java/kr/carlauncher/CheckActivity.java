package kr.carlauncher;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** 차량 점검: 무엇이 읽히고 막히는지 한눈에. 노트북 없이 화면 사진만 찍어 오면 되게 만든다. */
public class CheckActivity extends Activity {
    private static final int VALUES = 0, CHANGES = 1, NAMES = 2;
    private static final int COLUMNS = 2, LINES = 14;
    private static final long TICK_MS = 500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private final TextView[][] cells = new TextView[COLUMNS * LINES][2];
    private final TextView[] tabs = new TextView[3];

    private FrameLayout root;
    private CarData car;
    private TextView summary, record, page;
    private View clear;
    private int tab, first;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        car = CarData.get(this);
        if (state != null) tab = state.getInt("tab");
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BACK);
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) handler.post(this::build);
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) { state.putInt("tab", tab); }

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
        car.wake(); // 남은 기록을 저장하고, 기록 중이면 이어서 읽는다
        super.onPause();
    }

    private void build() {
        if (root.getWidth() == 0 || root.getHeight() == 0) return;
        Ui ui = new Ui(this, root.getWidth(), root.getHeight());
        LinearLayout screen = ui.box(true);
        screen.setPadding(ui.px(24), ui.px(20), ui.px(24), ui.px(20));

        LinearLayout top = ui.box(false);
        String[] titles = {"읽은 값", "바뀌는 값", "차에 있는 이름"};
        for (int i = 0; i < tabs.length; i++) {
            final int to = i;
            tabs[i] = button(ui, top, titles[i], 250, i > 0, () -> { tab = to; first = 0; refresh(); });
        }
        top.addView(ui.space(), ui.at(0, 1, 1));
        clear = (View) button(ui, top, "지우기", 170, true, () -> car.worker.post(car.recorder::clear)).getParent();
        record = button(ui, top, "", 250, true, () -> {
            car.record(!car.recorder.recording);
            refresh();
        });
        page = button(ui, top, "", 210, true, () -> { first += COLUMNS * LINES; refresh(); });
        button(ui, top, "닫기", 150, true, this::finish);
        screen.addView(top, ui.at(Ui.FILL, 72, 0));

        summary = ui.text("", 26, Ui.DIM, false);
        screen.addView(summary, ui.top(ui.at(Ui.FILL, Ui.WRAP, 0), 14));

        LinearLayout table = ui.box(false);
        for (int c = 0; c < COLUMNS; c++) {
            LinearLayout column = ui.panel(true, 24, 8);
            for (int l = 0; l < LINES; l++) {
                LinearLayout line = ui.box(false);
                line.setGravity(android.view.Gravity.CENTER_VERTICAL);
                TextView[] cell = cells[c * LINES + l];
                cell[0] = ui.text("", 26, Ui.DIM, false);
                cell[1] = ui.text("", 26, Ui.TEXT, true);
                cell[1].setGravity(android.view.Gravity.RIGHT);
                line.addView(cell[0], ui.at(0, Ui.WRAP, 1));
                line.addView(cell[1], ui.left(ui.at(0, Ui.WRAP, 1), 16));
                column.addView(line, ui.at(Ui.FILL, 0, 1));
            }
            table.addView(column, c == 0 ? ui.at(0, Ui.FILL, 1) : ui.left(ui.at(0, Ui.FILL, 1), 20));
        }
        screen.addView(table, ui.top(ui.at(Ui.FILL, 0, 1), 14));
        root.removeAllViews();
        root.addView(screen);
        refresh();
    }

    private TextView button(Ui ui, LinearLayout row, String label, int width, boolean gap, Runnable action) {
        LinearLayout key = ui.key(Ui.KEY, Ui.KEY_DOWN, label);
        TextView text = ui.text(label, 28, Ui.TEXT, false);
        key.addView(text, ui.at(Ui.WRAP, Ui.WRAP, 0));
        key.setOnClickListener(v -> action.run());
        row.addView(key, gap ? ui.left(ui.at(width, Ui.FILL, 0), 12) : ui.at(width, Ui.FILL, 0));
        return text;
    }

    private void refresh() {
        if (summary == null) return;
        for (int i = 0; i < tabs.length; i++) tabs[i].setTextColor(i == tab ? Ui.GREEN : Ui.TEXT);
        clear.setVisibility(tab == CHANGES ? View.VISIBLE : View.INVISIBLE);
        ((View) record.getParent()).setVisibility(tab == CHANGES ? View.VISIBLE : View.INVISIBLE);
        record.setText(car.recorder.recording ? "기록 끝내기" : "주행 기록 시작");
        record.setTextColor(car.recorder.recording ? Ui.AMBER : Ui.TEXT);

        List<String[]> rows = tab == VALUES ? values() : tab == CHANGES ? changes() : names();
        int size = COLUMNS * LINES, pages = Math.max(1, (rows.size() + size - 1) / size);
        if (first >= pages * size) first = 0;
        ((View) page.getParent()).setVisibility(pages > 1 ? View.VISIBLE : View.INVISIBLE);
        page.setText("다음 " + (first / size + 1) + "/" + pages);
        for (int i = 0; i < size; i++) {
            String[] row = first + i < rows.size() ? rows.get(first + i) : new String[] {"", "", ""};
            cells[i][0].setText(row[0]);
            cells[i][1].setText(row[1]);
            cells[i][1].setVisibility(tab == NAMES ? View.GONE : View.VISIBLE);
            cells[i][0].setTextColor(tab == NAMES && row[2].length() > 0 ? Ui.GREEN : Ui.DIM);
            cells[i][1].setTextColor(row[2].length() > 0 ? Ui.GREEN : Ui.OFF);
        }
    }

    /** 이름, 값, 읽혔으면 표시. */
    private List<String[]> values() {
        summary.setText("초록은 읽힌 값, 회색은 안 읽힌 이유입니다. 이 화면을 사진으로 찍어 주세요. (안드로이드 " + Build.VERSION.RELEASE + " · " + root.getWidth() + "×" + root.getHeight() + ")");
        return Values.of(car);
    }

    private List<String[]> changes() {
        List<Recorder.Item> items = car.recorder.items;
        int changed = 0;
        List<String[]> rows = new ArrayList<>();
        for (Recorder.Item i : items) {
            if (i.changes > 0) changed++;
            rows.add(new String[] {i.target + " · " + i.method, i.changes > 0 ? i.history : i.value, i.changes > 0 ? "o" : ""});
        }
        summary.setText(items.isEmpty() ? "관련된 읽기 항목을 찾지 못했습니다."
                : "항목 " + items.size() + "개 중 " + changed + "개가 바뀌었습니다(초록, 위쪽). 오토홀드 버튼을 눌러 새로 바뀌는 줄을 보세요.");
        return rows;
    }

    private List<String[]> names() {
        List<String> names = CarNames.found;
        if (names == null) {
            summary.setText("순정 프로그램에서 기어·오토홀드 이름을 찾는 중입니다.");
            CarNames.start();
            return new ArrayList<>();
        }
        summary.setText(names.get(0) + ". 초록은 오토홀드로 보이는 이름입니다. 모든 쪽을 사진으로 찍어 주세요.");
        List<String[]> rows = new ArrayList<>();
        for (String n : names.subList(1, names.size())) rows.add(new String[] {n, "", CarNames.HOLD.matcher(n).find() ? "o" : ""});
        return rows;
    }
}
