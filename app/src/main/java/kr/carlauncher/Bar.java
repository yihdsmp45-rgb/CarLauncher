package kr.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 가로 막대. 비율이 0이면 빈 막대만 그린다. */
final class Bar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int color;
    private float ratio;

    Bar(Context context, int color) {
        super(context);
        this.color = color;
    }

    void set(float next) {
        next = Math.max(0, Math.min(1, next));
        if (next == ratio) return;
        ratio = next;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), r = h / 2;
        paint.setColor(Ui.TRACK);
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, paint);
        if (ratio <= 0) return;
        paint.setColor(color);
        rect.set(0, 0, Math.max(h, w * ratio), h);
        canvas.drawRoundRect(rect, r, r, paint);
    }
}
