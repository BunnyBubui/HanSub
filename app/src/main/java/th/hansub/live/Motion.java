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
final class Motion {
    private Motion() {}

    static final PathInterpolator EASE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    static final PathInterpolator SPRING = new PathInterpolator(0.34f, 1.56f, 0.64f, 1f);
    static final PathInterpolator POP = new PathInterpolator(0.2f, 0.9f, 0.25f, 1.15f);
    static final PathInterpolator SOFT = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    /** True when the person turned animations off (Developer options or battery saver), so nothing should move. */
    static boolean reduced(Context c) {
        return !ValueAnimator.areAnimatorsEnabled();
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

    /**
     * Press feedback: the system ripple drawn on the render thread, plus a small, short press-in.
     * No per-frame drawing on the main thread, so it stays smooth while the page scrolls.
     * Never consumes the touch, so clicks and scrolling keep working.
     */
    static void touchable(View view) {
        float radius = view.getBackground() instanceof Glass.Panel ? ((Glass.Panel) view.getBackground()).getRadius() : 0f;
        android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
        mask.setColor(0xffffffff);
        mask.setCornerRadius(radius);
        view.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Glass.alpha(Glass.TEXT, Glass.LIGHT ? 0x14 : 0x1c)), null, mask));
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
                    if (!reduced) v.animate().scaleX(0.975f).scaleY(0.975f).setInterpolator(DECEL).setDuration(90).start();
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
        v.animate().scaleX(1f).scaleY(1f).setInterpolator(DECEL)
                .setDuration(reduced(v.getContext()) ? 0 : 180).start();
    }

    /** Entrance of one block: a short fade and rise, drawn from a hardware layer. */
    static void rise(View v, long delay, float dist, long ms) {
        if (reduced(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dist * 0.6f);
        v.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(delay, 40L + delay / 3))
                .setDuration(Math.min(ms, 300L)).setInterpolator(DECEL).withLayer().start();
    }

    /** A small settle when a label or button changes state. No overshoot. */
    static void pop(View v) {
        if (reduced(v.getContext())) return;
        v.setScaleX(0.94f);
        v.setScaleY(0.94f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(DECEL).start();
    }

    /** Shows a card or sheet: it fades in and slides up a little. The pivot is kept for the scale. */
    static void show(View v, float pivotX, float pivotY, boolean sheet, Runnable end) {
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
    static void hide(View v, float pivotX, float pivotY, boolean sheet, Runnable end) {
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
