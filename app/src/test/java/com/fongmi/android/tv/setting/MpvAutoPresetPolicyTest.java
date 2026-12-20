package com.fongmi.android.tv.setting;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MpvAutoPresetPolicyTest {

    @Test
    public void automaticPresetNoLongerUsesRecommendedByteAndBackLimits() {
        assertEquals(0, KernelPerformanceSetting.mpvBufferBytesOptionForPreset(
                PlaybackPerformanceSetting.PROFILE_AUTO));
        assertEquals(0, KernelPerformanceSetting.mpvBackBufferOptionForPreset(
                PlaybackPerformanceSetting.PROFILE_AUTO));
        assertEquals(3, KernelPerformanceSetting.mpvBufferBytesOptionForPreset(
                PlaybackPerformanceSetting.PROFILE_RECOMMENDED));
        assertEquals(2, KernelPerformanceSetting.mpvBackBufferOptionForPreset(
                PlaybackPerformanceSetting.PROFILE_RECOMMENDED));
    }

    @Test
    public void automaticHlsTextNoLongerClaimsFixedHighestBitrate() {
        assertEquals("自动 · ≤15Mbps起步",
                MpvPerformanceSetting.getHlsBitrateText(true));
    }
}
