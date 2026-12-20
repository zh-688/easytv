package com.fongmi.android.tv.setting;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class AudioPassthroughPresetPolicyTest {

    @Test
    public void exoAndMpvPresetsEnableCapabilityNegotiatedPassthrough() {
        assertTrue(KernelPerformanceSetting.audioPassthroughForPreset(
                PlayerSetting.EXO));
        assertTrue(KernelPerformanceSetting.audioPassthroughForPreset(
                PlayerSetting.MPV));
        assertTrue(KernelPerformanceSetting.audioPassthroughForPreset(
                PlayerSetting.SYSTEM));
    }

}
