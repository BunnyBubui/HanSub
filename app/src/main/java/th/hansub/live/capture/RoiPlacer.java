package th.hansub.live.capture;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Lets the user draw the caption box straight on top of the video app, usually in landscape.
 * A full-screen overlay shows one box that can be moved and resized; "save" hands back the box in
 * thousandths of the real screen, the same unit {@link CaptureRegion} uses. Nothing is captured here.
 */
public final class RoiPlacer {
    public interface Listener {
        /** The box the user saved, and whether the screen was wider than tall at that moment. */
        void onSaved(CaptureRegion region, boolean landscape);
        void onCancelled();
    }

    static final int ACCENT = 0xff5cc8b8;
    private final Context context;
    private final Listener listener;
    private WindowManager windows;
    private FrameLayout root;
    private BoxView box;
    private TextView hint;
    private CaptureRegion start;
    private LinearLayout hintBar;
    /**
     * Three small windows instead of one full-screen one: a dim layer that never takes touches, the hint bar, and a
     * window that wraps only the box. Everything else on screen stays tappable, so the person can switch to the
     * video app (or any app) while the box is up.
     */
    private WindowManager.LayoutParams barParams, boxParams;
    /**
     * The part of the display the box may use, in thousandths of the display: {minX, minY, maxX, maxY}.
     * Until the window reports its insets it is the whole display; afterwards it excludes status bar, navigation bar
     * and cutout, so the box and its handles can never be dragged under them (the landscape overflow).
     */
    private int[] limits = {0, 0, 1000, 1000};

    public RoiPlacer(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    public boolean isOpen() { return root != null; }

    /** Opens over everything with {@code initial} as the starting box. False without overlay permission. */
    public boolean open(CaptureRegion initial) {
        if (root != null) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        start = initial;
        windows = context.getSystemService(WindowManager.class);
        if (windows == null) return false;
        root = new FrameLayout(context) {
            @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                super.onSizeChanged(w, h, ow, oh);
                updateHint();
                post(RoiPlacer.this::fitToSafeArea);
            }

            @Override public android.view.WindowInsets onApplyWindowInsets(android.view.WindowInsets insets) {
                post(RoiPlacer.this::fitToSafeArea);
                return super.onApplyWindowInsets(insets);
            }
        };
        root.setBackgroundColor(0x33000000);
        box = new BoxView(context);

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xee15130f);
        bg.setCornerRadius(dp(18));
        bar.setBackground(bg);
        hint = new TextView(context);
        hint.setTextColor(0xffece5d8);
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout buttons = new LinearLayout(context);
        buttons.setGravity(Gravity.CENTER);
        buttons.addView(button("ยกเลิก", false, v -> cancel()), buttonParams(0));
        buttons.addView(button("บันทึกและแปล", true, v -> save()), buttonParams(dp(10)));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.topMargin = dp(10);
        bar.addView(buttons, bp);
        hintBar = bar;
        updateHint();

