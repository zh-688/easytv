package com.fongmi.android.tv.core;

/**
 * {@code utils} 层需要的配置查询与重载能力（ADR-0055）。
 *
 * <p><b>存在理由。</b>{@code api ↔ utils} 是一对双向依赖：{@code api → utils} 27 条、
 * {@code utils → api} 4 条（`AppBackup` / `AudioUtil` / `ImgUtil` / `Sniffer`）。
 * 断掉 27 条显然不划算，断 4 条才是对的——那 4 处都是**单点调用**：
 *
 * <pre>
 * AppBackup:  VodConfig.get().clear().init().load(...) / WallConfig...
 * AudioUtil:  SiteApi.PUSH 常量 + VodConfig.get().getSite(key)
 * ImgUtil:    VodConfig.get().getConfig().getLogo()
 * Sniffer:    RuleConfig.get().getRules()
 * </pre>
 *
 * <p>把它们收进本契约后，{@code utils} 不再 import {@code api}，
 * 该双向对从 {@code bidirectional_pairs} 里消失。
 *
 * <p><b>与 {@link AppHooks} / {@link CacheHooks} 同一模式。</b>`App` 在启动时注册实现；
 * 未注册（单测 / 降级）时查询类返回保守值，重载类什么都不做。
 */
public final class ConfigHooks {

    /** {@code SiteApi.PUSH} 的同值常量——避免 utils 为了一个字符串常量依赖整个 api 包。 */
    public static final String PUSH_SITE_KEY = "push_agent";

    public interface Impl {
        /** 按 key 查已配置站点；不存在返回 null。{@code Site} 用 Object 传递，避免 :core 依赖 bean。 */
        Object findSite(String key);

        /** 当前配置的 logo URL；未配置返回空串。 */
        String configLogo();

        /** 所有规则（用于按 host 匹配嗅探规则）。 */
        java.util.List<Object> sniffRules();

        /** 备份恢复后重载两套配置（vod / wall）。 */
        void reloadConfigsAfterRestore();

        /** 后台播放策略（PlayerSetting.getBackground()，含归一化写回）。 */
        int backgroundPlaybackMode();

        /** 自定义画面比例（PlayerSetting.getCustomAspectRatio()，宽度/高度复合计算）。 */
        float customAspectRatio();
    }

    private static volatile Impl impl;

    private ConfigHooks() {
    }

    public static void install(Impl value) {
        impl = value;
    }

    public static Object findSite(String key) {
        Impl value = impl;
        return value == null ? null : value.findSite(key);
    }

    public static String configLogo() {
        Impl value = impl;
        return value == null ? "" : value.configLogo();
    }

    public static java.util.List<Object> sniffRules() {
        Impl value = impl;
        return value == null ? java.util.Collections.emptyList() : value.sniffRules();
    }

    public static void reloadConfigsAfterRestore() {
        Impl value = impl;
        if (value != null) value.reloadConfigsAfterRestore();
    }

    public static int backgroundPlaybackMode() {
        Impl value = impl;
        return value == null ? 0 : value.backgroundPlaybackMode();
    }

    public static float customAspectRatio() {
        Impl value = impl;
        return value == null ? 0f : value.customAspectRatio();
    }
}
