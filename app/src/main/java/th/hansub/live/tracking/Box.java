package th.hansub.live.tracking;

/** An immutable rectangle in pixels: left and top inclusive, right and bottom exclusive. Plain Java so tests run without Android. */
public final class Box {
    public final int left, top, right, bottom;

    public Box(int left, int top, int right, int bottom) {
        this.left = Math.min(left, right);
        this.top = Math.min(top, bottom);
        this.right = Math.max(left, right);
        this.bottom = Math.max(top, bottom);
    }

    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public long area() { return (long) width() * height(); }
    public boolean empty() { return width() <= 0 || height() <= 0; }
    public int centerX() { return (left + right) / 2; }
    public int centerY() { return (top + bottom) / 2; }

    public Box intersect(Box o) {
        int l = Math.max(left, o.left), t = Math.max(top, o.top), r = Math.min(right, o.right), b = Math.min(bottom, o.bottom);
        return r > l && b > t ? new Box(l, t, r, b) : null;
    }

    public boolean intersects(Box o) { return intersect(o) != null; }

    public Box union(Box o) {
        return new Box(Math.min(left, o.left), Math.min(top, o.top), Math.max(right, o.right), Math.max(bottom, o.bottom));
    }

    /** Intersection over union, 0 to 1. */
    public double iou(Box o) {
        Box i = intersect(o);
        if (i == null) return 0;
        long inter = i.area();
        long uni = area() + o.area() - inter;
        return uni <= 0 ? 0 : inter / (double) uni;
    }

    /** Share of this box covered by {@code o}, 0 to 1. */
    public double coveredBy(Box o) {
        Box i = intersect(o);
        return i == null || area() == 0 ? 0 : i.area() / (double) area();
    }

    public Box offset(int dx, int dy) { return new Box(left + dx, top + dy, right + dx, bottom + dy); }

    public Box inset(int m) { return new Box(left - m, top - m, right + m, bottom + m); }

    /** Clamped to 0..w by 0..h; may come back empty. */
    public Box clamp(int w, int h) {
        return new Box(Math.max(0, Math.min(w, left)), Math.max(0, Math.min(h, top)),
                Math.max(0, Math.min(w, right)), Math.max(0, Math.min(h, bottom)));
    }

    /** Scales every edge by sx and sy, then adds the offset; used to map capture pixels to screen pixels. */
    public Box map(double sx, double sy, int ox, int oy) {
        return new Box((int) Math.floor(left * sx) + ox, (int) Math.floor(top * sy) + oy,
                (int) Math.ceil(right * sx) + ox, (int) Math.ceil(bottom * sy) + oy);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Box)) return false;
        Box b = (Box) o;
        return b.left == left && b.top == top && b.right == right && b.bottom == bottom;
    }

    @Override public int hashCode() { return ((left * 31 + top) * 31 + right) * 31 + bottom; }

    @Override public String toString() { return "[" + left + "," + top + "," + right + "," + bottom + "]"; }
}
