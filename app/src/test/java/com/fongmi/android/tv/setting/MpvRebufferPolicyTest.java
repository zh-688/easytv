package com.fongmi.android.tv.setting;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MpvRebufferPolicyTest {

    @Test
    public void fixedProfilesUseOneToThreeSecondRecoveryRange() {
        assertEquals(2_000, MpvPerformanceSetting.rebufferForPreset(PlaybackPerformanceSetting.PROFILE_AUTO));
        assertEquals(2_000, MpvPerformanceSetting.rebufferForPreset(PlaybackPerformanceSetting.PROFILE_RECOMMENDED));
        assertEquals(3_000, MpvPerformanceSetting.rebufferForPreset(PlaybackPerformanceSetting.PROFILE_COMPATIBLE));
        assertEquals(3_000, MpvPerformanceSetting.rebufferForPreset(PlaybackPerformanceSetting.PROFILE_LIGHTWEIGHT));
    }

    @Test
    public void customRangeKeepsOnlySupportedRecoverySteps() {
        assertEquals(1_000, MpvPerformanceSetting.normalizeRebuffer(500));
        assertEquals(2_000, MpvPerformanceSetting.normalizeRebuffer(1_500));
        assertEquals(3_000, MpvPerformanceSetting.normalizeRebuffer(2_500));
        assertEquals(5_000, MpvPerformanceSetting.normalizeRebuffer(4_000));
        assertEquals(8_000, MpvPerformanceSetting.normalizeRebuffer(7_000));
        assertEquals(10_000, MpvPerformanceSetting.normalizeRebuffer(9_000));
        assertEquals(15_000, MpvPerformanceSetting.normalizeRebuffer(12_000));
    }

}
