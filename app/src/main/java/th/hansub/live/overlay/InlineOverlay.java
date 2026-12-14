package th.hansub.live.overlay;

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
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import th.hansub.live.geometry.OverlayGeometry;
import th.hansub.live.geometry.OverlayLayoutResolver;
import th.hansub.live.geometry.SafeBoundsResolver;
import th.hansub.live.geometry.ViewportMetrics;
import th.hansub.live.motion.MotionSpec;
import th.hansub.live.studio.OverlayProfile;
import th.hansub.live.studio.OverlayStyle;
import th.hansub.live.studio.StyleKeys;
import th.hansub.live.tracking.Box;

/**
 * The transparent layer that draws translations of screen text, plus an optional thin glow around the screen edge
 * while a session runs. The window never takes touches (FLAG_NOT_TOUCHABLE) and its window alpha is kept at or under
 * the system's maximum obscuring opacity (0.8 on Android 12+), so taps go through to the app underneath.
 * <p>
 * Everything is placed inside the safe area this window really has (its size minus the bars and cutout the system
 * reports), with the placement chosen in the Overlay Studio: inline over the source text, as a callout next to it,
 * or all together in one panel. A card whose text moved but stayed the same glides to its new place; a stale card is
 * removed at once. Main thread only.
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
        /** Glide from the previous place: offset at the start and when the glide began. */
        float fromX, fromY;
        long glideAt;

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
    private float glowWidthDp = 2.5f;
    private int placement = StyleKeys.PLACE_INLINE;
    private boolean highlight;
    private OverlayStyle style = OverlayStyle.EMPTY;
    private OverlayGeometry panelPortrait, panelLandscape;
    private ViewportMetrics metrics;
    private Box safe;
    private Box panel;
    private MotionSpec motion;

    public InlineOverlay(Context context, TranslationPainter painter) {
        this.context = context;
        this.painter = painter;
        motion = th.hansub.live.Motion.spec(context);
    }

    /** Highest window alpha that still lets touches pass through to other apps. */
    public static float passThroughAlpha(Context c) {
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

    /** The real screen metrics of this full-screen layer (null before layout); the toolbar uses them too. */
    public ViewportMetrics metrics() { return metrics; }

    /** Safe area in this layer's pixels. */
    public Box safeArea() {
        if (safe != null) return safe;
        return new Box(0, 0, Math.max(1, width()), Math.max(1, height()));
    }

    /** Applies the Overlay Studio profiles for screen translations and the edge effect. */
    public void setProfiles(OverlayProfile screen, OverlayProfile edge) {
        style = screen.style;
        painter.apply(style);
        placement = style.choice(StyleKeys.PLACEMENT);
        highlight = style.flag(StyleKeys.HIGHLIGHT);
        panelPortrait = screen.portrait;
        panelLandscape = screen.landscape;
        glowEnabled = edge.style.flag(StyleKeys.GLOW_ON);
        glowWidthDp = edge.style.num(StyleKeys.GLOW_WIDTH);
        motion = th.hansub.live.Motion.spec(context);
        relayout();
    }

    private void relayout() {
        for (Item it : items.values()) it.laid = null;
        if (layer != null) layer.invalidate();
    }

    private void measureSafe() {
        if (layer == null) return;
        ViewportMetrics m = Viewports.read(layer);
        if (m == null) return;
        metrics = m;
        OverlayGeometry g = m.landscape() ? panelLandscape : panelPortrait;
        int margin = g == null ? m.dp(4) : m.dp(Math.min(12, g.marginDp));
        Box s = SafeBoundsResolver.local(m, margin);
        if (s != null && !s.equals(safe)) {
            safe = s;
            relayout();
        }
    }

    /** Shows or replaces the translation for region {@code id}. {@code viewBox} is in this layer's pixels. */
    public void upsert(long id, Box viewBox, String text, String original) {
        if (layer == null) return;
        Item it = items.get(id);
        if (it == null) {
            it = new Item(id);
            items.put(id, it);
        }
        boolean sameText = text.equals(it.text);
        boolean moved = it.box != null && !viewBox.equals(it.box);
        boolean changed = it.laid == null || !sameText || moved
                || (original == null ? it.original != null : !original.equals(it.original));
        if (moved && sameText && it.laid != null && it.alpha > 0.5f && !motion.off() && placement != StyleKeys.PLACE_PANEL) {
            // OCR tracking: the same text moved and is still valid, so the card glides instead of jumping.
            it.fromX = it.laid.rect.left - viewBox.left + (it.fromX * glideLeft(it));
            it.fromY = it.laid.rect.top - viewBox.top + (it.fromY * glideLeft(it));
            it.glideAt = SystemClock.uptimeMillis();
        }
        it.box = viewBox;
        it.text = text;
        it.original = original;
        it.target = 1f;
        if (changed) it.laid = null;
        if (motion.off()) it.alpha = 1f;
        layer.invalidate();
    }

    private float glideLeft(Item it) {
        if (it.glideAt == 0) return 0f;
        float k = (SystemClock.uptimeMillis() - it.glideAt) / (float) Math.max(1, motion.duration(MotionSpec.STATE));
        return 1f - MotionSpec.ease(Math.min(1f, k));
    }

    /** Fades a translation out and forgets it. */
    public void remove(long id) {
        Item it = items.get(id);
        if (it == null) return;
        it.target = 0f;
        if (motion.off() || layer == null) items.remove(id);
        if (layer != null) layer.invalidate();
    }

    /** Removes a stale translation at once: text that moved or changed must never stay on the old place. */
    public void removeNow(long id) {
        if (items.remove(id) != null && layer != null) layer.invalidate();
    }

    public void removeAll() {
        items.clear();
        if (layer != null) layer.invalidate();
    }

    public boolean has(long id) {
        Item it = items.get(id);
        return it != null && it.target > 0f;
    }

    public void setView(int mode) {
        view = mode;
        relayout();
    }

    public int view() { return view; }

    public void setGlow(int state) {
        if (glow == state) return;
        glow = state;
        if (layer != null) layer.invalidate();
    }

    public boolean glowShown() { return glowEnabled && glow != GLOW_OFF; }

    /**
     * Everything HanSub draws in this layer (cards, the panel, source highlights), in layer pixels. These areas show
     * HanSub's own drawing, so they are masked out of change detection and OCR results there are ignored.
     */
    public List<Box> drawnBoxes() {
        List<Box> out = new ArrayList<>();
        if (view == VIEW_ORIGINAL) return out;
        if (placement == StyleKeys.PLACE_PANEL) {
            if (panel != null) out.add(panel);
        } else {
            for (Item it : items.values()) {
                if (it.alpha <= 0f && it.target <= 0f) continue;
                out.add(it.laid != null ? it.laid.box() : it.box);
            }
        }
        if (highlight && placement != StyleKeys.PLACE_INLINE) {
            int pad = Math.round(3 * context.getResources().getDisplayMetrics().density);
            for (Item it : items.values()) if (it.box != null) out.add(it.box.inset(pad));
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
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG),
                panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint panelText = new TextPaint(Paint.ANTI_ALIAS_FLAG), panelSmall = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF edge = new RectF();
        private final DashPathEffect dash;
        private final float d;
        private long lastFrame;
        private final List<Item> visibleScratch = new ArrayList<>();
        private final List<Box> occupiedScratch = new ArrayList<>();

        Layer(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            mark.setStyle(Paint.Style.STROKE);
            d = c.getResources().getDisplayMetrics().density;
            dash = new DashPathEffect(new float[]{8 * d, 8 * d}, 0);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            post(InlineOverlay.this::measureSafe);
        }

        @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
            post(InlineOverlay.this::measureSafe);
            return super.onApplyWindowInsets(insets);
        }

        @Override protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            float step = lastFrame == 0 ? 1f : Math.min(1f, (now - lastFrame) / 160f);
            lastFrame = now;
            boolean moving = false;
            Box area = safeArea();
            List<Item> visible = visibleScratch;
            List<Box> occupied = occupiedScratch;
            visible.clear();
            occupied.clear();
            Iterator<Map.Entry<Long, Item>> iter = items.entrySet().iterator();
            while (iter.hasNext()) {
                Item it = iter.next().getValue();
                if (!motion.off() && it.alpha != it.target) {
                    it.alpha = it.target > it.alpha ? Math.min(it.target, it.alpha + step) : Math.max(it.target, it.alpha - step * 1.6f);
                    moving |= it.alpha != it.target;
                }
                if (it.target <= 0f && it.alpha <= 0f) {
                    iter.remove();
                    continue;
                }
                if (view == VIEW_ORIGINAL) continue;
                visible.add(it);
            }
            if (placement == StyleKeys.PLACE_PANEL) {
                drawPanel(canvas, visible, area);
            } else {
                for (Item it : visible) {
                    if (it.laid == null) {
                        TranslationPainter.Laid laid = painter.layout(it.box, it.text, view == VIEW_BILINGUAL ? it.original : null, area);
                        if (placement == StyleKeys.PLACE_CALLOUT) {
                            Box placed = OverlayLayoutResolver.callout(it.box, Math.round(laid.rect.width()), Math.round(laid.rect.height()),
                                    area, occupied, false, Math.round(4 * d));
                            laid = laid.moveTo(placed);
                        }
                        it.laid = laid;
                    }
                    occupied.add(it.laid.box());
                    float g = glideLeft(it);
                    if (g > 0f) moving = true;
                    else it.glideAt = 0;
                    canvas.save();
                    canvas.translate(it.fromX * g, it.fromY * g);
                    painter.draw(canvas, it.laid, it.alpha);
                    canvas.restore();
                }
                panel = null;
            }
            if (highlight && placement != StyleKeys.PLACE_INLINE && view != VIEW_ORIGINAL) {
                mark.setStrokeWidth(1.5f * d);
                mark.setColor(th.hansub.live.Glass.ACCENT);
                for (Item it : visible) {
                    mark.setAlpha(Math.round(200 * it.alpha));
                    canvas.drawRoundRect(it.box.left - 2 * d, it.box.top - 2 * d, it.box.right + 2 * d, it.box.bottom + 2 * d, 4 * d, 4 * d, mark);
                }
            }
            drawGlow(canvas, now);
            if (moving) postInvalidateOnAnimation();
            else lastFrame = 0;
        }

        /** All translations together in one box, in reading order, placed by the profile's geometry inside the safe area. */
        private void drawPanel(Canvas canvas, List<Item> visible, Box area) {
            if (visible.isEmpty()) {
                panel = null;
                return;
            }
            Collections.sort(visible, (a, b) -> {
                int lineH = Math.max(1, Math.min(a.box.height(), b.box.height()) / 2);
                if (Math.abs(a.box.top - b.box.top) > lineH) return Integer.compare(a.box.top, b.box.top);
                return Integer.compare(a.box.left, b.box.left);
            });
            ViewportMetrics m = metrics;
            boolean land = m != null && m.landscape();
            OverlayGeometry g = land ? panelLandscape : panelPortrait;
            if (g == null) g = new OverlayGeometry(7, 0.5f, 0.98f, 0.96f, 0f, 10, true);
            float pad = style.num(StyleKeys.PADDING) * d;
            int width = Math.max(Math.round(160 * d), Math.round(g.width * area.width()));
            width = Math.min(width, area.width());
            int inner = Math.max(1, Math.round(width - 2 * pad));
            panelText.setTypeface(OverlayText.typeface(style));
            panelText.setColor(style.color(StyleKeys.TEXT_COLOR));
            panelText.setTextSize(Math.min(style.num(StyleKeys.TEXT_SP), 20f) * getResources().getDisplayMetrics().scaledDensity);
            panelSmall.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
            panelSmall.setColor(style.color(StyleKeys.SOURCE_COLOR));
            Layout.Alignment align = OverlayText.alignment(style);
            int cap = g.autoHeight() ? Math.round(area.height() * 0.45f) : Math.round(g.height * area.height());
            List<StaticLayout> parts = new ArrayList<>();
            float used = 2 * pad;
            int shown = 0;
            for (Item it : visible) {
                StaticLayout sl = OverlayText.layout(it.text, panelText, inner, align, style.num(StyleKeys.LINE));
                float add = sl.getHeight() + (parts.isEmpty() ? 0 : 6 * d);
                if (used + add > cap && !parts.isEmpty()) break;
                parts.add(sl);
                used += add;
                shown++;
            }
            int hidden = visible.size() - shown;
            StaticLayout more = hidden > 0 ? OverlayText.layout("อีก " + hidden + " ข้อความ เลื่อนหน้าหรือกดอ่านใหม่เพื่อดูต่อ", panelSmall, inner, align, 1f) : null;
            if (more != null) used += more.getHeight() + 4 * d;
            int height = Math.min(area.height(), Math.round(used));
            panel = OverlayLayoutResolver.place(g, area, height, width, Math.round(40 * d));
            float r = style.num(StyleKeys.RADIUS) * d;
            float opacity = style.num(StyleKeys.BG_OPACITY) / 100f;
            if (style.choice(StyleKeys.SURFACE) != StyleKeys.SURFACE_CLEAR && opacity > 0f) {
                panelPaint.setStyle(Paint.Style.FILL);
                panelPaint.setColor(OverlayText.withOpacity(style.color(StyleKeys.BG_COLOR) | 0xff000000, opacity));
                canvas.drawRoundRect(panel.left, panel.top, panel.right, panel.bottom, r, r, panelPaint);
            }
            if (style.num(StyleKeys.BORDER) > 0f) {
                panelPaint.setStyle(Paint.Style.STROKE);
                panelPaint.setStrokeWidth(style.num(StyleKeys.BORDER) * d);
                panelPaint.setColor(style.color(StyleKeys.BORDER_COLOR));
                canvas.drawRoundRect(panel.left, panel.top, panel.right, panel.bottom, r, r, panelPaint);
            }
            canvas.save();
            canvas.clipRect(panel.left, panel.top, panel.right, panel.bottom);
            canvas.translate(panel.left + pad, panel.top + pad);
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) canvas.translate(0, 6 * d);
                parts.get(i).draw(canvas);
                canvas.translate(0, parts.get(i).getHeight());
            }
            if (more != null) {
                canvas.translate(0, 4 * d);
                more.draw(canvas);
            }
            canvas.restore();
        }

        private void drawGlow(Canvas canvas, long now) {
            if (!glowEnabled || glow == GLOW_OFF) return;
            float w = glowWidthDp * d;
            line.setStrokeWidth(w);
            line.setColor(th.hansub.live.Glass.ACCENT);
            int a;
            if (glow == GLOW_WORKING && motion.ambient()) {
                double phase = (now % 1600) / 1600.0;
                a = (int) (110 + 90 * Math.sin(phase * Math.PI * 2));
                // About 20 redraws a second is enough for a soft breath and keeps the GPU cost low.
                postInvalidateDelayed(50);
            } else {
                a = glow == GLOW_PAUSED ? 70 : glow == GLOW_WORKING ? 170 : 130;
            }
            line.setAlpha(a);
            line.setPathEffect(glow == GLOW_PAUSED ? dash : null);
            edge.set(w / 2, w / 2, getWidth() - w / 2, getHeight() - w / 2);
            float r = 22f * d;
            canvas.drawRoundRect(edge, r, r, line);
        }
    }
}
