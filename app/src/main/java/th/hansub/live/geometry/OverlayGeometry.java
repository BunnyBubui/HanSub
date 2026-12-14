package th.hansub.live.geometry;

import java.util.Locale;

/**
 * Where a floating box sits, independent of screen size: one of nine anchors, the anchor point as a share of
 * the safe area, the width (and optionally the height) as a share of the safe area, the safe margin in dp and
 * whether it snaps to edges. Portrait and landscape keep separate values. Immutable; every value is checked,
 * so a damaged or old stored value falls back to the default instead of placing a box off screen.
 */
public final class OverlayGeometry {
    /** Anchors: 0 top-left, 1 top, 2 top-right, 3 left, 4 centre, 5 right, 6 bottom-left, 7 bottom, 8 bottom-right. */
    public final int anchor;
    public final float x, y, width, height;
    public final int marginDp;
    public final boolean snap;

    public static final float MIN_WIDTH = 0.2f, MIN_HEIGHT = 0.08f;

    public OverlayGeometry(int anchor, float x, float y, float width, float height, int marginDp, boolean snap) {
        this.anchor = anchor >= 0 && anchor <= 8 ? anchor : 7;
        this.x = unit(x, 0.5f);
        this.y = unit(y, 0.9f);
        this.width = Float.isNaN(width) || Float.isInfinite(width) ? 0.9f : Math.max(MIN_WIDTH, Math.min(1f, width));
        // 0 means "as tall as the text needs".
        this.height = Float.isNaN(height) || Float.isInfinite(height) || height <= 0f ? 0f : Math.max(MIN_HEIGHT, Math.min(1f, height));
        this.marginDp = Math.max(0, Math.min(48, marginDp));
        this.snap = snap;
    }

    private static float unit(float v, float fallback) {
        return Float.isNaN(v) || Float.isInfinite(v) ? fallback : Math.max(0f, Math.min(1f, v));
    }

    public int column() { return anchor % 3; }

    public int row() { return anchor / 3; }

    public boolean autoHeight() { return height <= 0f; }

    public OverlayGeometry withAnchor(int a) {
        // Moving the anchor keeps the box where it is visually: the anchor point jumps to the matching edge.
        float nx = a % 3 == 0 ? 0f : a % 3 == 1 ? 0.5f : 1f, ny = a / 3 == 0 ? 0f : a / 3 == 1 ? 0.5f : 1f;
        return new OverlayGeometry(a, nx, ny, width, height, marginDp, snap);
    }

    public OverlayGeometry withPosition(float nx, float ny) { return new OverlayGeometry(anchor, nx, ny, width, height, marginDp, snap); }

    public OverlayGeometry withSize(float w, float h) { return new OverlayGeometry(anchor, x, y, w, h, marginDp, snap); }

    public OverlayGeometry withMargin(int dp) { return new OverlayGeometry(anchor, x, y, width, height, dp, snap); }

    public OverlayGeometry withSnap(boolean s) { return new OverlayGeometry(anchor, x, y, width, height, marginDp, s); }

    public String encode() {
        return String.format(Locale.US, "%d,%.4f,%.4f,%.4f,%.4f,%d,%d", anchor, x, y, width, height, marginDp, snap ? 1 : 0);
    }

    /** Reads {@link #encode()} output; anything unreadable gives {@code fallback}. */
    public static OverlayGeometry decode(String s, OverlayGeometry fallback) {
        if (s == null) return fallback;
        String[] f = s.split(",", -1);
        if (f.length != 7) return fallback;
        try {
            return new OverlayGeometry(Integer.parseInt(f[0].trim()), Float.parseFloat(f[1]), Float.parseFloat(f[2]),
                    Float.parseFloat(f[3]), Float.parseFloat(f[4]), Integer.parseInt(f[5].trim()), "1".equals(f[6].trim()));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override public boolean equals(Object o) {
        return o instanceof OverlayGeometry && ((OverlayGeometry) o).encode().equals(encode());
    }

    @Override public int hashCode() { return encode().hashCode(); }
}
