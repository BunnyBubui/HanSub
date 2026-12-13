package th.hansub.live.tracking;

/**
 * Captions that appear a few characters at a time ("你终" then "你终于来了") are one line, not several.
 * {@link #continues} says when a new caption grows the previous one, so the caller updates that line
 * (its translation and its exported text) instead of adding a duplicate.
 */
public final class SubtitleMerger {
    private String last = "";

    public synchronized boolean continues(String text) {
        String t = text == null ? "" : text.trim();
        boolean grows = false;
        if (!last.isEmpty() && t.length() > last.length()) {
            if (t.startsWith(last)) grows = true;
            else if (last.length() >= 4) {
                String head = t.substring(0, Math.min(t.length(), last.length()));
                grows = TextSimilarity.similarity(head, last) >= 0.75;
            }
        }
        last = t;
        return grows;
    }

    public synchronized void reset() { last = ""; }
}
