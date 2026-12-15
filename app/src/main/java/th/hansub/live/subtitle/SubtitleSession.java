package th.hansub.live.subtitle;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import th.hansub.live.tracking.TextSimilarity;

/**
 * Subtitle lines seen during one screen-subtitle session, and the queue that translates them.
 *
 * <p>Before this, every new line replaced the previous request: a result that came back after a newer line was thrown
 * away, so lines the translator was too slow for were lost. Here every confirmed line becomes an event first (status
 * "waiting"), then a bounded, one-at-a-time queue translates it. The newest line goes first, but older lines get a turn
 * after every {@link Settings#fairEvery} new ones or once they have waited {@link Settings#maxWaitMs}, so they are not
 * starved. A result is matched back by event id, revision and attempt; it updates that event in place, goes to the live
 * subtitle only when the event is still the newest line, and is ignored if the event was cleared or replaced.
 *
 * <p>Everything here runs on one thread (the main thread in the app); the translator calls {@link #complete} back on it.
 * Plain Java, so the ordering rules are unit tested with a fake translator.
 */
public final class SubtitleSession {
    public static final class Settings {
        public boolean keepHistory = true;
        /** Keep translating older lines when newer ones arrive (otherwise only the newest line is translated). */
        public boolean catchUp = true;
        public int historyCap = 300;
        /** Waiting lines, not counting the one being translated. */
        public int queueCap = 64;
        public int fairEvery = 2;
        public long maxWaitMs = 6000;
        public long timeoutMs = 15000;
        public int maxRetries = 2;
        public long retryBaseMs = 800;
        /** Lines kept with history off, for "previous lines" and the queue. */
        public int minKeep = 6;
    }

    /** One translation request; the result must come back to {@link #complete} with the same job. */
    public static final class Job {
        public final long eventId;
        public final int sessionId, revision, attempt, config;
        public final String source;

        Job(long eventId, int sessionId, int revision, int attempt, int config, String source) {
            this.eventId = eventId;
            this.sessionId = sessionId;
            this.revision = revision;
            this.attempt = attempt;
            this.config = config;
            this.source = source;
        }
    }

    public interface Host {
        /** Monotonic milliseconds (elapsed realtime). */
        long now();

        void translate(Job job);

        void postDelayed(Runnable r, long ms);

        /** Worth trying again (network, timeout), as opposed to an engine that cannot work. */
        boolean transientError(Throwable error);
    }

    public interface Listener {
        /** An event was added or changed in place (same object, same position). */
        void changed(SubtitleEvent e);

        /** History was cleared or the session reset. */
        void cleared();

        /** The newest line changed or got its translation. */
        void live(SubtitleEvent current);
    }

    /** Aggregate numbers only; never any text. */
    public static final class Metrics {
        public int forks, detected, duplicates, revisions, translated, late, failed, skipped, cancelled, retries, evicted, maxDepth, timeouts;
        final List<Long> waits = new ArrayList<>();

        public long waitPercentile(double p) {
            if (waits.isEmpty()) return 0;
            List<Long> s = new ArrayList<>(waits);
            Collections.sort(s);
            return s.get(Math.min(s.size() - 1, (int) Math.floor(p * (s.size() - 1))));
        }
    }

    private static int sessions;

    public final int sessionId;
    public final Settings settings;
    private final Host host;
    private final long startedAt;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<SubtitleEvent> events = new ArrayList<>();
    private final Map<Long, SubtitleEvent> byId = new HashMap<>();
    private final List<SubtitleEvent> queue = new ArrayList<>();
    private final SubtitleEvent[] lastByRegion = new SubtitleEvent[8];
    private final Metrics metrics = new Metrics();
    private SubtitleEvent current, inFlight;
    private long nextId;
    private int sequence, attempt, streak, config, unseenLate;
    private boolean draining, closed, paused, lastWasOld;

    public SubtitleSession(Host host, Settings settings) {
        this.host = host;
        this.settings = settings;
        this.sessionId = ++sessions;
        this.startedAt = host.now();
    }

