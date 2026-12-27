package kr.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** 흰 바탕에 QR 하나. 칸 크기를 화소에 딱 맞춰 번지지 않게 한다. */
final class QrView extends View {
    private static final int QUIET = 3;
    private final Paint paint = new Paint();
    private boolean[][] code;

    QrView(Context context) { super(context); }

    /** null이면 빈 자리. */
    void set(String text) {
        code = text == null ? null : Qr.of(text);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (code == null) return;
        canvas.drawColor(Color.WHITE);
        paint.setColor(Color.BLACK);
        int cell = Math.max(1, Math.min(getWidth(), getHeight()) / (Qr.SIZE + 2 * QUIET));
        int left = (getWidth() - cell * Qr.SIZE) / 2, top = (getHeight() - cell * Qr.SIZE) / 2;
        for (int y = 0; y < Qr.SIZE; y++) for (int x = 0; x < Qr.SIZE; x++)
            if (code[y][x]) canvas.drawRect(left + x * cell, top + y * cell, left + (x + 1) * cell, top + (y + 1) * cell, paint);
    }
}
