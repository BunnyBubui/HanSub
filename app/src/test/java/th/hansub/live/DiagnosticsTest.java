package th.hansub.live;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DiagnosticsTest {
    @Test public void captureStatusLosesCaptionText() {
        assertEquals("จับภาพ 1080×2400 • ROI 1 • เฟรม 9",
                DiagnosticsActivity.redact("จับภาพ 1080×2400 • ROI 1 • เฟรม 9 • OCR: 你好 • ไทย: สวัสดี"));
        assertEquals("หยุดจับภาพแล้ว", DiagnosticsActivity.redact("หยุดจับภาพแล้ว"));
        assertEquals("", DiagnosticsActivity.redact(null));
    }
}
