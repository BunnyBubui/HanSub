import th.hansub.live.subtitle.SubtitleEvent;
import th.hansub.live.subtitle.SubtitleSession;
import java.util.*;

/**
 * Fixture simulation: subtitle lines arrive every {@code gap} ms, the translator takes {@code cost} ms per line, one at
 * a time. Compares the old rule (every line sent, only the answer for the newest line kept) with SubtitleSession.
 * Prints aggregate numbers only.
 */
public class QueueSim {
    public static void main(String[] a) {
        int lines = 120;
        long[][] cases = {{1000, 600}, {1000, 1500}, {700, 2000}};
        for (long[] c : cases) run(lines, c[0], c[1]);
    }

    static void run(int lines, long gap, long cost) {
        // Old: requests queue up inside the engine (sequential); an answer is used only if no newer line came first.
        long busyUntil = 0; int kept = 0;
        long[] arrive = new long[lines];
        for (int i = 0; i < lines; i++) arrive[i] = i * gap;
        for (int i = 0; i < lines; i++) {
            long start = Math.max(arrive[i], busyUntil), done = start + cost;
            busyUntil = done;
            boolean newer = i + 1 < lines && arrive[i + 1] <= done;
            if (!newer) kept++;
        }
        // New: SubtitleSession with a fake clock and a translator that answers after `cost`.
        final long[] now = {0};
        final List<Object[]> timers = new ArrayList<>();
        final SubtitleSession[] ref = new SubtitleSession[1];
        SubtitleSession.Host host = new SubtitleSession.Host() {
            public long now() { return now[0]; }
            public void translate(SubtitleSession.Job job) { timers.add(new Object[]{now[0] + cost, (Runnable) () -> ref[0].complete(job, "แปล", null)}); }
            public void postDelayed(Runnable r, long ms) { timers.add(new Object[]{now[0] + ms, r}); }
            public boolean transientError(Throwable e) { return true; }
        };
        SubtitleSession s = new SubtitleSession(host, new SubtitleSession.Settings());
        ref[0] = s;
        long liveSum = 0; int liveN = 0;
        long end = lines * gap + 200_000;
        int next = 0;
        Map<Long, Long> seen = new HashMap<>();
        for (long t = 0; t <= end; t += 10) {
            now[0] = t;
            if (next < lines && t >= arrive[next]) { SubtitleEvent e = s.observe(0, "第" + next + "句"); seen.put(e.id, t); next++; }
            for (int i = 0; i < timers.size(); i++) {
                if ((long) timers.get(i)[0] <= t) { Runnable r = (Runnable) timers.remove(i)[1]; i--; r.run(); }
            }
        }
        int translated = 0, late = 0;
        for (SubtitleEvent e : s.events()) if (e.status() == SubtitleEvent.Status.TRANSLATED) { translated++; if (e.late()) late++; else { liveSum += e.completedAt() - e.detectedAt; liveN++; } }
        SubtitleSession.Metrics m = s.metrics();
        System.out.printf("lines=%d gap=%dms cost=%dms | old kept %d/%d (%.0f%%) | new translated %d/%d (late %d, skipped %d) | live latency avg %d ms | wait p50 %d p95 %d ms | max queue %d%n",
                lines, gap, cost, kept, lines, 100.0 * kept / lines, translated, lines, late, m.skipped,
                liveN == 0 ? 0 : liveSum / liveN, m.waitPercentile(0.5), m.waitPercentile(0.95), m.maxDepth);
    }
}
