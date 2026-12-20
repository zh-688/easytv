package com.fongmi.android.tv.player;

import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;

import com.fongmi.android.tv.setting.AudioEffectSetting;

/**
 * 把系统 AudioEffect 挂到当前播放的 audio session 上（均衡仅 EXO 内核标注生效；
 * 其它内核拿不到或不保证 session id 时静默跳过）。
 * 任何失败都吞掉，绝不影响播放。
 */
public final class AudioEffectController {

    private static int sessionId;
    private static Equalizer equalizer;
    private static LoudnessEnhancer loudness;

    private AudioEffectController() {
    }

    public static synchronized void attach(int id) {
        if (id <= 0) return;
        if (id == sessionId && (equalizer != null || loudness != null || !AudioEffectSetting.isEnabled())) {
            apply();
            return;
        }
        releaseLocked();
        sessionId = id;
        apply();
    }

    /** 设置变更后调用，按当前 session 重新应用。 */
    public static synchronized void refresh() {
        if (sessionId > 0) apply();
    }

    public static synchronized void release() {
        releaseLocked();
        sessionId = 0;
    }

    private static void releaseLocked() {
        if (equalizer != null) {
            try { equalizer.release(); } catch (Throwable ignored) {}
            equalizer = null;
        }
        if (loudness != null) {
            try { loudness.release(); } catch (Throwable ignored) {}
            loudness = null;
        }
    }

    private static void apply() {
        try {
            applyEqualizer();
        } catch (Throwable ignored) {
        }
        try {
            applyLoudness();
        } catch (Throwable ignored) {
        }
    }

    private static void applyEqualizer() {
        int preset = AudioEffectSetting.getEqPreset();
        if (preset == AudioEffectSetting.PRESET_OFF) {
            if (equalizer != null) equalizer.setEnabled(false);
            return;
        }
        if (equalizer == null) equalizer = new Equalizer(0, sessionId);
        short bands = equalizer.getNumberOfBands();
        short[] range = equalizer.getBandLevelRange();
        for (short band = 0; band < bands; band++) {
            int freq = equalizer.getCenterFreq(band) / 1000;
            int level = levelFor(preset, freq);
            level = Math.max(range[0], Math.min(range[1], level));
            equalizer.setBandLevel(band, (short) level);
        }
        equalizer.setEnabled(true);
    }

    /** 返回毫贝尔（100 = 1dB）。 */
    private static int levelFor(int preset, int freqHz) {
        int level = 0;
        switch (preset) {
            case AudioEffectSetting.PRESET_VOICE, AudioEffectSetting.PRESET_VOICE_ENHANCE -> {
                if (freqHz < 250) level = -300;
                else if (freqHz >= 1000 && freqHz <= 4000) level = 400;
                else if (freqHz > 8000) level = 200;
            }
            case AudioEffectSetting.PRESET_BASS -> {
                if (freqHz < 250) level = 600;
                else if (freqHz < 1000) level = 200;
            }
            case AudioEffectSetting.PRESET_NIGHT -> {
                // 压低频轰鸣、抬人声段，夜间小音量也能听清对白
                if (freqHz < 250) level = -600;
                else if (freqHz >= 1000 && freqHz <= 4000) level = 300;
                else if (freqHz > 8000) level = -200;
            }
            default -> {
            }
        }
        // 人声增强档 = 人声预设再叠一层人声段增益（旧开关合并进来的一档）
        if (preset == AudioEffectSetting.PRESET_VOICE_ENHANCE && freqHz >= 1000 && freqHz <= 4000) level += 300;
        return level;
    }

    private static void applyLoudness() {
        boolean voice = AudioEffectSetting.getEqPreset() == AudioEffectSetting.PRESET_VOICE_ENHANCE;
        boolean night = AudioEffectSetting.getEqPreset() == AudioEffectSetting.PRESET_NIGHT;
        if (!voice && !night) {
            if (loudness != null) loudness.setEnabled(false);
            return;
        }
        if (loudness == null) loudness = new LoudnessEnhancer(sessionId);
        // 人声增强抬整体响度；夜间模式小幅抬升配合 EQ 压低频
        loudness.setTargetGain(voice ? 600 : 300);
        loudness.setEnabled(true);
    }
}
