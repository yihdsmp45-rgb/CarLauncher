package kr.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** 24×24 좌표로 그린 단색 아이콘. 벡터 그림은 안드로이드 5.0부터라 직접 그린다. M·L·C·Z(절대 좌표)만 쓴다. */
final class Icon extends View {
    static final String PREVIOUS = "M 5 5 L 8 5 L 8 19 L 5 19 Z M 20 5 L 20 19 L 9 12 Z";
    static final String NEXT = "M 16 5 L 19 5 L 19 19 L 16 19 Z M 4 5 L 4 19 L 15 12 Z";
    static final String PLAY = "M 6 3 L 6 21 L 21 12 Z";
    static final String PAUSE = "M 6 4 L 10 4 L 10 20 L 6 20 Z M 14 4 L 18 4 L 18 20 L 14 20 Z";
    static final String NAVI = "M 12 2 L 4 21 L 12 17 L 20 21 Z";
    static final String PHONE = "M 4 3 L 9 3 L 11 8 L 8 10 C 9.3 12.6 11.4 14.7 14 16 L 16 13 L 21 15 L 21 20 "
            + "C 21 21 20 21 19 21 C 10 21 3 14 3 5 C 3 4 3 3 4 3 Z";
    static final String RADIO = "M 4 8 L 20 8 L 20 20 L 4 20 Z M 6 5 L 17 2 L 17.6 4 L 9 7 L 6 7 Z "
            + "M 7 11 L 7 13 L 17 13 L 17 11 Z M 7 16 L 7 18 L 12 18 L 12 16 Z";
    static final String NOTE = "M 9 4 L 19 2 L 19 16 C 19 18 17.5 19 16 19 C 14.5 19 13 18.2 13 16.8 C 13 15.3 14.6 14.4 17 14.6 "
            + "L 17 6.5 L 11 7.7 L 11 19 C 11 21 9.5 22 8 22 C 6.5 22 5 21.2 5 19.8 C 5 18.3 6.6 17.4 9 17.6 Z";
    static final String HOME = "M 3 11 L 12 3 L 21 11 L 21 21 L 15 21 L 15 15 L 9 15 L 9 21 L 3 21 Z";

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Path path;
    private Path scaled; // 화면 크기로 키운 모양. 4.4는 캔버스를 키우면 테두리가 깨진다
    private String data;

    Icon(Context context, String data, int color) {
        super(context);
        paint.setColor(color);
        set(data);
    }

    void set(String next) {
        if (next.equals(data)) return;
        data = next;
        path = parse(next);
        scaled = null;
        invalidate();
    }

    private static Path parse(String data) {
        Path p = new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        String[] t = data.trim().split("\\s+");
        for (int i = 0; i < t.length; ) {
            char command = t[i++].charAt(0);
            if (command == 'M') { p.moveTo(f(t, i), f(t, i + 1)); i += 2; }
            else if (command == 'L') { p.lineTo(f(t, i), f(t, i + 1)); i += 2; }
            else if (command == 'C') { p.cubicTo(f(t, i), f(t, i + 1), f(t, i + 2), f(t, i + 3), f(t, i + 4), f(t, i + 5)); i += 6; }
            else p.close();
        }
        return p;
    }

    private static float f(String[] t, int i) { return Float.parseFloat(t[i]); }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { scaled = null; }

    @Override protected void onDraw(Canvas canvas) {
        if (scaled == null) {
            float size = Math.min(getWidth(), getHeight());
            Matrix m = new Matrix();
            m.setScale(size / 24, size / 24);
            m.postTranslate((getWidth() - size) / 2, (getHeight() - size) / 2);
            scaled = new Path();
            path.transform(m, scaled);
            scaled.setFillType(path.getFillType());
        }
        canvas.drawPath(scaled, paint);
    }
}
