package th.hansub.live.studio;

import th.hansub.live.geometry.OverlayGeometry;

/** Which floating element a profile belongs to. Each keeps its own style and its own portrait and landscape place. */
public enum OverlayTarget {
    SCREEN_OCR("แปลบนจอ"),
    SUBTITLE_OCR("ซับจากจอ"),
    AUDIO_SUBTITLE("ซับจากเสียง"),
    CONTROLS("แถบควบคุม"),
    EDGE("เส้นขอบ");

    public final String label;

    OverlayTarget(String label) { this.label = label; }

    /** Default place: the screen-OCR panel and audio subtitles near the bottom, screen subtitles near the top (away from the captions being read). */
    public OverlayGeometry defaultGeometry(boolean landscape) {
        switch (this) {
            case SUBTITLE_OCR: return new OverlayGeometry(1, 0.5f, 0.02f, landscape ? 0.62f : 0.96f, 0f, 10, true);
            case CONTROLS: return new OverlayGeometry(1, 0.5f, landscape ? 0.02f : 0.05f, 0.2f, 0f, 10, true);
            case EDGE: return new OverlayGeometry(4, 0.5f, 0.5f, 1f, 1f, 0, false);
            case SCREEN_OCR: return new OverlayGeometry(7, 0.5f, 0.98f, landscape ? 0.6f : 0.96f, 0f, 10, true);
            default: return new OverlayGeometry(7, 0.5f, landscape ? 0.97f : 0.9f, landscape ? 0.7f : 0.96f, 0f, 10, true);
        }
    }

    public static OverlayTarget parse(String name, OverlayTarget fallback) {
        if (name != null) for (OverlayTarget t : values()) if (t.name().equals(name)) return t;
        return fallback;
    }
}
