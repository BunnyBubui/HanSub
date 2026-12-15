package th.hansub.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;

/**
 * The HanSub mark drawn as lines: two joined speech bubbles, the source line behind and the translation in front.
 * {@link #setProgress} 0..1 draws the strokes one after another; at the end the front bubble fills in.
 * The same shapes make the launcher icon (res/drawable/ic_launcher_foreground.xml).
 */
public final class LogoView extends View {
    private float progress = 1f;
    private final Path[] strokes = new Path[3];
    private final Path[] scaled = new Path[3];
    private final Path partial = new Path();
    /** When each stroke starts and ends, as shares of progress. */
    private static final float[][] WINDOWS = {{0f, 0.55f}, {0.3f, 0.8f}, {0.6f, 0.92f}};
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LogoView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeJoin(Paint.Join.ROUND);

        // A 108-unit grid, the same as the launcher icon.
        Path back = new Path();
        back.moveTo(34f, 30f);
        back.lineTo(62f, 30f);
        back.quadTo(68f, 30f, 68f, 36f);
        back.lineTo(68f, 52f);
        back.quadTo(68f, 58f, 62f, 58f);
        back.lineTo(42f, 58f);
        back.lineTo(33f, 65f);
        back.lineTo(34f, 58f);
        back.quadTo(28f, 58f, 28f, 52f);
        back.lineTo(28f, 36f);
        back.quadTo(28f, 30f, 34f, 30f);
        back.close();
        back.moveTo(36f, 40f);
        back.lineTo(60f, 40f);
        back.moveTo(36f, 48f);
        back.lineTo(50f, 48f);
        Path front = new Path();
        front.moveTo(50f, 47f);
        front.lineTo(76f, 47f);
        front.quadTo(82f, 47f, 82f, 53f);
        front.lineTo(82f, 68f);
        front.quadTo(82f, 74f, 76f, 74f);
        front.lineTo(75f, 81f);
        front.lineTo(67f, 74f);
        front.lineTo(50f, 74f);
        front.quadTo(44f, 74f, 44f, 68f);
        front.lineTo(44f, 53f);
        front.quadTo(44f, 47f, 50f, 47f);
        front.close();
        Path lines = new Path();
        lines.moveTo(52f, 57f);
        lines.lineTo(74f, 57f);
        lines.moveTo(52f, 65f);
        lines.lineTo(66f, 65f);
        strokes[0] = back;
        strokes[1] = front;
        strokes[2] = lines;
        for (int i = 0; i < 3; i++) scaled[i] = new Path();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float s = Math.min(w, h) / 108f;
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((w - 108f * s) / 2f, (h - 108f * s) / 2f);
        for (int i = 0; i < 3; i++) {
            scaled[i].reset();
            strokes[i].transform(m, scaled[i]);
        }
        line.setStrokeWidth(3.4f * s);
        glow.setStrokeWidth(8f * s);
    }

    @Override protected void onDraw(Canvas canvas) {
        float end = Math.max(0f, Math.min(1f, (progress - 0.88f) / 0.12f));
        for (int i = 0; i < 3; i++) {
            float[] win = WINDOWS[i];
            float t = Math.max(0f, Math.min(1f, (progress - win[0]) / (win[1] - win[0])));
            if (t <= 0f) continue;
            if (i == 1 && end > 0f) {
                // The front bubble fills in, with a gap in the page colour so it sits clearly over the back one.
                glow.setColor(Glass.BG);
                glow.setAlpha(255);
                canvas.drawPath(scaled[1], glow);
                fill.setColor(Glass.ACCENT);
                fill.setAlpha((int) (255 * end));
                canvas.drawPath(scaled[1], fill);
            }
            line.setColor(i == 0 ? Glass.TEXT2 : i == 2 && end > 0f ? Glass.mix(Glass.ACCENT, Glass.ON_ACCENT, end) : Glass.ACCENT);
            drawPartial(canvas, scaled[i], ease(t));
        }
    }

    /** Draws the first {@code share} of the path's length, across all its contours. */
    private void drawPartial(Canvas canvas, Path path, float share) {
        PathMeasure measure = new PathMeasure(path, false);
        float total = 0f;
        do {
            total += measure.getLength();
        } while (measure.nextContour());
        float want = total * share;
        partial.reset();
        PathMeasure again = new PathMeasure(path, false);
        do {
            float len = again.getLength();
            if (want > 0f) again.getSegment(0f, Math.min(len, want), partial, true);
            want -= len;
        } while (again.nextContour());
        canvas.drawPath(partial, line);
    }

    private static float ease(float t) {
        float k = 1f - t;
        return 1f - k * k * k;
    }
}
