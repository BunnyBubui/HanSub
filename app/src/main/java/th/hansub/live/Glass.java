package th.hansub.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Shared look for every HanSub screen: neutral surfaces with one teal accent (theme tokens). Every page,
 * dialog and overlay takes its colours from here, so light, dark and system themes stay consistent.
 * Call {@link #apply} at the start of every activity's onCreate, before any view is built.
 * Colour and spring maths here is plain arithmetic, so unit tests can run it without Android.
 * Animation lives in {@link Motion}.
 */
public final class Glass {
    private Glass() {}

    public static final int WHITE = 0xffffffff, BLACK = 0xff000000;
    public static final String PREFS = "hansub_ui", THEME_KEY = "theme";
    public static final String SYSTEM = "system", LIGHT_THEME = "light", DARK_THEME = "dark";

    /** Dark: neutral graphite surfaces with a soft teal accent. */
    public static final int[] DARK = {0xff5cc8b8, 0xff0e0f12, 0xff1a1c20, 0xfff2f3f5};
    /** Light: near-white page, white cards, a deep teal accent that keeps white text readable. */
    public static final int[] LIGHT_SET = {0xff0f766e, 0xfff4f4f6, 0xffffffff, 0xff15161a};

    /** Ink and Jade (0.12): warm paper and ink grounds with a softer jade accent. */
    public static final int[] DARK_JADE = {0xff5cc2ab, 0xff0f1213, 0xff181c1d, 0xffecf0ef};
    public static final int[] LIGHT_JADE = {0xff1f7a68, 0xfff3f2ee, 0xffffffff, 0xff15191a};
    public static final String SKIN_KEY = "skin", SKIN_JADE = "jade", SKIN_CLASSIC = "classic";

    public static boolean LIGHT;
    /** True while the Ink and Jade skin is active; false keeps the classic 0.11 colours. */
    public static boolean JADE = true;
    /** The four base colours: accent, page, panel, text. */
    public static int ACCENT, BG, PANEL, TEXT;
    /** Colours worked out from the four above. */
    public static int ACCENT_HI, ACCENT_LO, ON_ACCENT, ACCENT_SOFT, TEXT2, TEXT3, FILL, FILL_STRONG, FILL_POP,
            BG_TOP, BG_DEEP, TINT_TOP, TINT_BOTTOM, GOOD, WARN, LINE,
            /** Accent for small text and icons: darker than ACCENT on the light theme, so it stays readable. */
            ACCENT_INK;
    private static final int RIM_ALPHA = 36;

    static { set(false); }

    /** Fills every colour from one of the two themes. */
    public static void set(boolean light) {
        LIGHT = light;
        int[] p = JADE ? (light ? LIGHT_JADE : DARK_JADE) : (light ? LIGHT_SET : DARK);
        ACCENT = p[0]; BG = p[1]; PANEL = p[2]; TEXT = p[3];
        ACCENT_HI = mix(ACCENT, WHITE, 0.14f);
        ACCENT_LO = mix(ACCENT, BLACK, 0.10f);
        ON_ACCENT = light ? WHITE : (JADE ? 0xff07211b : 0xff04211e);
        ACCENT_SOFT = alpha(ACCENT, light ? 0x1a : 0x24);
        TEXT2 = alpha(TEXT, light ? 0xb3 : 0xb0);
        TEXT3 = alpha(TEXT, light ? 0xa3 : 0x85);
        FILL = PANEL;
        FILL_STRONG = light ? (JADE ? 0xffe4e2db : 0xffebebef) : (JADE ? 0xff252b2d : 0xff25272c);
        FILL_POP = light ? WHITE : (JADE ? 0xff1f2425 : 0xff202227);
        BG_TOP = BG;
        BG_DEEP = BG;
        TINT_TOP = PANEL;
        TINT_BOTTOM = PANEL;
        GOOD = light ? 0xff1f7a4d : 0xff7fd3a1;
        ACCENT_INK = light ? (JADE ? 0xff176050 : 0xff0b5f58) : ACCENT;
        WARN = JADE ? (light ? 0xff9a6212 : 0xffe3b25a) : (light ? 0xffa0521f : 0xfff0b27f);
        LINE = light ? alpha(BLACK, 0x12) : alpha(WHITE, 0x12);
    }

    /** Saved skin: Ink and Jade (default) or the classic colours of 0.11. */
    public static boolean jadeSaved(Context c) {
        return !SKIN_CLASSIC.equals(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SKIN_KEY, SKIN_JADE));
    }

    public static void chooseSkin(Context c, boolean jade) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SKIN_KEY, jade ? SKIN_JADE : SKIN_CLASSIC).apply();
    }

    /** Saved choice: system, light or dark. */
    public static String choice(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(THEME_KEY, SYSTEM);
    }

    public static void choose(Context c, String value) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(THEME_KEY, value).apply();
    }

    public static boolean wantsLight(String choice, boolean systemNight) {
        if (LIGHT_THEME.equals(choice)) return true;
        if (DARK_THEME.equals(choice)) return false;
        return !systemNight;
    }

    /** Loads the saved theme and colours the window bars to match. Call first in onCreate. */
    public static void apply(android.app.Activity a) {
        int night = a.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        JADE = jadeSaved(a);
        set(wantsLight(choice(a), night == android.content.res.Configuration.UI_MODE_NIGHT_YES));
        android.view.Window w = a.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        int flags = w.getDecorView().getSystemUiVisibility();
        int lightBits = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        w.getDecorView().setSystemUiVisibility(LIGHT ? flags | lightBits : flags & ~lightBits);
    }

    /** Moves each colour channel of {@code c} toward {@code to} by {@code k}; keeps the alpha of {@code c}. */
    public static int mix(int c, int to, float k) {
        return (c & 0xff000000) | (channel(c, to, k, 16) << 16) | (channel(c, to, k, 8) << 8) | channel(c, to, k, 0);
    }

    private static int channel(int c, int to, float k, int shift) {
        int from = (c >> shift) & 255, target = (to >> shift) & 255;
        return Math.max(0, Math.min(255, Math.round(from + (target - from) * k)));
    }

    /** {@code c} with its alpha replaced by {@code a} (0 to 255). */
    public static int alpha(int c, int a) {
        return (c & 0xffffff) | (Math.max(0, Math.min(255, a)) << 24);
    }

    private static float weight(int c) {
        int a = (c >>> 24) & 255;
        float lum = (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255)) / 765f;
        return (a > 0xc0 && lum > 0.8f) ? 0.06f : 0.32f;
    }

    /** Top and bottom colour of the vertical gradient every glass fill is drawn with. */
    public static int top(int c) { return c == ACCENT ? ACCENT_HI : mix(c, TINT_TOP, weight(c)); }
    public static int bottom(int c) { return c == ACCENT ? ACCENT_LO : mix(c, TINT_BOTTOM, weight(c) + 0.06f); }

    /**
     * Damped spring step response: 0 at {@code t = 0}, overshoots 1 and settles on it.
     * {@code zeta} is the damping (below 1 overshoots), {@code w} the speed. Lumora uses it for every morph.
     */
    public static float spring(float t, float zeta, float w) {
        if (t <= 0f) return 0f;
        double wd = w * Math.sqrt(1 - zeta * zeta);
        return (float) (1 - Math.exp(-zeta * w * t) * (Math.cos(wd * t) + zeta * w / wd * Math.sin(wd * t)));
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Page background: a touch lighter at the top, fading to near black. */
    public static GradientDrawable page() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(BG);
        return d;
    }

    /** A glass panel: vertical gradient fill and one soft rim, bright at the top. Corners are 20% rounder than asked, like Lumora. */
    public static Panel panel(Context c, int radiusDp, int fill) {
        return new Panel(fill, dp(c, radiusDp) * 1.2f, c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable oval(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static TextView text(Context c, String value, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold && sp >= 20 ? Typeface.BOLD : Typeface.NORMAL));
        t.setLineSpacing(dp(c, 2), 1f);
        if (sp >= 20) t.setLetterSpacing(-0.01f);
        return t;
    }

    public static Btn button(Context c, String label, int fill, int textColor) {
        Btn b = new Btn(c);
        b.setText(label);
        b.setTextColor(textColor);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setMinWidth(0);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        b.setBackground(panel(c, 100, fill));
        return b;
    }

    /** Changes a button's label and colours in place. */
    public static void setButton(Btn b, String label, int fill, int textColor) {
        b.setText(label);
        b.setTextColor(textColor);
        b.setBackground(panel(b.getContext(), 100, fill));
    }

    /** A wide glass button with an icon and a label, such as the start/stop button. Restyle it with {@link #setAction}. */
    public static LinearLayout action(Context c, int icon, String label, int fill, int ink) {
        LinearLayout b = new LinearLayout(c);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setMinimumHeight(dp(c, 58));
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        IconView glyph = new IconView(c, icon);
        b.addView(glyph, new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)));
        TextView t = text(c, label, 16, ink, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.leftMargin = dp(c, 10);
        b.addView(t, tp);
        setAction(b, icon, label, fill, ink);
        Motion.touchable(b);
        return b;
    }

    public static void setAction(LinearLayout b, int icon, String label, int fill, int ink) {
        ((IconView) b.getChildAt(0)).setKind(icon);
        ((IconView) b.getChildAt(0)).setTint(ink);
        TextView t = (TextView) b.getChildAt(1);
        t.setText(label);
        t.setTextColor(ink);
        b.setBackground(panel(b.getContext(), 100, fill));
    }

    /** Small rounded label. {@code on} gives the accent tint, otherwise a quiet grey one. */
    public static TextView chip(Context c, String label, boolean on) {
        TextView t = text(c, label, 12, TEXT2, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        setChip(t, label, on);
        return t;
    }

    public static void setChip(TextView t, String label, boolean on) {
        t.setText(label);
        t.setTextColor(on ? ACCENT : TEXT2);
        t.setBackground(panel(t.getContext(), 100, on ? ACCENT_SOFT : FILL_STRONG));
    }

    /** Receives the system bar and display cutout sizes in pixels. */
    public interface InsetListener {
        void onInsets(int left, int top, int right, int bottom);
    }

    /**
     * Pads the page by the status bar, navigation bar and display cutout, so content in landscape
     * never hides behind a side bar or a camera notch. Content still scrolls under the bars.
     */
    public static void fitSystemBars(ScrollView page, InsetListener listener) {
        page.setClipToPadding(false);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            int left, top, right, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(left, top, right, bottom);
            if (listener != null) listener.onInsets(left, top, right, bottom);
            return insets;
        });
        page.requestApplyInsets();
    }

    /**
     * A vertical column that never gets wider than {@code maxDp}. On a wide landscape screen the content
     * stays at a readable width instead of stretching edge to edge. Put it in a FrameLayout (or ScrollView)
     * with {@code Gravity.CENTER_HORIZONTAL} to centre it.
     */
    public static final class Column extends LinearLayout {
        private final int maxPx;

        public Column(Context c, int maxDp) {
            super(c);
            maxPx = dp(c, maxDp);
            setOrientation(VERTICAL);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (MeasureSpec.getSize(widthSpec) > maxPx) {
                widthSpec = MeasureSpec.makeMeasureSpec(maxPx, MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Button with a glass background: no Material shadow, dims when disabled, presses in on touch. */
    // Plain framework widgets throughout (no AppCompat dependency); the glass background replaces any tinting.
    @android.annotation.SuppressLint("AppCompatCustomView")
    public static final class Btn extends Button {
        public Btn(Context c) {
            super(c);
            setAllCaps(false);
            setStateListAnimator(null);
            setElevation(0f);
            Motion.touchable(this);
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.45f);
        }
    }

    /** The glass drawable: gradient fill, soft rim, and a light that follows the finger while it is pressed. */
    public static final class Panel extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clip = new Path();
        private final int fill;
        private float radius;
        private final float density;
        private Shader fillShader, rimShader;
        private float shaderTop = Float.NaN, shaderHeight = -1f;
        private int layerAlpha = 255;
        private float touchX = -1f, touchY = -1f, touchAlpha = 0f;

        Panel(int fill, float radius, float density) {
            this.fill = fill;
            this.radius = radius;
            this.density = density;
        }

        float getRadius() { return radius; }
        void setRadius(float r) { radius = r; invalidateSelf(); }
        float getTouchAlpha() { return touchAlpha; }
        void setTouchAlpha(float a) { touchAlpha = a; invalidateSelf(); }

        void touch(float x, float y, float alpha) {
            touchX = x; touchY = y; touchAlpha = alpha;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            if (rect.width() <= 0 || rect.height() <= 0) return;
            float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            paint.setAlpha(Color.alpha(fill) * layerAlpha / 255);
            canvas.drawRoundRect(rect, r, r, paint);
            // Flat surface with one hairline, so cards stay visible on a page of nearly the same colour.
            if (Color.alpha(fill) > 0xc0 && fill != ACCENT) {
                float stroke = density * 0.8f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(LINE);
                rect.inset(stroke / 2f, stroke / 2f);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        }

        @Override public void setAlpha(int alpha) { layerAlpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public void getOutline(Outline outline) {
            Rect b = getBounds();
            outline.setRoundRect(b, Math.min(radius, Math.min(b.width(), b.height()) / 2f));
        }
    }
}
