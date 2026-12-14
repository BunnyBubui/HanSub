package th.hansub.live.studio;

import th.hansub.live.geometry.OverlayGeometry;

/**
 * The full profile of one floating element: its style, its place in portrait and in landscape, and the schema
 * version. Stored as one line: {@code v=1|style|portrait|landscape}. Unknown or damaged parts fall back to the
 * defaults of that element, so an update or a bad value never loses the rest of the profile.
 */
public final class OverlayProfile {
    public static final int SCHEMA = 1;

    public final OverlayTarget target;
    public final OverlayStyle style;
    public final OverlayGeometry portrait, landscape;

    public OverlayProfile(OverlayTarget target, OverlayStyle style, OverlayGeometry portrait, OverlayGeometry landscape) {
        this.target = target;
        this.style = style == null ? Presets.defaults(target) : style;
        this.portrait = portrait == null ? target.defaultGeometry(false) : portrait;
        this.landscape = landscape == null ? target.defaultGeometry(true) : landscape;
    }

    public static OverlayProfile defaults(OverlayTarget t) {
        return new OverlayProfile(t, Presets.defaults(t), t.defaultGeometry(false), t.defaultGeometry(true));
    }

    public OverlayGeometry geometry(boolean landscapeNow) { return landscapeNow ? landscape : portrait; }

    public OverlayProfile withStyle(OverlayStyle s) { return new OverlayProfile(target, s, portrait, landscape); }

    public OverlayProfile withGeometry(boolean land, OverlayGeometry g) {
        return land ? new OverlayProfile(target, style, portrait, g) : new OverlayProfile(target, style, g, landscape);
    }

    public String encode() {
        return "v=" + SCHEMA + "|" + style.encode() + "|" + portrait.encode() + "|" + landscape.encode();
    }

    public static OverlayProfile decode(OverlayTarget t, String s) {
        OverlayProfile d = defaults(t);
        if (s == null || !s.startsWith("v=")) return d;
        String[] f = s.split("\\|", -1);
        if (f.length != 4) return d;
        int version;
        try {
            version = Integer.parseInt(f[0].substring(2));
        } catch (NumberFormatException e) {
            return d;
        }
        // A newer schema written by a later version: keep what this version understands.
        if (version < 1) return d;
        return new OverlayProfile(t, OverlayStyle.decode(f[1], d.style),
                OverlayGeometry.decode(f[2], d.portrait), OverlayGeometry.decode(f[3], d.landscape));
    }
}
