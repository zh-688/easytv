package com.fongmi.android.tv.setting;

import com.github.catvod.utils.Prefers;

/** 音频均衡档位（仅 EXO 内核生效）：人声增强是独立一档。 */
public final class AudioEffectSetting {

    public static final int PRESET_OFF = 0;
    public static final int PRESET_VOICE = 1;
    public static final int PRESET_BASS = 2;
    public static final int PRESET_NIGHT = 3;
    public static final int PRESET_VOICE_ENHANCE = 4;
    public static final int PRESET_COUNT = 5;

    private static final String KEY_PRESET = "audio_eq_preset";

    private AudioEffectSetting() {
    }

    public static int getEqPreset() {
        int value = Prefers.getInt(KEY_PRESET, PRESET_OFF);
        return value < 0 || value >= PRESET_COUNT ? PRESET_OFF : value;
    }

    public static void putEqPreset(int preset) {
        Prefers.put(KEY_PRESET, preset < 0 || preset >= PRESET_COUNT ? PRESET_OFF : preset);
    }

    public static boolean isEnabled() {
        return getEqPreset() != PRESET_OFF;
    }
}
