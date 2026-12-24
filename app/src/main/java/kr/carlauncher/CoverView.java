package kr.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

/** 앨범 표지 칸. 표지가 없어도 같은 자리에 음표를 둔다. */
final class CoverView extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final View note;
    private final int radius;
    private Bitmap bitmap;

    CoverView(Ui ui) {
        super(ui.context);
        radius = ui.px(16);
        note = new Icon(ui.context, Icon.NOTE, Ui.OFF);
        int size = ui.px(64);
        addView(note, new LayoutParams(size, size, android.view.Gravity.CENTER));
        setWillNotDraw(false);
        shade();
    }

    void set(Bitmap next) {
        if (next == bitmap) return;
        bitmap = next;
        note.setVisibility(next == null ? VISIBLE : GONE);
        shade();
    }

    private void shade() {
        paint.setShader(null);
        paint.setColor(Ui.KEY);
        float w = getWidth(), h = getHeight();
        rect.set(0, 0, w, h);
        if (bitmap != null && w > 0) { // 네모 칸을 꽉 채우고 남는 쪽은 가운데만
            float scale = Math.max(w / bitmap.getWidth(), h / bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate((w - bitmap.getWidth() * scale) / 2, (h - bitmap.getHeight() * scale) / 2);
            BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(m);
            paint.setShader(shader);
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        shade();
    }

    @Override protected void onDraw(Canvas canvas) { canvas.drawRoundRect(rect, radius, radius, paint); }
}
