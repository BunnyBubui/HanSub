package th.hansub.live.translation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Terms the person wants translated a fixed way: character names, places, kinship terms, martial-arts words.
 * Stored as plain "source=target" lines, the same format the older "character names" box used, so both stay
 * in sync. For on-device engines the source term is replaced before translating (longest term first, never
 * inside another replaced term); cloud engines receive the list as a glossary instead. Immutable.
 */
public final class Glossary {
    public static final int MAX_ENTRIES = 500, MAX_SOURCE = 64, MAX_TARGET = 128;

    public static final class Entry {
        public final String source, target;

        public Entry(String source, String target) {
            this.source = source.trim();
            this.target = target.trim();
        }
    }

    private final List<Entry> entries;
    private final List<Entry> longestFirst;
    private final String signature;

    private Glossary(List<Entry> list) {
        entries = Collections.unmodifiableList(new ArrayList<>(list));
        List<Entry> sorted = new ArrayList<>(list);
        sorted.sort((a, b) -> Integer.compare(b.source.length(), a.source.length()));
        longestFirst = sorted;
        signature = sign(format());
    }

    public static final Glossary EMPTY = new Glossary(Collections.emptyList());

    /** Reads "source=target" lines; blank lines and lines starting with # are skipped, later duplicates win. */
    public static Glossary parse(String raw) {
        LinkedHashMap<String, Entry> map = new LinkedHashMap<>();
        if (raw != null) {
            for (String line : raw.split("\\r?\\n")) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                int split = l.indexOf('=');
                if (split < 0) split = l.indexOf('\t');
                if (split <= 0 || split >= l.length() - 1) continue;
                Entry e = new Entry(l.substring(0, split), l.substring(split + 1));
                if (!valid(e)) continue;
                map.remove(e.source);
                map.put(e.source, e);
                if (map.size() > MAX_ENTRIES) map.remove(map.keySet().iterator().next());
            }
        }
        return new Glossary(new ArrayList<>(map.values()));
    }

    static boolean valid(Entry e) {
        return !e.source.isEmpty() && !e.target.isEmpty() && e.source.length() <= MAX_SOURCE && e.target.length() <= MAX_TARGET
                && e.source.indexOf('\n') < 0 && e.target.indexOf('\n') < 0 && e.source.indexOf('=') < 0;
    }

    public List<Entry> entries() { return entries; }

    public int size() { return entries.size(); }

    public String format() {
        StringBuilder b = new StringBuilder();
        for (Entry e : entries) b.append(e.source).append('=').append(e.target).append('\n');
        return b.toString();
    }

    /** Short fingerprint of the whole list; part of every cache key, so editing a term retranslates. */
    public String signature() { return signature; }

    public Map<String, String> asMap() {
        Map<String, String> m = new LinkedHashMap<>();
        for (Entry e : entries) m.put(e.source, e.target);
        return m;
    }

    /** A new glossary with {@code source} set to {@code target} (added, or replaced in place). */
    public Glossary with(String source, String target) {
        Entry n = new Entry(source, target);
        if (!valid(n)) throw new IllegalArgumentException("invalid term");
        List<Entry> list = new ArrayList<>();
        boolean replaced = false;
        for (Entry e : entries) {
            if (e.source.equals(n.source)) {
                list.add(n);
                replaced = true;
            } else list.add(e);
        }
        if (!replaced) {
            if (list.size() >= MAX_ENTRIES) throw new IllegalStateException("glossary full");
            list.add(n);
        }
        return new Glossary(list);
    }

    public Glossary without(String source) {
        List<Entry> list = new ArrayList<>();
        for (Entry e : entries) if (!e.source.equals(source)) list.add(e);
        return new Glossary(list);
    }

    /** Entries whose source or target contains {@code q} (case-insensitive for Latin). */
    public List<Entry> search(String q) {
        if (q == null || q.trim().isEmpty()) return entries;
        String needle = q.trim().toLowerCase(Locale.ROOT);
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) {
            if (e.source.toLowerCase(Locale.ROOT).contains(needle) || e.target.toLowerCase(Locale.ROOT).contains(needle)) out.add(e);
        }
        return out;
    }

    /** Replaces each source term with its target, longest term first, left to right, without overlapping. */
    public String apply(String text) {
        if (text == null || entries.isEmpty()) return text;
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        outer:
        while (i < text.length()) {
            for (Entry e : longestFirst) {
                if (text.startsWith(e.source, i)) {
                    out.append(e.target);
                    i += e.source.length();
                    continue outer;
                }
            }
            out.append(text.charAt(i));
            i++;
        }
        return out.toString();
    }

    /** True when the text contains at least one source term. */
    public boolean matches(String text) {
        if (text == null) return false;
        for (Entry e : entries) if (text.contains(e.source)) return true;
        return false;
    }

    private static String sign(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 0x100000001b3L;
        return Long.toHexString(h);
    }
}
