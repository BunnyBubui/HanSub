package th.hansub.live.session;

/** Screen-translation modes that share one capture, OCR and translation pipeline. */
public enum LiveMode {
    /** Whole screen, tuned for pages that mostly stand still. */
    SCREEN("ทั้งหน้าจอ", 650, 900),
    /** Whole screen, tuned for scrolling: samples more often and hides old results quickly. */
    SCROLL("เลื่อนอ่าน", 250, 380),
    /** Only the box the person drew. */
    REGION("เฉพาะพื้นที่", 300, 450);

    public final String label;
    /** Time between sampled frames while things change, in ms (about 1.5 fps for SCREEN, 4 fps for SCROLL). */
    public final long activeInterval;
    /** How long the picture must stay still before it is read again, in ms. */
    public final long settle;

    LiveMode(String label, long activeInterval, long settle) {
        this.label = label;
        this.activeInterval = activeInterval;
        this.settle = settle;
    }

    /** Sampling interval when nothing has changed for a while. */
    public long idleInterval() { return Math.max(activeInterval * 2, 700); }

    public static LiveMode parse(String name) {
        if (name != null) for (LiveMode m : values()) if (m.name().equalsIgnoreCase(name)) return m;
        return SCROLL;
    }
}
