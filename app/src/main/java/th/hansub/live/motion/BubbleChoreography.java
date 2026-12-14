package th.hansub.live.motion;

/**
 * Where each onboarding bubble is, as a function of the page position (a float, so a half-finished swipe is
 * half-way) and time. Every page has one keyframe per bubble in container-normalised units; moving between pages
 * eases each bubble with a small stagger, and the same bubble keeps its identity, so it travels and morphs instead
 * of cutting. Over time each bubble drifts slowly (periods of 4 to 8 s) and breathes in scale. Plain Java.
 */
public final class BubbleChoreography {
    /** One bubble on one page: centre, size (share of the container), opacity, text index and colour role. */
    public static final class Key {
        public final float x, y, w, h, alpha;
        public final int text, role;

        public Key(float x, float y, float w, float h, float alpha, int text, int role) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.alpha = alpha;
            this.text = text;
            this.role = role;
        }
    }

    /** A bubble's state at one moment. Drift is in dp, to be added after scaling to the container. */
    public static final class Frame {
        public float x, y, w, h, alpha, scale, driftX, driftY, textMix, roleMix;
        public int textA, textB, roleA, roleB;
    }

    public static final float STAGGER = 0.12f;
    private final Key[][] keys;
    /** Second positions for the welcome page: the two language bubbles change places slowly. */
    private final Key[] swap;

    public BubbleChoreography(Key[][] keys, Key[] swap) {
        if (keys.length == 0) throw new IllegalArgumentException("pages");
        for (Key[] page : keys) if (page.length != keys[0].length) throw new IllegalArgumentException("bubbles per page");
        this.keys = keys;
        this.swap = swap;
    }

    public int pages() { return keys.length; }

    public int bubbles() { return keys[0].length; }

    /**
     * @param page      position, 0 .. pages-1
     * @param seconds   time since the loop started
     * @param amplitude 0 (no drift, motion off) .. 1
     */
    public Frame at(int bubble, float page, double seconds, float amplitude, Frame out) {
        Frame f = out == null ? new Frame() : out;
        float p = Math.max(0, Math.min(pages() - 1, page));
        int i = (int) Math.floor(p);
        int j = Math.min(pages() - 1, i + 1);
        float frac = p - i;
        int n = bubbles();
        float span = 1f - STAGGER * (n - 1);
        float local = span <= 0 ? frac : Math.max(0f, Math.min(1f, (frac - bubble * STAGGER) / span));
        float e = MotionSpec.ease(local);
        Key a = keys[i][bubble], b = keys[j][bubble];
        if (swap != null && bubble < swap.length && swap[bubble] != null && amplitude > 0) {
            // On the first page the language pair trades places every eight seconds.
            float s = MotionSpec.ease((float) (0.5 - 0.5 * Math.cos(seconds * Math.PI * 2 / 8.0))) * amplitude;
            float weight = 1f - Math.min(1f, p);
            a = mix(a, swap[bubble], s * weight);
        }
        f.x = a.x + (b.x - a.x) * e;
        f.y = a.y + (b.y - a.y) * e;
        f.w = a.w + (b.w - a.w) * e;
        f.h = a.h + (b.h - a.h) * e;
        f.alpha = a.alpha + (b.alpha - a.alpha) * e;
        f.textA = a.text;
        f.textB = b.text;
        f.textMix = a.text == b.text ? 0f : e;
        f.roleA = a.role;
        f.roleB = b.role;
        f.roleMix = a.role == b.role ? 0f : e;
        double period = 4.0 + (bubble % 5) * 0.9;
        double phase = bubble * 1.7;
        double t = seconds * Math.PI * 2 / period + phase;
        f.driftX = (float) (Math.sin(t) * (6 + bubble % 3 * 4) * amplitude);
        f.driftY = (float) (Math.cos(t * 0.8) * (6 + bubble % 4 * 2.5) * amplitude);
        f.scale = 1f + (float) (Math.sin(t * 0.6) * 0.03 * amplitude);
        return f;
    }

    private static Key mix(Key a, Key b, float k) {
        return new Key(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.w + (b.w - a.w) * k, a.h + (b.h - a.h) * k,
                a.alpha + (b.alpha - a.alpha) * k, a.text, a.role);
    }

    /** Page indicator: each dot's width (1 = dot, 2.6 = active pill) for a page position. */
    public static float dotWidth(int dot, float page) {
        float d = Math.abs(page - dot);
        return 1f + 1.6f * Math.max(0f, 1f - d);
    }

    /** Where a swipe ends: the next or previous page when it went far or fast enough, otherwise back. */
    public static int settle(float page, float velocityPagesPerSec, int pages) {
        int base = Math.round(page);
        if (velocityPagesPerSec > 0.6f) base = (int) Math.ceil(page);
        else if (velocityPagesPerSec < -0.6f) base = (int) Math.floor(page);
        return Math.max(0, Math.min(pages - 1, base));
    }
}
