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
    }

    private final Context context;
    private final Actions actions;
    private final SharedPreferences prefs;
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout root, bar, more;
    private TextView langs, state;
    private IconView pause, eye;
    private final TextView[] modes = new TextView[LiveMode.values().length];
    private TextView source, target;
    private View logo;
    private boolean expanded, shrunk;

    public FloatingControls(Context context, Actions actions) {
        this.context = context;
        this.actions = actions;
        prefs = context.getSharedPreferences("hansub", Context.MODE_PRIVATE);
    }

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
        TextView shrink = chip("ย่อเหลือปุ่มเดียว");
        shrink.setOnClickListener(v -> setShrunk(true));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, dp(40));
        tp.rightMargin = dp(6);
        tools.addView(again, tp);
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
                        if (!dragging && Math.hypot(dx, dy) > slop) dragging = true;
                        if (dragging && root != null) {
                            params.x = (int) (startX + dx);
                            params.y = (int) (startY + dy);
                            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragging) clampAndSave(true);
                        else v.performClick();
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
            more.setVisibility(expanded ? View.VISIBLE : View.GONE);
            clampAndSave(false);
        });
    }

    private int[] screen() {
        WindowManager wm = windows;
        if (Build.VERSION.SDK_INT >= 30 && wm != null) {
            Rect b = wm.getCurrentWindowMetrics().getBounds();
            return new int[]{b.width(), b.height()};
        }
        android.util.DisplayMetrics m = context.getResources().getDisplayMetrics();
        return new int[]{m.widthPixels, m.heightPixels};
    }

    private String key() {
        int[] s = screen();
        return s[0] > s[1] ? "toolbar_land" : "toolbar_port";
    }

    private void placeFromPrefs() {
        int[] s = screen();
        String saved = prefs.getString(key(), null);
        float fx = 0.5f, fy = s[0] > s[1] ? 0.05f : 0.08f;
        if (saved != null) {
            String[] p = saved.split(",");
            try {
                fx = Float.parseFloat(p[0]);
                fy = Float.parseFloat(p[1]);
            } catch (RuntimeException ignored) {
                // keep the default place
            }
        }
        params.x = (int) (fx * s[0]) - dp(140);
        params.y = (int) (fy * s[1]);
        clamp(s);
    }

    private void clamp(int[] s) {
        int w = root == null || root.getWidth() == 0 ? dp(280) : root.getWidth();
        int h = root == null || root.getHeight() == 0 ? dp(56) : root.getHeight();
        // Keep clear of the status bar and of the navigation bar or gesture area at the bottom.
        int top = dp(28), bottom = dp(56);
        params.x = Math.max(0, Math.min(params.x, s[0] - w));
        params.y = Math.max(top, Math.min(params.y, s[1] - h - bottom));
    }

    private void clampAndSave(boolean save) {
        if (root == null) return;
        root.post(() -> {
            if (root == null) return;
            int[] s = screen();
            clamp(s);
            try { windows.updateViewLayout(root, params); } catch (RuntimeException ignored) { }
            if (save) {
                float fx = (params.x + root.getWidth() / 2f) / s[0], fy = params.y / (float) s[1];
                prefs.edit().putString(key(), fx + "," + fy).apply();
            }
        });
    }

    /** Called after rotation: puts the bar back at the place saved for the new orientation. */
    public void onRotated() {
        if (root == null) return;
        placeFromPrefs();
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
        if (root != null && windows != null) {
            try { windows.removeView(root); } catch (RuntimeException ignored) { }
        }
        root = null;
        logo = null;
    }
}
