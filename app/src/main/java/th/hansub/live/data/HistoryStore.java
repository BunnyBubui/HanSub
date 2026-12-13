package th.hansub.live.data;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * Opt-in translation history in one private file of the app. Nothing is written unless the person turned
 * history on (the caller checks that). Entries are kept newest first, capped in number and age, and the
 * whole file can be cleared. Writes go to a temporary file and are renamed into place, so a crash never
 * leaves half a file. Plain Java, so it is tested without Android.
 */
public final class HistoryStore {
    public static final int MAX_ENTRIES = 500;

    public static final class Entry {
        public final long time;
        public final String mode, source, target;

        public Entry(long time, String mode, String source, String target) {
            this.time = time;
            this.mode = mode == null ? "" : mode;
            this.source = source == null ? "" : source;
            this.target = target == null ? "" : target;
        }
    }

    private final File file;
    private final LongSupplier clock;
    private List<Entry> cache;
    /** Size and time of the file when {@link #cache} was read; another instance writing the file makes it stale. */
    private long stamp = Long.MIN_VALUE;

    public HistoryStore(File file, LongSupplier clock) {
        this.file = file;
        this.clock = clock;
    }

    public synchronized void add(String mode, String source, String target) {
        if (source == null || source.trim().isEmpty() || target == null || target.trim().isEmpty()) return;
        List<Entry> list = load();
        if (!list.isEmpty() && list.get(0).source.equals(source) && list.get(0).target.equals(target)) return;
        long now = clock.getAsLong();
        if (!list.isEmpty() && now <= list.get(0).time) now = list.get(0).time + 1;
        list.add(0, new Entry(now, mode, cut(source), cut(target)));
        while (list.size() > MAX_ENTRIES) list.remove(list.size() - 1);
        save(list);
    }

    /** Newest first; entries whose source or translation contains {@code query}. */
    public synchronized List<Entry> list(String query) {
        List<Entry> all = load();
        if (query == null || query.trim().isEmpty()) return new ArrayList<>(all);
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) {
            if (e.source.toLowerCase(Locale.ROOT).contains(q) || e.target.toLowerCase(Locale.ROOT).contains(q)) out.add(e);
        }
        return out;
    }

    public synchronized boolean delete(long time) {
        List<Entry> list = load();
        boolean removed = list.removeIf(e -> e.time == time);
        if (removed) save(list);
        return removed;
    }

    /** Removes entries older than {@code maxAgeMs}; 0 or less keeps everything. Returns how many were removed. */
    public synchronized int prune(long maxAgeMs) {
        if (maxAgeMs <= 0) return 0;
        long limit = clock.getAsLong() - maxAgeMs;
        List<Entry> list = load();
        int before = list.size();
        list.removeIf(e -> e.time < limit);
        if (list.size() != before) save(list);
        return before - list.size();
    }

    public synchronized void clear() {
        cache = new ArrayList<>();
        if (file.exists() && !file.delete()) save(cache);
        stamp = stampNow();
    }

    public synchronized int size() { return load().size(); }

    private static String cut(String s) { return s.length() > 2000 ? s.substring(0, 2000) : s; }

    private long stampNow() { return file.exists() ? file.lastModified() * 31 + file.length() : -1; }

    private List<Entry> load() {
        if (cache != null && stamp == stampNow()) return cache;
        List<Entry> list = new ArrayList<>();
        if (file.exists()) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t", -1);
                    if (f.length != 4) continue;
                    try {
                        list.add(new Entry(Long.parseLong(f[0]), unescape(f[1]), unescape(f[2]), unescape(f[3])));
                    } catch (NumberFormatException ignored) {
                        // a damaged line is skipped, the rest is kept
                    }
                }
            } catch (IOException e) {
                list.clear();
            }
        }
        cache = list;
        stamp = stampNow();
        return list;
    }

    private void save(List<Entry> list) {
        cache = list;
        File dir = file.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) return;
        File tmp = new File(file.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            for (Entry e : list) {
                w.write(e.time + "\t" + escape(e.mode) + "\t" + escape(e.source) + "\t" + escape(e.target) + "\n");
            }
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(file)) {
            file.delete();
            if (!tmp.renameTo(file)) tmp.delete();
        }
        stamp = stampNow();
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "");
    }

    static String unescape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else b.append(c);
        }
        return b.toString();
    }
}
