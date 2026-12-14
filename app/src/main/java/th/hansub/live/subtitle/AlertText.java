package th.hansub.live.subtitle;

/**
 * What the ongoing notification (and the status-bar "live alert" chip on phones that promote it) says while screen
 * subtitles run. Plain words, no decoration characters, never any subtitle text (a notification can show on a lock
 * screen). Pure Java so the wording and its priorities can be tested.
 */
public final class AlertText {
    private AlertText() {}

    /** A snapshot of the session, taken on the main thread. */
    public static final class State {
        public boolean loading, draining, noRegion;
        /** Lines waiting or translating. */
        public int waiting;
        /** Lines that finished after a newer one was already on screen. */
        public int late;
        /** Lines skipped because the queue was full, and lines that failed. */
        public int skipped, failed;
        /** Lines translated in this run. */
        public int translated;
        /** Waiting lines when the capture stopped (to show progress while finishing), 0 if unknown. */
        public int drainTotal;
    }

    /** Needs the person's eye: lines were lost or the model is not ready. */
    public static boolean attention(State s) {
        return s.skipped > 0 || s.failed > 0;
    }

    public static String title(State s) {
        if (s.draining) return "หยุดจับภาพแล้ว";
        if (s.loading) return "กำลังเตรียมโมเดลแปล";
        if (attention(s)) return s.skipped > 0 ? "คิวเต็ม ข้ามบางบรรทัด" : "แปลไม่สำเร็จบางบรรทัด";
        return "HanSub กำลังแปลซับบนจอ";
    }

    public static String text(State s) {
        if (s.draining) return s.waiting > 0 ? "กำลังแปลที่เหลืออีก " + s.waiting + " บรรทัด" : "เสร็จแล้ว";
        if (s.loading) return s.waiting > 0 ? "รอโมเดล มี " + s.waiting + " บรรทัดรออยู่" : "ซับที่เจอจะรอไว้ก่อน";
        StringBuilder b = new StringBuilder();
        if (s.waiting > 0) b.append("รอแปล ").append(s.waiting).append(" บรรทัด");
        else b.append(s.noRegion ? "ยังไม่ได้เลือกกรอบ" : "รอซับในกรอบ");
        if (s.skipped > 0) b.append(" ข้าม ").append(s.skipped);
        if (s.failed > 0) b.append(" ไม่สำเร็จ ").append(s.failed);
        if (s.late > 0 && !attention(s)) b.append(" แปลย้อนหลัง ").append(s.late);
        return b.toString();
    }

    /** The second line when the notification is opened: how to act on what it says. */
    public static String detail(State s) {
        if (s.draining) return "กดหยุดทั้งหมดถ้าไม่ต้องการรอ ประวัติเปิดดูบรรทัดที่แปลแล้วได้";
        if (s.skipped > 0) return "ตัวแปลช้ากว่าซับ บรรทัดที่ข้ามกดแปลใหม่ได้ในประวัติ";
        if (s.failed > 0) return "ลองแปลใหม่ได้ในประวัติ หรือตรวจโมเดลในแท็บโมเดล";
        if (s.loading) return "แปลเริ่มเองเมื่อโมเดลพร้อม";
        return "อ่านเฉพาะพื้นที่ในกรอบ ไม่บันทึกภาพหน้าจอ คำแปลขึ้นเป็นซับลอย";
    }

    /** At most 7 characters: the chip in the status bar. */
    public static String chip(State s) {
        if (s.draining) return s.waiting > 0 ? "ค้าง " + Math.min(99, s.waiting) : "เสร็จ";
        if (s.loading) return "โหลด";
        if (attention(s)) return s.skipped > 0 ? "คิวเต็ม" : "ผิดพลาด";
        if (s.waiting > 0) return "รอ " + Math.min(99, s.waiting);
        return "แปล";
    }

    /** Progress while finishing the leftovers: {max, done}, or null when not finishing. */
    public static int[] progress(State s) {
        if (!s.draining || s.drainTotal <= 0) return null;
        return new int[]{s.drainTotal, Math.max(0, Math.min(s.drainTotal, s.drainTotal - s.waiting))};
    }
}
