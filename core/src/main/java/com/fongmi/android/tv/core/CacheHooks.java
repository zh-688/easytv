package com.fongmi.android.tv.core;

import java.util.Collections;
import java.util.Set;

/**
 * The {@code App}-level operations the {@code cache} module needs, exposed without importing
 * the {@code app} classes that currently implement them.
 *
 * <p><b>存在理由。</b>{@code cache} 包的 12 条出边里，除了 11 处 {@code App.post}
 * （已由 {@link ThreadingHooks} 覆盖）剩下的都是「能力调用」而非「类型依赖」：
 * 清理缓存时需要知道「上传/更新是否正在进行」「插件缓存目录叫什么」
 * 「哪些插件的缓存要保住」「某个缓存模块怎么清」。
 * 把这些收进本契约后，{@code cache} 只依赖 {@code :core}（ADR-0043）。
 *
 * <p><b>为什么这些键要下沉而不是留在原处。</b>{@code PluginAuditStore.FILE_NAME} 与
 * {@code PluginHttpCache.DIRECTORY} 是**目录布局契约**，不是 plugin 包的私有实现。
 * cache 要按名字清理它们，就说明这份布局是两个包共享的约定——留在 plugin 包里
 * 会让 cache 永远依赖 plugin。
 *
 * <p><b>未注册时的行为。</b>同 {@link AppContext} / {@link AppHooks}：{@code App} 在启动时
 * 注册实现。未注册（单测 / 降级）时，查询类返回保守值（「没有进行中的上传」、
 * 「没有活跃插件」），清理类返回 {@code false}（「没清掉任何东西」）而不是抛异常。
 */
public final class CacheHooks {

    /** 插件审计日志的文件名。由 {@code plugin.PluginAuditStore} 注册时提供。 */
    public static final String PLUGIN_AUDIT_FILE_NAME = "webhtv-plugin-audit.log";

    /** 插件 HTTP 缓存的子目录名。由 {@code plugin.PluginHttpCache} 注册时提供。 */
    public static final String PLUGIN_HTTP_CACHE_DIRECTORY = "plugin-http-cache";

    public interface Impl {
        /** 应用更新包是否正在下载——下载中的文件不能当残留清掉。 */
        boolean isUpdating();

        /** 当前已加载的插件 key，它们的缓存必须保住。 */
        Set<String> activePluginKeys();

        /** 清掉 WebHome 注入扩展的注册表，返回是否真的清了东西。 */
        boolean clearWebHomeExtensions();

        /** 清掉 WebHome 原始响应缓存，返回是否真的清了东西。 */
        boolean clearWebHomeRawCache();

        /** 清掉 EPG 缓存，返回是否真的清了东西。 */
        boolean clearEpgCache();

        /** 清掉 MPV HLS 代理缓存，返回是否真的清了东西（idle 时才清）。 */
        boolean clearMpvHlsCache();

        /** 清掉 Glide 磁盘缓存。 */
        void clearGlideDiskCache();

        /** 清掉内存中的插件审计环形缓冲与磁盘文件。 */
        void clearPluginAuditLog();

        /** 广播「缓存已变化」，让界面刷新。 */
        void publishCacheChanged();
    }

    private static volatile Impl impl;

    private CacheHooks() {
    }

    public static void install(Impl value) {
        impl = value;
    }

    public static boolean isUpdating() {
        Impl value = impl;
        return value != null && value.isUpdating();
    }


    public static Set<String> activePluginKeys() {
        Impl value = impl;
        return value == null ? Collections.emptySet() : value.activePluginKeys();
    }

    public static boolean clearWebHomeExtensions() {
        Impl value = impl;
        return value != null && value.clearWebHomeExtensions();
    }

    public static boolean clearWebHomeRawCache() {
        Impl value = impl;
        return value != null && value.clearWebHomeRawCache();
    }

    public static boolean clearEpgCache() {
        Impl value = impl;
        return value != null && value.clearEpgCache();
    }

    public static boolean clearMpvHlsCache() {
        Impl value = impl;
        return value != null && value.clearMpvHlsCache();
    }

    public static void clearGlideDiskCache() {
        Impl value = impl;
        if (value != null) value.clearGlideDiskCache();
    }

    public static void clearPluginAuditLog() {
        Impl value = impl;
        if (value != null) value.clearPluginAuditLog();
    }

    public static void publishCacheChanged() {
        Impl value = impl;
        if (value != null) value.publishCacheChanged();
    }
}
