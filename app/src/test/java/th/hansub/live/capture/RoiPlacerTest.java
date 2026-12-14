package th.hansub.live.capture;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RoiPlacerTest {
    @Test public void moveKeepsBoxOnScreenAndSameSize() {
        int[] b = {100, 700, 900, 900};
        assertArrayEquals(new int[]{150, 750, 950, 950}, RoiPlacer.Geometry.move(b, 50, 50));
        assertArrayEquals(new int[]{200, 800, 1000, 1000}, RoiPlacer.Geometry.move(b, 400, 400));
        assertArrayEquals(new int[]{0, 0, 800, 200}, RoiPlacer.Geometry.move(b, -900, -900));
    }

    @Test public void cornersResizeButNeverInvert() {
        int[] b = {100, 700, 900, 900};
        assertArrayEquals(new int[]{50, 650, 900, 900}, RoiPlacer.Geometry.corner(b, 0, 50, 650));
        assertArrayEquals(new int[]{100, 700, 950, 980}, RoiPlacer.Geometry.corner(b, 2, 950, 980));
        // Dragging the top-left past the bottom-right stops at the minimum size.
        assertArrayEquals(new int[]{860, 860, 900, 900}, RoiPlacer.Geometry.corner(b, 0, 990, 990));
        assertArrayEquals(new int[]{100, 0, 1000, 900}, RoiPlacer.Geometry.corner(b, 1, 1500, -20));
    }

    /**
     * The landscape overflow: on a 2412x1080 screen with a 96 px cutout on the left and a 144 px navigation bar on the
     * right, the box and its handles must stay out of both, however far it is dragged or resized.
     */
    @Test public void landscapeBoxStaysOutOfBarsAndCutout() {
        int[] lim = RoiPlacer.Geometry.limits(96 + 24, 24, 2412 - 144 - 24, 1080 - 24, 2412, 1080);
        assertTrue(lim[0] * 2412 / 1000 >= 96);
        assertTrue(lim[2] * 2412 / 1000 <= 2412 - 144);
        int[] wide = {80, 700, 920, 950};
        int[] fitted = RoiPlacer.Geometry.fit(wide, lim);
        assertTrue(fitted[0] >= lim[0] && fitted[2] <= lim[2] && fitted[1] >= lim[1] && fitted[3] <= lim[3]);
        int[] dragged = RoiPlacer.Geometry.move(fitted, 600, 600, lim);
        assertTrue(dragged[2] <= lim[2] && dragged[3] <= lim[3]);
        assertEquals(fitted[2] - fitted[0], dragged[2] - dragged[0]);
        int[] stretched = RoiPlacer.Geometry.corner(fitted, 2, 1000, 1000, lim);
        assertEquals(lim[2], stretched[2]);
        assertEquals(lim[3], stretched[3]);
        int[] left = RoiPlacer.Geometry.corner(fitted, 0, 0, 0, lim);
        assertEquals(lim[0], left[0]);
        // A box wider than the safe area shrinks to fit rather than sticking out.
        int[] huge = RoiPlacer.Geometry.fit(new int[]{0, 0, 1000, 1000}, lim);
        assertArrayEquals(lim, huge);
    }
}
