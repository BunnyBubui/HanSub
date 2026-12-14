package th.hansub.live.studio;

import java.util.EnumMap;
import java.util.Map;

/**
 * Builds the first profiles from the settings of 0.9 and earlier, so an update keeps what the person chose:
 * subtitle size, opacity and lines, the audio box's A-/A+ scale and bilingual switch, the screen cards' opacity,
 * text size and view, and the edge glow. Only fields that existed are carried; new fields take their defaults.
 */
public final class ProfileMigration {
    private ProfileMigration() {}

    private static float number(Map<String, ?> p, String key, float fallback) {
        Object v = p.get(key);
        if (v instanceof Number) {
            float f = ((Number) v).floatValue();
            return Float.isNaN(f) ? fallback : f;
        }
        return fallback;
    }

    private static boolean flag(Map<String, ?> p, String key, boolean fallback) {
        Object v = p.get(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    public static Map<OverlayTarget, OverlayProfile> fromLegacy(Map<String, ?> p) {
        Map<OverlayTarget, OverlayProfile> out = new EnumMap<>(OverlayTarget.class);
        for (OverlayTarget t : OverlayTarget.values()) out.put(t, OverlayProfile.defaults(t));

        float subScale = number(p, "sub_text", 100) / 100f;
        float subOpacity = number(p, "sub_opacity", 88);
        float subLines = number(p, "sub_lines", 3);
        OverlayProfile sub = out.get(OverlayTarget.SUBTITLE_OCR);
        out.put(OverlayTarget.SUBTITLE_OCR, sub.withStyle(sub.style.with(StyleKeys.TEXT_SP, 20f * subScale)
                .with(StyleKeys.BG_OPACITY, subOpacity).with(StyleKeys.MAX_LINES, subLines)));

        float audioScale = number(p, "overlay_scale", 1f);
        OverlayProfile audio = out.get(OverlayTarget.AUDIO_SUBTITLE);
        out.put(OverlayTarget.AUDIO_SUBTITLE, audio.withStyle(audio.style.with(StyleKeys.TEXT_SP, 16f * audioScale)
                .with(StyleKeys.SOURCE_SP, 11f * audioScale).with(StyleKeys.BG_OPACITY, subOpacity).with(StyleKeys.MAX_LINES, subLines)
                .with(StyleKeys.DISPLAY, flag(p, "sub_bilingual", true) ? StyleKeys.DISPLAY_BOTH : StyleKeys.DISPLAY_TRANSLATION)));

        float cardScale = number(p, "overlay_text", 100) / 100f;
        OverlayProfile screen = out.get(OverlayTarget.SCREEN_OCR);
        out.put(OverlayTarget.SCREEN_OCR, screen.withStyle(screen.style.with(StyleKeys.TEXT_SP, 22f * cardScale)
                .with(StyleKeys.BG_OPACITY, number(p, "overlay_opacity", 92))
                .with(StyleKeys.DISPLAY, number(p, "overlay_view", 0) == 1 ? StyleKeys.DISPLAY_BOTH : StyleKeys.DISPLAY_TRANSLATION)));

        OverlayProfile edge = out.get(OverlayTarget.EDGE);
        out.put(OverlayTarget.EDGE, edge.withStyle(edge.style.with(StyleKeys.GLOW_ON, flag(p, "edge_glow", true))));
        return out;
    }
}
