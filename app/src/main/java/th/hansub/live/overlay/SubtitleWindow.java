package th.hansub.live.overlay;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;

import th.hansub.live.Glass;
import th.hansub.live.geometry.OverlayGeometry;
import th.hansub.live.geometry.OverlayLayoutResolver;
import th.hansub.live.geometry.SafeBoundsResolver;
import th.hansub.live.geometry.ViewportMetrics;
import th.hansub.live.motion.MotionSpec;
import th.hansub.live.studio.OverlayProfile;
import th.hansub.live.studio.OverlayProfiles;
import th.hansub.live.studio.OverlayTarget;
import th.hansub.live.studio.StyleKeys;
import th.hansub.live.tracking.Box;

/**
 * A floating subtitle box (screen subtitles or audio subtitles). Its place and size come from the profile's
 * normalised geometry, resolved against the real safe area reported by {@link ViewportProbe}, so it can never end
 * up outside the screen or under the bars, in any orientation. Window x/y are display pixels (gravity top-left).
 * <p>
 * Normal mode: drag to move (unless locked), tap to read overflowing text, long-press to edit. When locked or set to
 * touch-through the window takes no touches and its alpha stays within Android's obscuring limit, so taps reach the
 * app below. Edit mode: frame and eight handles; drag inside to move, drag a handle to resize, pinch to change
 * width; Done saves, Cancel restores, Undo steps back, Reset returns to the default place. Everything is clamped
 * after each move. Profiles changed in the Studio apply at once.
 */
public final class SubtitleWindow {
    private final Context context;
    private final OverlayTarget target;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ViewportProbe probe;
    private final SubtitleCard card;
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private LinearLayout bar;
    private WindowManager.LayoutParams barParams;
    private OverlayProfile profile;
    private ViewportMetrics metrics;
    private Box box, safe, editStart;
    private boolean open, editing, layoutPosted, landscape, gesture;
    private OverlayProfile editProfile;
    private final ArrayDeque<Box> undo = new ArrayDeque<>();
    private final Runnable layoutNow = () -> {
        layoutPosted = false;
        doLayout();
    };
    private final Runnable holdHide = () -> setHidden(true);
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (p, key) -> {
        if (key != null && key.equals("profile:" + targetName())) reload();
    };
    private ValueAnimator settle;

    public SubtitleWindow(Context context, OverlayTarget target) {
        this.context = context;
        this.target = target;
        probe = new ViewportProbe(context);
        card = new SubtitleCard(context);
        card.setAccent(Glass.ACCENT);
    }

    private String targetName() { return target.name(); }

    private int dp(float v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }

    public SubtitleCard card() { return card; }

    public boolean isOpen() { return open; }

