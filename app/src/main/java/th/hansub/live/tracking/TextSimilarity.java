package th.hansub.live.tracking;

/** Edit distance and a 0..1 similarity, by code point so Chinese characters count as one each. */
public final class TextSimilarity {
    private TextSimilarity() {}

    public static int distance(String a, String b) {
        int[] x = a.codePoints().toArray(), y = b.codePoints().toArray();
        int[] row = new int[y.length + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= x.length; i++) {
            int prev = row[0];
            row[0] = i;
            for (int j = 1; j <= y.length; j++) {
                int old = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), prev + (x[i - 1] == y[j - 1] ? 0 : 1));
                prev = old;
            }
        }
        return row[y.length];
    }

    public static double similarity(String a, String b) {
        if (a == null || b == null) return 0;
        int n = Math.max(a.codePointCount(0, a.length()), b.codePointCount(0, b.length()));
        return n == 0 ? 1 : 1 - distance(a, b) / (double) n;
    }
}
