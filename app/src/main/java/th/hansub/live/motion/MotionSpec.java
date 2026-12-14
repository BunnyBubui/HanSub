package th.hansub.live.motion;

/**
 * HanSub's motion tokens. Three levels: Off (every change is immediate), Subtle (shorter, smaller) and Signature
 * (soft spring, magnetic bubbles, continuous morph). The system "remove animations" setting always means Off.
 * Plain Java so the numbers are tested; Android code reads them through {@code Motion}.
 */
public final class MotionSpec {
    public enum Level { OFF, SUBTLE, SIGNATURE }

    /** Durations in ms: micro feedback, state change, navigation, bubble morph. */
    public static final int MICRO = 120, STATE = 180, NAV = 280, MORPH = 360;
    /** Damped-spring settings (damping ratio, natural frequency) for user-driven motion: soft settle and quick snap. */
    public static final float SOFT_ZETA = 0.78f, SOFT_W = 15f, SNAP_ZETA = 0.72f, SNAP_W = 19f;

    public final Level level;

    public MotionSpec(Level level) { this.level = level == null ? Level.SIGNATURE : level; }

    public static Level parse(String s) {
        if (s != null) for (Level l : Level.values()) if (l.name().equalsIgnoreCase(s)) return l;
        return Level.SIGNATURE;
    }

    /** The level that applies: Off whenever the system has animations off. */
    public static Level effective(Level chosen, boolean systemAnimations) {
        return systemAnimations ? chosen : Level.OFF;
    }

    public boolean off() { return level == Level.OFF; }

    public long duration(int token) {
        switch (level) {
            case OFF: return 0;
            case SUBTLE: return Math.round(token * 0.75f);
            default: return token;
        }
    }

    /** Scale under the finger. */
    public float press() { return level == Level.OFF ? 1f : level == Level.SUBTLE ? 0.985f : 0.97f; }

    /** Travel distance multiplier for slides and drifts. */
    public float amplitude() { return level == Level.OFF ? 0f : level == Level.SUBTLE ? 0.5f : 1f; }

    /** Whether slow ambient loops (onboarding drift, glow breathing) may run. */
    public boolean ambient() { return level == Level.SIGNATURE; }

    /** Damped spring step response, 0 → 1 with a small overshoot (same maths as Lumora and Tasora). */
    public static float spring(float t, float zeta, float w) {
        if (t <= 0f) return 0f;
        double wd = w * Math.sqrt(1 - zeta * zeta);
        return (float) (1 - Math.exp(-zeta * w * t) * (Math.cos(wd * t) + zeta * w / wd * Math.sin(wd * t)));
    }

    /** Smooth ease in and out, 0 → 1. */
    public static float ease(float f) {
        float t = Math.max(0f, Math.min(1f, f));
        return t * t * (3 - 2 * t);
    }
}
