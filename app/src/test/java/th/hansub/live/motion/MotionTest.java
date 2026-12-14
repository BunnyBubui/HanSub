package th.hansub.live.motion;

import static org.junit.Assert.*;

import org.junit.Test;

public class MotionTest {
    @Test public void levelsScaleTime() {
        assertEquals(0, new MotionSpec(MotionSpec.Level.OFF).duration(MotionSpec.NAV));
        assertEquals(MotionSpec.NAV, new MotionSpec(MotionSpec.Level.SIGNATURE).duration(MotionSpec.NAV));
        assertTrue(new MotionSpec(MotionSpec.Level.SUBTLE).duration(MotionSpec.NAV) < MotionSpec.NAV);
        assertEquals(MotionSpec.Level.OFF, MotionSpec.effective(MotionSpec.Level.SIGNATURE, false));
        assertEquals(MotionSpec.Level.SIGNATURE, MotionSpec.parse("bogus"));
        assertEquals(1f, new MotionSpec(MotionSpec.Level.OFF).press(), 0f);
        assertFalse(new MotionSpec(MotionSpec.Level.SUBTLE).ambient());
        // Spec ranges: micro 80-150, state 150-220, navigation 220-320, morph 280-420.
        assertTrue(MotionSpec.MICRO >= 80 && MotionSpec.MICRO <= 150);
        assertTrue(MotionSpec.STATE >= 150 && MotionSpec.STATE <= 220);
        assertTrue(MotionSpec.NAV >= 220 && MotionSpec.NAV <= 320);
        assertTrue(MotionSpec.MORPH >= 280 && MotionSpec.MORPH <= 420);
    }

    @Test public void springSettlesWithoutLongWobble() {
        float peak = 0;
        for (float t = 0; t < 1.5f; t += 0.005f) peak = Math.max(peak, MotionSpec.spring(t, MotionSpec.SOFT_ZETA, MotionSpec.SOFT_W));
        assertTrue("small overshoot", peak > 1f && peak < 1.05f);
        assertEquals(1f, MotionSpec.spring(0.6f, MotionSpec.SOFT_ZETA, MotionSpec.SOFT_W), 0.01f);
    }

    private static BubbleChoreography two() {
        BubbleChoreography.Key[][] k = {
                {new BubbleChoreography.Key(0.2f, 0.3f, 0.3f, 0.1f, 1f, 0, 0), new BubbleChoreography.Key(0.8f, 0.7f, 0.3f, 0.1f, 1f, 1, 1)},
                {new BubbleChoreography.Key(0.5f, 0.5f, 0.6f, 0.2f, 0.5f, 2, 0), new BubbleChoreography.Key(0.5f, 0.8f, 0.4f, 0.1f, 1f, 1, 2)}};
        return new BubbleChoreography(k, null);
    }

    @Test public void bubblesHitKeyframesOnPagesAndMoveContinuously() {
        BubbleChoreography c = two();
        BubbleChoreography.Frame f = c.at(0, 0f, 0, 0f, null);
        assertEquals(0.2f, f.x, 1e-6);
        f = c.at(0, 1f, 0, 0f, null);
        assertEquals(0.5f, f.x, 1e-6);
        assertEquals(2, f.textB);
        float last = c.at(1, 0f, 0, 0f, null).y;
        for (float p = 0.01f; p <= 1f; p += 0.01f) {
            float y = c.at(1, p, 0, 0f, null).y;
            assertTrue("no jumps", Math.abs(y - last) < 0.03f);
            assertTrue("monotonic between pages", y >= last - 1e-6);
            last = y;
        }
        // The second bubble starts a little later than the first (stagger).
        assertTrue(c.at(0, 0.3f, 0, 0f, null).x - 0.2f > (c.at(1, 0.3f, 0, 0f, null).y - 0.7f) / 0.1f * 0.3f * 0.5f);
        BubbleChoreography.Frame drift = c.at(0, 0f, 1.3, 1f, null);
        assertTrue(Math.abs(drift.driftX) <= 14 && Math.abs(drift.driftY) <= 14);
        assertTrue(drift.scale >= 0.97f && drift.scale <= 1.03f);
        BubbleChoreography.Frame still = c.at(0, 0f, 1.3, 0f, null);
        assertEquals(0f, still.driftX, 0f);
        assertEquals(1f, still.scale, 0f);
    }

    @Test public void swipeSettlesAndDotsMorph() {
        assertEquals(1, BubbleChoreography.settle(0.3f, 1.5f, 4));
        assertEquals(0, BubbleChoreography.settle(0.3f, 0f, 4));
        assertEquals(1, BubbleChoreography.settle(0.7f, 0f, 4));
        assertEquals(0, BubbleChoreography.settle(0.7f, -2f, 4));
        assertEquals(3, BubbleChoreography.settle(3.4f, 3f, 4));
        assertEquals(2.6f, BubbleChoreography.dotWidth(2, 2f), 1e-6);
        assertEquals(1.8f, BubbleChoreography.dotWidth(2, 1.5f), 1e-6);
        assertEquals(1f, BubbleChoreography.dotWidth(0, 3f), 0f);
    }
}
