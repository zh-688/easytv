package com.fongmi.android.tv.core.setting;

/**
 * {@code Setting} 的公开常量值（ADR-0049）。
 *
 * <p><b>为什么单独成类。</b>{@code Setting} 里有 43 个 {@code public static final int}
 * 常量（壁纸名、CSP 预热模式、全屏菜单键…）。
 *
 * <p>这些引用不是方法调用——它们不触发任何偏好读写、不依赖 {@code Setting} 的任何
 * 状态。但它们计入 {@code setting_static_callsites} 指标，让这个指标的「耦合含义」
 * 被稀释：一个只读常量的文件与一个真正读写偏好的文件，在指标里看起来一样。
 *
 * <p>把常量搬进本类后，{@code Setting} 不再承载「配置值枚举」这个职责，
 * 调用方也不再依赖 {@code Setting} 这个门面——依赖从一个 1,500 行的类
 * 变成 43 个不可变整数。
 *
 * <p><b>数值逐字保留。</b>这些常量会持久化进 SharedPreferences（{@code int} 值
 * 直接写入），改动任何数值都会让既有用户的配置被误读。本类是纯搬移，不重排、不重编号。
 */
public final class SettingValues {

    private SettingValues() {
    }

    public static final int CSP_WARMUP_CUSTOM = 2;
    public static final int CSP_WARMUP_DEFAULT = 1;
    public static final int FULLSCREEN_MENU_KEY_EPISODES = 1;
    public static final int FULLSCREEN_MENU_KEY_NEXT_EPISODE = 2;
    public static final int LANGUAGE_SIMPLIFIED = 1;
    public static final int LANGUAGE_TRADITIONAL = 2;
    public static final int WALL_AURORA_GLASS = 10;
    public static final int WALL_BLUE_SILK = 30;
    public static final int WALL_CHAMPAGNE_MIST = 15;
    public static final int WALL_CRYSTAL_SKY = 21;
    public static final int WALL_CYAN_CRYSTAL = 35;
    public static final int WALL_DAYLIGHT_MINIMAL = 25;
    public static final int WALL_DEEP_SEA = 26;
    public static final int WALL_DEEP_SPACE_GLASS = 17;
    public static final int WALL_DREAM_PURPLE = 22;
    public static final int WALL_EMERALD_AURORA = 29;
    public static final int WALL_FOREST_MIST = 24;
    public static final int WALL_GLASS_GRADIENT = 16;
    public static final int WALL_GRAPHITE_SMOKE = 32;
    public static final int WALL_GREEN = 1;
    public static final int WALL_LAVENDER_CRYSTAL = 36;
    public static final int WALL_LIQUID_CHROME = 13;
    public static final int WALL_MIDNIGHT_MOON = 34;
    public static final int WALL_MINT_GLACIER = 12;
    public static final int WALL_NEON_BERRY = 14;
    public static final int WALL_NEON_CYBER = 19;
    public static final int WALL_PASTEL_PRISM = 33;
    public static final int WALL_PEACH_DAWN = 31;
    public static final int WALL_POLAR_LIGHT_GLASS = 18;
    public static final int WALL_ROSE_VEIL = 28;
    public static final int WALL_SKY_MINT = 23;
    public static final int WALL_SUNSET_PRISM = 11;
    public static final int WALL_VIOLET_SMOKE = 27;
    public static final int WALL_WARM_MOON_GLASS = 20;
}
