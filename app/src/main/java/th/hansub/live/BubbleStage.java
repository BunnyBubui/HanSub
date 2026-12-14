package th.hansub.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.Choreographer;
import android.view.View;

import th.hansub.live.motion.BubbleChoreography;
import th.hansub.live.motion.MotionSpec;

/**
 * The onboarding's moving bubbles. Positions come from {@link BubbleChoreography} (tested in plain Java); this view
 * only draws them. The slow drift loop runs on Choreographer and only while the view is attached, shown, the window
 * has focus and ambient motion is allowed. Otherwise it draws a still frame, redrawn only when the page moves.
 * Every bubble is a pill drawn with shared paints, so a frame allocates nothing.
 */
public final class BubbleStage extends View implements Choreographer.FrameCallback {
    /** Colour roles: plain glass, accent (translation), outline (detected text frame), soft chip. */
    public static final int GLASS = 0, ACCENT = 1, FRAME = 2, SOFT = 3;

    private final BubbleChoreography choreo;
    private final String[] texts;
    private final BubbleChoreography.Frame frame = new BubbleChoreography.Frame();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float page;
    private float amplitude = 1f;
    private boolean ambient, focused = true, running;
    private long startNs;
    private double seconds;

    public BubbleStage(Context c, BubbleChoreography choreo, String[] texts) {
        super(c);
        this.choreo = choreo;
        this.texts = texts;
        stroke.setStyle(Paint.Style.STROKE);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setFakeBoldText(true);
    }

    /** Applies the motion level: Off freezes the bubbles in place, Subtle halves the drift, Signature runs the loop. */
    public void setMotion(MotionSpec spec, boolean bubblesOn) {
        amplitude = bubblesOn ? spec.amplitude() : 0f;
        ambient = bubblesOn && spec.ambient();
        updateLoop();
        invalidate();
    }

    public void setPage(float p) {
        if (p == page) return;
        page = p;
        if (!running) invalidate();
    }

    public float page() { return page; }

    public void setWindowFocused(boolean f) {
        focused = f;
        updateLoop();
    }

    /** Running the loop now? Exposed for the regression notes and tests on a device. */
    public boolean looping() { return running; }

    private void updateLoop() {
        boolean want = ambient && focused && isAttachedToWindow() && isShown();
        if (want == running) return;
        running = want;
        Choreographer ch = Choreographer.getInstance();
        if (running) {
            startNs = System.nanoTime() - (long) (seconds * 1e9);
            ch.postFrameCallback(this);
        } else {
            ch.removeFrameCallback(this);
        }
    }

    @Override public void doFrame(long nanos) {
        if (!running) return;
        seconds = (System.nanoTime() - startNs) / 1e9;
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateLoop();
    }

    @Override protected void onDetachedFromWindow() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        updateLoop();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        float unit = Math.min(w, h * 1.6f);
        for (int i = 0; i < choreo.bubbles(); i++) {
            BubbleChoreography.Frame f = choreo.at(i, page, seconds, amplitude, frame);
            if (f.alpha <= 0.01f) continue;
            float bw = f.w * unit * f.scale, bh = f.h * h * f.scale;
            float cx = f.x * w + f.driftX * d, cy = f.y * h + f.driftY * d;
            rect.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
            float r = bh / 2;
            int a = Math.round(255 * Math.max(0f, Math.min(1f, f.alpha)));
            int bg = blend(fillFor(f.roleA), fillFor(f.roleB), f.roleMix);
            int line = blend(strokeFor(f.roleA), strokeFor(f.roleB), f.roleMix);
            int text = blend(inkFor(f.roleA), inkFor(f.roleB), f.roleMix);
            fill.setColor(bg);
            fill.setAlpha(Math.round((bg >>> 24) * a / 255f));
            c.drawRoundRect(rect, r, r, fill);
            stroke.setStrokeWidth(Math.max(1f, (f.roleA == FRAME || f.roleB == FRAME ? 2f : 1f) * d));
            stroke.setColor(line);
            stroke.setAlpha(Math.round((line >>> 24) * a / 255f));
            c.drawRoundRect(rect, r, r, stroke);
            drawLabel(c, texts[f.textA], rect, text, a * (1f - f.textMix));
            if (f.textMix > 0f) drawLabel(c, texts[f.textB], rect, text, a * f.textMix);
        }
    }

    private void drawLabel(Canvas c, String s, RectF box, int color, float alpha) {
        if (alpha < 2f || s.isEmpty()) return;
        float size = box.height() * 0.4f;
        ink.setTextSize(size);
        float tw = ink.measureText(s), room = box.width() - box.height() * 0.7f;
        if (tw > room && room > 0) ink.setTextSize(size * room / tw);
        ink.setColor(color);
        ink.setAlpha(Math.round(alpha * (color >>> 24) / 255f));
        Paint.FontMetrics fm = ink.getFontMetrics();
        c.drawText(s, box.centerX(), box.centerY() - (fm.ascent + fm.descent) / 2, ink);
    }

    /** Colour blend that also moves alpha (Glass.mix keeps the first colour's alpha). */
    private static int blend(int a, int b, float k) {
        if (k <= 0f) return a;
        int alpha = Math.round((a >>> 24) + ((b >>> 24) - (a >>> 24)) * k);
        return Glass.alpha(Glass.mix(a, b, k), alpha);
    }

    private static int fillFor(int role) {
        switch (role) {
            case ACCENT: return Glass.ACCENT;
            case FRAME: return Glass.alpha(Glass.ACCENT, 30);
            case SOFT: return Glass.FILL_STRONG;
            default: return Glass.PANEL;
        }
    }

    private static int strokeFor(int role) {
        switch (role) {
            case ACCENT: return Glass.alpha(Glass.WHITE, 40);
            case FRAME: return Glass.ACCENT;
            default: return Glass.LINE;
        }
    }

    private static int inkFor(int role) {
        switch (role) {
            case ACCENT: return Glass.ON_ACCENT;
            case SOFT: return Glass.TEXT2;
            default: return Glass.TEXT;
        }
    }
}
