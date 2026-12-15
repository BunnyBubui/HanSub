package th.hansub.live.session;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * The session state machine: Idle → (PermissionRequired | ModelRequired) → Starting → Running ⇄ Paused →
 * Stopping → Idle, with ProtectedContent, PermissionRevoked and Error as states it can recover from or
 * stop at. A move that is not in the table is refused, so a late callback cannot jump the UI to a wrong state.
 * <p>
 * The generation counts invalidations (mode, language or page change, scroll, pause). Work started under an
 * older generation is dropped when it finishes, so an old translation never lands on a new page.
 */
public final class SessionMachine {
    public interface Listener { void changed(SessionState from, SessionState to); }

    private static final Map<SessionState, EnumSet<SessionState>> NEXT = new EnumMap<>(SessionState.class);
    static {
        NEXT.put(SessionState.IDLE, EnumSet.of(SessionState.PERMISSION_REQUIRED, SessionState.MODEL_REQUIRED, SessionState.STARTING));
        NEXT.put(SessionState.PERMISSION_REQUIRED, EnumSet.of(SessionState.STARTING, SessionState.IDLE));
        NEXT.put(SessionState.MODEL_REQUIRED, EnumSet.of(SessionState.STARTING, SessionState.IDLE));
        NEXT.put(SessionState.STARTING, EnumSet.of(SessionState.RUNNING, SessionState.ERROR, SessionState.STOPPING,
                SessionState.PERMISSION_REVOKED, SessionState.MODEL_REQUIRED));
        NEXT.put(SessionState.RUNNING, EnumSet.of(SessionState.PAUSED, SessionState.PROTECTED_CONTENT,
                SessionState.PERMISSION_REVOKED, SessionState.ERROR, SessionState.STOPPING));
        NEXT.put(SessionState.PAUSED, EnumSet.of(SessionState.RUNNING, SessionState.PERMISSION_REVOKED, SessionState.STOPPING));
        NEXT.put(SessionState.PROTECTED_CONTENT, EnumSet.of(SessionState.RUNNING, SessionState.PAUSED,
                SessionState.PERMISSION_REVOKED, SessionState.STOPPING));
        NEXT.put(SessionState.PERMISSION_REVOKED, EnumSet.of(SessionState.STOPPING, SessionState.IDLE));
        NEXT.put(SessionState.ERROR, EnumSet.of(SessionState.STOPPING, SessionState.IDLE, SessionState.STARTING));
        NEXT.put(SessionState.STOPPING, EnumSet.of(SessionState.IDLE));
    }

    private SessionState state = SessionState.IDLE;
    private long generation;
    private Listener listener;

    public synchronized void setListener(Listener l) { listener = l; }

    public synchronized SessionState state() { return state; }

    public synchronized long generation() { return generation; }

    public static boolean allowed(SessionState from, SessionState to) {
        EnumSet<SessionState> next = NEXT.get(from);
        return next != null && next.contains(to);
    }

    /** Moves to {@code to} when the table allows it. Returns false, and changes nothing, otherwise. */
    public boolean move(SessionState to) {
        SessionState from;
        Listener l;
        synchronized (this) {
            if (!allowed(state, to)) return false;
            from = state;
            state = to;
            // Leaving Running (pause, protected page, stop) invalidates work in flight.
            if (from == SessionState.RUNNING || to == SessionState.RUNNING) generation++;
            l = listener;
        }
        if (l != null) l.changed(from, to);
        return true;
    }

    /** Ends the session from any state; safe to call twice. */
    public void stop() {
        if (state() == SessionState.IDLE) return;
        move(SessionState.STOPPING);
        move(SessionState.IDLE);
    }

    /** Marks everything in flight as stale and returns the new generation. */
    public synchronized long invalidate() { return ++generation; }

    /** True when work tagged with {@code g} may still be shown. */
    public synchronized boolean current(long g) {
        return g == generation && state.capturing();
    }
}
