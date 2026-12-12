package th.hansub.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class TranscriptTest {
    @Test public void keepsOrderAndReplacesBetterTranslations() {
        Transcript.begin(10_000);
        Transcript.put("a", "你好", "สวัสดี", 11_000);
        Transcript.put("b", "别走", "อย่าไป", 13_500);
        Transcript.update("a", "สวัสดีครับ");
        Transcript.put("b", "", "อย่าเพิ่งไป", 99_000);
        Transcript.put("c", "空", "  ", 14_000);
        List<Transcript.Line> l = Transcript.snapshot();
        assertEquals(2, l.size());
        assertEquals("สวัสดีครับ", l.get(0).thai);
        assertEquals(1000, l.get(0).atMs);
        assertEquals("อย่าเพิ่งไป", l.get(1).thai);
        assertEquals("别走", l.get(1).chinese);
        assertEquals(3500, l.get(1).atMs);
    }

    @Test public void srtAndVttUseTheRightClock() {
        Transcript.begin(0);
        Transcript.put("a", "你好", "สวัสดี", 1_000);
        Transcript.put("b", "再见", "ลาก่อน", 2_000);
        List<Transcript.Line> l = Transcript.snapshot();
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nสวัสดี\n\n2\n00:00:02,000 --> 00:00:03,620\nลาก่อน\n\n",
                Transcript.srt(l, false));
        String vtt = Transcript.vtt(l, true);
        assertTrue(vtt.startsWith("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n你好\nสวัสดี\n"));
        assertEquals("[00:00:01] 你好 — สวัสดี\n[00:00:02] 再见 — ลาก่อน\n", Transcript.txt(l, true));
        assertEquals("01:02:03,004", Transcript.stamp(3_723_004L, ','));
    }

    @Test public void staysBounded() {
        Transcript.begin(0);
        for (int i = 0; i < Transcript.MAX + 10; i++) Transcript.put("k" + i, "", "x", i);
        assertEquals(Transcript.MAX, Transcript.size());
        assertEquals(10, Transcript.snapshot().get(0).atMs);
    }
}
