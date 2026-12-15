package th.hansub.live.overlay;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import th.hansub.live.studio.OverlayStyle;
import th.hansub.live.studio.StyleKeys;

/**
 * One subtitle box: source and translation laid out with StaticLayout in the profile's type, colours, surface,
 * outline and shadow. Used by the floating subtitle windows and by the Studio preview, so the preview is the real
 * renderer. Long text first shrinks (auto-fit, never below 72% or 12 sp), then gets more lines; when even that is
 * taller than the space the window has, the bottom fades and a tap shows everything. A new translation cross-fades
 * in with a short slide; the same text is never replayed. In edit mode it draws a frame with eight handles.
 */
public final class SubtitleCard extends View {
    private final float density, scaled;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG), source = new TextPaint(Paint.ANTI_ALIAS_FLAG),
            stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), border = new Paint(Paint.ANTI_ALIAS_FLAG),
            sheen = new Paint(Paint.ANTI_ALIAS_FLAG), edit = new Paint(Paint.ANTI_ALIAS_FLAG), handle = new Paint(Paint.ANTI_ALIAS_FLAG),
            fade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private OverlayStyle style = OverlayStyle.EMPTY;
    private CharSequence src = "", tr = "", stats = "", previous;
    private StaticLayout srcLayout, trLayout, strokeLayout, prevLayout, statsLayout;
    private int laidWidth = -1, needed, maxHeight = Integer.MAX_VALUE;
    private float transition = 1f;
    private ValueAnimator anim;
    private boolean editing, expanded, minimized, overflow, touchHint;
    private int activeHandle = -1, accent = 0xff5cc8b8;
    private long transitionMs = 160;

    private final RectF inner = new RectF();
    /** Earlier translated lines shown above the current one ("latest + previous" mode), oldest first. */
    private CharSequence[] earlier = new CharSequence[0];
    private StaticLayout[] earlierLayouts = new StaticLayout[0];
    private final TextPaint older = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint divider = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The translation slot holds a "translating…" note, drawn quieter than a real translation. */
    private boolean pendingNote;
    private LinearGradient sheenShader, fadeShader;
    private float sheenH = -1, fadeH = -1;
    private int fadeColor;

    public SubtitleCard(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        scaled = c.getResources().getDisplayMetrics().scaledDensity;
        border.setStyle(Paint.Style.STROKE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        edit.setStyle(Paint.Style.STROKE);
        edit.setStrokeWidth(2 * density);
        edit.setPathEffect(new DashPathEffect(new float[]{8 * density, 6 * density}, 0));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    public void setAccent(int color) {
        accent = color;
        invalidate();
    }

    /** Transition length; 0 turns the cross-fade off (motion off or subtitle transition off). */
    public void setTransitionMs(long ms) { transitionMs = Math.max(0, ms); }

    public void setStyle(OverlayStyle s) {
        style = s;
        laidWidth = -1;
        requestLayout();
        invalidate();
    }

    public OverlayStyle style() { return style; }

    public void setMaxHeight(int px) {
        if (px == maxHeight) return;
        maxHeight = Math.max(1, px);
        requestLayout();
    }

    /** Shows new text. A changed translation cross-fades in; an unchanged one is left alone. */
    public void setTexts(CharSequence sourceText, CharSequence translated) {
        CharSequence s = sourceText == null ? "" : sourceText, t = translated == null ? "" : translated;
        boolean changed = !TextUtils.equals(t.toString(), tr.toString());
        boolean sourceChanged = !TextUtils.equals(s.toString(), src.toString());
        if (!changed && !sourceChanged) {
            // Same words, maybe new colour spans (speaker colours): swap without animating.
            tr = t;
            laidWidth = -1;
            invalidate();
            return;
        }
        previous = changed && tr.length() > 0 ? tr : null;
        src = s;
        tr = t;
        laidWidth = -1;
        expanded = false;
        requestLayout();
        if (changed && previous != null && transitionMs > 0) {
            if (anim != null) anim.cancel();
            transition = 0f;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(transitionMs);
            anim.setInterpolator(new android.view.animation.PathInterpolator(0.16f, 1f, 0.3f, 1f));
            anim.addUpdateListener(a -> {
                transition = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        } else {
            transition = 1f;
            previous = null;
        }
        setContentDescription(t.length() > 0 ? t : s);
        invalidate();
    }

    /**
     * Earlier lines above the current subtitle, oldest first, smaller and dimmer than the current one so the order is
     * clear. Empty hides them. Only real, finished translations go here, never a guess for the current line.
     */
    public void setEarlier(java.util.List<? extends CharSequence> lines) {
        CharSequence[] next = lines == null ? new CharSequence[0] : lines.toArray(new CharSequence[0]);
        if (java.util.Arrays.equals(next, earlier)) return;
        earlier = next;
        laidWidth = -1;
        requestLayout();
        invalidate();
    }

    /** Marks the translation text as a status note ("กำลังแปล…") rather than a translation. */
    public void setPendingNote(boolean on) {
        if (pendingNote == on) return;
        pendingNote = on;
        invalidate();
    }

    public void setStats(CharSequence s) {
        stats = s == null ? "" : s;
        laidWidth = -1;
        requestLayout();
        invalidate();
    }

    public boolean isEmpty() { return src.length() == 0 && tr.length() == 0; }

    public void setEditing(boolean on) {
        editing = on;
        activeHandle = -1;
        invalidate();
    }

    public void setActiveHandle(int h) {
        activeHandle = h;
        invalidate();
    }

    public void setMinimized(boolean on) {
        minimized = on;
        laidWidth = -1;
        requestLayout();
        invalidate();
    }

    public boolean overflowing() { return overflow; }

    public void toggleExpanded() {
        expanded = !expanded;
        requestLayout();
        invalidate();
    }

    public void setTouchHint(boolean on) { touchHint = on; }

    private float pad() { return style.num(StyleKeys.PADDING) * density; }

    private boolean showSource() { return style.choice(StyleKeys.DISPLAY) != StyleKeys.DISPLAY_TRANSLATION && src.length() > 0; }

    private boolean showTranslation() { return style.choice(StyleKeys.DISPLAY) != StyleKeys.DISPLAY_SOURCE; }

    /** Lays out for a width and returns the height the text needs (before the window's limit). */
    public int measureFor(int width) {
        if (width == laidWidth && laidWidth > 0) return needed;
        laidWidth = width;
        if (minimized) {
            needed = Math.round(44 * density);
            return needed;
        }
        float p = pad();
        int inner = Math.max(1, Math.round(width - 2 * p));
        android.graphics.Typeface face = OverlayText.typeface(style);
        Layout.Alignment align = OverlayText.alignment(style);
        float line = style.num(StyleKeys.LINE), letter = style.num(StyleKeys.LETTER);
        source.setTypeface(OverlayText.typeface(style.with(StyleKeys.WEIGHT, 0)));
        source.setTextSize(style.num(StyleKeys.SOURCE_SP) * scaled);
        source.setColor(style.color(StyleKeys.SOURCE_COLOR));
        source.setLetterSpacing(letter);
        text.setTypeface(face);
        text.setColor(style.color(StyleKeys.TEXT_COLOR));
        text.setLetterSpacing(letter);
        boolean shadow = style.flag(StyleKeys.SHADOW);
        text.setShadowLayer(shadow ? 3 * density : 0, 0, shadow ? density : 0, shadow ? 0xaa000000 : 0);
        source.setShadowLayer(shadow ? 3 * density : 0, 0, shadow ? density : 0, shadow ? 0xaa000000 : 0);
        srcLayout = showSource() ? OverlayText.layout(src, source, inner, align, line) : null;
        int maxLines = Math.round(style.num(StyleKeys.MAX_LINES));
        float size = style.num(StyleKeys.TEXT_SP), min = Math.max(12f, size * 0.72f);
        trLayout = null;
        if (showTranslation()) {
            while (true) {
                text.setTextSize(size * scaled);
                trLayout = OverlayText.layout(tr, text, inner, align, line);
                if (!style.flag(StyleKeys.AUTOFIT) || trLayout.getLineCount() <= maxLines || size - 1f < min) break;
                size -= 1f;
            }
            float outline = style.num(StyleKeys.OUTLINE) * density;
            if (outline > 0) {
                stroke.set(text);
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeWidth(outline * 2);
                stroke.setColor(0xff000000);
                stroke.clearShadowLayer();
                strokeLayout = OverlayText.layout(tr.toString(), stroke, inner, align, line);
            } else {
                strokeLayout = null;
            }
            prevLayout = previous == null ? null : OverlayText.layout(previous, text, inner, align, line);
        }
        if (earlier.length > 0 && showTranslation()) {
            older.setTypeface(face);
            older.setLetterSpacing(letter);
            older.setTextSize(Math.max(13f, style.num(StyleKeys.TEXT_SP) * 0.88f) * scaled);
            older.setColor(withAlpha(style.color(StyleKeys.TEXT_COLOR), 0x80));
            older.setShadowLayer(shadow ? 3 * density : 0, 0, shadow ? density : 0, shadow ? 0xaa000000 : 0);
            earlierLayouts = new StaticLayout[earlier.length];
            for (int i = 0; i < earlier.length; i++) earlierLayouts[i] = OverlayText.layout(earlier[i], older, inner, align, line, 2);
        } else {
            earlierLayouts = new StaticLayout[0];
        }
        small.setTextSize(10 * scaled);
        small.setColor(withAlpha(style.color(StyleKeys.TEXT_COLOR), 0x99));
        statsLayout = stats.length() > 0 ? OverlayText.layout(stats, small, inner, Layout.Alignment.ALIGN_CENTER, 1f) : null;
        float h = 2 * p;
        for (StaticLayout l : earlierLayouts) h += l.getHeight() + 3 * density;
        if (earlierLayouts.length > 0) h += 6 * density;
        if (srcLayout != null) h += srcLayout.getHeight();
        if (srcLayout != null && trLayout != null) h += 3 * density;
        if (trLayout != null) h += trLayout.getHeight();
        if (statsLayout != null) h += statsLayout.getHeight() + 3 * density;
        needed = Math.max(Math.round(36 * density), Math.round(h));
        return needed;
    }

    /**
     * The width the text really needs (widest line plus padding), at most {@code maxWidth}, so the box can hug its text
     * instead of staying as wide as the saved box. Lays the text out for {@code maxWidth} first.
     */
    public int contentWidth(int maxWidth) {
        measureFor(maxWidth);
        if (minimized) return maxWidth;
        float widest = 0f;
        for (StaticLayout l : earlierLayouts) widest = Math.max(widest, widestLine(l));
        widest = Math.max(widest, widestLine(srcLayout));
        widest = Math.max(widest, widestLine(trLayout));
        widest = Math.max(widest, widestLine(statsLayout));
        if (widest <= 0f) return maxWidth;
        return Math.min(maxWidth, (int) Math.ceil(widest + 2 * pad()) + 2);
    }

    private static float widestLine(Layout l) {
        float m = 0f;
        if (l == null) return m;
        for (int i = 0; i < l.getLineCount(); i++) m = Math.max(m, l.getLineWidth(i));
        return m;
    }

    private static int withAlpha(int c, int a) { return (a << 24) | (c & 0x00ffffff); }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        int want = measureFor(width);
        int limit = expanded ? Math.max(maxHeight, want) : maxHeight;
        overflow = want > maxHeight;
        int height = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : Math.min(want, limit);
        setMeasuredDimension(width, height);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = style.num(StyleKeys.RADIUS) * density;
        if (w <= 0 || h <= 0) return;
        rect.set(0, 0, w, h);
        if (minimized) {
            bg.setColor(OverlayText.withOpacity(style.color(StyleKeys.BG_COLOR) | 0xff000000, 0.9f));
            c.drawRoundRect(rect, h / 2, h / 2, bg);
            small.setTextSize(13 * scaled);
            small.setColor(style.color(StyleKeys.TEXT_COLOR));
            c.drawText("ซับ", w / 2 - small.measureText("ซับ") / 2, h / 2 + small.getTextSize() / 3, small);
            return;
        }
        float opacity = style.num(StyleKeys.BG_OPACITY) / 100f;
        int surface = style.choice(StyleKeys.SURFACE);
        if (surface != StyleKeys.SURFACE_CLEAR && opacity > 0f) {
            bg.setColor(OverlayText.withOpacity(style.color(StyleKeys.BG_COLOR) | 0xff000000, opacity));
            float elev = style.num(StyleKeys.ELEVATION);
            if (elev > 0f) bg.setShadowLayer(8 * density * elev, 0, 2 * density * elev, OverlayText.withOpacity(0xff000000, 0.35f * elev));
            else bg.clearShadowLayer();
            c.drawRoundRect(rect, r, r, bg);
            if (surface == StyleKeys.SURFACE_GLASS) {
                // Glass Lite: a soft sheen at the top instead of a real blur; no extra capture of the app below.
                if (sheenH != h) {
                    sheenH = h;
                    sheenShader = new LinearGradient(0, 0, 0, h * 0.6f, 0x26ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
                }
                sheen.setShader(sheenShader);
                c.drawRoundRect(rect, r, r, sheen);
            }
        }
        float bw = style.num(StyleKeys.BORDER) * density;
        if (bw > 0) {
            border.setStrokeWidth(bw);
            border.setColor(style.color(StyleKeys.BORDER_COLOR));
            inner.set(bw / 2, bw / 2, w - bw / 2, h - bw / 2);
            c.drawRoundRect(inner, r, r, border);
        }
        float p = pad();
        c.save();
        c.clipRect(0, 0, w, h);
        c.translate(p, p);
        if (earlierLayouts.length > 0) {
            for (StaticLayout l : earlierLayouts) {
                l.draw(c);
                c.translate(0, l.getHeight() + 3 * density);
            }
            // A hairline between earlier lines and the current one.
            divider.setColor(withAlpha(style.color(StyleKeys.TEXT_COLOR), 0x40));
            divider.setStrokeWidth(Math.max(1f, density * 0.7f));
            c.drawLine(0, 2 * density, w - 2 * p, 2 * density, divider);
            c.translate(0, 6 * density);
        }
        boolean srcFirst = style.flag(StyleKeys.SOURCE_FIRST);
        if (srcFirst && srcLayout != null) {
            srcLayout.draw(c);
            c.translate(0, srcLayout.getHeight() + 3 * density);
        }
        if (trLayout != null) {
            float t = transition;
            if (prevLayout != null && t < 1f) {
                c.save();
                c.translate(0, -4 * density * t);
                int old = text.getAlpha();
                prevLayout.getPaint().setAlpha(Math.round(255 * (1 - t)));
                prevLayout.draw(c);
                prevLayout.getPaint().setAlpha(old);
                c.restore();
            }
            c.save();
            c.translate(0, 4 * density * (1 - t));
            int alpha = Math.round((pendingNote ? 150 : 255) * t);
            if (strokeLayout != null) {
                strokeLayout.getPaint().setAlpha(alpha);
                strokeLayout.draw(c);
            }
            trLayout.getPaint().setAlpha(alpha);
            trLayout.draw(c);
            c.restore();
            c.translate(0, trLayout.getHeight());
        }
        if (!srcFirst && srcLayout != null) {
            c.translate(0, 3 * density);
            srcLayout.draw(c);
            c.translate(0, srcLayout.getHeight());
        }
        if (statsLayout != null) {
            c.translate(0, 3 * density);
            statsLayout.draw(c);
        }
        c.restore();
        if (overflow && !expanded) {
            // More text than space: fade the last line and say how to read the rest.
            int base = style.color(StyleKeys.BG_COLOR) | 0xff000000;
            int end = OverlayText.withOpacity(base, Math.max(0.6f, opacity));
            if (fadeH != h || fadeColor != end) {
                fadeH = h;
                fadeColor = end;
                fadeShader = new LinearGradient(0, h - 28 * density, 0, h, base & 0x00ffffff, end, Shader.TileMode.CLAMP);
            }
            fade.setShader(fadeShader);
            c.drawRect(0, h - 28 * density, w, h, fade);
            if (touchHint) {
                small.setColor(style.color(StyleKeys.TEXT_COLOR));
                String more = "แตะเพื่ออ่านทั้งหมด";
                c.drawText(more, w - p - small.measureText(more), h - 6 * density, small);
            }
        }
        if (editing) drawEdit(c, w, h, r);
    }

    private void drawEdit(Canvas c, float w, float h, float r) {
        edit.setColor(accent);
        float i = density;
        c.drawRoundRect(new RectF(i, i, w - i, h - i), r, r, edit);
        float[][] pts = handles(w, h);
        for (int k = 0; k < pts.length; k++) {
            boolean on = k == activeHandle;
            float size = (k < 4 ? 7f : 5f) * density * (on ? 1.4f : 1f);
            handle.setColor(on ? 0xffffffff : accent);
            c.drawCircle(pts[k][0], pts[k][1], size, handle);
            handle.setColor(on ? accent : 0xffffffff);
            c.drawCircle(pts[k][0], pts[k][1], size * 0.45f, handle);
        }
    }

    /** Handle centres, inside the box so they can always be reached: corners 0-3 (TL, TR, BR, BL), then edges L, T, R, B. */
    public float[][] handles(float w, float h) {
        float m = 9 * density;
        return new float[][]{{m, m}, {w - m, m}, {w - m, h - m}, {m, h - m},
                {m, h / 2}, {w / 2, m}, {w - m, h / 2}, {w / 2, h - m}};
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
}
