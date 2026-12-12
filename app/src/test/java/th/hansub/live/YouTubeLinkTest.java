package th.hansub.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import th.hansub.live.share.YouTubeLink;

public class YouTubeLinkTest {
    @Test public void watchAndShortLinks() {
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", YouTubeLink.clean("https://youtu.be/dQw4w9WgXcQ?si=abc"));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", YouTubeLink.clean("ดูอันนี้ https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=30s"));
        assertEquals("https://www.youtube.com/shorts/abcdefghijk", YouTubeLink.clean("https://youtube.com/shorts/abcdefghijk?feature=share"));
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", YouTubeLink.clean("https://www.youtube.com/live/abcdefghijk"));
    }

    @Test public void rejectsOtherHostsAndBadIds() {
        assertNull(YouTubeLink.clean("https://evil.example/watch?v=dQw4w9WgXcQ"));
        assertNull(YouTubeLink.clean("https://youtube.com.evil.example/watch?v=dQw4w9WgXcQ"));
        assertNull(YouTubeLink.clean("https://www.youtube.com/watch?v=short"));
        assertNull(YouTubeLink.clean("https://www.youtube.com/channel/UC123"));
        assertNull(YouTubeLink.clean("ไม่มีลิงก์"));
        assertNull(YouTubeLink.clean(null));
    }
}