    public void addListener(Listener l) { if (l != null && !listeners.contains(l)) listeners.add(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    // ---- input ------------------------------------------------------------------------------------------------

    /**
     * A line OCR confirmed in a region. The same text seen again only refreshes "last seen"; a caption that grows
     * ("你终" → "你终于来了") while still untranslated becomes a new revision of the same event; anything else is a new
     * event, even if the same words were seen earlier in the session (they are a new moment in the video).
     *
     * @return the new or revised event, or null for a repeat
     */
    public SubtitleEvent observe(int region, String text) {
        if (closed || draining || text == null) return null;
        String norm = normalize(text);
        if (norm.isEmpty()) return null;
        region = Math.max(0, Math.min(lastByRegion.length - 1, region));
        long now = elapsed();
        SubtitleEvent last = lastByRegion[region];
        if (last != null && last.normalized.equals(norm)) {
            last.lastSeenAt = now;
            metrics.duplicates++;
            return null;
        }
        SubtitleEvent grownFrom = null;
        if (last != null && last == current && !last.status.terminal() && grows(last.normalized, norm) && byId.containsKey(last.id)) {
            if (last.status == SubtitleEvent.Status.TRANSLATING && inFlight == last) {
                // Already being translated: let it finish (its result becomes the faded line above) and translate the
                // longer text as its own line, instead of throwing the running translation away.
                last.fragment = true;
                grownFrom = last;
                metrics.forks++;
            } else {
                last.source = text.trim();
                last.normalized = norm;
                last.revision++;
                last.lastSeenAt = now;
                metrics.revisions++;
                changed(last);
                live();
                return last;
            }
        }
        SubtitleEvent e = new SubtitleEvent(++nextId, sessionId, ++sequence, region, now, text.trim(), norm, config);
        if (grownFrom != null) {
            e.predecessor = grownFrom;
            grownFrom.successor = e;
        }
        events.add(e);
        byId.put(e.id, e);
        lastByRegion[region] = e;
        current = e;
        metrics.detected++;
        if (!settings.catchUp) {
            for (SubtitleEvent old : new ArrayList<>(queue)) skip(old, "มีซับใหม่กว่า");
        }
        enqueue(e);
        while (queue.size() > settings.queueCap) skip(queue.get(0), "คิวเต็ม");
        metrics.maxDepth = Math.max(metrics.maxDepth, queue.size());
        changed(e);
        trim();
        live();
        pump();
        return e;
    }

    // ---- queue ------------------------------------------------------------------------------------------------

    private void enqueue(SubtitleEvent e) {
        e.queuedAt = elapsed();
        int at = queue.size();
        while (at > 0 && queue.get(at - 1).sequence > e.sequence) at--;
        queue.add(at, e);
    }

    private void skip(SubtitleEvent e, String why) {
        queue.remove(e);
        e.status = SubtitleEvent.Status.SKIPPED;
        e.error = why;
        metrics.skipped++;
        changed(e);
    }

    private void pump() {
        if (closed || paused || inFlight != null || queue.isEmpty()) return;
        SubtitleEvent oldest = queue.get(0), newest = queue.get(queue.size() - 1), next;
        long age = elapsed() - oldest.queuedAt;
        if (oldest == newest) {
            next = newest;
            streak = 0;
        } else if (!lastWasOld && (streak >= settings.fairEvery || age >= settings.maxWaitMs)) {
            // An older line gets a turn, but never two in a row: the line on screen is always next after it.
            next = oldest;
            streak = 0;
        } else {
            next = newest;
            streak++;
        }
        lastWasOld = next == oldest && oldest != newest;
        queue.remove(next);
        start(next);
    }

    private void start(SubtitleEvent e) {
        e.status = SubtitleEvent.Status.TRANSLATING;
        inFlight = e;
        int token = ++attempt;
        if (metrics.waits.size() < 5000) metrics.waits.add(elapsed() - e.queuedAt);
        Job job = new Job(e.id, sessionId, e.revision, token, e.config, e.source);
        changed(e);
        host.translate(job);
        host.postDelayed(() -> {
            if (inFlight != null && attempt == token && inFlight.id == job.eventId) {
                metrics.timeouts++;
                fail(job, new java.util.concurrent.TimeoutException("หมดเวลา"));
            }
        }, settings.timeoutMs);
    }

    /**
     * The translator's answer for {@code job}. Returns true when it was applied. Answers for a cleared history, an
     * older session, an older revision, a timed-out attempt or a changed configuration are ignored.
     */
    public boolean complete(Job job, String text, Throwable error) {
        if (closed || job.sessionId != sessionId) return false;
        SubtitleEvent e = inFlight;
        if (e == null || e.id != job.eventId || job.attempt != attempt) return false;
        if (!byId.containsKey(e.id)) {
            inFlight = null;
            pump();
            return false;
        }
        if (job.revision != e.revision) {
            // The caption grew while this was translating: translate the longer text instead.
            inFlight = null;
            e.status = SubtitleEvent.Status.PENDING;
            enqueue(e);
            changed(e);
            pump();
            return false;
        }
        if (job.config != config) {
            inFlight = null;
            cancel(e, "เปลี่ยนการตั้งค่า");
            pump();
            return false;
        }
        if (e.status == SubtitleEvent.Status.TRANSLATED && e.improved) {
            // The cloud answer already arrived and wins.
            inFlight = null;
            pump();
            return false;
        }
        if (error == null && text != null && !text.trim().isEmpty()) {
            inFlight = null;
            finish(e, text.trim(), false);
            pump();
            return true;
        }
        fail(job, error == null ? new IllegalStateException("ว่าง") : error);
        return false;
    }

    private void finish(SubtitleEvent e, String text, boolean cloud) {
        e.status = SubtitleEvent.Status.TRANSLATED;
        e.translated = text;
        e.error = null;
        e.improved |= cloud;
        if (e.completedAt < 0) {
            e.completedAt = elapsed();
            e.late = e != current;
            metrics.translated++;
            if (e.late && !e.fragment) {
                metrics.late++;
                unseenLate++;
            }
        }
        // The longer text says the same thing and more: its shorter versions leave the list.
        for (SubtitleEvent p = e.predecessor; p != null; p = p.predecessor) {
            if (p.fragment && p.status.terminal()) {
                events.remove(p);
                byId.remove(p.id);
            }
        }
        boolean superseded = e.fragment && e.successor != null && e.successor.status == SubtitleEvent.Status.TRANSLATED;
        if (superseded) {
            events.remove(e);
            byId.remove(e.id);
        }
        changed(e);
        if (e == current || e.fragment) live();
    }

    private void fail(Job job, Throwable error) {
        SubtitleEvent e = inFlight;
        inFlight = null;
        attempt++;
        if (e == null) return;
        if (e.status == SubtitleEvent.Status.TRANSLATED) {
            // The cloud already answered; the on-device attempt failing changes nothing.
            pump();
            return;
        }
        if (host.transientError(error) && e.retries < settings.maxRetries) {
            e.retries++;
            metrics.retries++;
            e.status = SubtitleEvent.Status.PENDING;
            e.error = "กำลังลองใหม่";
            changed(e);
            long delay = settings.retryBaseMs << (e.retries - 1);
            host.postDelayed(() -> {
                if (!closed && byId.containsKey(e.id) && e.status == SubtitleEvent.Status.PENDING && !queue.contains(e) && inFlight != e) {
                    enqueue(e);
                    pump();
                }
            }, delay);
        } else {
            e.status = SubtitleEvent.Status.FAILED;
            e.error = describe(error);
            metrics.failed++;
            changed(e);
        }
        pump();
    }

    private void cancel(SubtitleEvent e, String why) {
        queue.remove(e);
        e.status = SubtitleEvent.Status.CANCELLED;
        e.error = why;
        metrics.cancelled++;
        changed(e);
    }

    /** A better translation from the cloud for an event (any time while it exists); it replaces the on-device text. */
    public boolean improve(long eventId, int revision, String text) {
        SubtitleEvent e = byId.get(eventId);
        if (closed || e == null || e.revision != revision || text == null || text.trim().isEmpty()) return false;
        queue.remove(e);
        finish(e, text.trim(), true);
        if (inFlight == e) {
            // Leave inFlight set: the engine is still busy until its own answer comes back.
            e.improved = true;
        }
        pump();
        return true;
    }

    /** Sends a failed, skipped or cancelled line again with the current settings. False if the queue is full. */
    public boolean retry(long eventId) {
        SubtitleEvent e = byId.get(eventId);
        if (closed || e == null || !e.retryable() || queue.size() >= settings.queueCap) return false;
        e.status = SubtitleEvent.Status.PENDING;
        e.error = null;
        e.retries = 0;
        e.config = config;
        enqueue(e);
        changed(e);
        pump();
        return true;
    }

    /** The translator was rebuilt with other settings: waiting lines made with the old ones are cancelled (retryable). */
    public void setConfig(int version) {
        if (version == config) return;
        config = version;
        for (SubtitleEvent e : new ArrayList<>(queue)) if (e.config != version) cancel(e, "เปลี่ยนการตั้งค่า");
    }

    // ---- lifecycle --------------------------------------------------------------------------------------------

    /**
     * Clears the history. The line on screen stays (and keeps translating) so the live subtitle is not disturbed;
     * answers for removed lines are ignored, so nothing comes back.
     */
    public void clear() {
        SubtitleEvent keep = current != null && byId.containsKey(current.id) ? current : null;
        events.clear();
        byId.clear();
        queue.clear();
        if (inFlight != null && inFlight != keep) {
            inFlight = null;
            attempt++;
        }
        unseenLate = 0;
        if (keep != null) {
            events.add(keep);
            byId.put(keep.id, keep);
            if (keep.status == SubtitleEvent.Status.PENDING) enqueue(keep);
        }
        for (Listener l : listeners) l.cleared();
        pump();
    }

    /**
     * Holds the queue while the translator is not ready yet (model still downloading). Lines keep being recorded as
     * "waiting" instead of only the last one being remembered; the queue limit still applies.
     */
    public void setPaused(boolean on) {
        paused = on;
        if (!on) pump();
    }

    /** Capture stopped: no new lines; waiting lines still finish unless {@link #cancelAll} is called. */
    public void stopCapture() { draining = true; }

    /** Stop everything now: waiting and running lines become "cancelled". */
    public void cancelAll(String why) {
        draining = true;
        for (SubtitleEvent e : new ArrayList<>(queue)) cancel(e, why);
        if (inFlight != null) {
            SubtitleEvent e = inFlight;
            inFlight = null;
            attempt++;
            cancel(e, why);
        }
    }

    /** No more callbacks; events stay readable. */
    public void close() {
        if (!closed) cancelAll("หยุดแล้ว");
        closed = true;
    }

    public boolean draining() { return draining; }

    public boolean closed() { return closed; }

    // ---- reading ----------------------------------------------------------------------------------------------

    /** All kept events in detection order. Read on the session's thread. */
    public List<SubtitleEvent> events() { return Collections.unmodifiableList(events); }

    public SubtitleEvent current() { return current; }

    public SubtitleEvent find(long id) { return byId.get(id); }

    /** Waiting plus translating. */
    public int remaining() { return queue.size() + (inFlight != null ? 1 : 0) + waitingRetries(); }

    private int waitingRetries() {
        int n = 0;
        for (SubtitleEvent e : events) if (e.status == SubtitleEvent.Status.PENDING && !queue.contains(e)) n++;
        return n;
    }

    public int queued() { return queue.size(); }

    /** Lines that finished late since the panel last looked. */
    public int unseenLate() { return unseenLate; }

    public void markSeen() { unseenLate = 0; }

    public Metrics metrics() { return metrics; }

    /** Up to {@code n} translated lines before the line on screen, oldest first. */
    public List<SubtitleEvent> previous(int n) {
        List<SubtitleEvent> out = new ArrayList<>();
        int limit = current == null ? Integer.MAX_VALUE : current.sequence;
        for (int i = events.size() - 1; i >= 0 && out.size() < n; i--) {
            SubtitleEvent e = events.get(i);
            if (e.sequence < limit && e.status == SubtitleEvent.Status.TRANSLATED) out.add(0, e);
        }
        return out;
    }

    public long elapsed() { return host.now() - startedAt; }

    private void trim() {
        int cap = settings.keepHistory ? Math.max(settings.minKeep, settings.historyCap) : settings.minKeep;
        int i = 0;
        while (events.size() > cap && i < events.size()) {
            SubtitleEvent e = events.get(i);
            // Never drop a line that is waiting or translating: it would be lost without a trace.
            if (e.status.terminal() && e != current) {
                events.remove(i);
                byId.remove(e.id);
                metrics.evicted++;
            } else {
                i++;
            }
        }
    }

    private void changed(SubtitleEvent e) { for (Listener l : listeners) l.changed(e); }

    private void live() {
        SubtitleEvent c = current;
        for (Listener l : listeners) l.live(c);
    }

    static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("\\s+", " ").trim();
    }

    /** The new text continues the old one (a caption still appearing), not a different line that looks similar. */
    static boolean grows(String old, String now) {
        if (now.length() <= old.length()) return false;
        if (now.startsWith(old)) return true;
        if (old.length() < 4) return false;
        return TextSimilarity.similarity(now.substring(0, old.length()), old) >= 0.75;
    }

    /** A short, text-free reason for the history list. */
    static String describe(Throwable error) {
        if (error instanceof java.util.concurrent.TimeoutException) return "หมดเวลา";
        if (error instanceof IllegalStateException) return "ตัวแปลไม่พร้อม";
        return "ข้อผิดพลาดของตัวแปล";
    }
}
