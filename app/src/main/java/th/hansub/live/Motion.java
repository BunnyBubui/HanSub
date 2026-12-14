package th.hansub.live;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Lumora's motion language, ported: touch-following glass that presses in and springs back,
 * a "liquid" morph that grows a sheet out of the spot that was tapped, and the soft rise used when a page opens.
 * Everything stops when the phone has animations turned off.
 */
public final class Motion {
    private Motion() {}

    public static final PathInterpolator EASE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    public static final PathInterpolator SPRING = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    public static final PathInterpolator POP = new PathInterpolator(0.2f, 0.9f, 0.25f, 1.15f);
    public static final PathInterpolator SOFT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    /**
     * The motion level that applies now: the person's choice (Off, Subtle, Signature; Signature by default), and Off
     * whenever the system has animations turned off (Developer options, battery saver, accessibility "remove animations").
     */
    public static th.hansub.live.motion.MotionSpec spec(Context c) {
        String chosen = c.getSharedPreferences("hansub", Context.MODE_PRIVATE)
                .getString(th.hansub.live.studio.OverlayProfiles.MOTION_LEVEL, "SIGNATURE");
        return new th.hansub.live.motion.MotionSpec(th.hansub.live.motion.MotionSpec.effective(
                th.hansub.live.motion.MotionSpec.parse(chosen), ValueAnimator.areAnimatorsEnabled()));
    }

    /** True when nothing should move: motion set to Off, or animations off in the system. */
    public static boolean reduced(Context c) {
        return spec(c).off();
    }

