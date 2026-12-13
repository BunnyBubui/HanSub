package th.hansub.live.overlay;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import th.hansub.live.tracking.Box;

/**
 * The transparent layer that draws translations where the original text is, plus an optional thin glow
 * around the screen edge while a session runs. The window never takes touches (FLAG_NOT_TOUCHABLE) and its
 * window alpha is kept at or under the system's maximum obscuring opacity (0.8 on Android 12+), so taps go
 * through to the app underneath. Only plain cards are drawn; the rest of the window is empty.
 * Main thread only.
 */
public final class InlineOverlay {
    public static final int VIEW_TRANSLATED = 0, VIEW_BILINGUAL = 1, VIEW_ORIGINAL = 2;
    public static final int GLOW_OFF = 0, GLOW_IDLE = 1, GLOW_WORKING = 2, GLOW_PAUSED = 3;

    private static final class Item {
        final long id;
        Box box;
        String text, original;
        TranslationPainter.Laid laid;
        float alpha, target = 1f;

        Item(long id) { this.id = id; }
    }

    private final Context context;
    private final TranslationPainter painter;
    private final LinkedHashMap<Long, Item> items = new LinkedHashMap<>();
    private WindowManager windows;
    private Layer layer;
    private int view = VIEW_TRANSLATED;
    private int glow = GLOW_OFF;
    private boolean glowEnabled = true;
    private final boolean animate;

    public InlineOverlay(Context context, TranslationPainter painter) {
        this.context = context;
        this.painter = painter;
        animate = ValueAnimator.areAnimatorsEnabled();
    }

    /** Highest window alpha that still lets touches pass through to other apps. */
    static float passThroughAlpha(Context c) {
        float max = 0.8f;
        if (Build.VERSION.SDK_INT >= 31) {
            InputManager im = c.getSystemService(InputManager.class);
            if (im != null) max = Math.min(max, im.getMaximumObscuringOpacityForTouch());
        }
        return Math.max(0.5f, max);
    }

    public boolean open() {
        if (layer != null) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        windows = context.getSystemService(WindowManager.class);
        if (windows == null) return false;
        layer = new Layer(context);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        p.alpha = passThroughAlpha(context);
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        p.setTitle("HanSub translations");
        try {
            windows.addView(layer, p);
            return true;
        } catch (RuntimeException e) {
            layer = null;
            return false;
        }
    }

    public boolean isOpen() { return layer != null; }

    /** Where the layer's top-left corner is on the display, for mapping frame pixels to view pixels. */
    public int[] origin() {
        int[] at = new int[2];
        if (layer != null) layer.getLocationOnScreen(at);
        return at;
    }

    public int width() { return layer == null ? 0 : layer.getWidth(); }

    public int height() { return layer == null ? 0 : layer.getHeight(); }

    /** Shows or replaces the translation for region {@code id}. {@code viewBox} is in this layer's pixels. */
    public void upsert(long id, Box viewBox, String text, String original) {
        if (layer == null) return;
        Item it = items.get(id);
        if (it == null) {
            it = new Item(id);
            items.put(id, it);
        }
        boolean changed = it.laid == null || !text.equals(it.text) || !viewBox.equals(it.box)
                || (original == null ? it.original != null : !original.equals(it.original));
        it.box = viewBox;
        it.text = text;
        it.original = original;
        it.target = 1f;
        if (changed) it.laid = null;
        if (!animate) it.alpha = 1f;
        layer.invalidate();
    }

    /** Fades a translation out and forgets it. */
    public void remove(long id) {
        Item it = items.get(id);
        if (it == null) return;
        it.target = 0f;
        if (!animate || layer == null) items.remove(id);
        if (layer != null) layer.invalidate();
    }

    public void removeAll() {
        for (Item it : items.values()) it.target = 0f;
        if (!animate) items.clear();
        if (layer != null) layer.invalidate();
    }

