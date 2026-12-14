package th.hansub.live.geometry;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import th.hansub.live.tracking.Box;

public class GeometryTest {
    /** Screens from the spec matrix: 320/360/393/411 dp wide at common densities, portrait and landscape. */
    private static List<ViewportMetrics> matrix() {
        List<ViewportMetrics> out = new ArrayList<>();
        float[] densities = {2f, 2.625f, 2.75f, 3f, 3.5f};
        int[] widthsDp = {320, 360, 393, 411};
        for (int wdp : widthsDp) for (float d : densities) {
            int w = Math.round(wdp * d), h = Math.round(wdp * d * 2.22f);
            int status = Math.round(32 * d), nav = Math.round(48 * d), gesture = Math.round(20 * d), cutout = Math.round(34 * d);
            out.add(ViewportMetrics.fullScreen(w, h, 0, status, 0, gesture, d, 1));            // portrait, gesture nav
            out.add(ViewportMetrics.fullScreen(w, h, 0, status, 0, nav, d, 2));                // portrait, 3-button
            out.add(ViewportMetrics.fullScreen(h, w, cutout, 0, nav, gesture, d, 3));          // landscape, cutout left, buttons right
            out.add(new ViewportMetrics(h, w, new Box(cutout, 0, h - nav, w), new Box(0, 0, 0, 0), d, 4)); // window already inside bars
            out.add(new ViewportMetrics(w, h, new Box(0, h / 2, w, h), new Box(0, 0, 0, gesture), d, 5)); // split screen bottom half
        }
        return out;
    }

    @Test public void safeBoundsNeverCountBarsTwice() {
        ViewportMetrics inside = new ViewportMetrics(2400, 1080, new Box(100, 0, 2280, 1080), new Box(0, 0, 0, 0), 3f, 1);
        Box s = SafeBoundsResolver.resolve(inside, 30);
        assertEquals(new Box(130, 30, 2250, 1050), s);
        ViewportMetrics full = ViewportMetrics.fullScreen(2400, 1080, 100, 0, 120, 60, 3f, 1);
        assertEquals(new Box(130, 30, 2250, 990), SafeBoundsResolver.resolve(full, 30));
        assertEquals(new Box(130, 30, 2250, 990).offset(0, 0), SafeBoundsResolver.local(full, 30));
        assertNull(SafeBoundsResolver.resolve(ViewportMetrics.fullScreen(100, 100, 50, 0, 50, 0, 1f, 1), 0));
    }

    /** GEO-01/02: every placement, whatever was asked, lies wholly inside the safe area. */
    @Test public void everyPlacementStaysInside() {
        OverlayGeometry[] asks = {
                new OverlayGeometry(0, 0f, 0f, 1f, 0f, 10, false),
                new OverlayGeometry(8, 1f, 1f, 1f, 1f, 10, false),
                new OverlayGeometry(7, 0.5f, 1f, 0.96f, 0f, 12, true),
                new OverlayGeometry(2, 1.4f, -3f, 5f, 9f, 8, false),
                new OverlayGeometry(4, Float.NaN, Float.NaN, Float.NaN, Float.NaN, 8, false)};
        int checked = 0;
        for (ViewportMetrics vm : matrix()) {
            Box safe = SafeBoundsResolver.resolve(vm, vm.dp(10));
            assertNotNull(safe);
            for (OverlayGeometry g : asks) {
                for (int content : new int[]{0, vm.dp(40), vm.dp(400), 100_000}) {
                    Box b = OverlayLayoutResolver.place(g, safe, content, vm.dp(160), vm.dp(48));
                    assertTrue(g.encode() + " " + b + " in " + safe, OverlayLayoutResolver.inside(b, safe));
                    assertTrue(b.width() > 0 && b.height() > 0);
                    checked++;
                }
            }
        }
        assertTrue(checked > 1000);
    }

    @Test public void clampFollowsTheContract() {
        Box safe = new Box(30, 30, 1050, 2370);
        Box b = OverlayLayoutResolver.clamp(new Box(900, -50, 1400, 100), 200, 80, safe);
        assertEquals(new Box(550, 30, 1050, 180), b);
        Box tiny = OverlayLayoutResolver.clamp(new Box(0, 0, 5, 5), 200, 80, safe);
        assertEquals(200, tiny.width());
        assertEquals(80, tiny.height());
        Box huge = OverlayLayoutResolver.clamp(new Box(0, 0, 5000, 5000), 200, 80, safe);
        assertEquals(safe, huge);
    }

