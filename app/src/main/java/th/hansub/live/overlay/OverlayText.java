package th.hansub.live.overlay;

import android.graphics.Typeface;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import th.hansub.live.studio.OverlayStyle;
import th.hansub.live.studio.StyleKeys;

/** Text helpers shared by every overlay renderer, so the same style values give the same text everywhere. */
public final class OverlayText {
    private OverlayText() {}

    public static Typeface typeface(OverlayStyle s) {
        int font = s.choice(StyleKeys.FONT), weight = s.choice(StyleKeys.WEIGHT);
        Typeface base;
        switch (font) {
            case StyleKeys.FONT_MEDIUM: base = Typeface.create("sans-serif-medium", Typeface.NORMAL); break;
            case StyleKeys.FONT_SERIF: base = Typeface.SERIF; break;
            case StyleKeys.FONT_CONDENSED: base = Typeface.create("sans-serif-condensed", Typeface.NORMAL); break;
            default: base = Typeface.SANS_SERIF; break;
        }
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(base, weight == 2 ? 700 : weight == 1 ? 500 : 400, false);
        return Typeface.create(base, weight == 2 ? Typeface.BOLD : Typeface.NORMAL);
    }

    public static Layout.Alignment alignment(OverlayStyle s) {
        int a = s.choice(StyleKeys.ALIGN);
        return a == 0 ? Layout.Alignment.ALIGN_NORMAL : a == 2 ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_CENTER;
    }

    /** Wraps with StaticLayout, which shapes Thai and breaks it (and Chinese) at proper boundaries. */
    public static StaticLayout layout(CharSequence text, TextPaint paint, int width, Layout.Alignment align, float line) {
        CharSequence t = text == null ? "" : text;
        return StaticLayout.Builder.obtain(t, 0, t.length(), paint, Math.max(1, width))
                .setAlignment(align).setLineSpacing(0f, line).setIncludePad(false).build();
    }

    /** Like {@link #layout} but at most {@code maxLines}, ending in "…" (for earlier subtitle lines). */
    public static StaticLayout layout(CharSequence text, TextPaint paint, int width, Layout.Alignment align, float line, int maxLines) {
        CharSequence t = text == null ? "" : text;
        return StaticLayout.Builder.obtain(t, 0, t.length(), paint, Math.max(1, width))
                .setAlignment(align).setLineSpacing(0f, line).setIncludePad(false)
                .setMaxLines(Math.max(1, maxLines)).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
    }

    /** Colour with its alpha multiplied by {@code opacity} (0..1). */
    public static int withOpacity(int argb, float opacity) {
        int a = Math.round(((argb >>> 24) & 0xff) * Math.max(0f, Math.min(1f, opacity)));
        return (a << 24) | (argb & 0x00ffffff);
    }
}
