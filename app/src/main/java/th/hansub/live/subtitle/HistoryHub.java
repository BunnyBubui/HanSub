package th.hansub.live.subtitle;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where the history panel and the in-app history page find the screen-subtitle session: the running one, or the last
 * one after capture stopped (when "show history after stopping" is on). Memory only, main thread only. A new session
 * replaces the old one; turning the option off, clearing, or the process ending forgets it.
 */
public final class HistoryHub {
    public interface Watcher { void sessionChanged(SubtitleSession session); }

    private static SubtitleSession session;
    private static boolean running;
    private static final List<Watcher> WATCHERS = new CopyOnWriteArrayList<>();

    private HistoryHub() {}

    public static SubtitleSession session() { return session; }

    /** True while screen capture is feeding the session. */
    public static boolean running() { return running; }

    public static void begin(SubtitleSession s) {
        if (session != null && session != s) session.close();
        session = s;
        running = true;
        notifyWatchers();
    }

    /** Capture ended; keep the lines readable or forget them. */
    public static void end(SubtitleSession s, boolean keepReadable) {
        if (session != s) return;
        running = false;
        if (!keepReadable) session = null;
        notifyWatchers();
    }

    public static void forget() {
        if (running) return;
        session = null;
        notifyWatchers();
    }

    public static void watch(Watcher w) { if (w != null && !WATCHERS.contains(w)) WATCHERS.add(w); }

    public static void unwatch(Watcher w) { WATCHERS.remove(w); }

    private static void notifyWatchers() { for (Watcher w : WATCHERS) w.sessionChanged(session); }
}
