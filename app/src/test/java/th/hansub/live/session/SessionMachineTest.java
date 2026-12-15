package th.hansub.live.session;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SessionMachineTest {
    @Test public void normalLifecycle() {
        SessionMachine m = new SessionMachine();
        List<String> seen = new ArrayList<>();
        m.setListener((from, to) -> seen.add(from + ">" + to));
        assertTrue(m.move(SessionState.STARTING));
        assertTrue(m.move(SessionState.RUNNING));
        assertTrue(m.move(SessionState.PAUSED));
        assertTrue(m.move(SessionState.RUNNING));
        assertTrue(m.move(SessionState.STOPPING));
        assertTrue(m.move(SessionState.IDLE));
        assertEquals(6, seen.size());
        assertEquals("IDLE>STARTING", seen.get(0));
    }

    @Test public void refusesJumps() {
        SessionMachine m = new SessionMachine();
        assertFalse(m.move(SessionState.RUNNING));
        assertFalse(m.move(SessionState.PAUSED));
        assertEquals(SessionState.IDLE, m.state());
        m.move(SessionState.STARTING);
        assertFalse(m.move(SessionState.PAUSED));
        m.move(SessionState.RUNNING);
        m.move(SessionState.STOPPING);
        assertFalse("a late callback cannot resume a stopping session", m.move(SessionState.RUNNING));
    }

    @Test public void protectedContentRecovers() {
        SessionMachine m = new SessionMachine();
        m.move(SessionState.STARTING);
        m.move(SessionState.RUNNING);
        assertTrue(m.move(SessionState.PROTECTED_CONTENT));
        assertTrue(m.state().capturing());
        assertTrue(m.move(SessionState.RUNNING));
    }

    @Test public void generationRejectsStaleWork() {
        SessionMachine m = new SessionMachine();
        m.move(SessionState.STARTING);
        m.move(SessionState.RUNNING);
        long g = m.generation();
        assertTrue(m.current(g));
        m.invalidate();
        assertFalse(m.current(g));
        long g2 = m.generation();
        m.move(SessionState.PAUSED);
        assertFalse("paused sessions show nothing new", m.current(g2));
        m.move(SessionState.RUNNING);
        assertFalse(m.current(g2));
        assertTrue(m.current(m.generation()));
    }

    @Test public void stopFromAnyStateEndsIdle() {
        SessionMachine m = new SessionMachine();
        m.move(SessionState.STARTING);
        m.move(SessionState.RUNNING);
        m.move(SessionState.PERMISSION_REVOKED);
        m.stop();
        assertEquals(SessionState.IDLE, m.state());
        m.stop();
        assertEquals(SessionState.IDLE, m.state());
    }

    @Test public void modesHaveSaneTiming() {
        for (LiveMode mode : LiveMode.values()) {
            assertTrue(mode.activeInterval >= 125 && mode.activeInterval <= 1000);
            assertTrue(mode.idleInterval() >= mode.activeInterval);
            assertFalse(mode.label.isEmpty());
        }
        assertEquals(LiveMode.SCROLL, LiveMode.parse("nonsense"));
        assertEquals(LiveMode.REGION, LiveMode.parse("region"));
        assertTrue(LiveMode.SCROLL.activeInterval < LiveMode.SCREEN.activeInterval);
    }
}
