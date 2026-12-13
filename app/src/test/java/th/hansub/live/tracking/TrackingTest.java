package th.hansub.live.tracking;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class TrackingTest {
    @Test public void boxGeometry() {
        Box a = new Box(0, 0, 10, 10), b = new Box(5, 5, 15, 15);
        assertEquals(new Box(5, 5, 10, 10), a.intersect(b));
        assertEquals(25 / 175.0, a.iou(b), 1e-9);
        assertEquals(0.25, a.coveredBy(b), 1e-9);
        assertNull(a.intersect(new Box(10, 10, 20, 20)));
        assertEquals(new Box(0, 0, 15, 15), a.union(b));
        assertEquals(new Box(2, 3, 12, 13), a.offset(2, 3));
        assertEquals(new Box(0, 0, 8, 10), new Box(-5, -1, 8, 20).clamp(8, 10));
        assertEquals("corners are ordered", new Box(1, 2, 3, 4), new Box(3, 4, 1, 2));
    }

    @Test public void mapperRoundTrip() {
        th.hansub.live.capture.CoordinateMapper m = new th.hansub.live.capture.CoordinateMapper(540, 1200, 1080, 2400, 0, 80);
        Box view = m.toView(new Box(100, 200, 200, 260));
        assertEquals(new Box(200, 320, 400, 440), view);
        assertEquals(new Box(100, 200, 200, 260), m.toFrame(view));
    }

    /** RGBA frame filled with one grey level, with optional padding at the end of each row. */
    private static ByteBuffer frame(int w, int h, int stride, int grey) {
        ByteBuffer b = ByteBuffer.allocate(stride * h);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * stride + x * 4;
            b.put(i, (byte) grey); b.put(i + 1, (byte) grey); b.put(i + 2, (byte) grey); b.put(i + 3, (byte) 255);
        }
        return b;
    }

    private static void paint(ByteBuffer b, int stride, Box r, int grey) {
        for (int y = r.top; y < r.bottom; y++) for (int x = r.left; x < r.right; x++) {
            int i = y * stride + x * 4;
            b.put(i, (byte) grey); b.put(i + 1, (byte) grey); b.put(i + 2, (byte) grey);
        }
    }

    @Test public void differFindsChangedAreaAndRespectsStrides() {
        int w = 200, h = 400, stride = w * 4 + 64;
        FrameDiffer d = FrameDiffer.forFrame(w, h, 10);
        assertEquals(10, d.cols);
        assertEquals(20, d.rows);
        ByteBuffer a = frame(w, h, stride, 230);
        FrameDiffer.Change first = d.compare(d.grid(a, stride, 4, w, h), null);
        assertTrue(first.first);
        FrameDiffer.Change same = d.compare(d.grid(a, stride, 4, w, h), null);
        assertFalse(same.any());
        ByteBuffer b = frame(w, h, stride, 230);
        paint(b, stride, new Box(0, 100, 200, 140), 20);
        FrameDiffer.Change c = d.compare(d.grid(b, stride, 4, w, h), null);
        assertTrue(c.any());
        assertFalse(c.scrolled);
        List<Box> boxes = d.dirtyBoxes(c.dirty, w, h);
        assertEquals(1, boxes.size());
        assertTrue(boxes.get(0).top <= 100 && boxes.get(0).bottom >= 140);
    }

    @Test public void maskHidesOwnOverlay() {
        int w = 200, h = 400, stride = w * 4;
        FrameDiffer d = FrameDiffer.forFrame(w, h, 10);
        d.compare(d.grid(frame(w, h, stride, 230), stride, 4, w, h), null);
        ByteBuffer b = frame(w, h, stride, 230);
        Box own = new Box(40, 200, 160, 240);
        paint(b, stride, own, 30);
        boolean[] mask = d.mask(Collections.singletonList(own), w, h);
        assertFalse(d.compare(d.grid(b, stride, 4, w, h), mask).any());
    }

    @Test public void differRecognisesScroll() {
        int w = 120, h = 400, stride = w * 4;
        FrameDiffer d = FrameDiffer.forFrame(w, h, 6);
        ByteBuffer a = frame(w, h, stride, 240);
        // Text-like stripes down the page.
        for (int y = 0; y < h; y += 40) paint(a, stride, new Box(10, y, 110, y + 12 + (y % 3) * 4), 30 + (y % 7) * 20);
        d.compare(d.grid(a, stride, 4, w, h), null);
        ByteBuffer b = frame(w, h, stride, 240);
        int shift = 60; // 3 rows of 20 px
        for (int y = 0; y < h; y += 40) paint(b, stride, new Box(10, Math.max(0, y - shift), 110, Math.max(0, y - shift + 12 + (y % 3) * 4)), 30 + (y % 7) * 20);
        FrameDiffer.Change c = d.compare(d.grid(b, stride, 4, w, h), null);
        assertTrue(c.any());
        assertTrue("content moved up", c.scrolled);
        assertTrue(c.shiftRows < 0);
    }

    @Test public void blackFrameIsReported() {
        int w = 100, h = 200, stride = w * 4;
        FrameDiffer d = FrameDiffer.forFrame(w, h, 8);
        FrameDiffer.Change c = d.compare(d.grid(frame(w, h, stride, 0), stride, 4, w, h), null);
        assertEquals(1.0, c.black, 1e-9);
    }

    @Test public void trackerKeepsIdsAndFollowsScroll() {
        RegionTracker t = new RegionTracker();
        RegionTracker.Update u = t.reconcile(Arrays.asList(
                new RegionTracker.Seen(new Box(10, 100, 300, 140), "你好世界"),
                new RegionTracker.Seen(new Box(10, 200, 300, 240), "今天天气很好")), null, null);
        assertEquals(2, u.added.size());
        long first = u.added.get(0).id;
        // Page scrolled up by 50 px; the same text moved.
        u = t.reconcile(Arrays.asList(
                new RegionTracker.Seen(new Box(10, 50, 300, 90), "你好世界"),
                new RegionTracker.Seen(new Box(10, 150, 300, 190), "今天天气很好")), null, null);
        assertTrue(u.added.isEmpty());
        assertEquals(2, u.moved.size() + u.kept.size());
        assertEquals(first, t.regions().get(0).id);
        assertTrue(u.needsTranslation().isEmpty());
    }

    @Test public void trackerDropsWhatIsGoneAndKeepsWhatIsHidden() {
        RegionTracker t = new RegionTracker();
        t.reconcile(Arrays.asList(new RegionTracker.Seen(new Box(0, 0, 100, 40), "第一行"),
                new RegionTracker.Seen(new Box(0, 300, 100, 340), "第二行")), null, null);
        // Only the top area was read, and nothing was there; the bottom line is under HanSub's own box.
        RegionTracker.Update u = t.reconcile(new ArrayList<>(),
                Collections.singletonList(new Box(0, 0, 100, 100)), Collections.singletonList(new Box(0, 290, 120, 350)));
        assertEquals(1, u.removed.size());
        assertEquals(1, t.regions().size());
        assertEquals("第二行", t.regions().get(0).text);
    }

    @Test public void trackerMarksChangedText() {
        RegionTracker t = new RegionTracker();
        t.reconcile(Collections.singletonList(new RegionTracker.Seen(new Box(0, 0, 200, 40), "我们走吧")), null, null);
        RegionTracker.Update u = t.reconcile(Collections.singletonList(new RegionTracker.Seen(new Box(0, 0, 200, 40), "他们不来了")), null, null);
        assertEquals(1, u.changed.size());
        assertEquals(1, u.changed.get(0).version);
        assertEquals(1, u.needsTranslation().size());
        // Jitter: one character differs on long unchanged text, keep the old text and translation.
        t.reconcile(Collections.singletonList(new RegionTracker.Seen(new Box(0, 0, 200, 40), "一二三四五六七八九十甲乙")), null, null);
        u = t.reconcile(Collections.singletonList(new RegionTracker.Seen(new Box(0, 0, 200, 40), "一二三四五六七八九十甲丙")), null, null);
        assertTrue(u.changed.isEmpty());
    }

    @Test public void readingOrderIsTopDownLeftRight() {
        RegionTracker t = new RegionTracker();
        t.reconcile(Arrays.asList(new RegionTracker.Seen(new Box(200, 10, 300, 40), "右"),
                new RegionTracker.Seen(new Box(0, 100, 100, 130), "下"),
                new RegionTracker.Seen(new Box(0, 12, 100, 40), "左")), null, null);
        List<RegionTracker.Region> r = RegionTracker.readingOrder(t.regions());
        assertEquals("左", r.get(0).text);
        assertEquals("右", r.get(1).text);
        assertEquals("下", r.get(2).text);
    }

    @Test public void settleGateWaitsForStillnessAndHiddenOverlay() {
        SettleGate g = new SettleGate();
        assertFalse(g.ready(0, 300, 1500));
        g.changed(1000);
        g.changed(1200);
        assertFalse(g.ready(1400, 300, 1500));
        assertTrue(g.ready(1500, 300, 1500));
        g.hidden(1490);
        assertFalse("overlay must leave the picture first", g.ready(1550, 300, 1500));
        assertTrue(g.ready(1640, 300, 1500));
        g.consumed();
        assertFalse(g.ready(5000, 300, 1500));
        // A video next to the text never stops changing; the ceiling still lets a read happen.
        for (long t = 6000; t < 7600; t += 100) g.changed(t);
        assertTrue(g.ready(7600, 300, 1500));
        g.consumed();
        g.force(9000);
        assertTrue(g.ready(9000, 300, 1500));
    }

    @Test public void subtitleMergerJoinsGrowingCaptions() {
        SubtitleMerger m = new SubtitleMerger();
        assertFalse(m.continues("你终"));
        assertTrue(m.continues("你终于来了"));
        assertFalse(m.continues("我们走吧"));
        assertFalse(m.continues("我们走吧"));
        m.reset();
        assertFalse(m.continues("我们走吧，快点"));
    }

    @Test public void similarityCountsCodePoints() {
        assertEquals(1, TextSimilarity.distance("你好", "你们"));
        assertEquals(1.0, TextSimilarity.similarity("", ""), 0);
        assertEquals(0.5, TextSimilarity.similarity("你好", "你们"), 1e-9);
    }
}
