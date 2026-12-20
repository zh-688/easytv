package com.fongmi.android.tv.setting;

import com.github.catvod.utils.Prefers;

/**
 * 音频均衡档位（仅 EXO 内核生效）。
 * 旧版「人声预设 + 人声增强开关」已合并为单一档位：人声增强是独立一档，
 * 旧开关开着且档位为关/人声时迁移到人声增强档；低音/夜间保留原档位。
 * 迁移后清掉旧键，避免用户改档后被旧开关再次覆盖；旧备份恢复出旧键时会重新迁移。
 */
public final class AudioEffectSetting {

    public static final int PRESET_OFF = 0;
    public static final int PRESET_VOICE = 1;
    public static final int PRESET_BASS = 2;
    public static final int PRESET_NIGHT = 3;
    public static final int PRESET_VOICE_ENHANCE = 4;
    public static final int PRESET_COUNT = 5;

    private static final String KEY_PRESET = "audio_eq_preset";
    private static final String KEY_LEGACY_VOICE_ENHANCE = "audio_voice_enhance";

    private AudioEffectSetting() {
    }

    public static int getEqPreset() {
        int value = Prefers.getInt(KEY_PRESET, PRESET_OFF);
        int preset = value < 0 || value >= PRESET_COUNT ? PRESET_OFF : value;
        if (Prefers.getBoolean(KEY_LEGACY_VOICE_ENHANCE, false)) {
            if (preset == PRESET_OFF || preset == PRESET_VOICE) preset = PRESET_VOICE_ENHANCE;
            Prefers.put(KEY_PRESET, preset);
            Prefers.remove(KEY_LEGACY_VOICE_ENHANCE);
        }
        return preset;
    }

    public static void putEqPreset(int preset) {
        Prefers.put(KEY_PRESET, preset < 0 || preset >= PRESET_COUNT ? PRESET_OFF : preset);
        Prefers.remove(KEY_LEGACY_VOICE_ENHANCE);
    }

    public static boolean isEnabled() {
        return getEqPreset() != PRESET_OFF;
    }
}
