package th.hansub.live.studio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Built-in looks. Each one really changes the renderer's values (colours, surface, type, placement), so picking a
 * preset in the Studio changes the overlay, not only a thumbnail. "Custom" is whatever the person edited last.
 */
public final class Presets {
    private Presets() {}

    public static final class Preset {
        public final String id, name;
        public final OverlayStyle style;

        Preset(String id, String name, OverlayStyle style) {
            this.id = id;
            this.name = name;
            this.style = style;
        }
    }

    public static final Preset CINEMA = new Preset("cinema", "Cinema", OverlayStyle.EMPTY
            .withColor(StyleKeys.BG_COLOR, 0xff0d0f10).with(StyleKeys.BG_OPACITY, 72).withColor(StyleKeys.TEXT_COLOR, 0xffffffff)
            .withColor(StyleKeys.SOURCE_COLOR, 0xffb9c2c0).with(StyleKeys.RADIUS, 12).with(StyleKeys.PADDING, 12)
            .with(StyleKeys.WEIGHT, 2).with(StyleKeys.ALIGN, 1).with(StyleKeys.SHADOW, true).with(StyleKeys.OUTLINE, 0)
            .with(StyleKeys.BORDER, 0).with(StyleKeys.SURFACE, StyleKeys.SURFACE_SOLID).with(StyleKeys.FONT, StyleKeys.FONT_SANS));

    public static final Preset CLEAN = new Preset("clean", "Clean", OverlayStyle.EMPTY
            .with(StyleKeys.BG_OPACITY, 0).withColor(StyleKeys.TEXT_COLOR, 0xffffffff).withColor(StyleKeys.SOURCE_COLOR, 0xffe6ecea)
            .with(StyleKeys.OUTLINE, 2.5f).with(StyleKeys.SHADOW, true).with(StyleKeys.WEIGHT, 2).with(StyleKeys.ALIGN, 1)
            .with(StyleKeys.BORDER, 0).with(StyleKeys.PADDING, 6).with(StyleKeys.SURFACE, StyleKeys.SURFACE_CLEAR)
            .with(StyleKeys.ELEVATION, 0));

    public static final Preset GLASS = new Preset("glass", "Glass Lite", OverlayStyle.EMPTY
            .withColor(StyleKeys.BG_COLOR, 0xff1c2628).with(StyleKeys.BG_OPACITY, 62).withColor(StyleKeys.TEXT_COLOR, 0xfff4f8f7)
            .withColor(StyleKeys.SOURCE_COLOR, 0xffa9c9c4).withColor(StyleKeys.BORDER_COLOR, 0x40ffffff).with(StyleKeys.BORDER, 1)
            .with(StyleKeys.RADIUS, 20).with(StyleKeys.PADDING, 14).with(StyleKeys.WEIGHT, 1).with(StyleKeys.ALIGN, 1)
            .with(StyleKeys.SURFACE, StyleKeys.SURFACE_GLASS).with(StyleKeys.ELEVATION, 0.5f));

    public static final Preset MANGA = new Preset("manga", "Manga/OCR", OverlayStyle.EMPTY
            .withColor(StyleKeys.BG_COLOR, 0xfffdfdfb).with(StyleKeys.BG_OPACITY, 96).withColor(StyleKeys.TEXT_COLOR, 0xff111314)
            .withColor(StyleKeys.SOURCE_COLOR, 0xff5b6664).withColor(StyleKeys.BORDER_COLOR, 0x33000000).with(StyleKeys.BORDER, 1)
            .with(StyleKeys.RADIUS, 6).with(StyleKeys.PADDING, 4).with(StyleKeys.WEIGHT, 1).with(StyleKeys.ALIGN, 0)
            .with(StyleKeys.TEXT_SP, 15).with(StyleKeys.PLACEMENT, StyleKeys.PLACE_CALLOUT).with(StyleKeys.HIGHLIGHT, true)
            .with(StyleKeys.SURFACE, StyleKeys.SURFACE_SOLID).with(StyleKeys.OUTLINE, 0).with(StyleKeys.SHADOW, false));

    public static final Preset HIGH_CONTRAST = new Preset("contrast", "High Contrast", OverlayStyle.EMPTY
            .withColor(StyleKeys.BG_COLOR, 0xff000000).with(StyleKeys.BG_OPACITY, 100).withColor(StyleKeys.TEXT_COLOR, 0xffffe14d)
            .withColor(StyleKeys.SOURCE_COLOR, 0xffffffff).withColor(StyleKeys.BORDER_COLOR, 0xffffffff).with(StyleKeys.BORDER, 2)
            .with(StyleKeys.RADIUS, 8).with(StyleKeys.PADDING, 12).with(StyleKeys.WEIGHT, 2).with(StyleKeys.TEXT_SP, 22)
            .with(StyleKeys.OUTLINE, 0).with(StyleKeys.SHADOW, false).with(StyleKeys.SURFACE, StyleKeys.SURFACE_SOLID));

    public static List<Preset> builtIn() {
        List<Preset> l = new ArrayList<>();
        Collections.addAll(l, CINEMA, CLEAN, GLASS, MANGA, HIGH_CONTRAST);
        return l;
    }

    public static Preset find(String id) {
        for (Preset p : builtIn()) if (p.id.equals(id)) return p;
        return null;
    }

    /** The default look of each element before the person changes anything. */
    public static OverlayStyle defaults(OverlayTarget t) {
        switch (t) {
            case SCREEN_OCR:
                return OverlayStyle.EMPTY.withColor(StyleKeys.BG_COLOR, 0xff141818).with(StyleKeys.BG_OPACITY, 92)
                        .withColor(StyleKeys.TEXT_COLOR, 0xfff2f5f4).withColor(StyleKeys.SOURCE_COLOR, 0xffa9b8b5)
                        .withColor(StyleKeys.BORDER_COLOR, 0x555cc8b8).with(StyleKeys.BORDER, 1).with(StyleKeys.RADIUS, 6)
                        .with(StyleKeys.PADDING, 4).with(StyleKeys.TEXT_SP, 22).with(StyleKeys.WEIGHT, 0).with(StyleKeys.ALIGN, 0)
                        .with(StyleKeys.LINE, 1.05f).with(StyleKeys.PLACEMENT, StyleKeys.PLACE_INLINE).with(StyleKeys.MAX_LINES, 8);
            case SUBTITLE_OCR:
                return CINEMA.style.with(StyleKeys.TEXT_SP, 20).with(StyleKeys.MAX_LINES, 3)
                        .with(StyleKeys.DISPLAY, StyleKeys.DISPLAY_TRANSLATION).with(StyleKeys.BG_OPACITY, 91);
            case AUDIO_SUBTITLE:
                return CINEMA.style.with(StyleKeys.TEXT_SP, 16).with(StyleKeys.SOURCE_SP, 11).with(StyleKeys.MAX_LINES, 3)
                        .with(StyleKeys.DISPLAY, StyleKeys.DISPLAY_BOTH).with(StyleKeys.BG_OPACITY, 88);
            case CONTROLS:
                return OverlayStyle.EMPTY.with(StyleKeys.BG_OPACITY, 96).with(StyleKeys.RADIUS, 24);
            default:
                return OverlayStyle.EMPTY.with(StyleKeys.GLOW_ON, true).with(StyleKeys.GLOW_WIDTH, 2.5f);
        }
    }
}
