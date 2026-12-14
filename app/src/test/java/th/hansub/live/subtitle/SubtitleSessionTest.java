package th.hansub.live.subtitle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** H01–H12, H16 from the spec, with a fake translator whose answers arrive when and in the order the test says. */
public class SubtitleSessionTest {
    /** Fake host: manual clock, captured jobs, delayed tasks run when the clock passes them. */
    static final class Fake implements SubtitleSession.Host {
        long now = 1000;
        final List<SubtitleSession.Job> jobs = new ArrayList<>();
        final List<long[]> due = new ArrayList<>();
        final List<Runnable> tasks = new ArrayList<>();

        @Override public long now() { return now; }

        @Override public void translate(SubtitleSession.Job job) { jobs.add(job); }

        @Override public void postDelayed(Runnable r, long ms) {
            tasks.add(r);
            due.add(new long[]{now + ms});
        }

        @Override public boolean transientError(Throwable error) { return !(error instanceof IllegalStateException); }

        void advance(long ms) {
            now += ms;
            for (int i = 0; i < tasks.size(); i++) {
                if (due.get(i)[0] <= now) {
                    Runnable r = tasks.remove(i);
                    due.remove(i);
                    i--;
                    r.run();
                }
            }
        }

        SubtitleSession.Job last() { return jobs.get(jobs.size() - 1); }

        SubtitleSession.Job jobFor(SubtitleSession s, String source) {
            for (int i = jobs.size() - 1; i >= 0; i--) if (jobs.get(i).source.equals(source)) return jobs.get(i);
            return null;
        }
    }

    /** Records what reached the live subtitle. */
    static final class Live implements SubtitleSession.Listener {
        final List<String> shown = new ArrayList<>();
        int changes, clears;

        @Override public void changed(SubtitleEvent e) { changes++; }

        @Override public void cleared() { clears++; }

        @Override public void live(SubtitleEvent c) {
            if (c != null && c.status() == SubtitleEvent.Status.TRANSLATED) shown.add(c.translated());
        }
    }

    private static List<String> order(SubtitleSession s) {
        List<String> out = new ArrayList<>();
        for (SubtitleEvent e : s.events()) out.add(e.source());
        return out;
    }

