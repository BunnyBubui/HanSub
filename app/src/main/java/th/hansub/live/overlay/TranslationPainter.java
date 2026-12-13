package th.hansub.live.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import th.hansub.live.tracking.Box;

/**
 * Draws one translation over the place where the original text was: a plain card in the theme colours with
 * the translation wrapped by StaticLayout (which breaks Thai at word boundaries). The text size is fitted to
 * the original box between a minimum and a maximum; if even the minimum does not fit, the card grows downward
 * (a callout) instead of shrinking the text until it cannot be read. Used by the live overlay and the image page.
 */
public final class TranslationPainter {
    /** A laid-out card, ready to draw. */
    public static final class Laid {
        public final RectF rect;
        final StaticLayout main, sub;
        final float pad;

        Laid(RectF rect, StaticLayout main, StaticLayout sub, float pad) {
            this.rect = rect;
            this.main = main;
            this.sub = sub;
            this.pad = pad;
        }

        public Box box() {
            return new Box((int) Math.floor(rect.left), (int) Math.floor(rect.top), (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
        }
    }

    private float density, scaled;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int cardColor = 0xf0141818, textColor = 0xfff2f5f4, subColor = 0xffa9b8b5, edgeColor = 0x405cc8b8;
    private float sizeScale = 1f, opacity = 0.92f;

    public TranslationPainter(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        scaled = c.getResources().getDisplayMetrics().scaledDensity;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, density));
    }

    /** Draws into a bitmap shown smaller or larger than 1:1 on screen: sizes are multiplied by {@code k}. */
    public void setPixelScale(Context c, float k) {
        float f = Math.max(0.25f, Math.min(6f, k));
        density = c.getResources().getDisplayMetrics().density * f;
        scaled = c.getResources().getDisplayMetrics().scaledDensity * f;
        edge.setStrokeWidth(Math.max(1f, density));
    }

    /** Light cards for the light theme, dark cards otherwise. */
    public void setTheme(boolean light, int accent) {
        cardColor = light ? 0xfffbfcfc : 0xff141818;
        textColor = light ? 0xff121615 : 0xfff2f5f4;
        subColor = light ? 0xff5b6664 : 0xffa9b8b5;
        edgeColor = (accent & 0x00ffffff) | 0x55000000;
    }

    /** @param opacity card opacity 0.5..1 @param sizeScale text size multiplier 0.8..1.4 */
    public void setStyle(float opacity, float sizeScale) {
        this.opacity = Math.max(0.5f, Math.min(1f, opacity));
        this.sizeScale = Math.max(0.8f, Math.min(1.4f, sizeScale));
    }

    public float minTextPx() { return 12f * scaled * sizeScale; }

    /**
     * Lays out {@code translation} for the original box (view pixels). {@code original} is shown above in small
     * type when not null (bilingual view). The card stays inside maxW × maxH.
     */
    public Laid layout(Box box, String translation, String original, int maxW, int maxH) {
        float pad = 4f * density, margin = 2f * density;
        float width = Math.max(box.width(), 84f * density);
        width = Math.min(width, maxW - 2 * margin);
        float left = Math.max(margin, Math.min(box.left, maxW - margin - width));
        int inner = Math.max(1, (int) (width - 2 * pad));
        float max = Math.min(22f * scaled * sizeScale, Math.max(14f * scaled, box.height() * 0.62f));
        float min = minTextPx();
        StaticLayout sub = null;
        if (original != null && !original.isEmpty()) {
            small.setColor(subColor);
            small.setTextSize(Math.max(10f * scaled, min * 0.85f));
            sub = build(original, small, inner, 2);
        }
        float subH = sub == null ? 0 : sub.getHeight() + 2f * density;
        StaticLayout main = null;
        text.setColor(textColor);
        for (float size = Math.max(min, max); size >= min; size -= scaled) {
            text.setTextSize(size);
            main = build(translation, text, inner, Integer.MAX_VALUE);
            if (main.getHeight() + subH + 2 * pad <= box.height() * 1.08f) break;
        }
        if (main == null) {
            text.setTextSize(min);
            main = build(translation, text, inner, Integer.MAX_VALUE);
        }
        float height = Math.max(box.height(), main.getHeight() + subH + 2 * pad);
        height = Math.min(height, maxH - 2 * margin);
        float top = Math.max(margin, Math.min(box.top, maxH - margin - height));
        return new Laid(new RectF(left, top, left + width, top + height), main, sub, pad);
    }

    private static StaticLayout build(String s, TextPaint p, int width, int maxLines) {
        StaticLayout.Builder b = StaticLayout.Builder.obtain(s, 0, s.length(), new TextPaint(p), width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.04f)
                .setIncludePad(false);
        if (maxLines != Integer.MAX_VALUE) b.setMaxLines(maxLines).setEllipsize(android.text.TextUtils.TruncateAt.END);
        return b.build();
    }

    /** Draws a laid-out card at {@code alpha} (0..1). */
    public void draw(Canvas c, Laid laid, float alpha) {
        if (alpha <= 0f) return;
        float r = 6f * density;
        card.setColor(cardColor);
        card.setAlpha(Math.round(255 * opacity * alpha));
        c.drawRoundRect(laid.rect, r, r, card);
        edge.setColor(edgeColor);
        edge.setAlpha(Math.round(Color255(edgeColor) * alpha));
        c.drawRoundRect(laid.rect, r, r, edge);
        c.save();
        c.translate(laid.rect.left + laid.pad, laid.rect.top + laid.pad);
        int textAlpha = Math.round(255 * alpha);
        if (laid.sub != null) {
            laid.sub.getPaint().setAlpha(textAlpha);
            laid.sub.draw(c);
            c.translate(0, laid.sub.getHeight() + 2f * density);
        }
        // Clip so a very long translation never spills past its card.
        c.clipRect(0, 0, laid.rect.width() - 2 * laid.pad, laid.rect.height() - laid.pad);
        laid.main.getPaint().setAlpha(textAlpha);
        laid.main.draw(c);
        c.restore();
    }

    private static int Color255(int argb) { return (argb >>> 24) & 0xff; }
}
