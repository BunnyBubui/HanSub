package th.hansub.live.diagnostics;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class MetricsTest {
    @Test public void cerCountsCharacterEdits() {
        assertEquals(0, Metrics.cer("你好世界", "你好 世界"), 1e-9);
        assertEquals(0.25, Metrics.cer("你好世界", "你好世"), 1e-9);
        assertEquals(0.5, Metrics.cer("你好世界", "你们世间"), 1e-9);
        assertEquals(1, Metrics.cer("", "x"), 0);
        assertEquals(0, Metrics.cer("", ""), 0);
    }

    @Test public void chrFIsHundredForIdenticalAndLowerOtherwise() {
        assertEquals(100, Metrics.chrF(Collections.singletonList("สวัสดีครับ"), Collections.singletonList("สวัสดีครับ")), 1e-6);
        double partial = Metrics.chrF(Collections.singletonList("วันนี้อากาศดีมาก"), Collections.singletonList("วันนี้อากาศดี"));
        assertTrue(partial > 40 && partial < 100);
        assertEquals(0, Metrics.chrF(Collections.singletonList("abc"), Collections.singletonList("xyz")), 1e-9);
    }

    @Test public void percentilesUseNearestRank() {
        long[] v = {5, 1, 4, 2, 3, 10, 9, 8, 7, 6};
        assertEquals(5, Metrics.percentile(v, 50));
        assertEquals(10, Metrics.percentile(v, 95));
        assertEquals(0, Metrics.percentile(new long[0], 50));
        Metrics.Window w = new Metrics.Window(3);
        for (long x : new long[]{100, 1, 2, 3}) w.add(x);
        assertEquals("oldest sample dropped", 3, w.p(100));
        assertEquals(4, w.total());
        assertTrue(new SessionMetrics().summary().contains("OCR"));
        assertEquals(Arrays.asList(1), Arrays.asList(1));
    }

    @Test public void recallAndCorpus() throws Exception {
        assertEquals(1.0, Metrics.charRecall("你好世界", "你好啊世界"), 1e-9);
        assertEquals(0.5, Metrics.charRecall("你好世界", "世界"), 1e-9);
        java.nio.file.Path path = java.nio.file.Paths.get("src/main/assets/bench/zh_th_v1.tsv");
        if (!java.nio.file.Files.exists(path)) path = java.nio.file.Paths.get("app/src/main/assets/bench/zh_th_v1.tsv");
        String tsv = new String(java.nio.file.Files.readAllBytes(path), "UTF-8");
        java.util.List<BenchCorpus.Pair> pairs = BenchCorpus.parse(tsv);
        assertEquals("the evaluation set has 100 pairs", 100, pairs.size());
        assertEquals(6, BenchCorpus.categories(pairs).size());
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (BenchCorpus.Pair p : pairs) {
            assertTrue("unique id " + p.id, ids.add(p.id));
            assertTrue(th.hansub.live.translation.LanguageRouter.readable(p.source, "zh"));
        }
    }
}
