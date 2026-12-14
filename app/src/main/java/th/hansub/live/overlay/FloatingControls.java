package th.hansub.live.overlay;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import th.hansub.live.Glass;
import th.hansub.live.IconView;
import th.hansub.live.LogoView;
import th.hansub.live.session.LiveMode;
import th.hansub.live.session.SessionState;
import th.hansub.live.tracking.Box;

/**
 * The small floating bar of a screen session: HanSub mark, languages and state, then pause/resume, view
 * (translation, both languages, original) and stop. Tapping the mark opens a second row with mode, languages,
 * read-again and a "shrink" button that leaves only the mark. The bar can be dragged; its place is kept as a
 * share of the screen for each orientation and never ends up under the navigation bar.
 * The stop button always stops the session; shrinking is a separate button.
 */
public final class FloatingControls {
    public interface Actions {
        void pauseOrResume();
        void refresh();
        void cycleView();
        void stop();
        void mode(LiveMode mode);
        void cycleSource();
        void cycleTarget();
        void swap();
        /** Opens the Overlay Studio over the current app. */
        void customize();
    }

    private final Context context;
    private final Actions actions;
    private final SharedPreferences prefs;
    private final InlineOverlay layer;
    private th.hansub.live.studio.OverlayProfile profile = th.hansub.live.studio.OverlayProfile.defaults(th.hansub.live.studio.OverlayTarget.CONTROLS);
    private android.animation.ValueAnimator settle;
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout root, bar, more;
    private TextView langs, state;
    private IconView pause, eye;
    private final TextView[] modes = new TextView[LiveMode.values().length];
    private TextView source, target;
    private View logo;
    private boolean expanded, shrunk;

    public FloatingControls(Context context, Actions actions, InlineOverlay layer) {
        this.context = context;
        this.actions = actions;
        this.layer = layer;
        prefs = context.getSharedPreferences("hansub", Context.MODE_PRIVATE);
    }

    /** Place and snapping come from the "controls" profile of the Overlay Studio. */
    public void setProfile(th.hansub.live.studio.OverlayProfile p) {
        profile = p;
        if (root != null && !dragging) {
            placeFromPrefs();
            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
        }
    }

    private boolean dragging;

    private int dp(float v) { return Glass.dp(context, v); }

    public boolean open() {
        if (root != null) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        windows = context.getSystemService(WindowManager.class);
        if (windows == null) return false;
        build();
        params = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("HanSub controls");
        placeFromPrefs();
        try {
            windows.addView(root, params);
            return true;
        } catch (RuntimeException e) {
            root = null;
            return false;
        }
    }

