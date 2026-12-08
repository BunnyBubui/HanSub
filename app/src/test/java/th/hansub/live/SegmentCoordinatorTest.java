package th.hansub.live;
import org.junit.Test;
import static org.junit.Assert.*;
import th.hansub.live.core.SegmentCoordinator;

public class SegmentCoordinatorTest {
    @Test public void partialAndFinalShareSegmentButNextUtteranceDoesNot() {
        SegmentCoordinator c=new SegmentCoordinator();
        SegmentCoordinator.Ticket p=c.issue(false), f=c.issue(true), n=c.issue(false);
        assertEquals(p.segmentId,f.segmentId);
        assertNotEquals(f.segmentId,n.segmentId);
        assertFalse(c.isCurrent(p)); assertFalse(c.isCurrent(f)); assertTrue(c.isCurrent(n));
    }
    @Test public void cloudWinsAndStaleResultsAreRejected() {
        SegmentCoordinator c=new SegmentCoordinator();
        SegmentCoordinator.Ticket f=c.issue(true);
        assertTrue(c.acceptLocal(f)); assertTrue(c.acceptCloud(f)); assertFalse(c.acceptLocal(f));
        SegmentCoordinator.Ticket n=c.issue(true);
        assertFalse(c.acceptCloud(f)); assertTrue(c.acceptLocal(n));
    }
    @Test public void stopAndSpeechErrorInvalidateOnlyExpectedWork() {
        SegmentCoordinator c=new SegmentCoordinator();
        SegmentCoordinator.Ticket p=c.issue(false); c.abandonPartial(); assertFalse(c.isCurrent(p));
        SegmentCoordinator.Ticket f=c.issue(true); c.abandonPartial(); assertTrue(c.isCurrent(f));
        c.invalidate(); assertFalse(c.acceptLocal(f)); assertFalse(c.acceptCloud(f));
    }
    @Test public void futureFeaturesStayDisabled() {
        assertFalse(th.hansub.live.core.FeatureFlags.SCREEN_OCR);
        assertFalse(th.hansub.live.core.FeatureFlags.INTERNAL_AUDIO);
        assertFalse(th.hansub.live.core.FeatureFlags.AI_DUBBING);
        assertFalse(th.hansub.live.core.FeatureFlags.MULTIMODAL_FUSION);
    }
}
