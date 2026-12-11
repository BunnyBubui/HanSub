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

    static final int ACCENT = 0xffd4917c;
    private final Context context;
    private final Listener listener;
    private WindowManager windows;
    private FrameLayout root;
    private BoxView box;
    private TextView hint;
    private CaptureRegion start;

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
            }
        };
        root.setBackgroundColor(0x33000000);
        box = new BoxView(context);
        root.addView(box, new FrameLayout.LayoutParams(-1, -1));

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
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        barParams.topMargin = dp(24);
        root.addView(bar, barParams);
        updateHint();

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        p.gravity = Gravity.TOP | Gravity.START;
        try {
            windows.addView(root, p);
        } catch (RuntimeException e) {
            root = null;
            return false;
        }
        return true;
    }

    public void close() {
        if (root == null) return;
        try { windows.removeView(root); } catch (RuntimeException ignored) { }
        root = null;
        box = null;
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

    private void updateHint() {
        if (hint == null) return;
        int[] s = screenSize();
        hint.setText(s[0] > s[1]
                ? "ลากกรอบให้ครอบซับจีน • ลากมุมเพื่อย่อขยาย"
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
        b.setTextColor(primary ? 0xff22140f : 0xffece5d8);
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

        /** Moves the box by (dx, dy) and keeps all of it on screen. Returns {l, t, r, b}. */
        static int[] move(int[] b, int dx, int dy) {
            int w = b[2] - b[0], h = b[3] - b[1];
            int l = Math.max(0, Math.min(1000 - w, b[0] + dx));
            int t = Math.max(0, Math.min(1000 - h, b[1] + dy));
            return new int[]{l, t, l + w, t + h};
        }

        /** Drags one corner (0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left) to (x, y). */
        static int[] corner(int[] b, int which, int x, int y) {
            x = Math.max(0, Math.min(1000, x));
            y = Math.max(0, Math.min(1000, y));
            int l = b[0], t = b[1], r = b[2], bt = b[3];
            if (which == 0 || which == 3) l = Math.min(x, r - MIN); else r = Math.max(x, l + MIN);
            if (which == 0 || which == 1) t = Math.min(y, bt - MIN); else bt = Math.max(y, t + MIN);
            return new int[]{Math.max(0, l), Math.max(0, t), Math.min(1000, r), Math.min(1000, bt)};
        }
    }

    /** The box itself, drawn in screen coordinates. */
    private final class BoxView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                handle = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] origin = new int[2];
        private int[] b;
        private int grab = -1, lastX, lastY;
        private final RectF rect = new RectF();

        BoxView(Context c) {
            super(c);
            b = new int[]{start.left, start.top, start.right, start.bottom};
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(3));
            stroke.setColor(ACCENT);
            fill.setColor(0x26d4917c);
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
            getLocationOnScreen(origin);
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
            c.drawText("พื้นที่ซับจีน", v[0] + dp(12), v[1] - dp(10) > dp(16) ? v[1] - dp(10) : v[3] + dp(22), label);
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
                    if (grab == 4) b = Geometry.move(b, x - lastX, y - lastY);
                    else if (grab >= 0) b = Geometry.corner(b, grab, x, y);
                    lastX = x; lastY = y;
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
