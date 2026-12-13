package th.hansub.live.tracking;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Cheap change detection between two captured frames. Each frame is reduced to a small grid of average
 * brightness (a few hundred cells), so comparing two frames costs microseconds and no bitmap is kept.
 * Cells under HanSub's own overlay are masked out, so the translation boxes never count as a change.
 * It also guesses a vertical scroll: if shifting the old grid by some rows explains the new one much better
 * than no shift, the change is a scroll rather than new content.
 */
public final class FrameDiffer {
    /** A cell counts as changed when its brightness moves by more than this (0..255). */
    public static final int CELL_THRESHOLD = 14;

    public final int cols, rows;
    private int[] previous;

    public FrameDiffer(int cols, int rows) {
        if (cols < 2 || rows < 2) throw new IllegalArgumentException("grid too small");
        this.cols = cols;
        this.rows = rows;
    }

    /** Grid that keeps cells near-square for a frame of w×h, with about {@code across} cells on the short side. */
    public static FrameDiffer forFrame(int w, int h, int across) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("bad frame");
        int shortSide = Math.min(w, h), longSide = Math.max(w, h);
        int a = Math.max(4, across), b = Math.max(4, (int) Math.round(a * (longSide / (double) shortSide)));
        return w <= h ? new FrameDiffer(a, b) : new FrameDiffer(b, a);
    }

    /**
     * Average brightness per cell from an RGBA buffer that follows the given row and pixel strides (no padding is
     * assumed). Four points are sampled per cell, enough to see text appear or a page move.
     */
    public int[] grid(ByteBuffer bytes, int rowStride, int pixelStride, int w, int h) {
        if (pixelStride < 3 || rowStride <= 0 || w <= 0 || h <= 0) throw new IllegalArgumentException("layout");
        int[] g = new int[cols * rows];
        for (int cy = 0; cy < rows; cy++) {
            for (int cx = 0; cx < cols; cx++) {
                int sum = 0;
                for (int k = 0; k < 4; k++) {
                    int px = (int) (((long) cx * 4 + 1 + (k & 1) * 2) * w / (cols * 4L));
                    int py = (int) (((long) cy * 4 + 1 + (k >> 1) * 2) * h / (rows * 4L));
                    int i = py * rowStride + px * pixelStride;
                    if (i + 2 >= bytes.limit()) continue;
                    sum += ((bytes.get(i) & 255) * 77 + (bytes.get(i + 1) & 255) * 150 + (bytes.get(i + 2) & 255) * 29) >> 8;
                }
                g[cy * cols + cx] = sum / 4;
            }
        }
        return g;
    }

    /** Result of one comparison. */
    public static final class Change {
        public final boolean[] dirty;
        /** Changed cells divided by unmasked cells, 0 to 1. 1 for the first frame. */
        public final double fraction;
        /** True when a vertical shift explains the change; {@link #shiftRows} is that shift (positive = content moved down). */
        public final boolean scrolled;
        public final int shiftRows;
        public final boolean first;
        /** Share of unmasked cells that are nearly black; used to recognise protected (FLAG_SECURE) content. */
        public final double black;

        Change(boolean[] dirty, double fraction, boolean scrolled, int shiftRows, boolean first, double black) {
            this.dirty = dirty;
            this.fraction = fraction;
            this.scrolled = scrolled;
            this.shiftRows = shiftRows;
            this.first = first;
            this.black = black;
        }

        public boolean any() { return fraction > 0; }
    }

    /** Compares with the last frame and keeps {@code grid} as the new reference. {@code mask} may be null. */
    public Change compare(int[] grid, boolean[] mask) {
        if (grid.length != cols * rows) throw new IllegalArgumentException("grid size");
        if (mask != null && mask.length != grid.length) throw new IllegalArgumentException("mask size");
        int open = 0, black = 0;
        for (int i = 0; i < grid.length; i++) {
            if (mask != null && mask[i]) continue;
            open++;
            if (grid[i] < 10) black++;
        }
        double blackShare = open == 0 ? 0 : black / (double) open;
        boolean[] dirty = new boolean[grid.length];
        if (previous == null) {
            previous = grid.clone();
            java.util.Arrays.fill(dirty, true);
            return new Change(dirty, 1, false, 0, true, blackShare);
        }
        int changed = 0;
        for (int i = 0; i < grid.length; i++) {
            if (mask != null && mask[i]) continue;
            if (Math.abs(grid[i] - previous[i]) > CELL_THRESHOLD) {
                dirty[i] = true;
                changed++;
            }
        }
        double fraction = open == 0 ? 0 : changed / (double) open;
        int shift = 0;
        boolean scrolled = false;
        if (fraction > 0.12) {
            shift = bestShift(previous, grid, mask);
            scrolled = shift != 0;
        }
        previous = grid.clone();
        return new Change(dirty, fraction, scrolled, shift, false, blackShare);
    }

    /** Forgets the reference frame, so the next frame counts as fully new (after rotation, mode or ROI changes). */
    public void reset() { previous = null; }

    /** The vertical shift (in rows, up to a third of the grid) that best explains new from old, or 0 if none clearly does. */
    int bestShift(int[] old, int[] now, boolean[] mask) {
        double zero = cost(old, now, mask, 0);
        if (zero == 0) return 0;
        int best = 0;
        double bestCost = zero;
        int limit = Math.max(1, rows / 3);
        for (int s = -limit; s <= limit; s++) {
            if (s == 0) continue;
            double c = cost(old, now, mask, s);
            if (c < bestCost) {
                bestCost = c;
                best = s;
            }
        }
        // A real scroll leaves the shifted picture almost identical; ask for less than half the unshifted error.
        return best != 0 && bestCost < zero * 0.45 ? best : 0;
    }

    private double cost(int[] old, int[] now, boolean[] mask, int s) {
        long sum = 0;
        int n = 0;
        for (int y = 0; y < rows; y++) {
            int oy = y - s;
            if (oy < 0 || oy >= rows) continue;
            for (int x = 0; x < cols; x++) {
                int i = y * cols + x, j = oy * cols + x;
                if (mask != null && (mask[i] || mask[j])) continue;
                sum += Math.abs(now[i] - old[j]);
                n++;
            }
        }
        // Shifts that overlap too little are not trusted.
        return n < cols * rows / 3 ? Double.MAX_VALUE : sum / (double) n;
    }

    /** Cell mask covering every box (in frame pixels w×h), with one extra cell around each. */
    public boolean[] mask(List<Box> boxes, int w, int h) {
        boolean[] m = new boolean[cols * rows];
        for (Box b : boxes) {
            int x0 = Math.max(0, (int) ((long) b.left * cols / w) - 1), x1 = Math.min(cols - 1, (int) ((long) (b.right - 1) * cols / w) + 1);
            int y0 = Math.max(0, (int) ((long) b.top * rows / h) - 1), y1 = Math.min(rows - 1, (int) ((long) (b.bottom - 1) * rows / h) + 1);
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) m[y * cols + x] = true;
        }
        return m;
    }

    /** Changed areas in frame pixels: dirty cells merged row by row into boxes, then overlapping boxes joined. */
    public List<Box> dirtyBoxes(boolean[] dirty, int w, int h) {
        List<Box> out = new ArrayList<>();
        for (int y = 0; y < rows; y++) {
            int x = 0;
            while (x < cols) {
                if (!dirty[y * cols + x]) { x++; continue; }
                int start = x;
                while (x < cols && dirty[y * cols + x]) x++;
                Box b = new Box((int) ((long) start * w / cols), (int) ((long) y * h / rows),
                        (int) ((long) x * w / cols), (int) ((long) (y + 1) * h / rows));
                out.add(b);
            }
        }
        // Join boxes that touch, so one changed paragraph is one area.
        boolean merged = true;
        while (merged) {
            merged = false;
            outer:
            for (int i = 0; i < out.size(); i++) {
                for (int j = i + 1; j < out.size(); j++) {
                    if (out.get(i).inset(1).intersects(out.get(j))) {
                        out.set(i, out.get(i).union(out.get(j)));
                        out.remove(j);
                        merged = true;
                        break outer;
                    }
                }
            }
        }
        return out;
    }
}
