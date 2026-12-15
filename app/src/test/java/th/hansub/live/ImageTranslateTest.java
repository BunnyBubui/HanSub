package th.hansub.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ImageTranslateTest {
    @Test public void sampleSizeKeepsSmallImagesWhole() {
        assertEquals(1, ImageTranslateActivity.sampleSize(1080, 2400, 2048));
        assertEquals(1, ImageTranslateActivity.sampleSize(4000, 3000, 2048));
    }

    @Test public void sampleSizeHalvesLargePhotos() {
        assertEquals(2, ImageTranslateActivity.sampleSize(8000, 6000, 2048));
        assertEquals(8, ImageTranslateActivity.sampleSize(16384, 100, 2048));
    }

    @Test public void hanDetection() {
        assertTrue(SubText.hasHan("我们终于见面了"));
        assertTrue(SubText.hasHan("Menu 菜单"));
        assertFalse(SubText.hasHan("Hello 123"));
        assertFalse(SubText.hasHan("สวัสดี"));
        assertFalse(SubText.hasHan(null));
    }

    @Test public void latinWordDetection() {
        assertTrue(ImageTranslateActivity.latinWords("Exit"));
        assertTrue(ImageTranslateActivity.latinWords("Menu\n2F"));
        assertFalse(ImageTranslateActivity.latinWords("A1 2 3"));
        assertFalse(ImageTranslateActivity.latinWords("สวัสดี"));
    }
}
