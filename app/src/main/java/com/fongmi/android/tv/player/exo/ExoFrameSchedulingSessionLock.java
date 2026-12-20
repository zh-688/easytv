package com.fongmi.android.tv.player.exo;

/** Keeps renderer parameters consistent within one playback session. */
public final class ExoFrameSchedulingSessionLock {

    private ExoFrameSchedulingDecision rendererDecision;
    private ExoFrameSchedulingDecision sessionDecision;

    public ExoFrameSchedulingSessionLock(
            ExoFrameSchedulingDecision initialDecision) {
        rendererDecision = safe(initialDecision);
        sessionDecision = rendererDecision;
    }

    public synchronized boolean requiresRendererRebuild(
            ExoFrameSchedulingDecision desired) {
        return !rendererDecision.sameRendererSettings(safe(desired));
    }

    public synchronized boolean lockForNextPlayback(
            ExoFrameSchedulingDecision desired) {
        ExoFrameSchedulingDecision safeDesired = safe(desired);
        if (!rendererDecision.sameRendererSettings(safeDesired)) return false;
        sessionDecision = safeDesired;
        return true;
    }

    public synchronized void onRendererRebuilt(
            ExoFrameSchedulingDecision decision) {
        rendererDecision = safe(decision);
        sessionDecision = rendererDecision;
    }

    public synchronized ExoFrameSchedulingDecision
    sessionDecision() {
        return sessionDecision;
    }

    public synchronized ExoFrameSchedulingDecision
    rendererDecision() {
        return rendererDecision;
    }

    private static ExoFrameSchedulingDecision safe(
            ExoFrameSchedulingDecision decision) {
        return decision == null
                ? ExoFrameSchedulingDecision.stable(
                false, false, false)
                : decision;
    }
}
