package th.hansub.live.diagnostics;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Benchmark measures, plain Java so they are unit tested: character error rate for OCR, corpus chrF for
 * translation, and nearest-rank percentiles for latency. None of them is a model confidence.
 */
public final class Metrics {
    private Metrics() {}

    /** Code points of {@code s} without whitespace. */
    static int[] chars(String s) {
        return (s == null ? "" : s).codePoints().filter(c -> !Character.isWhitespace(c)).toArray();
    }

    /** Character error rate: edit distance divided by the reference length, whitespace ignored. 0 is perfect. */
    public static double cer(String reference, String hypothesis) {
        int[] r = chars(reference), h = chars(hypothesis);
        if (r.length == 0) return h.length == 0 ? 0 : 1;
        int[] row = new int[h.length + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= r.length; i++) {
            int prev = row[0];
            row[0] = i;
            for (int j = 1; j <= h.length; j++) {
                int old = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), prev + (r[i - 1] == h[j - 1] ? 0 : 1));
                prev = old;
            }
        }
        return row[h.length] / (double) r.length;
    }

    /** Share of reference characters that appear, in order, in the hypothesis (LCS / reference length). */
    public static double charRecall(String reference, String hypothesis) {
        int[] r = chars(reference), h = chars(hypothesis);
        if (r.length == 0) return 1;
        int[] prev = new int[h.length + 1], cur = new int[h.length + 1];
        for (int i = 1; i <= r.length; i++) {
            for (int j = 1; j <= h.length; j++) {
                cur[j] = r[i - 1] == h[j - 1] ? prev[j - 1] + 1 : Math.max(prev[j], cur[j - 1]);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[h.length] / (double) r.length;
    }

    /**
     * Corpus-level chrF (character n-grams 1..6, β = 2, whitespace removed), 0 to 100. Statistics are summed over
     * all pairs before the score is taken, like sacreBLEU's corpus chrF.
     */
    public static double chrF(List<String> references, List<String> hypotheses) {
        if (references.size() != hypotheses.size()) throw new IllegalArgumentException("pair count");
        final int maxN = 6;
        double beta2 = 4.0;
        long[] match = new long[maxN + 1], hypTotal = new long[maxN + 1], refTotal = new long[maxN + 1];
        for (int k = 0; k < references.size(); k++) {
            int[] r = chars(references.get(k)), h = chars(hypotheses.get(k));
            for (int n = 1; n <= maxN; n++) {
                Map<String, Integer> rg = grams(r, n), hg = grams(h, n);
                for (Map.Entry<String, Integer> e : hg.entrySet()) {
                    Integer c = rg.get(e.getKey());
                    if (c != null) match[n] += Math.min(c, e.getValue());
                    hypTotal[n] += e.getValue();
                }
                for (int c : rg.values()) refTotal[n] += c;
            }
        }
        double pSum = 0, rSum = 0;
        int used = 0;
        for (int n = 1; n <= maxN; n++) {
            if (hypTotal[n] == 0 && refTotal[n] == 0) continue;
            pSum += hypTotal[n] == 0 ? 0 : match[n] / (double) hypTotal[n];
            rSum += refTotal[n] == 0 ? 0 : match[n] / (double) refTotal[n];
            used++;
        }
        if (used == 0) return 0;
        double p = pSum / used, r = rSum / used;
        if (p + r == 0) return 0;
        return 100 * (1 + beta2) * p * r / (beta2 * p + r);
    }

    private static Map<String, Integer> grams(int[] cps, int n) {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i + n <= cps.length; i++) {
            String g = new String(cps, i, n);
            m.merge(g, 1, Integer::sum);
        }
        return m;
    }

    /** Nearest-rank percentile (p in 0..100) of the values; 0 for none. */
    public static long percentile(long[] values, double p) {
        if (values == null || values.length == 0) return 0;
        long[] v = values.clone();
        Arrays.sort(v);
        int rank = (int) Math.ceil(p / 100.0 * v.length);
        return v[Math.max(0, Math.min(v.length - 1, rank - 1))];
    }

    /** Keeps the last {@code size} latency samples for p50/p95; thread-safe. */
    public static final class Window {
        private final long[] ring;
        private int count, next;
        private long total;

        public Window(int size) { ring = new long[Math.max(1, size)]; }

        public synchronized void add(long ms) {
            ring[next] = ms;
            next = (next + 1) % ring.length;
            count = Math.min(ring.length, count + 1);
            total++;
        }

        public synchronized long p(double p) { return percentile(Arrays.copyOf(order(), count), p); }

        public synchronized long total() { return total; }

        private long[] order() {
            long[] out = new long[count];
            for (int i = 0; i < count; i++) out[i] = ring[(next - count + i + ring.length) % ring.length];
            return out;
        }
    }
}
