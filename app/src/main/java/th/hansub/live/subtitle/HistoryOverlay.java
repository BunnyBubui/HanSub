package th.hansub.live.subtitle;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.function.Predicate;

import th.hansub.live.Glass;
import th.hansub.live.IconView;
import th.hansub.live.Motion;
import th.hansub.live.geometry.OverlayLayoutResolver;
import th.hansub.live.motion.MotionSpec;
import th.hansub.live.tracking.Box;

/**
 * The screen-subtitle history on top of the video: a small clock button that follows the subtitle box, and the history
 * panel it opens. Both are their own small windows, not full-screen ones, so everything else on screen keeps
 * getting touches. The panel sits inside the safe area, avoids the subtitle and, where it can, the areas OCR reads;
 * when it has to cover one, it hides Chinese text so OCR cannot read HanSub's copy back.
 */
public final class HistoryOverlay implements SubtitleSession.Listener, HistoryHub.Watcher {
    /** Safe area of the display, in display pixels. */
    public interface Area { Box safe(); }

    private final Context context;
    private final WindowManager windows;
    private final Area area;
    private final Predicate<Box> overCapture;
    private final Chip chip;
    private final WindowManager.LayoutParams chipParams, panelParams;
    private FrameLayout panel;
    private HistoryListView list;
    private boolean chipShown, panelShown;
    private Box subtitle;
    private SubtitleSession session;

    public HistoryOverlay(Context c, Area area, Predicate<Box> overCapture) {
        context = c;
        windows = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        this.area = area;
        this.overCapture = overCapture;
        chip = new Chip(c);
        chip.setOnClickListener(v -> toggle());
        chipParams = params(dp(44), dp(44));
        panelParams = params(dp(320), dp(360));
        HistoryHub.watch(this);
        sessionChanged(HistoryHub.session());
    }

    private int dp(float v) { return Glass.dp(context, v); }

    private static WindowManager.LayoutParams params(int w, int h) {
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return p;
    }

    // ---- session ----------------------------------------------------------------------------------------------

    @Override public void sessionChanged(SubtitleSession s) {
        if (session == s) return;
        if (session != null) session.removeListener(this);
        session = s;
        if (session != null) session.addListener(this);
        chip.refresh();
    }

    @Override public void changed(SubtitleEvent e) { chip.post(chip::refresh); }

    @Override public void cleared() { chip.post(chip::refresh); }

    @Override public void live(SubtitleEvent current) { }

    // ---- placement --------------------------------------------------------------------------------------------

    /** Shows or hides the clock button (history on/off). */
    public void setChipVisible(boolean on) {
        if (on == chipShown) return;
        chipShown = on;
        try {
            if (on) {
                windows.addView(chip, chipParams);
                placeChip();
            } else {
                windows.removeView(chip);
            }
        } catch (RuntimeException e) {
            chipShown = false;
        }
    }

    /** The subtitle box moved (display pixels), or null when it is hidden. */
    public void follow(Box box) {
        subtitle = box;
        placeChip();
        if (panelShown) placePanel();
    }

    private void placeChip() {
        if (!chipShown) return;
        Box safe = area.safe();
        if (safe == null) return;
        int s = dp(44), gap = dp(6);
        Box want;
        if (subtitle != null) {
            // Just above the subtitle's end corner; below it when there is no room above.
            int top = subtitle.top - s - gap >= safe.top ? subtitle.top - s - gap : subtitle.bottom + gap;
            want = new Box(subtitle.right - s, top, subtitle.right, top + s);
        } else {
            want = new Box(safe.right - s, safe.centerY() - s / 2, safe.right, safe.centerY() + s / 2);
        }
        Box b = OverlayLayoutResolver.clamp(want, s, s, safe);
        chipParams.x = b.left;
        chipParams.y = b.top;
        try {
            windows.updateViewLayout(chip, chipParams);
        } catch (RuntimeException ignored) {
            // window gone
        }
    }

    // ---- panel ------------------------------------------------------------------------------------------------

    public boolean panelShown() { return panelShown; }

    public void toggle() {
        if (panelShown) closePanel();
        else openPanel();
    }

