package th.hansub.live.diagnostics;

/**
 * Counters for one screen-translation session. Only numbers: no screen picture, no recognised or translated
 * text is ever stored here, so the summary is safe to copy into a bug report.
 */
public final class SessionMetrics {
    public final Metrics.Window ocr = new Metrics.Window(200), translate = new Metrics.Window(200), endToEnd = new Metrics.Window(200);
    private long frames, sampled, idleSkips, busySkips, scans, cacheHits, translations, staleDrops, protectedFrames;
    private int queue;

    public synchronized void frame() { frames++; }
    public synchronized void sampled() { sampled++; }
    public synchronized void idle() { idleSkips++; }
    public synchronized void busy() { busySkips++; }
    public synchronized void scan() { scans++; }
    public synchronized void cacheHit() { cacheHits++; }
    public synchronized void translated() { translations++; }
    public synchronized void stale() { staleDrops++; }
    public synchronized void protectedFrame() { protectedFrames++; }
    public synchronized void queue(int depth) { queue = depth; }

    public synchronized long scans() { return scans; }

    public synchronized String summary() {
        return "เฟรม " + frames + " อ่าน " + sampled + " ข้ามเพราะนิ่ง " + idleSkips + " ข้ามเพราะยุ่ง " + busySkips
                + "\nOCR " + scans + " ครั้ง p50 " + ocr.p(50) + " ms p95 " + ocr.p(95) + " ms"
                + "\nแปล " + translations + " ครั้ง ใช้แคช " + cacheHits + " p50 " + translate.p(50) + " ms p95 " + translate.p(95) + " ms"
                + "\nเฟรมถึงคำแปล p50 " + endToEnd.p(50) + " ms p95 " + endToEnd.p(95) + " ms"
                + "\nทิ้งผลเก่า " + staleDrops + " คิว " + queue + " เฟรมที่ถูกป้องกัน " + protectedFrames;
    }
}