    private GradientDrawable card(int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Glass.alpha(Glass.PANEL, 0xf4));
        g.setCornerRadius(dp(radius));
        g.setStroke(Math.max(1, dp(1)), Glass.LINE);
        return g;
    }

    private void build() {
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(card(24));
        root.setElevation(dp(6));
        root.setPadding(dp(6), dp(4), dp(4), dp(4));

        bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout handle = new LinearLayout(context);
        handle.setGravity(Gravity.CENTER_VERTICAL);
        handle.setMinimumHeight(dp(48));
        handle.setPadding(dp(4), 0, dp(6), 0);
        LogoView mark = new LogoView(context);
        logo = mark;
        handle.addView(mark, new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        langs = Glass.text(context, "", 13, Glass.TEXT, true);
        state = Glass.text(context, "", 11, Glass.TEXT2, false);
        labels.addView(langs);
        labels.addView(state);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(8);
        handle.addView(labels, lp);
        handle.setContentDescription("แถบควบคุม HanSub ลากเพื่อย้าย แตะเพื่อดูตัวเลือก");
        dragAndTap(handle);
        bar.addView(handle);
        pause = button(IconView.PAUSE, "พักการแปล", v -> actions.pauseOrResume());
        eye = button(IconView.EYE, "สลับคำแปล สองภาษา และต้นฉบับ", v -> actions.cycleView());
        IconView stop = button(IconView.CLOSE, "หยุดแปลและปิดแถบนี้", v -> actions.stop());
        stop.setTint(Glass.WARN);
        bar.addView(slot(pause));
        bar.addView(slot(eye));
        bar.addView(slot(stop));
        root.addView(bar);

        more = new LinearLayout(context);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setPadding(dp(4), dp(2), dp(4), dp(6));
        LinearLayout modeRow = new LinearLayout(context);
        for (LiveMode m : LiveMode.values()) {
            TextView chip = chip(m.label);
            chip.setOnClickListener(v -> actions.mode(m));
            modes[m.ordinal()] = chip;
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, dp(40));
            cp.rightMargin = dp(6);
            modeRow.addView(chip, cp);
        }
        more.addView(modeRow);
        LinearLayout langRow = new LinearLayout(context);
        langRow.setGravity(Gravity.CENTER_VERTICAL);
        source = chip("");
        source.setOnClickListener(v -> actions.cycleSource());
        target = chip("");
        target.setOnClickListener(v -> actions.cycleTarget());
        IconView swap = button(IconView.SWAP, "สลับภาษาต้นทางและปลายทาง", v -> actions.swap());
        langRow.addView(source, new LinearLayout.LayoutParams(-2, dp(40)));
        langRow.addView(slot(swap));
        langRow.addView(target, new LinearLayout.LayoutParams(-2, dp(40)));
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(-2, -2);
        lrp.topMargin = dp(6);
        more.addView(langRow, lrp);
        LinearLayout tools = new LinearLayout(context);
        TextView again = chip("อ่านใหม่");
        again.setOnClickListener(v -> actions.refresh());
        TextView shrink = chip("ย่อ");
        shrink.setContentDescription("ย่อแถบเหลือปุ่มเดียว");
        shrink.setOnClickListener(v -> setShrunk(true));
        TextView studio = chip("ปรับแต่ง");
        studio.setContentDescription("เปิดหน้าปรับแต่งการแสดงผล");
        studio.setOnClickListener(v -> actions.customize());
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, dp(40));
        tp.rightMargin = dp(6);
        tools.addView(again, tp);
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(-2, dp(40));
        sp2.rightMargin = dp(6);
        tools.addView(studio, sp2);
        tools.addView(shrink, new LinearLayout.LayoutParams(-2, dp(40)));
        LinearLayout.LayoutParams ttp = new LinearLayout.LayoutParams(-2, -2);
        ttp.topMargin = dp(6);
        more.addView(tools, ttp);
        more.setVisibility(View.GONE);
        root.addView(more);
    }

    private IconView button(int kind, String description, View.OnClickListener l) {
        IconView v = new IconView(context, kind);
        v.setTint(Glass.TEXT);
        v.setWeight(2f);
        v.setContentDescription(description);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(l);
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    /** Every button gets a 48 dp touch target. */
    private View slot(IconView icon) {
        FrameLayout f = new FrameLayout(context);
        f.addView(icon, new FrameLayout.LayoutParams(dp(48), dp(48)));
        return f;
    }

    private TextView chip(String label) {
        TextView t = Glass.text(context, label, 13, Glass.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setMinWidth(dp(48));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Glass.FILL_STRONG);
        g.setCornerRadius(dp(20));
        t.setBackground(g);
        t.setClickable(true);
        return t;
    }

    private void styleChip(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? Glass.ACCENT : Glass.FILL_STRONG);
        g.setCornerRadius(dp(20));
        t.setBackground(g);
        t.setTextColor(on ? Glass.ON_ACCENT : Glass.TEXT);
        t.setTypeface(Typeface.create(on ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    }

    /** Shows the current session: languages, state, mode and view. */
    public void update(SessionState s, String sourceLabel, String targetLabel, LiveMode mode, int view) {
        if (root == null) return;
        langs.setText(sourceLabel + " เป็น " + targetLabel);
        state.setText(s.label());
        state.setTextColor(s == SessionState.RUNNING ? Glass.GOOD : s == SessionState.PAUSED ? Glass.TEXT2 : Glass.WARN);
        boolean paused = s == SessionState.PAUSED;
        pause.setKind(paused ? IconView.PLAY : IconView.PAUSE);
        pause.setContentDescription(paused ? "แปลต่อ" : "พักการแปล");
        eye.setTint(view == InlineOverlay.VIEW_TRANSLATED ? Glass.TEXT : Glass.ACCENT_INK);
        eye.setContentDescription(view == InlineOverlay.VIEW_TRANSLATED ? "แสดงคำแปล แตะเพื่อดูสองภาษา"
                : view == InlineOverlay.VIEW_BILINGUAL ? "แสดงสองภาษา แตะเพื่อดูต้นฉบับ" : "แสดงต้นฉบับ แตะเพื่อดูคำแปล");
        for (LiveMode m : LiveMode.values()) styleChip(modes[m.ordinal()], m == mode);
        source.setText("ต้นทาง " + sourceLabel);
        target.setText("ปลายทาง " + targetLabel);
        root.setContentDescription("HanSub " + s.label());
    }

    private void setShrunk(boolean on) {
        shrunk = on;
        expanded = false;
        if (root == null) return;
        more.setVisibility(View.GONE);
        for (int i = 1; i < bar.getChildCount(); i++) bar.getChildAt(i).setVisibility(on ? View.GONE : View.VISIBLE);
        View labels = ((LinearLayout) bar.getChildAt(0)).getChildAt(1);
        labels.setVisibility(on ? View.GONE : View.VISIBLE);
        clampAndSave(false);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void dragAndTap(View handle) {
        int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;
            boolean dragging;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = params.x;
                        startY = params.y;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > slop) {
                            dragging = true;
                            FloatingControls.this.dragging = true;
                            // Lifted while it follows the finger (Tasora's drag feel).
                            if (!th.hansub.live.Motion.reduced(context)) root.animate().scaleX(1.03f).scaleY(1.03f).setDuration(th.hansub.live.motion.MotionSpec.MICRO).start();
                        }
                        if (dragging && root != null) {
                            params.x = (int) (startX + dx);
                            params.y = (int) (startY + dy);
                            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        FloatingControls.this.dragging = false;
                        root.animate().scaleX(1f).scaleY(1f).setInterpolator(th.hansub.live.Motion.SPRING).setDuration(th.hansub.live.motion.MotionSpec.MORPH).start();
                        if (dragging) clampAndSave(true);
                        else if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                        return true;
                    default:
                        return true;
                }
            }
        });
        handle.setOnClickListener(v -> {
            if (shrunk) {
                setShrunk(false);
                return;
            }
            expanded = !expanded;
            if (expanded) {
                more.setVisibility(View.VISIBLE);
                // The row grows out of the handle that was tapped.
                if (springy()) {
                    more.setPivotX(0f);
                    more.setPivotY(0f);
                    more.setAlpha(0f);
                    more.setScaleX(0.9f);
                    more.setScaleY(0.6f);
                    more.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(th.hansub.live.Motion.SPRING)
                            .setDuration(th.hansub.live.Motion.spec(context).duration(th.hansub.live.motion.MotionSpec.MORPH)).start();
                }
            } else {
                more.setVisibility(View.GONE);
            }
            clampAndSave(false);
        });
    }

    /** The safe area on the display, from the translation layer's real metrics (or the display before it is laid out). */
    private th.hansub.live.tracking.Box safe() {
        th.hansub.live.geometry.ViewportMetrics m = layer == null ? null : layer.metrics();
        if (m == null) {
            int[] d = Viewports.displaySize(context);
            m = th.hansub.live.geometry.ViewportMetrics.fullScreen(d[0], d[1], 0, dp(28), 0, dp(48), context.getResources().getDisplayMetrics().density, 0);
        }
        th.hansub.live.geometry.OverlayGeometry g = profile.geometry(m.landscape());
        th.hansub.live.tracking.Box s = th.hansub.live.geometry.SafeBoundsResolver.resolve(m, m.dp(g.marginDp));
        return s == null ? new th.hansub.live.tracking.Box(0, 0, m.displayW, m.displayH) : s;
    }

    private boolean landscape() {
        int[] d = Viewports.displaySize(context);
        return d[0] > d[1];
    }

    private th.hansub.live.tracking.Box current() {
        int w = root == null || root.getWidth() == 0 ? dp(280) : root.getWidth();
        int h = root == null || root.getHeight() == 0 ? dp(56) : root.getHeight();
        return new th.hansub.live.tracking.Box(params.x, params.y, params.x + w, params.y + h);
    }

    private void placeFromPrefs() {
        th.hansub.live.tracking.Box s = safe();
        th.hansub.live.geometry.OverlayGeometry g = profile.geometry(landscape());
        th.hansub.live.tracking.Box size = current();
        th.hansub.live.tracking.Box b = th.hansub.live.geometry.OverlayLayoutResolver.place(
                g.withSize(Math.max(th.hansub.live.geometry.OverlayGeometry.MIN_WIDTH, size.width() / (float) Math.max(1, s.width())), 0f),
                s, size.height(), size.width(), size.height());
        params.x = b.left;
        params.y = b.top;
    }

    private void clamp() {
        th.hansub.live.tracking.Box s = safe(), c = current();
        th.hansub.live.tracking.Box b = th.hansub.live.geometry.OverlayLayoutResolver.clamp(c, c.width(), c.height(), s);
        params.x = b.left;
        params.y = b.top;
    }

    private void clampAndSave(boolean save) {
        if (root == null) return;
        root.post(() -> {
            if (root == null) return;
            th.hansub.live.tracking.Box s = safe(), c = current();
            th.hansub.live.tracking.Box b = th.hansub.live.geometry.OverlayLayoutResolver.clamp(c, c.width(), c.height(), s);
            boolean landNow = landscape();
            th.hansub.live.geometry.OverlayGeometry g = profile.geometry(landNow);
            if (save && g.snap) b = th.hansub.live.geometry.OverlayLayoutResolver.snap(b, s, dp(24));
            glideTo(b.left, b.top);
            if (save) {
                profile = profile.withGeometry(landNow, th.hansub.live.geometry.OverlayLayoutResolver.capture(g, b, s, false));
                th.hansub.live.studio.OverlayProfiles.save(context, profile);
            }
        });
    }

    /** Spring and morph for the bar: off with motion Off, or when the person turned "floating bar spring" off. */
    private boolean springy() {
        return !th.hansub.live.Motion.spec(context).off()
                && context.getSharedPreferences("hansub", Context.MODE_PRIVATE).getBoolean(th.hansub.live.studio.OverlayProfiles.MOTION_BUBBLES, true);
    }

    /** Moves the bar to (x, y) with a short spring (or at once when motion is off). */
    private void glideTo(int x, int y) {
        if (settle != null) settle.cancel();
        th.hansub.live.motion.MotionSpec spec = th.hansub.live.Motion.spec(context);
        int fx = params.x, fy = params.y;
        if (!springy() || (fx == x && fy == y)) {
            params.x = x;
            params.y = y;
            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
            return;
        }
        long ms = spec.duration(th.hansub.live.motion.MotionSpec.MORPH);
        settle = android.animation.ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(ms);
        settle.setInterpolator(null);
        settle.addUpdateListener(a -> {
            if (root == null) return;
            float k = a.getAnimatedFraction() >= 1f ? 1f
                    : th.hansub.live.motion.MotionSpec.spring(a.getAnimatedFraction() * ms / 1000f, th.hansub.live.motion.MotionSpec.SNAP_ZETA, th.hansub.live.motion.MotionSpec.SNAP_W);
            params.x = Math.round(fx + (x - fx) * k);
            params.y = Math.round(fy + (y - fy) * k);
            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
        });
        settle.start();
    }

    /** Called after rotation: puts the bar back at the place saved for the new orientation, inside the new safe area. */
    public void onRotated() {
        if (root == null) return;
        placeFromPrefs();
        clamp();
        try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
    }

    /** Where the bar is on the display, so its pixels can be left out of change detection and OCR. */
    public Box bounds() {
        if (root == null || root.getWidth() == 0) return null;
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        return new Box(at[0], at[1], at[0] + root.getWidth(), at[1] + root.getHeight());
    }

    public void close() {
        if (settle != null) settle.cancel();
        if (root != null && windows != null) {
            try { windows.removeView(root); } catch (RuntimeException ignored) { }
        }
        root = null;
        logo = null;
    }
}
