package th.hansub.live.studio;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The look of one floating element as key/value pairs (see {@link StyleKeys}). Immutable: every change returns a
 * new style. Reading always validates: numbers are clamped to their range, NaN or damaged values fall back to
 * the default, unknown keys are ignored. Colours are stored as #AARRGGBB.
 */
public final class OverlayStyle {
    private final TreeMap<String, String> values;

    private OverlayStyle(TreeMap<String, String> values) { this.values = values; }

    public static final OverlayStyle EMPTY = new OverlayStyle(new TreeMap<>());

    static int defaultColor(String key) {
        switch (key) {
            case StyleKeys.TEXT_COLOR: return 0xffffffff;
            case StyleKeys.SOURCE_COLOR: return 0xffb4c8c5;
            case StyleKeys.BG_COLOR: return 0xff101414;
            case StyleKeys.BORDER_COLOR: return 0x405cc8b8;
            default: return 0xff000000;
        }
    }

    public float num(String key) {
        StyleKeys.Spec s = StyleKeys.spec(key);
        if (s == null) throw new IllegalArgumentException("unknown key " + key);
        String raw = values.get(key);
        if (raw == null) return s.def;
        try {
            return s.clamp(Float.parseFloat(raw));
        } catch (NumberFormatException e) {
            return s.def;
        }
    }

    public int choice(String key) { return Math.round(num(key)); }

    public boolean flag(String key) { return num(key) >= 0.5f; }

    public int color(String key) {
        String raw = values.get(key);
        if (raw != null && raw.startsWith("#") && (raw.length() == 9 || raw.length() == 7)) {
            try {
                long c = Long.parseLong(raw.substring(1), 16);
                return raw.length() == 7 ? (int) (0xff000000L | c) : (int) c;
            } catch (NumberFormatException ignored) {
                // falls through to the default
            }
        }
        return defaultColor(key);
    }

    public boolean has(String key) { return values.containsKey(key); }

    public OverlayStyle with(String key, float v) {
        StyleKeys.Spec s = StyleKeys.spec(key);
        if (s == null || s.kind == StyleKeys.Kind.COLOR) throw new IllegalArgumentException("not a number: " + key);
        TreeMap<String, String> m = new TreeMap<>(values);
        float c = s.clamp(v);
        m.put(key, c == Math.rint(c) ? Integer.toString(Math.round(c)) : String.format(Locale.US, "%.3f", c));
        return new OverlayStyle(m);
    }

    public OverlayStyle with(String key, boolean on) { return with(key, on ? 1f : 0f); }

    public OverlayStyle withColor(String key, int argb) {
        StyleKeys.Spec s = StyleKeys.spec(key);
        if (s == null || s.kind != StyleKeys.Kind.COLOR) throw new IllegalArgumentException("not a colour: " + key);
        TreeMap<String, String> m = new TreeMap<>(values);
        m.put(key, String.format(Locale.US, "#%08X", argb));
        return new OverlayStyle(m);
    }

    /** This style with every value of {@code over} on top. */
    public OverlayStyle merge(OverlayStyle over) {
        TreeMap<String, String> m = new TreeMap<>(values);
        m.putAll(over.values);
        return new OverlayStyle(m);
    }

    public String encode() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    /** Reads {@link #encode()} output on top of {@code base}. Unknown keys and unreadable values are dropped. */
    public static OverlayStyle decode(String s, OverlayStyle base) {
        TreeMap<String, String> m = new TreeMap<>(base == null ? EMPTY.values : base.values);
        if (s != null) {
            for (String pair : s.split(";")) {
                int i = pair.indexOf('=');
                if (i <= 0) continue;
                String k = pair.substring(0, i).trim(), v = pair.substring(i + 1).trim();
                StyleKeys.Spec spec = StyleKeys.spec(k);
                if (spec == null || v.isEmpty() || v.length() > 16) continue;
                if (spec.kind == StyleKeys.Kind.COLOR) {
                    if (v.matches("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")) m.put(k, v.toUpperCase(Locale.ROOT));
                } else {
                    try {
                        float f = Float.parseFloat(v);
                        if (!Float.isNaN(f) && !Float.isInfinite(f)) m.put(k, v);
                    } catch (NumberFormatException ignored) {
                        // dropped
                    }
                }
            }
        }
        return new OverlayStyle(m);
    }

    @Override public boolean equals(Object o) { return o instanceof OverlayStyle && ((OverlayStyle) o).values.equals(values); }

    @Override public int hashCode() { return values.hashCode(); }
}
