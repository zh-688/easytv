package com.fongmi.android.tv.player.exo;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CacheCapacityStateTest {

    @Test
    public void currentSessionReportsActualEvictorCapacity() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(128));

        assertEquals(mib(128), state.report(mib(512)));
        assertEquals(mib(512), state.pendingCapacityBytes());
        assertTrue(state.hasPending());
    }

    @Test
    public void safeReleaseAllowsNextSessionCapacity() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(128));
        state.report(mib(512));
        state.recordReleased();

        assertFalse(state.hasPending());
        assertEquals(mib(512), state.report(mib(512)));
        state.recordCreated(mib(512));
        assertEquals(mib(512), state.report(mib(512)));
        assertFalse(state.hasPending());
    }

    @Test
    public void zeroCapacityRemainsARealPendingShrink() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(128));

        assertEquals(mib(128), state.report(0));
        assertTrue(state.hasPending());
        assertEquals(0, state.pendingCapacityBytes());
        assertEquals(mib(128), state.actualCapacityBytes());

        state.recordReleased();
        assertFalse(state.hasPending());
        assertEquals(0, state.actualCapacityBytes());
    }

    @Test
    public void createdZeroCapacityCanGrowOnNextSafeSession() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(0);

        assertEquals(0, state.report(mib(128)));
        assertTrue(state.hasPending());
        assertEquals(mib(128), state.pendingCapacityBytes());
    }

    @Test
    public void pendingCapacityWaitsForEveryActiveSession() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(512));
        state.acquireSession();
        state.acquireSession();
        state.report(mib(128));

        assertEquals(2, state.activeSessions());
        assertFalse(state.canReleasePending());

        state.releaseSession();
        assertEquals(1, state.activeSessions());
        assertFalse(state.canReleasePending());

        state.releaseSession();
        assertEquals(0, state.activeSessions());
        assertTrue(state.canReleasePending());
    }

    @Test
    public void returningToActualCapacityClearsPendingRebuild() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(256));
        state.report(mib(128));

        assertTrue(state.hasPending());
        assertEquals(mib(256), state.report(mib(256)));
        assertFalse(state.hasPending());
    }

    @Test
    public void smallShrinkInsideDeadbandDoesNotPendRebuild() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(1024));

        // Idle desired a few percent below the playback capacity: the other
        // modules' share of the total limit, not a user decision.
        assertEquals(mib(1024), state.report(mib(980)));
        assertFalse(state.hasPending());
        assertEquals(0, state.pendingCapacityBytes());
    }

    @Test
    public void smallGrowInsideDeadbandDoesNotPendRebuild() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(980));

        assertEquals(mib(980), state.report(mib(1024)));
        assertFalse(state.hasPending());
        assertEquals(0, state.pendingCapacityBytes());
    }

    @Test
    public void deadbandBoundaryIsFivePercentOfTheLargerCapacity() {
        CacheCapacityState shrink = new CacheCapacityState();
        shrink.recordCreated(1000);
        shrink.report(950);
        assertFalse(shrink.hasPending());
        shrink.report(949);
        assertTrue(shrink.hasPending());
        assertEquals(949, shrink.pendingCapacityBytes());

        CacheCapacityState grow = new CacheCapacityState();
        grow.recordCreated(950);
        grow.report(1000);
        assertFalse(grow.hasPending());
        grow.report(1001);
        assertTrue(grow.hasPending());
        assertEquals(1001, grow.pendingCapacityBytes());
    }

    @Test
    public void enteringAndLeavingPlaybackDoesNotPingPongInsideDeadband() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(1024));

        for (int play = 0; play < 3; play++) {
            state.acquireSession();
            state.report(mib(1024)); // playback phase ceiling
            state.releaseSession();
            state.report(mib(980)); // idle phase, total limit minus others
            assertFalse(state.hasPending());
            assertFalse(state.canReleasePending());
        }
        assertEquals(mib(1024), state.actualCapacityBytes());
    }

    @Test
    public void returningInsideDeadbandClearsPendingRebuild() {
        CacheCapacityState state = new CacheCapacityState();
        state.recordCreated(mib(256));
        state.report(mib(128));
        assertTrue(state.hasPending());

        assertEquals(mib(256), state.report(mib(250)));
        assertFalse(state.hasPending());
        assertEquals(0, state.pendingCapacityBytes());
    }

    private static long mib(long value) {
        return value * 1024L * 1024L;
    }
}
