package th.hansub.live.geometry;

import th.hansub.live.tracking.Box;

/**
 * The area an overlay may use: the overlay window minus the bars and cutout that the system reports for that
 * window, minus the person's margin. Insets are window-local, so when a window already stops at the bars the
 * reported insets are zero and nothing is taken off twice.
 */
public final class SafeBoundsResolver {
    private SafeBoundsResolver() {}

    /** Safe area in display pixels, or null when nothing is left (the caller hides and waits for new metrics). */
    public static Box resolve(ViewportMetrics vm, int marginPx) {
        int m = Math.max(0, marginPx);
        Box w = vm.window;
        int l = w.left + vm.insets.left + m, t = w.top + vm.insets.top + m;
        int r = w.right - vm.insets.right - m, b = w.bottom - vm.insets.bottom - m;
        // The window may reach past the display (some phones report a window larger than the display);
        // nothing outside the display can be seen.
        l = Math.max(l, m);
        t = Math.max(t, m);
        r = Math.min(r, vm.displayW - m);
        b = Math.min(b, vm.displayH - m);
        if (r - l <= 0 || b - t <= 0) return null;
        return new Box(l, t, r, b);
    }

    /** The same area in the window's own pixels (for drawing inside a full-screen overlay view). */
    public static Box local(ViewportMetrics vm, int marginPx) {
        Box s = resolve(vm, marginPx);
        return s == null ? null : s.offset(-vm.window.left, -vm.window.top);
    }
}
