package th.hansub.live.geometry;

import th.hansub.live.tracking.Box;

/**
 * What an overlay can know about the screen at one moment, all in pixels:
 * the display size, where the overlay window really is on the display, the system bars and cutout that cover
 * that window (as thicknesses measured from the window's own edges), the density and a revision number that
 * changes whenever any of it changes (rotation, insets, split screen). Immutable, plain Java.
 */
public final class ViewportMetrics {
    public final int displayW, displayH;
    /** The overlay window in display pixels. */
    public final Box window;
    /** Thickness of bars and cutout on each edge of the window (left, top, right, bottom), window-local. */
    public final Box insets;
    public final float density;
    public final int revision;

    public ViewportMetrics(int displayW, int displayH, Box window, Box insets, float density, int revision) {
        if (displayW <= 0 || displayH <= 0 || window == null || density <= 0) throw new IllegalArgumentException("viewport");
        this.displayW = displayW;
        this.displayH = displayH;
        this.window = window;
        this.insets = insets == null ? new Box(0, 0, 0, 0) : new Box(Math.max(0, insets.left), Math.max(0, insets.top),
                Math.max(0, insets.right), Math.max(0, insets.bottom));
        this.density = density;
        this.revision = revision;
    }

    /** A window that covers the whole display, with the given bar thicknesses. */
    public static ViewportMetrics fullScreen(int w, int h, int barLeft, int barTop, int barRight, int barBottom, float density, int revision) {
        return new ViewportMetrics(w, h, new Box(0, 0, w, h), new Box(barLeft, barTop, barRight, barBottom), density, revision);
    }

    public boolean landscape() { return displayW > displayH; }

    public int dp(float v) { return Math.round(v * density); }

    @Override public boolean equals(Object o) {
        if (!(o instanceof ViewportMetrics)) return false;
        ViewportMetrics m = (ViewportMetrics) o;
        return m.displayW == displayW && m.displayH == displayH && m.window.equals(window) && m.insets.equals(insets) && m.density == density;
    }

    @Override public int hashCode() { return window.hashCode() * 31 + insets.hashCode(); }
}
