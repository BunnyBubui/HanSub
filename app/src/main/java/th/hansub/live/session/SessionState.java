package th.hansub.live.session;

/**
 * States of one screen-translation session. Every state is shown to the person as it is, so the UI
 * never claims to be translating when capture has stopped.
 */
public enum SessionState {
    IDLE, PERMISSION_REQUIRED, MODEL_REQUIRED, STARTING, RUNNING, PAUSED, PROTECTED_CONTENT,
    PERMISSION_REVOKED, ERROR, STOPPING;

    /** True while screen frames may be read. */
    public boolean capturing() {
        return this == RUNNING || this == PROTECTED_CONTENT;
    }

    /** Thai label for the toolbar, notification and home page. */
    public String label() {
        switch (this) {
            case PERMISSION_REQUIRED: return "ต้องอนุญาตก่อน";
            case MODEL_REQUIRED: return "ต้องโหลดโมเดลก่อน";
            case STARTING: return "กำลังเริ่ม";
            case RUNNING: return "กำลังแปล";
            case PAUSED: return "พักอยู่";
            case PROTECTED_CONTENT: return "แอปนี้ห้ามจับภาพ";
            case PERMISSION_REVOKED: return "สิทธิ์แชร์หน้าจอสิ้นสุดแล้ว";
            case ERROR: return "เกิดข้อผิดพลาด";
            case STOPPING: return "กำลังหยุด";
            default: return "พร้อม";
        }
    }
}
