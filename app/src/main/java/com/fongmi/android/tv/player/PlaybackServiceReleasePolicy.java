package com.fongmi.android.tv.player;

public final class PlaybackServiceReleasePolicy {

    public enum Action {
        DETACH,
        RESET_SESSION,
        SUSPEND_AND_RESET,
        STANDBY,
        SHUTDOWN
    }

    private PlaybackServiceReleasePolicy() {
    }

    public static Action decide(boolean owner, boolean keepAlive, boolean hasConsumer) {
        return decide(owner, keepAlive, hasConsumer, false);
    }

    public static Action decide(boolean owner, boolean keepAlive, boolean hasConsumer, boolean prewarm) {
        if (owner && keepAlive) return Action.RESET_SESSION;
        if (hasConsumer) return owner ? Action.SUSPEND_AND_RESET : Action.RESET_SESSION;
        if (owner && prewarm) return Action.STANDBY;
        return owner ? Action.SHUTDOWN : Action.DETACH;
    }
}
