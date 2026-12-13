package th.hansub.live.translation;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class TranslationCoreTest {
    @Test public void normalizerKeepsPunctuationAndJoinsCjkLines() {
        assertEquals("你好，世界！", TextNormalizer.normalize("你好，\n世界！"));
        assertEquals("我们走吧", TextNormalizer.normalize("我 们​ 走 吧"));
        assertEquals("Hello world 123", TextNormalizer.normalize("  Hello\n\tworld   123 "));
        assertEquals("第3集 Episode 3", TextNormalizer.normalize("第3集\nEpisode 3"));
        assertEquals("", TextNormalizer.normalize(null));
        assertEquals("😀你好", TextNormalizer.normalize("😀你好"));
        // Full-width punctuation is not folded to ASCII (NFC, not NFKC).
        assertTrue(TextNormalizer.normalize("“你好”").contains("“"));
    }

    @Test public void routerDetectsScripts() {
        assertEquals(LanguageRouter.ZH, LanguageRouter.detect("今天天气很好"));
        assertEquals(LanguageRouter.JA, LanguageRouter.detect("今日はいい天気ですね"));
        assertEquals(LanguageRouter.KO, LanguageRouter.detect("안녕하세요"));
        assertEquals(LanguageRouter.EN, LanguageRouter.detect("Hello there"));
        assertEquals(LanguageRouter.TH, LanguageRouter.detect("สวัสดีครับ"));
        assertEquals(LanguageRouter.UNKNOWN, LanguageRouter.detect("123 !!"));
        assertFalse("HanSub's own Thai is never read back", LanguageRouter.readable("สวัสดีครับ", LanguageRouter.AUTO));
        assertTrue(LanguageRouter.readable("第3集", LanguageRouter.ZH));
        assertFalse(LanguageRouter.readable("Hi", LanguageRouter.ZH));
    }

    @Test public void stickyLanguageDoesNotFlipOnShortText() {
        LanguageRouter.Sticky s = new LanguageRouter.Sticky(LanguageRouter.AUTO);
        assertEquals(LanguageRouter.ZH, s.decide("你好吗朋友", LanguageRouter.AUTO));
        assertEquals("one short English word keeps Chinese", LanguageRouter.ZH, s.decide("OK", LanguageRouter.AUTO));
        assertEquals(LanguageRouter.JA, s.decide("ありがとうございます", LanguageRouter.AUTO));
        assertEquals(LanguageRouter.JA, s.current());
        assertEquals("manual choice wins", LanguageRouter.KO, s.decide("你好", LanguageRouter.KO));
    }

    @Test public void glossaryParsesAppliesAndSigns() {
        Glossary g = Glossary.parse("# names\n李明=หลี่หมิง\n师父=อาจารย์\n师父们=บรรดาอาจารย์\nbad line\n=x\n");
        assertEquals(3, g.size());
        assertEquals("หลี่หมิงพบบรรดาอาจารย์และอาจารย์", g.apply("李明" + "遇" .replace("遇", "พบ") + "师父们和师父").replace("和", "และ"));
        assertTrue(g.matches("我是李明"));
        assertFalse(g.matches("你好"));
        String sig = g.signature();
        Glossary g2 = g.with("李明", "หลี่ หมิง");
        assertNotEquals(sig, g2.signature());
        assertEquals(3, g2.size());
        assertEquals(2, g2.without("师父").size());
        assertEquals(1, g.search("หลี่").size());
        assertEquals(g.format(), Glossary.parse(g.format()).format());
        assertEquals("tab separated works too", 1, Glossary.parse("王=หวัง\n").size());
        try {
            g.with("a=b", "x");
            fail();
        } catch (IllegalArgumentException expected) {
            // '=' cannot be part of a source term
        }
    }

    @Test public void ttlCacheExpiresAndEvicts() {
        AtomicLong now = new AtomicLong(0);
        TtlLruCache<String, String> c = new TtlLruCache<>(2, 1000, now::get);
        c.put("a", "1");
        c.put("b", "2");
        assertEquals("1", c.get("a"));
        c.put("c", "3");
        assertNull("least recently used is evicted", c.get("b"));
        now.set(1500);
        assertNull(c.get("a"));
        assertEquals(1, c.hits());
        assertEquals(2, c.misses());
    }

    /** A provider that answers by hand, so tests control order and failures. */
    static final class Fake implements TranslationRouter.Provider {
        final String id;
        final List<TranslationRouter.Callback> pending = new ArrayList<>();
        final List<String> inputs = new ArrayList<>();

        Fake(String id) { this.id = id; }

        @Override public String id() { return id; }

        @Override public void translate(String text, String s, String t, TranslationRouter.Callback cb) {
            inputs.add(text);
            pending.add(cb);
        }

        void answer(int i, String out) { pending.get(i).done(out, null); }

        void fail(int i) { pending.get(i).done(null, new RuntimeException("x")); }
    }

    @Test public void routerSkipsSameLanguageAndEmpty() {
        Fake f = new Fake("mlkit");
        TranslationRouter r = new TranslationRouter(f, null, () -> 0, null, 0);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("你好", "zh", "zh", out::add);
        r.translate("  ", "zh", "th", out::add);
        assertEquals(TranslationRouter.Status.SAME_LANGUAGE, out.get(0).status);
        assertEquals("你好", out.get(0).text);
        assertEquals(TranslationRouter.Status.EMPTY, out.get(1).status);
        assertTrue(f.inputs.isEmpty());
    }

    @Test public void routerCachesAndJoinsDuplicates() {
        Fake f = new Fake("mlkit");
        TranslationRouter r = new TranslationRouter(f, null, () -> 0, null, 0);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("你好", "zh", "th", out::add);
        r.translate("你 好", "zh", "th", out::add);
        assertEquals("identical requests in flight share one call", 1, f.inputs.size());
        f.answer(0, "สวัสดี");
        assertEquals(2, out.size());
        assertEquals(TranslationRouter.Status.OK, out.get(0).status);
        r.translate("你好", "zh", "th", out::add);
        assertEquals(TranslationRouter.Status.CACHED, out.get(2).status);
        assertEquals("สวัสดี", out.get(2).text);
        r.translate("你好", "zh", "en", out::add);
        assertEquals("target is part of the key", 2, f.inputs.size());
    }

    @Test public void routerRetriesOnceThenFallsBack() {
        Fake main = new Fake("mlkit"), backup = new Fake("pivot");
        TranslationRouter r = new TranslationRouter(main, backup, () -> 0, null, 0);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("谢谢", "zh", "th", out::add);
        main.fail(0);
        assertEquals("retried once", 2, main.inputs.size());
        main.fail(1);
        assertEquals(1, backup.inputs.size());
        backup.fail(0);
        assertEquals(1, out.size());
        assertEquals(TranslationRouter.Status.FAILED, out.get(0).status);
        assertEquals("no loop", 2, main.inputs.size());
    }

    @Test public void routerRejectsUntranslatedAndDoesNotCacheIt() {
        Fake f = new Fake("mlkit");
        TranslationRouter r = new TranslationRouter(f, null, () -> 0, null, 0);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("我们走吧", "zh", "th", out::add);
        f.answer(0, "我们走吧");
        assertEquals(TranslationRouter.Status.UNTRANSLATED, out.get(0).status);
        r.translate("我们走吧", "zh", "th", out::add);
        assertEquals("not cached", 2, f.inputs.size());
        f.answer(1, "เราไปกันเถอะ");
        assertEquals(TranslationRouter.Status.OK, out.get(1).status);
        assertEquals(TranslationRouter.Status.OK, TranslationRouter.check("2024", "2024", "th"));
    }

    @Test public void routerTimesOutAndIgnoresLateAnswer() {
        Fake f = new Fake("mlkit");
        List<Runnable> timers = new ArrayList<>();
        TranslationRouter r = new TranslationRouter(f, null, () -> 0, (task, ms) -> { timers.add(task); return () -> {}; }, 1500);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("好的", "zh", "th", out::add);
        timers.get(0).run();
        assertEquals("timeout counts as a failure and is retried", 2, f.inputs.size());
        f.answer(0, "ตกลง");
        assertTrue("late answer of the timed-out attempt is ignored", out.isEmpty());
        f.answer(1, "ได้เลย");
        assertEquals("ได้เลย", out.get(0).text);
    }

    @Test public void glossaryChangesInputAndCacheKey() {
        Fake f = new Fake("mlkit");
        TranslationRouter r = new TranslationRouter(f, null, () -> 0, null, 0);
        r.setGlossary(Glossary.parse("李明=หลี่หมิง"), true);
        List<TranslationRouter.Result> out = new ArrayList<>();
        r.translate("李明来了", "zh", "th", out::add);
        assertEquals("หลี่หมิง来了", f.inputs.get(0));
        f.answer(0, "หลี่หมิงมาแล้ว");
        r.setGlossary(Glossary.parse("李明=ลี่หมิง"), true);
        r.translate("李明来了", "zh", "th", out::add);
        assertEquals("a new glossary misses the old cache entry", 2, f.inputs.size());
    }
}
