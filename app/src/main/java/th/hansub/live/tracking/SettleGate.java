package th.hansub.live.tracking;

/**
 * Decides when to read the screen after it changed: once it has stayed still for the mode's settle time,
 * or after a ceiling so a page with a playing video next to the text is still read. After HanSub hides its
 * own boxes it also waits one frame time, so the frame that is read no longer shows them.
 * Thread-safe: the capture thread reports changes while the main thread hides boxes.
 */
public final class SettleGate {
    /** Time for a hidden overlay to leave the captured picture. */
    public static final long HIDE_DELAY = 140;

    private boolean pending;
    private long changeStart = -1, lastChange = -1, hiddenAt = -1;

    /** The screen changed at {@code now}. */
    public synchronized void changed(long now) {
        if (!pending) {
            pending = true;
            changeStart = now;
        }
        lastChange = now;
    }

    /** HanSub hid some of its boxes at {@code now}. */
    public synchronized void hidden(long now) { hiddenAt = now; }

    /** Asks for a read as soon as the overlay is out of the picture (refresh, resume, first frame). */
    public synchronized void force(long now) {
        pending = true;
        changeStart = now - 1_000_000;
        lastChange = now - 1_000_000;
    }

    public synchronized boolean pending() { return pending; }

    public synchronized boolean ready(long now, long settle, long ceiling) {
        if (!pending) return false;
        if (hiddenAt >= 0 && now - hiddenAt < HIDE_DELAY) return false;
        return now - lastChange >= settle || now - changeStart >= ceiling;
    }

    /** The read has started. */
    public synchronized void consumed() {
        pending = false;
        changeStart = lastChange = -1;
    }
}
