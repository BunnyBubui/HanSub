package th.hansub.live.capture;

import static org.junit.Assert.assertArrayEquals;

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
}