        int dim = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                dim | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        p.gravity = Gravity.TOP | Gravity.START;
        int touch = dim | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        barParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, touch,
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.TOP | Gravity.START;
        barParams.y = dp(24);
        boxParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, touch,
                PixelFormat.TRANSLUCENT);
        boxParams.gravity = Gravity.TOP | Gravity.START;
        fillBoxParams();
        try {
            windows.addView(root, p);
            windows.addView(box, boxParams);
            windows.addView(hintBar, barParams);
        } catch (RuntimeException e) {
            close();
            return false;
        }
        return true;
    }

    public void close() {
        if (root == null) return;
        try { windows.removeView(root); } catch (RuntimeException ignored) { }
        if (box != null) try { windows.removeView(box); } catch (RuntimeException ignored) { }
        if (hintBar != null) try { windows.removeView(hintBar); } catch (RuntimeException ignored) { }
        root = null;
        box = null;
        hintBar = null;
        barParams = null;
        boxParams = null;
    }

    /** Sets the box window to wrap the box plus room for its handles and label. Returns true when it moved. */
    private boolean fillBoxParams() {
        if (box == null || boxParams == null) return false;
        int[] s = screenSize();
        int pad = dp(36);
        int l = Math.round(box.b[0] * s[0] / 1000f) - pad, t = Math.round(box.b[1] * s[1] / 1000f) - pad;
        int w = Math.round(box.b[2] * s[0] / 1000f) + pad - l, h = Math.round(box.b[3] * s[1] / 1000f) + pad - t;
        if (boxParams.x == l && boxParams.y == t && boxParams.width == w && boxParams.height == h) return false;
        boxParams.x = l;
        boxParams.y = t;
        boxParams.width = w;
        boxParams.height = h;
        return true;
    }

    /** Moves the box window after the box changed. */
    private void layoutBox() {
        if (windows == null || box == null || !fillBoxParams()) return;
        try { windows.updateViewLayout(box, boxParams); } catch (RuntimeException ignored) { }
    }

    private void cancel() {
        close();
        listener.onCancelled();
    }

    private void save() {
        if (box == null) return;
        int[] screen = screenSize();
        CaptureRegion r = box.region(screen[0], screen[1]);
        boolean wide = screen[0] > screen[1];
        close();
        if (r == null) listener.onCancelled();
        else listener.onSaved(r, wide);
    }

    /** Reads the real safe area of the overlay window and keeps the box and the hint bar inside it. */
    private void fitToSafeArea() {
        if (root == null) return;
        th.hansub.live.geometry.ViewportMetrics m = th.hansub.live.overlay.Viewports.read(root);
        if (m == null) return;
        th.hansub.live.tracking.Box safe = th.hansub.live.geometry.SafeBoundsResolver.resolve(m, dp(8));
        if (safe == null) return;
        limits = Geometry.limits(safe.left, safe.top, safe.right, safe.bottom, m.displayW, m.displayH);
        if (box != null) {
            box.b = Geometry.fit(box.b, limits);
            layoutBox();
            box.invalidate();
        }
        if (hintBar != null && barParams != null) {
            int width = Math.min(safe.width(), dp(460));
            barParams.width = width;
            barParams.x = safe.left + (safe.width() - width) / 2;
            barParams.y = safe.top + dp(8);
            try { windows.updateViewLayout(hintBar, barParams); } catch (RuntimeException ignored) { }
        }
    }

    private void updateHint() {
        if (hint == null) return;
        int[] s = screenSize();
        hint.setText(s[0] > s[1]
                ? "ลากกรอบให้ครอบซับจีน ลากมุมเพื่อย่อขยาย"
                : "หมุนจอเป็นแนวนอนก่อน แล้วลากกรอบให้ครอบซับจีน");
    }

    private int[] screenSize() {
        if (Build.VERSION.SDK_INT >= 30 && windows != null) {
            android.graphics.Rect b = windows.getMaximumWindowMetrics().getBounds();
            return new int[]{b.width(), b.height()};
        }
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        if (windows != null) windows.getDefaultDisplay().getRealMetrics(dm);
        else dm.setTo(context.getResources().getDisplayMetrics());
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private Button button(String label, boolean primary, View.OnClickListener click) {
        Button b = new Button(context);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(48));
        b.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(primary ? ACCENT : 0xff2a2620);
        b.setBackground(bg);
        b.setTextColor(primary ? 0xff04211e : 0xffece5d8);
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout.LayoutParams buttonParams(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48));
        p.leftMargin = left;
        return p;
    }

    private int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    /** Pure maths for moving and resizing a box in thousandths, kept apart so it can be unit tested. */
    static final class Geometry {
        static final int MIN = 40;

        static final int[] WHOLE = {0, 0, 1000, 1000};

        /** A safe area in display pixels as thousandths of the display, rounded inwards. */
        static int[] limits(int left, int top, int right, int bottom, int displayW, int displayH) {
            int[] l = {(int) Math.ceil(left * 1000.0 / displayW), (int) Math.ceil(top * 1000.0 / displayH),
                    (int) Math.floor(right * 1000.0 / displayW), (int) Math.floor(bottom * 1000.0 / displayH)};
            l[0] = Math.max(0, Math.min(1000 - MIN, l[0]));
            l[1] = Math.max(0, Math.min(1000 - MIN, l[1]));
            l[2] = Math.max(l[0] + MIN, Math.min(1000, l[2]));
            l[3] = Math.max(l[1] + MIN, Math.min(1000, l[3]));
            return l;
        }

        /** Shrinks the box if it is bigger than the limits, then moves it inside. */
        static int[] fit(int[] b, int[] lim) {
            int w = Math.min(b[2] - b[0], lim[2] - lim[0]), h = Math.min(b[3] - b[1], lim[3] - lim[1]);
            int l = Math.max(lim[0], Math.min(lim[2] - w, b[0])), t = Math.max(lim[1], Math.min(lim[3] - h, b[1]));
            return new int[]{l, t, l + w, t + h};
        }

        /** Moves the box by (dx, dy) and keeps all of it on screen. Returns {l, t, r, b}. */
        static int[] move(int[] b, int dx, int dy) { return move(b, dx, dy, WHOLE); }

        /** Moves the box by (dx, dy) and keeps all of it inside the limits. */
        static int[] move(int[] b, int dx, int dy, int[] lim) {
            int w = Math.min(b[2] - b[0], lim[2] - lim[0]), h = Math.min(b[3] - b[1], lim[3] - lim[1]);
            int l = Math.max(lim[0], Math.min(lim[2] - w, b[0] + dx));
            int t = Math.max(lim[1], Math.min(lim[3] - h, b[1] + dy));
            return new int[]{l, t, l + w, t + h};
        }

        /** Drags one corner (0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left) to (x, y). */
        static int[] corner(int[] b, int which, int x, int y) { return corner(b, which, x, y, WHOLE); }

        static int[] corner(int[] b, int which, int x, int y, int[] lim) {
            x = Math.max(lim[0], Math.min(lim[2], x));
            y = Math.max(lim[1], Math.min(lim[3], y));
            int l = b[0], t = b[1], r = b[2], bt = b[3];
            if (which == 0 || which == 3) l = Math.min(x, r - MIN); else r = Math.max(x, l + MIN);
            if (which == 0 || which == 1) t = Math.min(y, bt - MIN); else bt = Math.max(y, t + MIN);
            return fit(new int[]{l, t, r, bt}, lim);
        }
    }

    /** The box itself, drawn in screen coordinates. */
    private final class BoxView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                handle = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] origin = new int[2];
        int[] b;
        private int grab = -1, lastX, lastY;
        private final RectF rect = new RectF();

        BoxView(Context c) {
            super(c);
            b = new int[]{start.left, start.top, start.right, start.bottom};
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(3));
            stroke.setColor(ACCENT);
            fill.setColor(0x265cc8b8);
            handle.setColor(ACCENT);
            label.setColor(0xffffffff);
            label.setTextSize(dp(14));
            label.setShadowLayer(dp(3), 0, 0, 0xcc000000);
            setContentDescription("กรอบพื้นที่ซับ ลากเพื่อย้าย ลากมุมเพื่อปรับขนาด");
        }

        CaptureRegion region(int sw, int sh) {
            try { return new CaptureRegion(b[0], b[1], b[2], b[3]); } catch (IllegalArgumentException e) { return null; }
        }

        private float[] toView() {
            int[] s = screenSize();
            origin[0] = boxParams != null ? boxParams.x : 0;
            origin[1] = boxParams != null ? boxParams.y : 0;
            return new float[]{b[0] * s[0] / 1000f - origin[0], b[1] * s[1] / 1000f - origin[1],
                    b[2] * s[0] / 1000f - origin[0], b[3] * s[1] / 1000f - origin[1]};
        }

        @Override protected void onDraw(Canvas c) {
            float[] v = toView();
            rect.set(v[0], v[1], v[2], v[3]);
            float r = dp(8);
            c.drawRoundRect(rect, r, r, fill);
            c.drawRoundRect(rect, r, r, stroke);
            float hr = dp(9);
            c.drawCircle(v[0], v[1], hr, handle);
            c.drawCircle(v[2], v[1], hr, handle);
            c.drawCircle(v[2], v[3], hr, handle);
            c.drawCircle(v[0], v[3], hr, handle);
            // Label above the box when there is room, else inside its top edge: never outside the window.
            float ly = v[1] - dp(10) > dp(24) ? v[1] - dp(10) : v[1] + dp(26);
            c.drawText("พื้นที่ตรวจจับ", Math.max(dp(8), v[0] + dp(12)), ly, label);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int[] s = screenSize();
            int x = Math.round(e.getRawX() * 1000f / s[0]), y = Math.round(e.getRawY() * 1000f / s[1]);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    float[] v = toView();
                    float tx = e.getX(), ty = e.getY(), reach = dp(30);
                    float[][] corners = {{v[0], v[1]}, {v[2], v[1]}, {v[2], v[3]}, {v[0], v[3]}};
                    grab = -1;
                    for (int i = 0; i < 4; i++) {
                        if (Math.abs(tx - corners[i][0]) < reach && Math.abs(ty - corners[i][1]) < reach) { grab = i; break; }
                    }
                    if (grab < 0 && tx > v[0] && tx < v[2] && ty > v[1] && ty < v[3]) grab = 4;
                    lastX = x; lastY = y;
                    return grab >= 0;
                }
                case MotionEvent.ACTION_MOVE:
                    if (grab == 4) b = Geometry.move(b, x - lastX, y - lastY, limits);
                    else if (grab >= 0) b = Geometry.corner(b, grab, x, y, limits);
                    lastX = x; lastY = y;
                    layoutBox();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (grab >= 0) performClick();
                    grab = -1;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    grab = -1;
                    return true;
                default:
                    return false;
            }
        }

        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