    public boolean has(long id) {
        Item it = items.get(id);
        return it != null && it.target > 0f;
    }

    public void setView(int mode) {
        view = mode;
        for (Item it : items.values()) it.laid = null;
        if (layer != null) layer.invalidate();
    }

    public int view() { return view; }

    public void setStyle(float opacity, float sizeScale, boolean glowOn) {
        painter.setStyle(opacity, sizeScale);
        glowEnabled = glowOn;
        for (Item it : items.values()) it.laid = null;
        if (layer != null) layer.invalidate();
    }

    public void setGlow(int state) {
        if (glow == state) return;
        glow = state;
        if (layer != null) layer.invalidate();
    }

    public boolean glowShown() { return glowEnabled && glow != GLOW_OFF; }

    /**
     * The cards on screen now or fading, in layer pixels. These areas show HanSub's own drawing, so they are
     * masked out of change detection and OCR results there are ignored.
     */
    public List<Box> drawnBoxes() {
        List<Box> out = new ArrayList<>();
        if (view == VIEW_ORIGINAL) return out;
        for (Item it : items.values()) {
            if (it.alpha <= 0f && it.target <= 0f) continue;
            out.add(it.laid != null ? it.laid.box().union(it.box) : it.box);
        }
        return out;
    }

    public void close() {
        items.clear();
        if (layer != null && windows != null) {
            try {
                windows.removeView(layer);
            } catch (RuntimeException ignored) {
                // already gone with the process or the window manager
            }
        }
        layer = null;
    }

    private final class Layer extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF edge = new RectF();
        private final DashPathEffect dash;
        private long lastFrame;

        Layer(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            float d = c.getResources().getDisplayMetrics().density;
            dash = new DashPathEffect(new float[]{8 * d, 8 * d}, 0);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            float step = lastFrame == 0 ? 1f : Math.min(1f, (now - lastFrame) / 160f);
            lastFrame = now;
            boolean moving = false;
            Iterator<Map.Entry<Long, Item>> iter = items.entrySet().iterator();
            while (iter.hasNext()) {
                Item it = iter.next().getValue();
                if (animate && it.alpha != it.target) {
                    it.alpha = it.target > it.alpha ? Math.min(it.target, it.alpha + step) : Math.max(it.target, it.alpha - step * 1.6f);
                    moving |= it.alpha != it.target;
                }
                if (it.target <= 0f && it.alpha <= 0f) {
                    iter.remove();
                    continue;
                }
                if (view == VIEW_ORIGINAL) continue;
                if (it.laid == null) {
                    it.laid = painter.layout(it.box, it.text, view == VIEW_BILINGUAL ? it.original : null, getWidth(), getHeight());
                }
                painter.draw(canvas, it.laid, it.alpha);
            }
            drawGlow(canvas, now);
            if (moving) postInvalidateOnAnimation();
            else lastFrame = 0;
        }

        private void drawGlow(Canvas canvas, long now) {
            if (!glowEnabled || glow == GLOW_OFF) return;
            float d = getResources().getDisplayMetrics().density;
            float w = 2.5f * d;
            line.setStrokeWidth(w);
            line.setColor(th.hansub.live.Glass.ACCENT);
            int a;
            if (glow == GLOW_WORKING && animate) {
                double phase = (now % 1600) / 1600.0;
                a = (int) (110 + 90 * Math.sin(phase * Math.PI * 2));
                // About 20 redraws a second is enough for a soft breath and keeps the GPU cost low.
                postInvalidateDelayed(50);
            } else {
                a = glow == GLOW_PAUSED ? 70 : 130;
            }
            line.setAlpha(a);
            line.setPathEffect(glow == GLOW_PAUSED ? dash : null);
            edge.set(w / 2, w / 2, getWidth() - w / 2, getHeight() - w / 2);
            float r = 22f * d;
            canvas.drawRoundRect(edge, r, r, line);
        }
    }
}
