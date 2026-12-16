package com.fongmi.android.tv.setting;

import com.github.catvod.utils.Prefers;

/**
 * 播放参数覆盖层（PlayerOsdController 诊断面板）的显示定制：
 * 每一行参数可单独开关，字体大小可调。默认全部显示、字号自动，
 * 与定制功能上线前的行为完全一致。
 */
public final class PlaybackStatsSetting {

    public static final int FONT_MIN_SP = 8;
    public static final int FONT_MAX_SP = 20;
    /** 滑杆初始位置：约等于横屏自动字号，拖动后才落盘为固定字号。 */
    public static final int FONT_DEFAULT_SP = 10;

    private static final String KEY_PREFIX = "player_stats_show_";
    private static final String KEY_FONT_SP = "player_stats_font_sp";

    /** 覆盖层每一行参数，顺序与面板渲染顺序一致。 */
    public enum Group {
        ERROR("error"),
        VIDEO("video"),
        AUDIO("audio"),
        NETWORK("network"),
        NETWORK_PROTECTION("network_protection"),
        MPV_RENDER("mpv_render"),
        MPV_RUNTIME("mpv_runtime"),
        GPU("gpu"),
        CPU("cpu"),
        MEMORY("memory"),
        FRAME_TIMING("frame_timing"),
        PLAYBACK("playback"),
        CONFIG("config"),
        STARTUP("startup"),
        CONCLUSION("conclusion"),
        DEVICE("device"),
        SYSTEM("system"),
        CHIP("chip"),
        SCREEN("screen"),
        WEBVIEW("webview"),
        NETWORK_ENV("network_env");

        private final String key;

        Group(String key) {
            this.key = key;
        }

        public String key() {
            return KEY_PREFIX + key;
        }
    }

    private PlaybackStatsSetting() {
    }

    public static boolean isShown(Group group) {
        return Prefers.getBoolean(group.key(), true);
    }

    public static void putShown(Group group, boolean shown) {
        Prefers.put(group.key(), shown);
    }

    public static int getShownCount() {
        int count = 0;
        for (Group group : Group.values()) if (isShown(group)) count++;
        return count;
    }

    public static int getTotalCount() {
        return Group.values().length;
    }

    /** 0 = 自动（沿用覆盖层按横竖屏计算的字号）。 */
    public static int getFontSp() {
        int sp = Prefers.getInt(KEY_FONT_SP, 0);
        return sp <= 0 ? 0 : clampFontSp(sp);
    }

    public static void putFontSp(int sp) {
        Prefers.put(KEY_FONT_SP, clampFontSp(sp));
    }

    public static boolean isFontAuto() {
        return getFontSp() <= 0;
    }

    /** 覆盖层实际字号：用户设定优先，未设定时用自动值。 */
    public static float resolveFontSp(float autoSp) {
        int sp = getFontSp();
        return sp > 0 ? sp : autoSp;
    }

    public static int clampFontSp(int sp) {
        return Math.max(FONT_MIN_SP, Math.min(FONT_MAX_SP, sp));
    }

    public static void reset() {
        for (Group group : Group.values()) Prefers.remove(group.key());
        Prefers.remove(KEY_FONT_SP);
    }
}