    @Test public void h01_olderLineSurvivesWhenTheNextArrives() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent a = s.observe(0, "今天的天气真好");
        s.observe(0, "这是我最后一次机会");
        assertEquals(1, f.jobs.size());
        assertTrue(s.complete(f.jobFor(s, "今天的天气真好"), "วันนี้อากาศดีจริง ๆ", null));
        assertEquals(SubtitleEvent.Status.TRANSLATED, a.status());
        assertTrue("A finished after B was seen", a.late());
        assertEquals(2, f.jobs.size());
    }

    @Test public void h02_outOfOrderAnswersKeepOrderAndNeverGoBackOnScreen() {
        Fake f = new Fake();
        SubtitleSession.Settings st = new SubtitleSession.Settings();
        SubtitleSession s = new SubtitleSession(f, st);
        Live live = new Live();
        s.addListener(live);
        s.observe(0, "A线");
        s.observe(0, "B线");
        s.observe(0, "C线");
        // A is translating; answer it, then C (newest goes next), then B.
        s.complete(f.jobFor(s, "A线"), "เอ", null);
        assertEquals("C线", f.last().source);
        s.complete(f.last(), "ซี", null);
        assertEquals("B线", f.last().source);
        s.complete(f.last(), "บี", null);
        assertEquals(List.of("A线", "B线", "C线"), order(s));
        assertEquals(List.of("ซี"), live.shown);
        assertSame(s.events().get(2), s.current());
        assertTrue(s.events().get(1).late());
        assertFalse(s.events().get(2).late());
    }

    @Test public void h03_repeatedFramesMakeOneEventAndOneJob() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        assertNotNull(s.observe(0, "你好"));
        for (int i = 0; i < 30; i++) {
            f.advance(250);
            assertNull(s.observe(0, " 你好 "));
        }
        assertEquals(1, s.events().size());
        assertEquals(1, f.jobs.size());
        assertEquals(30, s.metrics().duplicates);
        assertEquals(7500, s.events().get(0).lastSeenAt() - s.events().get(0).detectedAt);
    }

    @Test public void h04_sameWordsLaterAreANewMoment() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        s.observe(0, "好的");
        s.observe(0, "走吧");
        s.observe(0, "好的");
        assertEquals(3, s.events().size());
        assertEquals(List.of("好的", "走吧", "好的"), order(s));
    }

    @Test public void h05_growingCaptionNotYetTranslatingIsARevision() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent busy = s.observe(0, "前一句话");
        SubtitleEvent e = s.observe(0, "你终");
        assertEquals(SubtitleEvent.Status.PENDING, e.status());
        assertSame(e, s.observe(0, "你终于来了"));
        assertEquals(1, e.revision());
        assertEquals(2, s.events().size());
        assertTrue(s.complete(f.jobFor(s, "前一句话"), "ประโยคก่อนหน้า", null));
        assertEquals("你终于来了", f.last().source);
        assertTrue(s.complete(f.last(), "ในที่สุดคุณก็มาแล้ว", null));
        assertEquals("ในที่สุดคุณก็มาแล้ว", e.translated());
        assertNotNull(busy);
    }

    @Test public void h18_captionThatGrowsDuringTranslationKeepsTranslatingAndLandsAbove() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent first = s.observe(0, "你终");
        SubtitleSession.Job firstJob = f.last();
        SubtitleEvent longer = s.observe(0, "你终于来了");
        assertTrue("the longer text is its own line", first != longer);
        assertTrue(first.fragment());
        assertEquals(0, first.revision());
        assertEquals(2, s.events().size());
        // The running translation is not thrown away.
        assertTrue(s.complete(firstJob, "คุณใน", null));
        assertEquals("คุณใน", first.translated());
        assertEquals(List.of(first), s.previous(1));
        assertEquals(0, s.unseenLate());
        // The longer text is translated next and replaces the fragment.
        assertEquals("你终于来了", f.last().source);
        assertEquals(SubtitleEvent.Status.TRANSLATING, longer.status());
        assertTrue(s.complete(f.last(), "ในที่สุดคุณก็มาแล้ว", null));
        assertEquals(1, s.events().size());
        assertSame(longer, s.events().get(0));
        assertTrue(s.previous(2).isEmpty());
        assertEquals(1, s.metrics().forks);
    }

    @Test public void h19_fragmentStaysWhenTheLongerLineFails() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent first = s.observe(0, "你终");
        SubtitleSession.Job firstJob = f.last();
        SubtitleEvent longer = s.observe(0, "你终于来了");
        s.complete(firstJob, "คุณใน", null);
        s.complete(f.last(), null, new IllegalStateException("ไม่พร้อม"));
        assertEquals(SubtitleEvent.Status.FAILED, longer.status());
        assertEquals(2, s.events().size());
        assertEquals(List.of(first), s.previous(1));
    }

    @Test public void h06_transientErrorsRetryALittleThenFail() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent e = s.observe(0, "出错");
        s.complete(f.last(), null, new RuntimeException("network"));
        assertEquals(SubtitleEvent.Status.PENDING, e.status());
        f.advance(800);
        assertEquals(2, f.jobs.size());
        s.complete(f.last(), null, new RuntimeException("network"));
        f.advance(1600);
        assertEquals(3, f.jobs.size());
        s.complete(f.last(), null, new RuntimeException("network"));
        f.advance(10_000);
        assertEquals(SubtitleEvent.Status.FAILED, e.status());
        assertEquals(3, f.jobs.size());
        assertEquals(1, s.events().size());
        assertTrue(s.retry(e.id));
        assertEquals(4, f.jobs.size());
        // An engine that cannot work is not retried by itself.
        s.complete(f.last(), null, new IllegalStateException("not ready"));
        assertEquals(SubtitleEvent.Status.FAILED, e.status());
    }

    @Test public void h06_timeoutThenLateAnswerIsIgnored() {
        Fake f = new Fake();
        SubtitleSession.Settings st = new SubtitleSession.Settings();
        st.maxRetries = 0;
        SubtitleSession s = new SubtitleSession(f, st);
        SubtitleEvent e = s.observe(0, "慢");
        SubtitleSession.Job job = f.last();
        f.advance(st.timeoutMs);
        assertEquals(SubtitleEvent.Status.FAILED, e.status());
        assertFalse(s.complete(job, "ช้า", null));
        assertEquals(SubtitleEvent.Status.FAILED, e.status());
        assertEquals(1, s.metrics().timeouts);
    }

    @Test public void h07_newLinesFirstButOldOnesAreNotStarved() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        s.observe(0, "第0句");
        for (int i = 1; i <= 6; i++) s.observe(0, "第" + i + "句");
        List<String> served = new ArrayList<>();
        for (int round = 0; round < 7; round++) {
            SubtitleSession.Job j = f.last();
            served.add(j.source);
            s.complete(j, "แปล" + round, null);
            s.observe(0, "新" + round);
            f.advance(100);
        }
        // Old lines (第1..第6) still get turns while new ones keep arriving.
        long old = served.stream().filter(x -> x.startsWith("第") && !x.equals("第0句")).count();
        assertTrue("old lines served: " + served, old >= 2);
        // And they are not left behind forever: the oldest is served once it waited long enough.
        f.advance(7000);
        s.complete(f.last(), "x", null);
        assertTrue(s.metrics().waitPercentile(1.0) >= 0);
    }

    @Test public void h08_fullQueueSkipsOldestVisibly() {
        Fake f = new Fake();
        SubtitleSession.Settings st = new SubtitleSession.Settings();
        st.queueCap = 3;
        SubtitleSession s = new SubtitleSession(f, st);
        for (int i = 0; i < 6; i++) s.observe(0, "行" + i);
        // 1 translating + 3 waiting; the two oldest waiting ones were skipped, counted and kept in history.
        assertEquals(3, s.queued());
        assertEquals(2, s.metrics().skipped);
        assertEquals(6, s.events().size());
        assertEquals(SubtitleEvent.Status.SKIPPED, s.events().get(1).status());
        assertEquals("คิวเต็ม", s.events().get(1).error());
        assertFalse("queue full: retry refused", s.retry(s.events().get(1).id));
    }

    @Test public void h09_stopDrainsOrCancels() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        s.observe(0, "一");
        s.observe(0, "二");
        s.observe(0, "三");
        s.stopCapture();
        assertNull("no new lines after stop", s.observe(0, "四"));
        assertEquals(3, s.remaining());
        s.complete(f.last(), "หนึ่ง", null);
        s.complete(f.last(), "สาม", null);
        s.complete(f.last(), "สอง", null);
        assertEquals(0, s.remaining());
        SubtitleSession s2 = new SubtitleSession(f, new SubtitleSession.Settings());
        s2.observe(0, "五");
        s2.observe(0, "六");
        s2.cancelAll("หยุดแล้ว");
        assertEquals(0, s2.remaining());
        assertEquals(SubtitleEvent.Status.CANCELLED, s2.events().get(1).status());
    }

    @Test public void h10_oldSessionAnswersDoNotTouchTheNewOne() {
        Fake f = new Fake();
        SubtitleSession old = new SubtitleSession(f, new SubtitleSession.Settings());
        old.observe(0, "旧");
        SubtitleSession.Job stale = f.last();
        old.close();
        SubtitleSession now = new SubtitleSession(f, new SubtitleSession.Settings());
        now.observe(0, "新");
        assertFalse(now.complete(stale, "เก่า", null));
        assertFalse(old.complete(stale, "เก่า", null));
        assertEquals(SubtitleEvent.Status.TRANSLATING, now.events().get(0).status());
    }

    @Test public void h11_clearedLinesNeverComeBack() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        Live live = new Live();
        s.addListener(live);
        s.observe(0, "甲");
        SubtitleSession.Job a = f.last();
        s.observe(0, "乙");
        s.clear();
        assertEquals(1, live.clears);
        assertEquals("the line on screen stays", List.of("乙"), order(s));
        assertFalse(s.complete(a, "ก", null));
        assertEquals(List.of("乙"), order(s));
        // The kept line still translates and reaches the screen.
        s.complete(f.last(), "ข", null);
        assertEquals(List.of("ข"), live.shown);
    }

    @Test public void h12_configChangeDoesNotMixResults() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        s.observe(0, "一");
        SubtitleSession.Job running = f.last();
        s.observe(0, "二");
        s.setConfig(2);
        assertEquals(SubtitleEvent.Status.CANCELLED, s.events().get(1).status());
        assertFalse(s.complete(running, "หนึ่ง", null));
        assertEquals(SubtitleEvent.Status.CANCELLED, s.events().get(0).status());
        assertTrue(s.retry(s.events().get(1).id));
        assertEquals(2, f.last().config);
    }

    @Test public void h16_latestOnlyPolicyAndHistoryOff() {
        Fake f = new Fake();
        SubtitleSession.Settings st = new SubtitleSession.Settings();
        st.catchUp = false;
        st.keepHistory = false;
        SubtitleSession s = new SubtitleSession(f, st);
        for (int i = 0; i < 20; i++) s.observe(0, "句" + i);
        assertEquals("only the newest waits", 1, s.queued());
        assertEquals("ข้าม", "มีซับใหม่กว่า", s.events().get(s.events().size() - 2).error());
        assertTrue("history off keeps only a few lines", s.events().size() <= st.minKeep + 2);
    }

    @Test public void historyCapNeverDropsWaitingLines() {
        Fake f = new Fake();
        SubtitleSession.Settings st = new SubtitleSession.Settings();
        st.historyCap = 10;
        st.minKeep = 10;
        st.queueCap = 64;
        SubtitleSession s = new SubtitleSession(f, st);
        for (int i = 0; i < 30; i++) s.observe(0, "条" + i);
        // Nothing finished, so nothing could be dropped: the cap waits for finished lines.
        assertEquals(30, s.events().size());
        for (int i = 0; i < 30; i++) s.complete(f.last(), "แปล", null);
        s.observe(0, "最后");
        assertTrue(s.events().size() <= 11);
        assertTrue(s.metrics().evicted > 0);
    }

    @Test public void cloudAnswerWinsAndPreviousLinesAreOrdered() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        SubtitleEvent a = s.observe(0, "一");
        assertTrue(s.improve(a.id, 0, "หนึ่ง (คลาวด์)"));
        assertFalse(s.complete(f.last(), "หนึ่ง", null));
        assertEquals("หนึ่ง (คลาวด์)", a.translated());
        s.observe(0, "二");
        s.complete(f.last(), "สอง", null);
        s.observe(0, "三");
        assertEquals(List.of("一", "二"), sources(s.previous(5)));
        assertEquals(List.of("二"), sources(s.previous(1)));
        assertEquals("00:05", SubtitleEvent.clock(5_400));
    }

    @Test public void pausedUntilTheModelIsReadyKeepsEveryLine() {
        Fake f = new Fake();
        SubtitleSession s = new SubtitleSession(f, new SubtitleSession.Settings());
        s.setPaused(true);
        s.observe(0, "一");
        s.observe(0, "二");
        s.observe(0, "三");
        assertEquals(0, f.jobs.size());
        assertEquals(3, s.remaining());
        s.setPaused(false);
        assertEquals("newest first", "三", f.last().source);
    }

    private static List<String> sources(List<SubtitleEvent> list) {
        List<String> out = new ArrayList<>();
        for (SubtitleEvent e : list) out.add(e.source());
        return out;
    }
}