    @SuppressLint("ClickableViewAccessibility")
    public void openPanel() {
        if (panelShown) return;
        if (panel == null) {
            panel = new FrameLayout(context);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Glass.PANEL);
            bg.setCornerRadius(dp(20));
            bg.setStroke(Math.max(1, dp(0.8f)), Glass.LINE);
            panel.setBackground(bg);
            panel.setElevation(dp(8));
            panel.setClipToOutline(true);
            list = new HistoryListView(context, this::closePanel, true);
            panel.addView(list, new FrameLayout.LayoutParams(-1, -1));
        }
        panelShown = true;
        try {
            windows.addView(panel, panelParams);
        } catch (RuntimeException e) {
            panelShown = false;
            return;
        }
        placePanel();
        MotionSpec m = Motion.spec(context);
        long ms = m.duration(MotionSpec.STATE);
        if (ms > 0) {
            panel.setAlpha(0f);
            panel.setTranslationY(dp(8) * m.amplitude());
            panel.animate().alpha(1f).translationY(0f).setDuration(ms).setInterpolator(Motion.EASE).start();
        }
        if (session != null) session.markSeen();
        chip.refresh();
    }

    public void closePanel() {
        if (!panelShown) return;
        panelShown = false;
        View p = panel;
        MotionSpec m = Motion.spec(context);
        long ms = m.duration(MotionSpec.MICRO);
        Runnable remove = () -> {
            try {
                windows.removeView(p);
            } catch (RuntimeException ignored) {
                // already gone
            }
        };
        if (ms > 0) p.animate().alpha(0f).setDuration(ms).withEndAction(remove).start();
        else remove.run();
        chip.refresh();
    }

    /** Beside the video: picks a corner that avoids the subtitle and the areas OCR reads, inside the safe area. */
    private void placePanel() {
        Box safe = area.safe();
        if (safe == null || panel == null) return;
        boolean land = safe.width() > safe.height();
        int w = Math.min(dp(360), Math.round(safe.width() * (land ? 0.42f : 0.92f)));
        int h = Math.min(dp(440), Math.round(safe.height() * (land ? 0.86f : 0.5f)));
        w = Math.max(Math.min(dp(220), safe.width()), w);
        h = Math.max(Math.min(dp(200), safe.height()), h);
        Box[] options = {
                new Box(safe.right - w, safe.top, safe.right, safe.top + h),
                new Box(safe.left, safe.top, safe.left + w, safe.top + h),
                new Box(safe.right - w, safe.bottom - h, safe.right, safe.bottom),
                new Box(safe.left, safe.bottom - h, safe.left + w, safe.bottom)};
        Box pick = null, fallback = null;
        for (Box o : options) {
            Box b = OverlayLayoutResolver.clamp(o, w, h, safe);
            boolean hitsSubtitle = subtitle != null && b.intersects(subtitle);
            if (!hitsSubtitle && fallback == null) fallback = b;
            if (!hitsSubtitle && !overCapture.test(b)) {
                pick = b;
                break;
            }
        }
        if (pick == null) pick = fallback != null ? fallback : OverlayLayoutResolver.clamp(options[0], w, h, safe);
        list.setHideSource(overCapture.test(pick));
        panelParams.x = pick.left;
        panelParams.y = pick.top;
        panelParams.width = pick.width();
        panelParams.height = pick.height();
        try {
            windows.updateViewLayout(panel, panelParams);
        } catch (RuntimeException ignored) {
            // window gone
        }
    }

    public void relayout() {
        placeChip();
        if (panelShown) placePanel();
    }

    public void close() {
        HistoryHub.unwatch(this);
        if (session != null) session.removeListener(this);
        session = null;
        if (panelShown) {
            panelShown = false;
            try {
                windows.removeView(panel);
            } catch (RuntimeException ignored) {
                // gone
            }
        }
        setChipVisible(false);
    }

    /** Round clock button with a small count of lines still waiting or newly translated late. */
    private final class Chip extends FrameLayout {
        private final IconView icon;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), badge = new Paint(Paint.ANTI_ALIAS_FLAG),
                ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String count = "";

        Chip(Context c) {
            super(c);
            setWillNotDraw(false);
            icon = new IconView(c, IconView.CLOCK);
            int p = Glass.dp(c, 11);
            icon.setPadding(p, p, p, p);
            addView(icon, new FrameLayout.LayoutParams(-1, -1));
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setFakeBoldText(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setClickable(true);
            Motion.touchable(this);
        }

        void refresh() {
            int waiting = 0, late = 0;
            if (session != null) {
                for (SubtitleEvent e : session.events()) if (!e.status().terminal()) waiting++;
                late = panelShown ? 0 : session.unseenLate();
            }
            int n = waiting > 0 ? waiting : late;
            count = n <= 0 ? "" : n > 99 ? "99+" : String.valueOf(n);
            setContentDescription("ประวัติซับ" + (waiting > 0 ? " รอแปล " + waiting : late > 0 ? " แปลย้อนหลังใหม่ " + late : "")
                    + (panelShown ? " แตะเพื่อปิด" : " แตะเพื่อเปิด"));
            setSelected(panelShown);
            icon.setTint(panelShown ? Glass.ON_ACCENT : Glass.TEXT);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            fill.setColor(panelShown ? Glass.ACCENT : Glass.PANEL);
            fill.setAlpha(panelShown ? 255 : 235);
            c.drawCircle(w / 2, h / 2, Math.min(w, h) / 2 - d, fill);
        }

        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (count.isEmpty()) return;
            float w = getWidth(), d = getResources().getDisplayMetrics().density, r = 8 * d;
            badge.setColor(Glass.ACCENT_INK);
            c.drawCircle(w - r, r, r, badge);
            ink.setColor(Glass.ON_ACCENT);
            ink.setTextSize(count.length() > 2 ? 7 * d : 9.5f * d);
            c.drawText(count, w - r, r + 3.2f * d, ink);
        }
    }
}
