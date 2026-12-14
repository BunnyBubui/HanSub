package th.hansub.live.translation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import th.hansub.live.core.PipelineContracts;

public class SentenceChainTest {
    @Test public void shortLineIsOnePiece() {
        assertEquals(List.of("你好"), SentenceChain.split("你好"));
        assertTrue(SentenceChain.split("  ").isEmpty());
    }

    @Test public void splitsAfterSentenceMarks() {
        assertEquals(List.of("今天的天气真好啊。", "我们现在就出发吧！", "你确定吗？"),
                SentenceChain.split("今天的天气真好啊。我们现在就出发吧！你确定吗？"));
    }

    @Test public void tinyPiecesJoinTheirNeighbour() {
        List<String> p = SentenceChain.split("我们现在就出发吧。好。然后一起去那边看看吧。");
        assertEquals(2, p.size());
        assertEquals("好。", p.get(0).substring(p.get(0).length() - 2));
    }

    @Test public void longPieceIsCutAtCommas() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append("这是一段很长的没有句号的话语，");
        List<String> p = SentenceChain.split(b.toString());
        assertTrue(p.size() > 1);
        for (String x : p) assertTrue(x.length() <= SentenceChain.MAX_PIECE + 15);
    }

    @Test public void growingCaptionOnlyTranslatesTheNewSentence() {
        final List<String> asked = new ArrayList<>();
        final java.util.Map<String, String> cache = new java.util.HashMap<>();
        PipelineContracts.TranslationEngine engine = new PipelineContracts.TranslationEngine() {
            @Override public void translate(String text, PipelineContracts.Result<String> cb) {
                String hit = cache.get(text);
                if (hit == null) {
                    asked.add(text);
                    hit = "T(" + text.length() + ")";
                    cache.put(text, hit);
                }
                cb.complete(hit, null);
            }

            @Override public void close() { }
        };
        final String[] out = new String[1];
        SentenceChain.translate(engine, "今天的天气真好啊。我们现在就出发吧！", (t, e) -> out[0] = t);
        assertEquals(2, asked.size());
        SentenceChain.translate(engine, "今天的天气真好啊。我们现在就出发吧！你确定要这样做吗？", (t, e) -> out[0] = t);
        assertEquals("only the new sentence was sent", 3, asked.size());
        assertEquals(3, out[0].split(" ").length);
    }

    @Test public void firstFailureEndsTheChain() {
        PipelineContracts.TranslationEngine engine = new PipelineContracts.TranslationEngine() {
            @Override public void translate(String text, PipelineContracts.Result<String> cb) {
                cb.complete(null, new RuntimeException("x"));
            }

            @Override public void close() { }
        };
        final Throwable[] err = new Throwable[1];
        SentenceChain.translate(engine, "今天的天气真好啊。我们现在就出发吧！", (t, e) -> err[0] = e);
        assertTrue(err[0] != null);
    }
}
