package th.hansub.live;

import android.content.Context;
import android.graphics.Canvas;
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
 * Shared look for every HanSub screen: "ink and seal". Dark is warm ink with a dusty seal-red accent;
 * light is warm paper with a muted brick accent. Both are soft on the eyes on purpose.
 * Call {@link #apply} at the start of every activity's onCreate, before any view is built.
 * Colour and spring maths here is plain arithmetic, so unit tests can run it without Android.
 * Animation lives in {@link Motion}.
 */
public final class Glass {
    private Glass() {}

    public static final int WHITE = 0xffffffff, BLACK = 0xff000000;
    public static final String PREFS = "hansub_ui", THEME_KEY = "theme";
    public static final String SYSTEM = "system", LIGHT_THEME = "light", DARK_THEME = "dark";

    /** Dark ink theme: muted coral accent, warm near-black page. */
    public static final int[] DARK = {0xffd4917c, 0xff15130f, 0xff211e19, 0xffece5d8};
    /** Light paper theme: muted brick accent, warm off-white page. */
    public static final int[] LIGHT_SET = {0xffa3493a, 0xfff3eee4, 0xfffbf8f2, 0xff2b241c};

    public static boolean LIGHT;
    /** The four base colours: accent, page, panel, text. */
    public static int ACCENT, BG, PANEL, TEXT;
    /** Colours worked out from the four above. */
    public static int ACCENT_HI, ACCENT_LO, ON_ACCENT, ACCENT_SOFT, TEXT2, TEXT3, FILL, FILL_STRONG, FILL_POP,
            BG_TOP, BG_DEEP, TINT_TOP, TINT_BOTTOM, GOOD, WARN, LINE;
    private static final int RIM_ALPHA = 36;

    static { set(false); }

    /** Fills every colour from one of the two themes. */
    public static void set(boolean light) {
        LIGHT = light;
        int[] p = light ? LIGHT_SET : DARK;
        ACCENT = p[0]; BG = p[1]; PANEL = p[2]; TEXT = p[3];
        ACCENT_HI = mix(ACCENT, WHITE, light ? 0.12f : 0.18f);
        ACCENT_LO = mix(ACCENT, BLACK, 0.10f);
        ON_ACCENT = light ? 0xfffff8f2 : mix(ACCENT, BLACK, 0.84f);
        ACCENT_SOFT = alpha(ACCENT, light ? 0x1f : 0x2b);
        TEXT2 = alpha(TEXT, light ? 0xc8 : 0xb8);
        TEXT3 = alpha(TEXT, light ? 0xa8 : 0x99);
        FILL = light ? alpha(PANEL, 0xe6) : alpha(PANEL, 0x8c);
        FILL_STRONG = light ? mix(BG, BLACK, 0.045f) : alpha(mix(PANEL, BG, 0.4f), 0xe0);
        FILL_POP = light ? alpha(PANEL, 0xf8) : alpha(mix(PANEL, BG, 0.15f), 0xf0);
        BG_TOP = light ? mix(BG, WHITE, 0.35f) : mix(BG, PANEL, 0.45f);
        BG_DEEP = light ? mix(BG, BLACK, 0.03f) : mix(BG, BLACK, 0.45f);
        TINT_TOP = light ? WHITE : mix(PANEL, WHITE, 0.12f);
        TINT_BOTTOM = light ? mix(BG, BLACK, 0.06f) : mix(BG, BLACK, 0.5f);
        GOOD = light ? 0xff3d7a50 : 0xff93c9a2;
        WARN = light ? 0xffa0572a : 0xffe0b08a;
        LINE = light ? alpha(TEXT, 0x22) : alpha(WHITE, 0x1c);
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
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG, BG_DEEP});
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
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setLineSpacing(dp(c, 3), 1f);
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
        b.setBackground(panel(c, 14, fill));
        return b;
    }

    /** Changes a button's label and colours in place. */
    public static void setButton(Btn b, String label, int fill, int textColor) {
        b.setText(label);
        b.setTextColor(textColor);
        b.setBackground(panel(b.getContext(), 14, fill));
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
        b.setBackground(panel(b.getContext(), 18, fill));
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
        t.setBackground(panel(t.getContext(), 10, on ? ACCENT_SOFT : FILL_STRONG));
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
            if (fillShader == null || shaderHeight != rect.height() || shaderTop != rect.top) {
                shaderHeight = rect.height();
                shaderTop = rect.top;
                fillShader = new LinearGradient(0f, rect.top, 0f, rect.bottom,
                        top(fill), bottom(fill), Shader.TileMode.CLAMP);
                int hi = Math.min(255, Math.round(RIM_ALPHA * 1.6f));
                int lo = Math.round(RIM_ALPHA * 0.25f);
                rimShader = new LinearGradient(0f, rect.top, 0f, rect.bottom,
                        new int[]{rim(hi), rim(lo), rim(lo / 2)},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(fillShader);
            paint.setAlpha(layerAlpha);
            canvas.drawRoundRect(rect, r, r, paint);
            if (touchAlpha > 0.01f && touchX >= 0f) {
                canvas.save();
                clip.reset();
                clip.addRoundRect(rect, r, r, Path.Direction.CW);
                canvas.clipPath(clip);
                float glow = 110f * density;
                paint.setShader(new RadialGradient(touchX, touchY, glow,
                        ((int) ((LIGHT ? 40 : 60) * touchAlpha) << 24) | (LIGHT ? 0xa3493a : 0xe8b8a6), 0x00000000, Shader.TileMode.CLAMP));
                canvas.drawCircle(touchX, touchY, glow, paint);
                canvas.restore();
            }
            float stroke = density * 0.9f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setShader(rimShader);
            paint.setAlpha(layerAlpha);
            rect.inset(stroke / 2f, stroke / 2f);
            canvas.drawRoundRect(rect, r, r, paint);
            paint.setShader(null);
        }

        private static int rim(int a) {
            return LIGHT ? (Math.min(255, a * 2) << 24) | 0x5a4632 : (a << 24) | 0xffffff;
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
