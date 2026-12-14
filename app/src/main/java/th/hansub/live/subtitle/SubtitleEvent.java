package th.hansub.live.subtitle;

/**
 * One subtitle line that OCR confirmed, kept from the moment it was seen. The source text is copied in when the event
 * is made, so a later frame can never change it. Only {@link SubtitleSession} changes the mutable fields, on one thread.
 */
public final class SubtitleEvent {
    public enum Status {
        /** Waiting in the queue. */
        PENDING("รอแปล"),
        TRANSLATING("กำลังแปล"),
        TRANSLATED("แปลแล้ว"),
        FAILED("แปลไม่สำเร็จ"),
        /** Not translated on purpose (queue full, or newer lines first when catching up is off); can be retried. */
        SKIPPED("ถูกข้าม"),
        /** Stopped by the person or by a settings change; can be retried. */
        CANCELLED("ยกเลิก");

        public final String label;

        Status(String label) { this.label = label; }

        public boolean terminal() { return this != PENDING && this != TRANSLATING; }
    }

    public final long id;
    public final int sessionId;
    /** Order of detection within the session (not order of completion). */
    public final int sequence;
    public final int region;
    /** Milliseconds from the start of the session when OCR confirmed the line. */
    public final long detectedAt;

    String source;
    String normalized;
    /** Bumped when a caption that was still growing gets its longer text; older results are then ignored. */
    int revision;
    int config;
    long lastSeenAt;
    Status status = Status.PENDING;
    String translated;
    long completedAt = -1;
    int retries;
    String error;
    /** Finished after a newer line was already on screen: shown in history, never on the live subtitle. */
    boolean late;
    /** From the cloud translator (better context), replacing the on-device text. */
    boolean improved;
    long queuedAt;
    /**
     * The caption grew while this text was already being translated. The translation of this (shorter) text still
     * finishes and is shown as the faded line above; the longer text is its {@link #successor}. Once the successor is
     * translated the fragment disappears from the list, because the longer line says the same thing and more.
     */
    boolean fragment;
    SubtitleEvent predecessor, successor;

    SubtitleEvent(long id, int sessionId, int sequence, int region, long detectedAt, String source, String normalized, int config) {
        this.id = id;
        this.sessionId = sessionId;
        this.sequence = sequence;
        this.region = region;
        this.detectedAt = detectedAt;
        this.source = source;
        this.normalized = normalized;
        this.config = config;
        this.lastSeenAt = detectedAt;
        this.queuedAt = detectedAt;
    }

    public String source() { return source; }

    public String translated() { return translated; }

    public Status status() { return status; }

    public int revision() { return revision; }

    public String error() { return error; }

    public boolean late() { return late; }

    /** A shorter version of a caption that kept growing; see the field. Not saved to history or export. */
    public boolean fragment() { return fragment; }

    public long completedAt() { return completedAt; }

    public long lastSeenAt() { return lastSeenAt; }

    public int retries() { return retries; }

    /** Failed, skipped or cancelled lines can be sent again. */
    public boolean retryable() { return status == Status.FAILED || status == Status.SKIPPED || status == Status.CANCELLED; }

    /** Status line shown in the history list. */
    public String statusLabel() {
        if (status == Status.TRANSLATED && late) return "แปลย้อนหลังแล้ว";
        if (status == Status.TRANSLATING) return "กำลังแปล…";
        if ((status == Status.SKIPPED || status == Status.FAILED || status == Status.CANCELLED) && error != null) return status.label + " · " + error;
        return status.label;
    }

    /** "mm:ss" (or "h:mm:ss") from the start of the session. */
    public static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.US, "%02d:%02d", m, sec);
    }
}
