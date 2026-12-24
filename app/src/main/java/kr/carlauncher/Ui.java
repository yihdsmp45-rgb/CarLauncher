package kr.carlauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 시안(design/mockup.html)의 1920×720 치수를 실제 화면 크기에 맞춰 바꿔 그린다. */
final class Ui {
    static final int BACK = 0xFF0D1114, PANEL = 0xFF171D22, KEY = 0xFF26303A, KEY_DOWN = 0xFF3B4A58, TRACK = 0xFF2B353F;
    static final int TEXT = 0xFFEEF1F4, DIM = 0xFF9AA7B3, OFF = 0xFF6B7782, GREEN = 0xFF5CC8A4, GREEN_DOWN = 0xFF8ADCC0, AMBER = 0xFFF0B45A;
    static final int FILL = LinearLayout.LayoutParams.MATCH_PARENT, WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    final Context context;
    private final float scale;

    Ui(Context context, int width, int height) {
        this.context = context;
        scale = Math.min(width / 1920f, height / 720f);
    }

    int px(float design) { return Math.round(design * scale); }

    LinearLayout box(boolean vertical) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setBaselineAligned(false);
        return box;
    }

    LinearLayout panel(boolean vertical, int padX, int padY) {
        LinearLayout panel = box(vertical);
        panel.setBackgroundDrawable(round(PANEL, 20));
        panel.setPadding(px(padX), px(padY), px(padX), px(padY));
        return panel;
    }

    TextView text(String value, float size, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** 누르는 칸. 안에 아이콘이나 글자를 넣는다. */
    LinearLayout key(int color, int down, String description) {
        LinearLayout key = box(true);
        key.setGravity(Gravity.CENTER);
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_pressed}, round(down, 16));
        back.addState(new int[] {android.R.attr.state_focused}, round(down, 16));
        back.addState(new int[0], round(color, 16));
        key.setBackgroundDrawable(back);
        key.setClickable(true);
        key.setFocusable(true);
        key.setContentDescription(description);
        return key;
    }

    /** 크기는 시안 치수. FILL·WRAP은 그대로, weight가 있으면 남는 자리를 나눈다. */
    LinearLayout.LayoutParams at(int width, int height, float weight) {
        return new LinearLayout.LayoutParams(width > 0 ? px(width) : width, height > 0 ? px(height) : height, weight);
    }

    LinearLayout.LayoutParams left(LinearLayout.LayoutParams p, int gap) { p.leftMargin = px(gap); return p; }
    LinearLayout.LayoutParams top(LinearLayout.LayoutParams p, int gap) { p.topMargin = px(gap); return p; }

    /** 화면 아래쪽에 잠깐 띄우는 안내. */
    TextView notice() {
        TextView t = text("", 32, BACK, true);
        t.setBackgroundDrawable(round(TEXT, 16));
        t.setPadding(px(36), px(24), px(36), px(24));
        t.setVisibility(View.GONE);
        return t;
    }

    View space() { return new View(context); }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(radius));
        return d;
    }
}
