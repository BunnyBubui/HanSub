package th.hansub.live.subtitle;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlertTextTest {
    @Test public void quietRunSaysItIsWaitingForSubtitles() {
        AlertText.State s = new AlertText.State();
        assertEquals("HanSub กำลังแปลซับบนจอ", AlertText.title(s));
        assertEquals("รอซับในกรอบ", AlertText.text(s));
        assertEquals("แปล", AlertText.chip(s));
        assertFalse(AlertText.attention(s));
    }

    @Test public void queueAndLateCountsAppear() {
        AlertText.State s = new AlertText.State();
        s.waiting = 3;
        s.late = 2;
        assertEquals("รอแปล 3 บรรทัด แปลย้อนหลัง 2", AlertText.text(s));
        assertEquals("รอ 3", AlertText.chip(s));
    }

    @Test public void skippedLinesAreAnAttentionState() {
        AlertText.State s = new AlertText.State();
        s.skipped = 4;
        s.waiting = 9;
        assertTrue(AlertText.attention(s));
        assertEquals("คิวเต็ม ข้ามบางบรรทัด", AlertText.title(s));
        assertEquals("คิวเต็ม", AlertText.chip(s));
        assertTrue(AlertText.text(s).contains("ข้าม 4"));
    }

    @Test public void finishingShowsProgress() {
        AlertText.State s = new AlertText.State();
        s.draining = true;
        s.waiting = 6;
        s.drainTotal = 10;
        assertEquals("หยุดจับภาพแล้ว", AlertText.title(s));
        assertEquals("กำลังแปลที่เหลืออีก 6 บรรทัด", AlertText.text(s));
        assertArrayEquals(new int[]{10, 4}, AlertText.progress(s));
        s.waiting = 0;
        assertEquals("เสร็จแล้ว", AlertText.text(s));
        assertNull(AlertText.progress(new AlertText.State()));
    }

    @Test public void chipFitsTheStatusBar() {
        AlertText.State s = new AlertText.State();
        for (int w : new int[]{0, 5, 150}) {
            s.waiting = w;
            assertTrue(AlertText.chip(s).length() <= 7);
        }
        s.draining = true;
        s.waiting = 150;
        assertTrue(AlertText.chip(s).length() <= 7);
    }

    @Test public void noDecorativeCharactersAndNoSubtitleText() {
        AlertText.State s = new AlertText.State();
        s.waiting = 2; s.late = 1; s.skipped = 1;
        String all = AlertText.title(s) + AlertText.text(s) + AlertText.detail(s) + AlertText.chip(s);
        for (char c : "›|•`".toCharArray()) assertFalse(all.indexOf(c) >= 0);
    }
}