    public boolean open() {
        if (open) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        windows = context.getSystemService(WindowManager.class);
        if (windows == null) return false;
        profile = OverlayProfiles.load(context, target);
        applyStyle();
        params = new WindowManager.LayoutParams(dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("HanSub subtitles");
        if (Build.VERSION.SDK_INT >= 30) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if (Build.VERSION.SDK_INT >= 28) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        applyTouchMode();
        attachTouch();
        try {
            windows.addView(card, params);
        } catch (RuntimeException e) {
            return false;
        }
        open = true;
        probe.open();
        probe.listen(m -> {
            metrics = m;
            requestLayout();
        });
        OverlayProfiles.prefs(context).registerOnSharedPreferenceChangeListener(prefsListener);
        requestLayout();
        MotionSpec spec = th.hansub.live.Motion.spec(context);
        if (!spec.off()) {
            card.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(spec.duration(MotionSpec.MORPH))
                    .setInterpolator(th.hansub.live.Motion.SPRING).start();
        }
        return true;
    }

    private void reload() {
        profile = OverlayProfiles.load(context, target);
        applyStyle();
        applyTouchMode();
        requestLayout();
    }

    private void applyStyle() {
        card.setStyle(profile.style);
        card.setMinimized(profile.style.flag(StyleKeys.MINIMIZED));
        MotionSpec spec = th.hansub.live.Motion.spec(context);
        boolean transitions = context.getSharedPreferences("hansub", Context.MODE_PRIVATE).getBoolean(OverlayProfiles.MOTION_SUBTITLE, true);
        card.setTransitionMs(transitions ? spec.duration(MotionSpec.STATE) : 0);
    }

    private boolean passThrough() {
        return !editing && (profile.style.flag(StyleKeys.LOCKED) || profile.style.flag(StyleKeys.TOUCH_THROUGH));
    }

    private void applyTouchMode() {
        if (params == null) return;
        boolean through = passThrough();
        if (through) {
            params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            // Touches that pass through an overlay are blocked by Android 12+ unless it is translucent enough.
            params.alpha = InlineOverlay.passThroughAlpha(context);
        } else {
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            params.alpha = 1f;
        }
        card.setTouchHint(!through);
        if (open) {
            try {
                windows.updateViewLayout(card, params);
            } catch (RuntimeException ignored) {
                // window gone
            }
        }
    }

    // ---- text -------------------------------------------------------------------------------------------------

    public void show(CharSequence source, CharSequence translated) {
        card.setTexts(source, translated);
        afterText();
    }

    /**
     * The live line with optional earlier lines above it. {@code pending} marks the translation slot as a status
     * note for a line still translating, so an old translation is never shown as if it belonged to the new line.
     */
    public void show(CharSequence source, CharSequence translated, boolean pending, java.util.List<? extends CharSequence> earlierLines) {
        card.setEarlier(earlierLines);
        card.setPendingNote(pending);
        show(source, translated);
    }

    public void setStats(CharSequence s) {
        card.setStats(s);
        requestLayout();
    }

    private void afterText() {
        main.removeCallbacks(holdHide);
        boolean empty = card.isEmpty();
        setHidden(empty && profile.style.flag(StyleKeys.HIDE_EMPTY) && !editing);
        int hold = Math.round(profile.style.num(StyleKeys.HOLD));
        if (!empty && hold > 0 && !editing) main.postDelayed(holdHide, hold);
        requestLayout();
    }

    private void setHidden(boolean hidden) {
        card.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    /** Coalesces layout requests to one per frame. */
    public void requestLayout() {
        if (!open || layoutPosted) return;
        layoutPosted = true;
        card.postOnAnimation(layoutNow);
    }

    private ViewportMetrics currentMetrics() {
        if (metrics != null) return metrics;
        int[] d = Viewports.displaySize(context);
        int status = dp(28), nav = dp(48);
        return ViewportMetrics.fullScreen(d[0], d[1], 0, d[0] > d[1] ? 0 : status, d[0] > d[1] ? nav : 0, d[0] > d[1] ? 0 : nav,
                context.getResources().getDisplayMetrics().density, 0);
    }

    private int minW() { return profile.style.flag(StyleKeys.MINIMIZED) ? dp(56) : dp(140); }

    private int minH() { return dp(40); }

    private void doLayout() {
        if (!open) return;
        // A settle animation owns the box until it ends; it asks for a layout then.
        if (settle != null && settle.isRunning()) return;
        ViewportMetrics m = currentMetrics();
        landscape = m.landscape();
        OverlayGeometry g = profile.geometry(landscape);
        safe = SafeBoundsResolver.resolve(m, m.dp(g.marginDp));
        if (safe == null) {
            setHidden(true);
            return;
        }
        Box next;
        if (editing && box != null) {
            next = OverlayLayoutResolver.clamp(box, minW(), minH(), safe);
        } else if (gesture && box != null) {
            // Under the finger: keep the place, only follow the new text height.
            card.setMaxHeight(safe.height());
            int content = Math.min(card.measureFor(box.width()), safe.height());
            next = OverlayLayoutResolver.clamp(new Box(box.left, box.top, box.right, box.top + content), minW(), minH(), safe);
        } else {
            int w = profile.style.flag(StyleKeys.MINIMIZED) ? dp(56) : Math.max(minW(), Math.round(g.width * safe.width()));
            card.setMaxHeight(g.autoHeight() ? Math.max(minH(), safe.height()) : Math.max(minH(), Math.round(g.height * safe.height())));
            int most = Math.min(w, safe.width());
            // The box hugs its text: as wide as the longest line needs, never wider than the saved width.
            int fit = profile.style.flag(StyleKeys.MINIMIZED) || !g.autoHeight() ? most : Math.max(Math.min(most, dp(150)), card.contentWidth(most));
            int content = Math.min(card.measureFor(fit), safe.height());
            next = OverlayLayoutResolver.place(g, safe, fit, content, minW(), minH());
        }
        apply(next);
    }

    private void apply(Box b) {
        box = b;
        params.x = b.left;
        params.y = b.top;
        params.width = b.width();
        params.height = b.height();
        card.setMaxHeight(b.height());
        try {
            windows.updateViewLayout(card, params);
        } catch (RuntimeException ignored) {
            // window gone
        }
        if (editing) placeBar();
        if (placed != null) placed.accept(b);
    }

    private java.util.function.Consumer<Box> placed;

    /** Called with the box (display pixels) every time the window is placed, so a companion button can follow. */
    public void onPlaced(java.util.function.Consumer<Box> l) { placed = l; }

    /** The safe area the window is placed in, or null before the first layout. */
    public Box safeArea() {
        ViewportMetrics m = currentMetrics();
        return SafeBoundsResolver.resolve(m, m.dp(profile.geometry(m.landscape()).marginDp));
    }

    /** Where the box is on the display (for keeping screen OCR from reading HanSub's own subtitles). */
    public Box bounds() { return open && box != null && card.getVisibility() == View.VISIBLE ? box : null; }

    // ---- touch ------------------------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private void attachTouch() {
        int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        card.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY, startDist;
            Box start;
            int handle = -1;
            boolean dragging, pinching, longPressed;
            final Runnable longPress = () -> {
                longPressed = true;
                card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                startEdit();
            };

            @Override public boolean onTouch(View v, MotionEvent e) {
                if (box == null || safe == null) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        start = box;
                        gesture = true;
                        dragging = pinching = longPressed = false;
                        handle = editing ? hit(e.getX(), e.getY()) : -1;
                        card.setActiveHandle(handle);
                        if (!editing) main.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                        else pushUndo();
                        if (!editing && !th.hansub.live.Motion.spec(context).off()) card.animate().scaleX(1.02f).scaleY(1.02f).setDuration(MotionSpec.MICRO).start();
                        return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (editing && e.getPointerCount() == 2) {
                            pinching = true;
                            startDist = spread(e);
                            start = box;
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > slop) {
                            dragging = true;
                            main.removeCallbacks(longPress);
                        }
                        if (!dragging && !pinching) return true;
                        if (pinching && e.getPointerCount() >= 2) {
                            float k = spread(e) / Math.max(1f, startDist);
                            int w = Math.round(start.width() * k);
                            int cx = start.centerX();
                            move(new Box(cx - w / 2, start.top, cx - w / 2 + w, start.bottom), false);
                        } else if (editing && handle >= 0) {
                            move(resize(start, handle, Math.round(dx), Math.round(dy)), false);
                        } else if (editing || !profile.style.flag(StyleKeys.LOCKED)) {
                            move(start.offset(Math.round(dx), Math.round(dy)), false);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        main.removeCallbacks(longPress);
                        gesture = false;
                        card.setActiveHandle(-1);
                        if (!editing) card.animate().scaleX(1f).scaleY(1f).setDuration(MotionSpec.STATE).setInterpolator(th.hansub.live.Motion.SPRING).start();
                        if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                            if (!editing && start != null) apply(start);
                            return true;
                        }
                        if (dragging || pinching) {
                            Box end = profile.geometry(landscape).snap ? OverlayLayoutResolver.snap(box, safe, dp(16)) : box;
                            animateTo(end);
                            if (!editing) commit(end);
                        } else if (!longPressed && !editing && profile.style.flag(StyleKeys.MINIMIZED)) {
                            // Tapping the small pill brings the subtitles back.
                            profile = profile.withStyle(profile.style.with(StyleKeys.MINIMIZED, false));
                            OverlayProfiles.save(context, profile);
                            applyStyle();
                            requestLayout();
                        } else if (!longPressed && !editing && card.overflowing()) {
                            card.toggleExpanded();
                            requestLayout();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private static float spread(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    /** Which handle is under (x, y) in the card's own pixels, or -1 (then the whole box moves). */
    private int hit(float x, float y) {
        float[][] h = card.handles(card.getWidth(), card.getHeight());
        float reach = dp(26);
        int best = -1;
        double bestD = reach;
        for (int i = 0; i < h.length; i++) {
            double d = Math.hypot(x - h[i][0], y - h[i][1]);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static Box resize(Box s, int handle, int dx, int dy) {
        int l = s.left, t = s.top, r = s.right, b = s.bottom;
        switch (handle) {
            case 0: l += dx; t += dy; break;
            case 1: r += dx; t += dy; break;
            case 2: r += dx; b += dy; break;
            case 3: l += dx; b += dy; break;
            case 4: l += dx; break;
            case 5: t += dy; break;
            case 6: r += dx; break;
            default: b += dy; break;
        }
        return new Box(l, t, r, b);
    }

    private void move(Box wanted, boolean animate) {
        Box b = OverlayLayoutResolver.clamp(wanted, minW(), minH(), safe);
        if (animate) animateTo(b);
        else apply(b);
    }

    private void animateTo(Box to) {
        if (settle != null) settle.cancel();
        MotionSpec spec = th.hansub.live.Motion.spec(context);
        Box from = box;
        if (spec.off() || from == null || from.equals(to)) {
            apply(to);
            return;
        }
        settle = ValueAnimator.ofFloat(0f, 1f);
        settle.setDuration(spec.duration(MotionSpec.MORPH));
        settle.setInterpolator(null);
        settle.addUpdateListener(a -> {
            float t = a.getAnimatedFraction() * spec.duration(MotionSpec.MORPH) / 1000f;
            float k = MotionSpec.spring(t, MotionSpec.SNAP_ZETA, MotionSpec.SNAP_W);
            if (a.getAnimatedFraction() >= 1f) k = 1f;
            apply(new Box(lerp(from.left, to.left, k), lerp(from.top, to.top, k), lerp(from.right, to.right, k), lerp(from.bottom, to.bottom, k)));
        });
        settle.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!editing) requestLayout();
            }
        });
        settle.start();
    }

    private static int lerp(int a, int b, float k) { return Math.round(a + (b - a) * k); }

    /** Saves the box as normalised geometry for the current orientation (once, at the end of a gesture). */
    private void commit(Box b) {
        if (safe == null || b == null) return;
        OverlayGeometry g = profile.geometry(landscape);
        boolean fixed = !g.autoHeight() || (editing && editStart != null && b.height() != editStart.height());
        profile = profile.withGeometry(landscape, OverlayLayoutResolver.capture(g, b, safe, fixed));
        OverlayProfiles.save(context, profile);
    }

    // ---- edit mode --------------------------------------------------------------------------------------------

    private void pushUndo() {
        if (box == null) return;
        if (undo.isEmpty() || !undo.peek().equals(box)) undo.push(box);
        while (undo.size() > 20) undo.removeLast();
    }

    public boolean editing() { return editing; }

    public void startEdit() {
        if (!open || editing) return;
        editing = true;
        editStart = box;
        editProfile = profile;
        if (safe != null) {
            // Edit the saved box at its full width, not the narrower one the text is hugging right now.
            OverlayGeometry g = profile.geometry(landscape);
            int most = Math.min(Math.max(minW(), Math.round(g.width * safe.width())), safe.width());
            int content = Math.min(card.measureFor(most), safe.height());
            apply(OverlayLayoutResolver.place(g, safe, content, minW(), minH()));
        }
        undo.clear();
        main.removeCallbacks(holdHide);
        setHidden(false);
        if (card.isEmpty()) card.setTexts("你终于来了", "ตัวอย่างซับ ลากเพื่อย้าย ลากจุดเพื่อปรับขนาด");
        card.setEditing(true);
        applyTouchMode();
        openBar();
        th.hansub.live.Motion.tickView(card);
    }

    private void endEdit(boolean save) {
        if (!editing) return;
        if (settle != null) settle.cancel();
        if (save && box != null) {
            commit(box);
        } else if (editProfile != null) {
            // Cancel puts back everything changed while editing: place, size and text size.
            profile = editProfile;
            OverlayProfiles.save(context, profile);
            applyStyle();
            if (editStart != null) apply(editStart);
        }
        editing = false;
        card.setEditing(false);
        closeBar();
        applyTouchMode();
        requestLayout();
        afterText();
    }

    private TextView barButton(String label, String description, View.OnClickListener l) {
        TextView t = Glass.text(context, label, 14, Glass.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(48));
        t.setMinHeight(dp(48));
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setContentDescription(description);
        t.setOnClickListener(l);
        return t;
    }

    private void openBar() {
        bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Glass.alpha(Glass.PANEL, 0xf6));
        g.setCornerRadius(dp(24));
        g.setStroke(Math.max(1, dp(1)), Glass.LINE);
        bar.setBackground(g);
        bar.setElevation(dp(6));
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.addView(barButton("ย้อน", "ย้อนการแก้ล่าสุด", v -> {
            if (!undo.isEmpty()) apply(OverlayLayoutResolver.clamp(undo.pop(), minW(), minH(), safe));
        }));
        bar.addView(barButton("A-", "ตัวอักษรเล็กลง", v -> textSize(-1)));
        bar.addView(barButton("A+", "ตัวอักษรใหญ่ขึ้น", v -> textSize(1)));
        bar.addView(barButton("ค่าเดิม", "กลับไปตำแหน่งเริ่มต้น", v -> {
            pushUndo();
            OverlayGeometry d = target.defaultGeometry(landscape);
            profile = profile.withGeometry(landscape, d);
            int content = Math.min(card.measureFor(Math.round(d.width * safe.width())), safe.height());
            animateTo(OverlayLayoutResolver.place(d, safe, content, minW(), minH()));
        }));
        bar.addView(barButton("ยกเลิก", "ยกเลิกการแก้", v -> endEdit(false)));
        TextView done = barButton("เสร็จ", "บันทึกตำแหน่งและขนาด", v -> endEdit(true));
        done.setTextColor(Glass.ACCENT_INK);
        bar.addView(done);
        barParams = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, dp(52),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        barParams.gravity = Gravity.TOP | Gravity.START;
        barParams.setTitle("HanSub subtitle editor");
        try {
            windows.addView(bar, barParams);
        } catch (RuntimeException e) {
            bar = null;
            return;
        }
        bar.post(this::placeBar);
    }

    private void textSize(int delta) {
        float now = profile.style.num(StyleKeys.TEXT_SP);
        profile = profile.withStyle(profile.style.with(StyleKeys.TEXT_SP, now + delta)
                .with(StyleKeys.SOURCE_SP, profile.style.num(StyleKeys.SOURCE_SP) + delta * 0.7f));
        OverlayProfiles.save(context, profile);
        applyStyle();
        if (box != null) {
            int content = Math.min(card.measureFor(box.width()), safe.height());
            move(new Box(box.left, box.top, box.right, box.top + content), false);
        }
    }

    /** The editor bar goes above the box when there is room, otherwise below, always inside the safe area. */
    private void placeBar() {
        if (bar == null || box == null || safe == null) return;
        int w = bar.getWidth() > 0 ? bar.getWidth() : dp(330), h = dp(52), gap = dp(8);
        int top = box.top - gap - h >= safe.top ? box.top - gap - h : box.bottom + gap;
        Box b = OverlayLayoutResolver.clamp(new Box(box.centerX() - w / 2, top, box.centerX() - w / 2 + w, top + h), w, h, safe);
        barParams.x = b.left;
        barParams.y = b.top;
        try {
            windows.updateViewLayout(bar, barParams);
        } catch (RuntimeException ignored) {
            // gone
        }
    }

    private void closeBar() {
        if (bar != null) {
            try {
                windows.removeView(bar);
            } catch (RuntimeException ignored) {
                // gone
            }
        }
        bar = null;
    }

    public void close() {
        if (!open) return;
        open = false;
        main.removeCallbacksAndMessages(null);
        if (settle != null) settle.cancel();
        OverlayProfiles.prefs(context).unregisterOnSharedPreferenceChangeListener(prefsListener);
        closeBar();
        try {
            windows.removeViewImmediate(card);
        } catch (RuntimeException ignored) {
            // gone
        }
        probe.close();
    }
}
