package th.hansub.live.data;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class HistoryStoreTest {
    @Test public void addListSearchDeleteClear() throws Exception {
        File dir = Files.createTempDirectory("hist").toFile();
        File f = new File(dir, "history.tsv");
        AtomicLong now = new AtomicLong(1000);
        HistoryStore s = new HistoryStore(f, now::get);
        s.add("text", "你好", "สวัสดี");
        now.set(2000);
        s.add("screen", "多行\n文本\t制表", "หลาย\nบรรทัด");
        s.add("screen", "多行\n文本\t制表", "หลาย\nบรรทัด");
        assertEquals("an immediate duplicate is not added twice", 2, s.size());
        HistoryStore reread = new HistoryStore(f, now::get);
        assertEquals("多行\n文本\t制表", reread.list(null).get(0).source);
        assertEquals(1, reread.list("สวัส").size());
        assertTrue(reread.delete(1000));
        assertEquals(1, reread.size());
        reread.clear();
        assertEquals(0, new HistoryStore(f, now::get).size());
        s.add("text", "", "x");
        assertEquals(0, s.size());
    }

    @Test public void pruneAndCap() throws Exception {
        File f = new File(Files.createTempDirectory("hist").toFile(), "h.tsv");
        AtomicLong now = new AtomicLong(0);
        HistoryStore s = new HistoryStore(f, now::get);
        for (int i = 0; i < HistoryStore.MAX_ENTRIES + 20; i++) {
            now.set(i * 10L);
            s.add("text", "句" + i, "ประโยค" + i);
        }
        assertEquals(HistoryStore.MAX_ENTRIES, s.size());
        now.set(100_000);
        assertTrue(s.prune(100_000 - 5000) > 0);
        assertEquals(0, s.prune(0));
        assertEquals("a\\tb", HistoryStore.escape("a\tb"));
        assertEquals("a\tb\nc\\", HistoryStore.unescape("a\\tb\\nc\\\\"));
    }
}