    @Test public void captureIsTheInverseOfPlace() {
        Box safe = new Box(0, 80, 1080, 2300);
        OverlayGeometry g = new OverlayGeometry(7, 0.5f, 0.9f, 0.8f, 0f, 10, false);
        Box placed = OverlayLayoutResolver.place(g, safe, 200, 100, 50);
        OverlayGeometry back = OverlayLayoutResolver.capture(g, placed, safe, false);
        assertEquals(placed, OverlayLayoutResolver.place(back, safe, 200, 100, 50));
        // GEO-03: a box placed in portrait and restored in landscape stays inside and keeps its anchor side.
        Box land = new Box(0, 0, 2300, 1000);
        Box restored = OverlayLayoutResolver.place(back, land, 200, 100, 50);
        assertTrue(OverlayLayoutResolver.inside(restored, land));
        assertTrue(restored.bottom > land.height() * 0.8);
    }

    @Test public void geometryCodecRejectsDamage() {
        OverlayGeometry d = new OverlayGeometry(7, 0.5f, 0.9f, 0.9f, 0f, 10, true);
        assertEquals(d, OverlayGeometry.decode(d.encode(), null));
        assertSame(d, OverlayGeometry.decode("garbage", d));
        assertSame(d, OverlayGeometry.decode("1,2,3", d));
        OverlayGeometry nan = OverlayGeometry.decode("4,NaN,0.5,NaN,0,10,0", d);
        assertEquals(0.5f, nan.x, 0f);
        assertEquals(0.9f, nan.width, 0f);
        assertEquals(7, new OverlayGeometry(42, 0, 0, 1, 0, 0, false).anchor);
        assertEquals(OverlayGeometry.MIN_WIDTH, new OverlayGeometry(0, 0, 0, 0.01f, 0, 0, false).width, 0f);
        OverlayGeometry moved = d.withAnchor(0);
        assertEquals(0f, moved.x, 0f);
        assertEquals(0f, moved.y, 0f);
    }

    @Test public void snapPullsToEdgesAndCentre() {
        Box safe = new Box(0, 0, 1000, 2000);
        assertEquals(0, OverlayLayoutResolver.snap(new Box(12, 900, 312, 1000), safe, 24).left);
        assertEquals(1000, OverlayLayoutResolver.snap(new Box(680, 900, 990, 1000), safe, 24).right);
        assertEquals(500, OverlayLayoutResolver.snap(new Box(340, 900, 650, 1000), safe, 24).centerX());
        assertEquals(new Box(200, 300, 400, 400), OverlayLayoutResolver.snap(new Box(200, 300, 400, 400), safe, 24));
    }

    /** GEO-01: text at the left or right edge gets a callout that fits and leaves the source readable. */
    @Test public void calloutChoosesASideThatFits() {
        Box safe = new Box(30, 30, 1050, 2370);
        Box nearRight = new Box(820, 600, 1040, 660);
        Box c = OverlayLayoutResolver.callout(nearRight, 500, 120, safe, new ArrayList<>(), false, 8);
        assertTrue(OverlayLayoutResolver.inside(c, safe));
        assertNull("does not cover its source", c.intersect(nearRight));
        Box atBottom = new Box(40, 2300, 600, 2360);
        Box up = OverlayLayoutResolver.callout(atBottom, 500, 120, safe, new ArrayList<>(), false, 8);
        assertTrue(up.bottom <= atBottom.top);
        List<Box> taken = Arrays.asList(new Box(30, 668, 1050, 800));
        Box avoid = OverlayLayoutResolver.callout(new Box(100, 600, 400, 660), 300, 100, safe, taken, false, 8);
        assertNull("avoids other cards when it can", avoid.intersect(taken.get(0)));
        Box inline = OverlayLayoutResolver.callout(new Box(100, 600, 400, 660), 300, 60, safe, new ArrayList<>(), true, 8);
        assertEquals(new Box(100, 600, 400, 660), inline);
    }

    @org.junit.Test public void boxHugsItsTextButNeverGrowsPastTheSavedWidth() {
        Box safe = new Box(0, 0, 1000, 500);
        // Bottom centre, 90% wide, height follows the text.
        OverlayGeometry g = new OverlayGeometry(7, 0.5f, 0.95f, 0.9f, 0f, 10, false);
        Box wide = OverlayLayoutResolver.place(g, safe, 0, 80, 100, 40);
        assertEquals(900, wide.width());
        Box hug = OverlayLayoutResolver.place(g, safe, 400, 80, 100, 40);
        assertEquals(400, hug.width());
        assertEquals("stays centred on the same anchor", wide.centerX(), hug.centerX());
        assertEquals(wide.bottom, hug.bottom);
        assertEquals("never wider than the saved box", 900, OverlayLayoutResolver.place(g, safe, 5000, 80, 100, 40).width());
        assertEquals("never narrower than the minimum", 100, OverlayLayoutResolver.place(g, safe, 30, 80, 100, 40).width());
        OverlayGeometry fixed = new OverlayGeometry(7, 0.5f, 0.95f, 0.9f, 0.3f, 10, false);
        assertEquals("a box with a fixed height keeps the saved width", 900, OverlayLayoutResolver.place(fixed, safe, 400, 80, 100, 40).width());
    }
}
