package th.hansub.live.capture;

import th.hansub.live.tracking.Box;

/**
 * Maps between the captured frame (which may be scaled down) and the overlay window. The overlay may not start
 * at the top-left of the display (cutouts, letterbox, multi-window), so its position on screen is subtracted.
 */
public final class CoordinateMapper {
    private final int frameW, frameH, screenW, screenH, originX, originY;

    /**
     * @param frameW  captured frame width in pixels
     * @param screenW real display width the frame shows
     * @param originX left edge of the overlay view on the display
     */
    public CoordinateMapper(int frameW, int frameH, int screenW, int screenH, int originX, int originY) {
        if (frameW <= 0 || frameH <= 0 || screenW <= 0 || screenH <= 0) throw new IllegalArgumentException("sizes");
        this.frameW = frameW;
        this.frameH = frameH;
        this.screenW = screenW;
        this.screenH = screenH;
        this.originX = originX;
        this.originY = originY;
    }

    /** Frame pixels to overlay-view pixels. */
    public Box toView(Box frame) {
        return frame.map(screenW / (double) frameW, screenH / (double) frameH, -originX, -originY);
    }

    /** Overlay-view pixels to frame pixels (used to mask HanSub's own boxes out of the next frame). */
    public Box toFrame(Box view) {
        Box onScreen = view.offset(originX, originY);
        return onScreen.map(frameW / (double) screenW, frameH / (double) screenH, 0, 0).clamp(frameW, frameH);
    }
}
