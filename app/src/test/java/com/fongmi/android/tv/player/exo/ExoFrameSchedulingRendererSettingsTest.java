package com.fongmi.android.tv.player.exo;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ExoFrameSchedulingRendererSettingsTest {

    @Test
    public void oneSettingsObjectCarriesBothRendererFactors() {
        ExoFrameSchedulingRendererSettings settings =
                ExoFrameSchedulingRendererSettings.from(
                        ExoFrameSchedulingDecision.stable(true, true, false));

        assertEquals(50_000L, settings.earlySchedulingThresholdUs());
        assertTrue(settings.durationToProgressEnabled());
    }

    @Test
    public void synchronousQueueDisablesDurationToProgress() {
        ExoFrameSchedulingRendererSettings settings =
                ExoFrameSchedulingRendererSettings.from(
                        ExoFrameSchedulingDecision.stable(true, true, true));

        assertEquals(50_000L, settings.earlySchedulingThresholdUs());
        assertFalse(settings.durationToProgressEnabled());
    }

    @Test
    public void nullDecisionFailsBackToMedia3Threshold() {
        ExoFrameSchedulingRendererSettings settings =
                ExoFrameSchedulingRendererSettings.from(null);

        assertEquals(50_000L, settings.earlySchedulingThresholdUs());
        assertFalse(settings.durationToProgressEnabled());
    }
}
