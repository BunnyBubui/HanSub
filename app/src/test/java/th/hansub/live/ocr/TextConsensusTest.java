package th.hansub.live.ocr;
import org.junit.Test;
import static org.junit.Assert.*;
public class TextConsensusTest {
 @Test public void stableChinese(){TextConsensus c=new TextConsensus();assertNull(c.accept("你好"));assertEquals("你好",c.accept("你好"));assertNull(c.accept("你好"));}
 @Test public void rejectsLatin(){TextConsensus c=new TextConsensus();assertNull(c.accept("hello"));assertNull(c.accept("hello"));}
 @Test public void reset(){TextConsensus c=new TextConsensus();c.accept("你好");c.accept("你好");c.reset();assertNull(c.accept("你好"));assertEquals("你好",c.accept("你好"));}
 @Test public void editDistance(){assertEquals(1,TextConsensus.distance("你好","你们好"));assertEquals(0,TextConsensus.distance("你好","你好"));}
}
