package th.hansub.live.translation;
import org.junit.Test;
import static org.junit.Assert.*;
public class TranslationCacheTest {
    @Test public void lruAndClear(){
        TranslationCache<String> c=new TranslationCache<>(2);
        c.put("a","หนึ่ง"); c.put("b","สอง");
        assertEquals("หนึ่ง",c.get("a"));
        c.put("c","สาม"); assertNull(c.get("b"));
        c.clear(); assertNull(c.get("a"));
    }
    @Test public void validatesThai(){
        assertTrue(TranslationCache.validThai("สวัสดี 123"));
        assertFalse(TranslationCache.validThai("中文"));
        assertFalse(TranslationCache.validThai("   "));
        assertFalse(TranslationCache.validThai("ไทย\u0000"));
        assertFalse(TranslationCache.validThai(null));
    }
    @Test public void emptyCannotReplace(){
        TranslationCache<String> c=new TranslationCache<>(2);
        c.put("a","หนึ่ง"); c.put("a"," ");
        assertEquals("หนึ่ง",c.get("a"));
    }
}
