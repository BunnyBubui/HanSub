package th.hansub.live;
import org.junit.Test;
import static org.junit.Assert.*;
import th.hansub.live.capture.CaptureRegion;
import th.hansub.live.capture.FrameSampler;
import java.nio.ByteBuffer;
public class CaptureRegionTest {
    @Test public void normalizedRegionScalesAndRoundTrips(){
        CaptureRegion r=CaptureRegion.decode("100,200,900,800");
        assertEquals("100,200,900,800",r.encode());
        assertArrayEquals(new int[]{10,40,90,160},r.pixels(100,200));
        assertArrayEquals(new int[]{20,20,180,80},r.pixels(200,100));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsInvalidRegion(){new CaptureRegion(0,0,1001,1000);}
    @Test public void handlesPaddingAndStableFrames(){
        ByteBuffer b=ByteBuffer.allocate(24);
        b.put(0,(byte)255);b.put(16,(byte)7);b.put(17,(byte)8);b.put(18,(byte)9);
        FrameSampler s=new FrameSampler();
        assertTrue(s.sample(b,16,4,new int[]{0,0,2,2},1000));
        assertEquals(0xffff0000,s.pixels()[0]);assertEquals(0xff070809,s.pixels()[2]);
        assertFalse(s.sample(b,16,4,new int[]{0,0,2,2},1100));
        assertTrue(s.sample(b,16,4,new int[]{0,0,2,2},2600));
        s.clear();assertEquals(0,s.pixels().length);
    }
}
