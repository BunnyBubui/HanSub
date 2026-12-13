package th.hansub.live.tracking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps a stable id for each piece of text on screen across OCR passes. A new pass is matched to the
 * previous regions by overlap (IoU), text similarity and how far the box moved. Matched text keeps its id
 * and its translation; changed text keeps its id but needs a new translation; text that is gone is removed.
 * Nothing is moved by guesswork: a region that cannot be matched is dropped and read again.
 */
public final class RegionTracker {
    /** One tracked piece of text. Immutable; a change produces a new object with the same id. */
    public static final class Region {
        public final long id;
        public final Box box;
        public final String text;
        /** Goes up each time the text under this id changes, so a late translation of the old text is dropped. */
        public final int version;

        Region(long id, Box box, String text, int version) {
            this.id = id;
            this.box = box;
            this.text = text;
            this.version = version;
        }
    }

    /** What OCR found in one pass. */
    public static final class Seen {
        public final Box box;
        public final String text;

        public Seen(Box box, String text) {
            this.box = box;
            this.text = text == null ? "" : text;
        }
    }

    /** The result of one pass. */
    public static final class Update {
        public final List<Region> added = new ArrayList<>(), changed = new ArrayList<>(), moved = new ArrayList<>(),
                kept = new ArrayList<>();
        public final List<Long> removed = new ArrayList<>();

        /** Regions that need a translation (new or changed text). */
        public List<Region> needsTranslation() {
            List<Region> out = new ArrayList<>(added);
            out.addAll(changed);
            return out;
        }
    }

    /** Texts at least this similar are treated as the same text read again (OCR jitter on unchanged pixels). */
    public static final double SAME_TEXT = 0.9;

    private final Map<Long, Region> regions = new LinkedHashMap<>();
    private long nextId = 1;

    public synchronized List<Region> regions() { return new ArrayList<>(regions.values()); }

    public synchronized Region get(long id) { return regions.get(id); }

    public synchronized void clear() { regions.clear(); }

    /** Removes one region (for example when its translation box is hidden as stale). */
    public synchronized void remove(long id) { regions.remove(id); }

    /**
     * Matches one OCR pass against the regions kept so far.
     *
     * @param seen     text found in this pass, in frame pixels
     * @param scanned  areas this pass actually read, or null when the whole frame was read
     * @param occluded areas covered by HanSub's own visible overlay; text there cannot be seen, so regions there are kept
     */
    public synchronized Update reconcile(List<Seen> seen, List<Box> scanned, List<Box> occluded) {
        Update u = new Update();
        List<Region> prev = new ArrayList<>(regions.values());
        List<long[]> pairs = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        for (int p = 0; p < prev.size(); p++) {
            for (int s = 0; s < seen.size(); s++) {
                double score = score(prev.get(p), seen.get(s));
                if (score > 0) {
                    pairs.add(new long[]{p, s});
                    scores.add(score);
                }
            }
        }
        Integer[] order = new Integer[pairs.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(scores.get(b), scores.get(a)));
        boolean[] usedPrev = new boolean[prev.size()], usedSeen = new boolean[seen.size()];
        for (Integer k : order) {
            int p = (int) pairs.get(k)[0], s = (int) pairs.get(k)[1];
            if (usedPrev[p] || usedSeen[s]) continue;
            usedPrev[p] = true;
            usedSeen[s] = true;
            Region old = prev.get(p);
            Seen now = seen.get(s);
            if (TextSimilarity.similarity(old.text, now.text) >= SAME_TEXT) {
                Region r = new Region(old.id, now.box, old.text, old.version);
                regions.put(r.id, r);
                if (old.box.iou(now.box) < 0.9) u.moved.add(r);
                else u.kept.add(r);
            } else {
                Region r = new Region(old.id, now.box, now.text, old.version + 1);
                regions.put(r.id, r);
                u.changed.add(r);
            }
        }
        for (int p = 0; p < prev.size(); p++) {
            if (usedPrev[p]) continue;
            Region old = prev.get(p);
            boolean hidden = covered(old.box, occluded);
            boolean read = scanned == null || touches(old.box, scanned);
            if (read && !hidden) {
                regions.remove(old.id);
                u.removed.add(old.id);
            } else {
                u.kept.add(old);
            }
        }
        for (int s = 0; s < seen.size(); s++) {
            if (usedSeen[s]) continue;
            Seen now = seen.get(s);
            if (now.text.trim().isEmpty() || now.box.empty()) continue;
            Region r = new Region(nextId++, now.box, now.text, 0);
            regions.put(r.id, r);
            u.added.add(r);
        }
        return u;
    }

    /** 0 when the two cannot be the same text; otherwise higher is a better match. */
    static double score(Region old, Seen now) {
        double iou = old.box.iou(now.box);
        double sim = TextSimilarity.similarity(old.text, now.text);
        int h = Math.max(1, Math.max(old.box.height(), now.box.height()));
        double dist = Math.hypot(old.box.centerX() - now.box.centerX(), old.box.centerY() - now.box.centerY());
        boolean overlap = iou >= 0.3;
        // Same text a little further away: the page moved (scroll) and the text came along.
        boolean followed = sim >= 0.85 && dist <= h * 3.0;
        if (!overlap && !followed) return 0;
        return 0.55 * iou + 0.45 * sim;
    }

    private static boolean covered(Box b, List<Box> areas) {
        if (areas == null) return false;
        for (Box a : areas) if (b.coveredBy(a) >= 0.5) return true;
        return false;
    }

    private static boolean touches(Box b, List<Box> areas) {
        for (Box a : areas) if (a.intersects(b)) return true;
        return false;
    }

    /** Regions in reading order: top to bottom, then left to right on the same line. */
    public static List<Region> readingOrder(List<Region> in) {
        List<Region> out = new ArrayList<>(in);
        Collections.sort(out, (a, b) -> {
            int line = Math.max(1, Math.min(a.box.height(), b.box.height()) / 2);
            if (Math.abs(a.box.top - b.box.top) > line) return Integer.compare(a.box.top, b.box.top);
            return Integer.compare(a.box.left, b.box.left);
        });
        return out;
    }
}
