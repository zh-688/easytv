package com.fongmi.android.tv.player.exo;

final class CacheCapacityState {

    /**
     * Rebuild deadband, as a fraction of the larger of actual/desired capacity.
     *
     * <p>The desired capacity is recomputed at every session boundary and it
     * moves for reasons that have nothing to do with a user decision: the
     * playback phase answers to the playback ceiling while the idle phase
     * answers to what the other cache modules leave of the total limit, and
     * both the other modules' size and the free storage behind the reserve
     * calculation drift by small amounts between two plays. Without a
     * deadband every such drift marked a pending rebuild, so entering and
     * leaving playback released and reconstructed the SimpleCache (directory
     * scan, index load, eviction) just to land a few percent away, then did
     * it again in reverse on the next play. A change inside the deadband
     * keeps the running capacity instead: it stays within this fraction of
     * the desired figure, and any larger move — including every step of the
     * panel's limit options, which at least double — still rebuilds.</p>
     */
    private static final long DEADBAND_DIVISOR = 20; // 5%

    private boolean created;
    private boolean pending;
    private long actualCapacityBytes;
    private long pendingCapacityBytes;
    private int activeSessions;

    synchronized void recordCreated(long capacityBytes) {
        created = true;
        pending = false;
        actualCapacityBytes = Math.max(0, capacityBytes);
        pendingCapacityBytes = 0;
    }

    synchronized long report(long desiredCapacityBytes) {
        long desired = Math.max(0, desiredCapacityBytes);
        if (!created) return desired;
        pending = !withinDeadband(actualCapacityBytes, desired);
        pendingCapacityBytes = pending ? desired : 0;
        return actualCapacityBytes;
    }

    /**
     * Whether keeping the actual capacity is close enough to the desired one
     * that rebuilding would buy nothing. Measured against the larger of the
     * two so the answer is the same from either side: a shrink that is
     * ignored on the way out cannot become a grow that rebuilds on the way
     * back in. Zero is never inside the deadband — disabling the cache and
     * growing out of a disabled cache are real changes at any size.
     */
    private static boolean withinDeadband(long actualCapacityBytes, long desiredCapacityBytes) {
        if (actualCapacityBytes == 0 || desiredCapacityBytes == 0) {
            return actualCapacityBytes == desiredCapacityBytes;
        }
        long difference = Math.abs(desiredCapacityBytes - actualCapacityBytes);
        return difference <= Math.max(actualCapacityBytes, desiredCapacityBytes) / DEADBAND_DIVISOR;
    }

    synchronized boolean hasPending() {
        return created && pending;
    }

    synchronized long pendingCapacityBytes() {
        return pendingCapacityBytes;
    }

    synchronized long actualCapacityBytes() {
        return actualCapacityBytes;
    }

    synchronized void acquireSession() {
        activeSessions++;
    }

    synchronized void releaseSession() {
        activeSessions = Math.max(0, activeSessions - 1);
    }

    synchronized boolean canReleasePending() {
        return activeSessions == 0 && hasPending();
    }

    synchronized int activeSessions() {
        return activeSessions;
    }

    synchronized void recordReleased() {
        created = false;
        pending = false;
        actualCapacityBytes = 0;
        pendingCapacityBytes = 0;
    }
}
