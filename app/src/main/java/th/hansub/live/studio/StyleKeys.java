package th.hansub.live.studio;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every setting an overlay profile can hold: its key, kind, allowed range and default. The Studio builds its
 * controls from this table and the codec validates stored values against it, so a value can never be stored
 * outside the range the renderer supports.
 */
public final class StyleKeys {
    private StyleKeys() {}

    public enum Kind { NUMBER, COLOR, FLAG, CHOICE }

    public static final class Spec {
        public final String key;
        public final Kind kind;
        public final float min, max, step, def;
        public final String[] labels;

        Spec(String key, Kind kind, float min, float max, float step, float def, String... labels) {
            this.key = key;
            this.kind = kind;
            this.min = min;
            this.max = max;
            this.step = step;
            this.def = def;
            this.labels = labels;
        }

        /** Clamps and snaps a number to this setting; NaN gives the default. */
        public float clamp(float v) {
            if (Float.isNaN(v) || Float.isInfinite(v)) return def;
            if (kind == Kind.COLOR) return v;
            float c = Math.max(min, Math.min(max, v));
            if (step > 0) c = min + Math.round((c - min) / step) * step;
            return Math.max(min, Math.min(max, c));
        }
    }

    // Text
    public static final String FONT = "font", TEXT_SP = "textSp", SOURCE_SP = "sourceSp", WEIGHT = "weight", LINE = "line",
            ALIGN = "align", LETTER = "letter", OUTLINE = "outline", SHADOW = "shadow", AUTOFIT = "autoFit";
    // Surface
    public static final String TEXT_COLOR = "textColor", SOURCE_COLOR = "sourceColor", BG_COLOR = "bgColor", BG_OPACITY = "bgOpacity",
            BORDER_COLOR = "borderColor", BORDER = "border", RADIUS = "radius", PADDING = "padding", ELEVATION = "elevation",
            SURFACE = "surface";
    // Subtitle
    public static final String DISPLAY = "display", SOURCE_FIRST = "sourceFirst", MAX_LINES = "maxLines", HOLD = "hold";
    // OCR
    public static final String PLACEMENT = "placement", PER_LINE = "perLine", HIGHLIGHT = "highlight";
    // Interaction
    public static final String LOCKED = "locked", TOUCH_THROUGH = "touchThrough", HIDE_EMPTY = "hideEmpty", MINIMIZED = "minimized";
    // Edge effect
    public static final String GLOW_ON = "glowOn", GLOW_WIDTH = "glowWidth";

    public static final int FONT_SANS = 0, FONT_MEDIUM = 1, FONT_SERIF = 2, FONT_CONDENSED = 3;
    public static final int DISPLAY_TRANSLATION = 0, DISPLAY_SOURCE = 1, DISPLAY_BOTH = 2;
    public static final int PLACE_INLINE = 0, PLACE_CALLOUT = 1, PLACE_PANEL = 2;
    public static final int SURFACE_CLEAR = 0, SURFACE_SOLID = 1, SURFACE_GLASS = 2;

    public static final Map<String, Spec> ALL = new LinkedHashMap<>();

    private static void add(Spec s) { ALL.put(s.key, s); }

    static {
        add(new Spec(FONT, Kind.CHOICE, 0, 3, 1, FONT_SANS, "ระบบ", "เรียบ", "มีเชิง", "แคบ"));
        add(new Spec(TEXT_SP, Kind.NUMBER, 12, 48, 1, 20));
        add(new Spec(SOURCE_SP, Kind.NUMBER, 10, 36, 1, 13));
        add(new Spec(WEIGHT, Kind.CHOICE, 0, 2, 1, 2, "ปกติ", "กลาง", "หนา"));
        add(new Spec(LINE, Kind.NUMBER, 1.0f, 1.8f, 0.05f, 1.1f));
        add(new Spec(ALIGN, Kind.CHOICE, 0, 2, 1, 1, "ชิดซ้าย", "กลาง", "ชิดขวา"));
        add(new Spec(LETTER, Kind.NUMBER, 0f, 0.12f, 0.01f, 0f));
        add(new Spec(OUTLINE, Kind.NUMBER, 0f, 4f, 0.5f, 0f));
        add(new Spec(SHADOW, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(AUTOFIT, Kind.FLAG, 0, 1, 1, 1));
        add(new Spec(TEXT_COLOR, Kind.COLOR, 0, 0, 0, 0));
        add(new Spec(SOURCE_COLOR, Kind.COLOR, 0, 0, 0, 0));
        add(new Spec(BG_COLOR, Kind.COLOR, 0, 0, 0, 0));
        add(new Spec(BG_OPACITY, Kind.NUMBER, 0, 100, 1, 88));
        add(new Spec(BORDER_COLOR, Kind.COLOR, 0, 0, 0, 0));
        add(new Spec(BORDER, Kind.NUMBER, 0, 4, 0.5f, 0));
        add(new Spec(RADIUS, Kind.NUMBER, 0, 32, 1, 14));
        add(new Spec(PADDING, Kind.NUMBER, 0, 24, 1, 12));
        add(new Spec(ELEVATION, Kind.NUMBER, 0, 1, 0.1f, 0.3f));
        add(new Spec(SURFACE, Kind.CHOICE, 0, 2, 1, SURFACE_SOLID, "โปร่ง", "ทึบ", "กระจกเบา"));
        add(new Spec(DISPLAY, Kind.CHOICE, 0, 2, 1, DISPLAY_TRANSLATION, "คำแปล", "ต้นฉบับ", "สองภาษา"));
        add(new Spec(SOURCE_FIRST, Kind.FLAG, 0, 1, 1, 1));
        add(new Spec(MAX_LINES, Kind.NUMBER, 1, 8, 1, 3));
        add(new Spec(HOLD, Kind.NUMBER, 0, 10000, 500, 0));
        add(new Spec(PLACEMENT, Kind.CHOICE, 0, 2, 1, PLACE_INLINE, "ทับต้นฉบับ", "กล่องข้างต้นฉบับ", "แผงรวม"));
        add(new Spec(PER_LINE, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(HIGHLIGHT, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(LOCKED, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(TOUCH_THROUGH, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(HIDE_EMPTY, Kind.FLAG, 0, 1, 1, 1));
        add(new Spec(MINIMIZED, Kind.FLAG, 0, 1, 1, 0));
        add(new Spec(GLOW_ON, Kind.FLAG, 0, 1, 1, 1));
        add(new Spec(GLOW_WIDTH, Kind.NUMBER, 1, 6, 0.5f, 2.5f));
    }

    public static Spec spec(String key) { return ALL.get(key); }
}
