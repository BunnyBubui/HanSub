package th.hansub.live;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The settled lines of the current session, in memory only, so the person can export them as subtitles.
 * Nothing is written to disk unless they press export. A new session (mic or screen) starts it afresh.
 * A line can be replaced by a better translation later, so lines are kept by key.
 */
public final class Transcript {
    private Transcript() {}

    public static final class Line {
        public final long atMs;
        public final String chinese;
        public final String thai;

        Line(long atMs, String chinese, String thai) {
            this.atMs = atMs;
            this.chinese = chinese == null ? "" : chinese;
            this.thai = thai == null ? "" : thai;
        }
    }

    static final int MAX = 3000;
    private static final LinkedHashMap<String, Line> LINES = new LinkedHashMap<>();
    private static long startedAt = -1;

    /** Starts a new session at {@code now} (elapsed-realtime milliseconds) and forgets the old one. */
    public static synchronized void begin(long now) {
        LINES.clear();
        startedAt = now;
    }

    public static synchronized void clear() {
        LINES.clear();
    }

    /** Adds a line, or replaces the Thai of a line with the same key while keeping its time. */
    public static synchronized void put(String key, String chinese, String thai, long now) {
        if (thai == null || thai.trim().isEmpty()) return;
        if (startedAt < 0) startedAt = now;
        Line old = LINES.get(key);
        if (old != null) {
            LINES.put(key, new Line(old.atMs, chinese == null || chinese.isEmpty() ? old.chinese : chinese, thai.trim()));
            return;
        }
        LINES.put(key, new Line(Math.max(0, now - startedAt), chinese == null ? "" : chinese.trim(), thai.trim()));
        while (LINES.size() > MAX) {
            Iterator<Map.Entry<String, Line>> it = LINES.entrySet().iterator();
            it.next();
            it.remove();
        }
    }

    /** Replaces only the Thai of a line already kept. */
    public static synchronized void update(String key, String thai) {
        Line old = LINES.get(key);
        if (old != null && thai != null && !thai.trim().isEmpty()) LINES.put(key, new Line(old.atMs, old.chinese, thai.trim()));
    }

    public static synchronized List<Line> snapshot() {
        return new ArrayList<>(LINES.values());
    }

    public static synchronized int size() {
        return LINES.size();
    }

    // ---- formats ------------------------------------------------------------------------------

    /** How long a line stays up: by length, 1.5 to 7 s, and never past the next line. */
    static long endOf(List<Line> lines, int i) {
        Line l = lines.get(i);
        long end = l.atMs + Math.max(1500, Math.min(7000, 1200 + 70L * l.thai.length()));
        if (i + 1 < lines.size()) end = Math.min(end, lines.get(i + 1).atMs);
        return Math.max(end, l.atMs + 500);
    }

    static String stamp(long ms, char sep) {
        long h = ms / 3_600_000, m = ms / 60_000 % 60, s = ms / 1000 % 60, f = ms % 1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d", h, m, s, sep, f);
    }

    private static String body(Line l, boolean withChinese) {
        String th = l.thai.replace("\r", "");
        if (!withChinese || l.chinese.isEmpty()) return th;
        return l.chinese.replace("\r", "").replace('\n', ' ') + "\n" + th;
    }

    public static String srt(List<Line> lines, boolean withChinese) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            sb.append(i + 1).append('\n')
              .append(stamp(lines.get(i).atMs, ',')).append(" --> ").append(stamp(endOf(lines, i), ',')).append('\n')
              .append(body(lines.get(i), withChinese)).append("\n\n");
        }
        return sb.toString();
    }

    public static String vtt(List<Line> lines, boolean withChinese) {
        StringBuilder sb = new StringBuilder("WEBVTT\n\n");
        for (int i = 0; i < lines.size(); i++) {
            // "-->" inside a cue would end it early, so it is softened.
            String text = body(lines.get(i), withChinese).replace("-->", "->");
            sb.append(stamp(lines.get(i).atMs, '.')).append(" --> ").append(stamp(endOf(lines, i), '.')).append('\n')
              .append(text).append("\n\n");
        }
        return sb.toString();
    }

    public static String txt(List<Line> lines, boolean withChinese) {
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) {
            sb.append('[').append(stamp(l.atMs, '.'), 0, 8).append("] ");
            if (withChinese && !l.chinese.isEmpty()) sb.append(l.chinese).append(" — ");
            sb.append(l.thai).append('\n');
        }
        return sb.toString();
    }
}