    /** Soft haptic tap for views outside this package. */
    public static void tickView(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** Soft haptic tap. The system's own touch-feedback setting still decides whether it is felt. */
    static void tick(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** Where the last finger lifted, so a sheet or a new page can grow out of the button that was pressed. */
    static final class TapPoint {
        private static float x, y;
        private static long at;

        static void record(MotionEvent e) {
            x = e.getRawX();
            y = e.getRawY();
            at = SystemClock.uptimeMillis();
        }

        /** The tap in the coordinates of {@code v}, or null when no tap just happened. */
        static float[] inside(View v) {
            if (at == 0L || SystemClock.uptimeMillis() - at > 900L) return null;
            int[] l = new int[2];
            v.getLocationOnScreen(l);
            return new float[]{x - l[0], y - l[1]};
        }
    }

    /** Material-style decelerate and accelerate curves: quick to start, calm to settle. */
    static final PathInterpolator DECEL = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    static final PathInterpolator ACCEL = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);
    /** The curve iOS uses for sheets and pages leaving: slow start, quick finish. */
    static final PathInterpolator EXIT = new PathInterpolator(0.32f, 0f, 0.67f, 0f);

    /**
     * Press feedback in the Apple way: the view sinks a little under the finger and springs back when it lifts.
     * Only scale changes, drawn by the render thread, so it stays smooth while a page scrolls.
     * Never consumes the touch, so clicks and scrolling keep working.
     */
    public static void touchable(View view) {
        final float slop = 10 * view.getResources().getDisplayMetrics().density;
        final float[] state = new float[3];
        view.setOnTouchListener((v, e) -> {
            if (!v.isEnabled()) return false;
            boolean reduced = reduced(v.getContext());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    state[0] = e.getRawX();
                    state[1] = e.getRawY();
                    state[2] = 1f;
                    if (!reduced) {
                        // Spec: press scale 0.97 to 0.99 (Signature 0.97, Subtle 0.985).
                        float k = spec(v.getContext()).press();
                        v.animate().scaleX(k).scaleY(k).setInterpolator(EASE).setDuration(th.hansub.live.motion.MotionSpec.MICRO).start();
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (state[2] == 1f && Math.hypot(e.getRawX() - state[0], e.getRawY() - state[1]) > slop) release(v, state);
                    break;
                case MotionEvent.ACTION_UP:
                    if (state[2] == 1f) {
                        TapPoint.record(e);
                        tick(v);
                    }
                    release(v, state);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    release(v, state);
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static void release(View v, float[] state) {
        if (state[2] != 1f) return;
        state[2] = 0f;
        v.animate().scaleX(1f).scaleY(1f).setInterpolator(SPRING)
                .setDuration(reduced(v.getContext()) ? 0 : 460).start();
    }

    /**
     * Press feedback for a list row, like a table cell on iOS: a grey wash appears under the finger after a short
     * moment (so it does not flash while the list scrolls) and fades out when the finger lifts.
     */
    public static void highlight(View view, int color) {
        final android.graphics.drawable.ColorDrawable wash = new android.graphics.drawable.ColorDrawable(color);
        wash.setAlpha(0);
        view.setForeground(wash);
        final float slop = 10 * view.getResources().getDisplayMetrics().density;
        final float[] state = new float[3];
        final ValueAnimator[] fade = new ValueAnimator[1];
        final Runnable on = () -> {
            if (fade[0] != null) fade[0].cancel();
            wash.setAlpha(255);
        };
        view.setOnTouchListener((v, e) -> {
            if (!v.isEnabled()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    state[0] = e.getRawX();
                    state[1] = e.getRawY();
                    state[2] = 1f;
                    v.postDelayed(on, 70);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (state[2] == 1f && Math.hypot(e.getRawX() - state[0], e.getRawY() - state[1]) > slop) {
                        state[2] = 0f;
                        v.removeCallbacks(on);
                        fadeOut(wash, fade, v);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (state[2] == 1f) {
                        v.removeCallbacks(on);
                        wash.setAlpha(255);
                        TapPoint.record(e);
                        tick(v);
                    }
                    state[2] = 0f;
                    fadeOut(wash, fade, v);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    state[2] = 0f;
                    v.removeCallbacks(on);
                    fadeOut(wash, fade, v);
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static void fadeOut(android.graphics.drawable.ColorDrawable wash, ValueAnimator[] fade, View v) {
        if (fade[0] != null) fade[0].cancel();
        if (reduced(v.getContext()) || wash.getAlpha() == 0) {
            wash.setAlpha(0);
            return;
        }
        ValueAnimator a = ValueAnimator.ofInt(wash.getAlpha(), 0);
        a.setDuration(320);
        a.setInterpolator(EASE);
        a.addUpdateListener(an -> wash.setAlpha((int) an.getAnimatedValue()));
        fade[0] = a;
        a.start();
    }

    /** Entrance of one block: it fades in while it rises into place, on the soft curve Apple uses for content. */
    public static void rise(View v, long delay, float dist, long ms) {
        if (reduced(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        th.hansub.live.motion.MotionSpec spec = spec(v.getContext());
        v.setAlpha(0f);
        v.setTranslationY(dist * spec.amplitude());
        v.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(delay, 260L))
                .setDuration(spec.duration((int) ms)).setInterpolator(SOFT).withLayer().start();
    }

    /** A small spring when a label or button changes state. */
    public static void pop(View v) {
        if (reduced(v.getContext())) return;
        v.setScaleX(0.88f);
        v.setScaleY(0.88f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(SPRING).start();
    }

    /** Shows a card or sheet: it fades in and slides up a little. The pivot is kept for the scale. */
    public static void show(View v, float pivotX, float pivotY, boolean sheet, Runnable end) {
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (reduced(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            if (end != null) end.run();
            return;
        }
        float d = v.getResources().getDisplayMetrics().density;
        v.setPivotX(pivotX);
        v.setPivotY(pivotY);
        v.setAlpha(0f);
        v.setTranslationY((sheet ? 40 : 10) * d);
        v.setScaleX(sheet ? 1f : 0.98f);
        v.setScaleY(sheet ? 1f : 0.98f);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(sheet ? 280 : 220).setInterpolator(DECEL).withLayer()
                .withEndAction(end != null ? end : () -> { }).start();
    }

    /** The reverse of {@link #show}: it fades out while it slides down, then is hidden. */
    public static void hide(View v, float pivotX, float pivotY, boolean sheet, Runnable end) {
        v.animate().cancel();
        if (reduced(v.getContext()) || v.getVisibility() != View.VISIBLE) {
            v.setVisibility(View.GONE);
            if (end != null) end.run();
            return;
        }
        float d = v.getResources().getDisplayMetrics().density;
        v.animate().alpha(0f).translationY((sheet ? 32 : 8) * d)
                .setStartDelay(0).setDuration(sheet ? 200 : 160).setInterpolator(ACCEL).withLayer()
                .withEndAction(() -> {
                    v.setVisibility(View.GONE);
                    v.setAlpha(1f);
                    v.setTranslationY(0f);
                    if (end != null) end.run();
                }).start();
    }

    private static List<View> children(View v) {
        List<View> list = new ArrayList<>();
        if (!(v instanceof ViewGroup)) return list;
        ViewGroup g = (ViewGroup) v;
        ViewGroup inner = (g.getChildCount() == 1 && g.getChildAt(0) instanceof ViewGroup)
                ? (ViewGroup) g.getChildAt(0) : g;
        for (int i = 0; i < inner.getChildCount(); i++) list.add(inner.getChildAt(i));
        return list;
    }
}
