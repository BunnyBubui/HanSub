package th.hansub.live.geometry;

import java.util.List;

import th.hansub.live.tracking.Box;

/**
 * Measures, places and clamps every floating box. Whatever asks for a size or place (a drag, a resize, a text
 * measurement, an animation target, a restore after rotation), the answer always lies wholly inside the safe area,
 * including padding, border and handles that the caller adds through {@code extra}.
 */
public final class OverlayLayoutResolver {
    private OverlayLayoutResolver() {}

    /** The pseudocode contract of the spec: size clamped into [min(min, max), max], then position clamped. */
    public static Box clamp(Box requested, int minW, int minH, Box safe) {
        int maxW = safe.width(), maxH = safe.height();
        int w = Math.max(Math.min(minW, maxW), Math.min(requested.width(), maxW));
        int h = Math.max(Math.min(minH, maxH), Math.min(requested.height(), maxH));
        int x = Math.max(safe.left, Math.min(requested.left, safe.right - w));
        int y = Math.max(safe.top, Math.min(requested.top, safe.bottom - h));
        return new Box(x, y, x + w, y + h);
    }

    /** True when {@code b} lies wholly inside {@code safe}. */
    public static boolean inside(Box b, Box safe) {
        return b.left >= safe.left && b.top >= safe.top && b.right <= safe.right && b.bottom <= safe.bottom;
    }

    /**
     * Turns a stored geometry into a box in display pixels. {@code contentHeight} is what the text needs at the
     * chosen width (used when the geometry has automatic height); {@code minW}/{@code minH} keep controls usable.
     */
    public static Box place(OverlayGeometry g, Box safe, int contentHeight, int minW, int minH) {
        return place(g, safe, 0, contentHeight, minW, minH);
    }

    /**
     * Like {@link #place(OverlayGeometry, Box, int, int, int)} but a box that hugs its text: with an automatic height
     * and a {@code contentWidth} above zero, the box is as wide as the text needs, never wider than the saved width
     * (the saved width is the most the box may use). The anchor stays where it was, so it grows from the same edge.
     */
    public static Box place(OverlayGeometry g, Box safe, int contentWidth, int contentHeight, int minW, int minH) {
        int w = Math.round(g.width * safe.width());
        if (g.autoHeight() && contentWidth > 0) w = Math.max(Math.min(minW, w), Math.min(w, contentWidth));
        int h = g.autoHeight() ? contentHeight : Math.round(g.height * safe.height());
        int ax = safe.left + Math.round(g.x * safe.width()), ay = safe.top + Math.round(g.y * safe.height());
        int left = ax - (g.column() == 0 ? 0 : g.column() == 1 ? w / 2 : w);
        int top = ay - (g.row() == 0 ? 0 : g.row() == 1 ? h / 2 : h);
        return clamp(new Box(left, top, left + w, top + h), minW, minH, safe);
    }

    /** The geometry that would place a box at {@code box} (after a drag or resize), keeping the anchor. */
    public static OverlayGeometry capture(OverlayGeometry g, Box box, Box safe, boolean fixedHeight) {
        float sw = Math.max(1, safe.width()), sh = Math.max(1, safe.height());
        int ax = g.column() == 0 ? box.left : g.column() == 1 ? box.centerX() : box.right;
        int ay = g.row() == 0 ? box.top : g.row() == 1 ? box.centerY() : box.bottom;
        return new OverlayGeometry(g.anchor, (ax - safe.left) / sw, (ay - safe.top) / sh, box.width() / sw,
                fixedHeight ? box.height() / sh : 0f, g.marginDp, g.snap);
    }

    /** Pulls a box onto an edge or the centre line when it comes within {@code threshold} pixels of it. */
    public static Box snap(Box b, Box safe, int threshold) {
        int dx = 0, dy = 0;
        if (Math.abs(b.left - safe.left) <= threshold) dx = safe.left - b.left;
        else if (Math.abs(safe.right - b.right) <= threshold) dx = safe.right - b.right;
        else if (Math.abs(b.centerX() - safe.centerX()) <= threshold) dx = safe.centerX() - b.centerX();
        if (Math.abs(b.top - safe.top) <= threshold) dy = safe.top - b.top;
        else if (Math.abs(safe.bottom - b.bottom) <= threshold) dy = safe.bottom - b.bottom;
        else if (Math.abs(b.centerY() - safe.centerY()) <= threshold) dy = safe.centerY() - b.centerY();
        return b.offset(dx, dy);
    }

    /** Placements tried for a translation next to its source text. */
    public enum Side { ON, BELOW, ABOVE, RIGHT, LEFT }

    /**
     * Where to put a translation card of size w×h for the source text at {@code source}: on top of it (inline), or
     * below, above, right or left, whichever fits the safe area and covers the fewest other cards (and is closest).
     * With {@code inlineFirst} the inline place wins whenever it fits. The result is always inside {@code safe}.
     */
    public static Box callout(Box source, int w, int h, Box safe, List<Box> occupied, boolean inlineFirst, int gap) {
        Box best = null;
        long bestCost = Long.MAX_VALUE;
        for (Side s : Side.values()) {
            // A callout never sits on its own source text; inline does.
            if (s == Side.ON && !inlineFirst) continue;
            Box c = candidate(s, source, w, h, gap);
            boolean fits = inside(c, safe);
            Box placed = clamp(c, Math.min(w, safe.width()), Math.min(h, safe.height()), safe);
            long cost = 0;
            if (!fits) cost += 10_000_000L + Math.abs(placed.left - c.left) + Math.abs(placed.top - c.top);
            for (Box o : occupied) {
                Box i = placed.intersect(o);
                if (i != null) cost += i.area();
            }
            if (s == Side.ON && inlineFirst && fits) cost -= 1;
            if (s != Side.ON) {
                Box i = placed.intersect(source);
                // A callout should leave the source readable.
                if (i != null) cost += i.area() * 2L;
                cost += s.ordinal();
            }
            if (cost < bestCost) {
                bestCost = cost;
                best = placed;
            }
        }
        return best;
    }

    private static Box candidate(Side s, Box src, int w, int h, int gap) {
        switch (s) {
            case BELOW: return new Box(src.left, src.bottom + gap, src.left + w, src.bottom + gap + h);
            case ABOVE: return new Box(src.left, src.top - gap - h, src.left + w, src.top - gap);
            case RIGHT: return new Box(src.right + gap, src.top, src.right + gap + w, src.top + h);
            case LEFT: return new Box(src.left - gap - w, src.top, src.left - gap, src.top + h);
            default: return new Box(src.left, src.top, src.left + w, src.top + h);
        }
    }
}
