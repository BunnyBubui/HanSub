package th.hansub.live.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The bundled evaluation pairs (assets/bench/zh_th_v1.tsv): id, category, Chinese, Thai reference. */
public final class BenchCorpus {
    public static final String ASSET = "bench/zh_th_v1.tsv";

    public static final class Pair {
        public final String id, category, source, reference;

        Pair(String id, String category, String source, String reference) {
            this.id = id;
            this.category = category;
            this.source = source;
            this.reference = reference;
        }
    }

    private BenchCorpus() {}

    public static List<Pair> parse(String tsv) {
        List<Pair> out = new ArrayList<>();
        if (tsv == null) return out;
        for (String line : tsv.split("\\r?\\n")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\t", -1);
            if (f.length != 4 || f[2].trim().isEmpty() || f[3].trim().isEmpty()) continue;
            out.add(new Pair(f[0].trim(), f[1].trim(), f[2].trim(), f[3].trim()));
        }
        return Collections.unmodifiableList(out);
    }

    public static List<String> categories(List<Pair> pairs) {
        List<String> out = new ArrayList<>();
        for (Pair p : pairs) if (!out.contains(p.category)) out.add(p.category);
        return out;
    }
}
