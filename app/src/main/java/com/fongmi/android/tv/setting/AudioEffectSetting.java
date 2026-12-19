package com.fongmi.android.tv.setting;

import com.github.catvod.utils.Prefers;

/** 音频均衡预设与人声增强开关。 */
public final class AudioEffectSetting {

    public static final int PRESET_OFF = 0;
    public static final int PRESET_VOICE = 1;
    public static final int PRESET_BASS = 2;
    public static final int PRESET_NIGHT = 3;
    public static final int PRESET_COUNT = 4;

    private AudioEffectSetting() {
    }

    public static int getEqPreset() {
        int value = Prefers.getInt("audio_eq_preset", PRESET_OFF);
        return value < 0 || value >= PRESET_COUNT ? PRESET_OFF : value;
    }

    public static void putEqPreset(int preset) {
        Prefers.put("audio_eq_preset", preset < 0 || preset >= PRESET_COUNT ? PRESET_OFF : preset);
    }

    public static boolean isVoiceEnhance() {
        return Prefers.getBoolean("audio_voice_enhance", false);
    }

    public static void putVoiceEnhance(boolean enabled) {
        Prefers.put("audio_voice_enhance", enabled);
    }

    public static boolean isEnabled() {
        return getEqPreset() != PRESET_OFF || isVoiceEnhance();
    }
}
