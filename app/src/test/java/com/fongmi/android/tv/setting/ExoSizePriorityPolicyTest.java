package com.fongmi.android.tv.setting;

import org.junit.Test;

import static org.junit.Assert.assertFalse;

public class ExoSizePriorityPolicyTest {

    @Test
    public void presetsStrictlyRespectTargetBufferCapacity() {
        assertFalse(ExoPerformanceSetting.prioritizeTimeForPreset(PlaybackPerformanceSetting.PROFILE_RECOMMENDED));
        assertFalse(ExoPerformanceSetting.prioritizeTimeForPreset(PlaybackPerformanceSetting.PROFILE_COMPATIBLE));
        assertFalse(ExoPerformanceSetting.prioritizeTimeForPreset(PlaybackPerformanceSetting.PROFILE_LIGHTWEIGHT));
    }

}
