package com.fongmi.android.tv.player.exo;

import com.fongmi.android.tv.setting.ExoPerformanceSetting;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ExoFrameSchedulingPlayerSettingsTest {

    @Test
    public void dynamicSchedulingChangeRequiresPlayerRebuild() {
        ExoFrameSchedulingDecision decision =
                ExoFrameSchedulingDecision.stable(false, true, false);
        ExoFrameSchedulingPlayerSettings enabled = settings(
                decision, true, ExoPerformanceSetting.CODEC_QUEUE_AUTO);
        ExoFrameSchedulingPlayerSettings disabled = settings(
                decision, false, ExoPerformanceSetting.CODEC_QUEUE_AUTO);

        assertFalse(enabled.samePlayerConfiguration(disabled));
    }

    @Test
    public void codecQueueModeChangeRequiresPlayerRebuild() {
        ExoFrameSchedulingDecision decision =
                ExoFrameSchedulingDecision.stable(false, true, false);
        ExoFrameSchedulingPlayerSettings automatic = settings(
                decision, true, ExoPerformanceSetting.CODEC_QUEUE_AUTO);
        ExoFrameSchedulingPlayerSettings asynchronous = settings(
                decision, true, ExoPerformanceSetting.CODEC_QUEUE_ASYNC);

        assertFalse(automatic.samePlayerConfiguration(asynchronous));
    }

    @Test
    public void identicalStableDecisionCanReusePlayerConfiguration() {
        ExoFrameSchedulingDecision current =
                ExoFrameSchedulingDecision.stable(true, true, false);
        ExoFrameSchedulingDecision next =
                ExoFrameSchedulingDecision.stable(true, true, false);

        assertTrue(settings(current, true, ExoPerformanceSetting.CODEC_QUEUE_AUTO)
                .samePlayerConfiguration(
                        settings(next, true, ExoPerformanceSetting.CODEC_QUEUE_AUTO)));
    }

    private static ExoFrameSchedulingPlayerSettings settings(
            ExoFrameSchedulingDecision decision,
            boolean dynamic,
            int codecQueueMode) {
        return new ExoFrameSchedulingPlayerSettings(
                decision, dynamic, codecQueueMode);
    }
}
