package com.fongmi.android.tv.player.exo;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ExoFrameSchedulingSessionLockTest {

    @Test
    public void durationChangeWaitsForRendererRebuild() {
        ExoFrameSchedulingDecision durationOff =
                ExoFrameSchedulingDecision.stable(false, true, false);
        ExoFrameSchedulingDecision durationOn =
                ExoFrameSchedulingDecision.stable(true, true, false);
        ExoFrameSchedulingSessionLock lock =
                new ExoFrameSchedulingSessionLock(durationOff);

        assertTrue(lock.requiresRendererRebuild(durationOn));
        assertFalse(lock.lockForNextPlayback(durationOn));

        lock.onRendererRebuilt(durationOn);
        assertFalse(lock.requiresRendererRebuild(durationOn));
    }

    @Test
    public void identicalStableDecisionSwitchesWithoutRebuild() {
        ExoFrameSchedulingDecision current =
                ExoFrameSchedulingDecision.stable(true, true, false);
        ExoFrameSchedulingDecision next =
                ExoFrameSchedulingDecision.stable(true, true, false);
        ExoFrameSchedulingSessionLock lock =
                new ExoFrameSchedulingSessionLock(current);

        assertFalse(lock.requiresRendererRebuild(next));
        assertTrue(lock.lockForNextPlayback(next));
    }
}
