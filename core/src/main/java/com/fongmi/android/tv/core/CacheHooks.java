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
 * 「哪些站源脚本的缓存要保住」「某个缓存模块怎么清」。
 * 把这些收进本契约后，{@code cache} 只依赖 {@code :core}（ADR-0043）。
 *
 * <p><b>未注册时的行为。</b>同 {@link AppContext} / {@link AppHooks}：{@code App} 在启动时
 * 注册实现。未注册（单测 / 降级）时，查询类返回保守值（「没有进行中的上传」、
 * 「没有活跃站源脚本」），清理类返回 {@code false}（「没清掉任何东西」）而不是抛异常。
 */
public final class CacheHooks {

    public interface Impl {
        /** 应用更新包是否正在下载——下载中的文件不能当残留清掉。 */
        boolean isUpdating();

        /** 当前已加载的站源脚本 key（jar/py/js），它们的缓存必须保住。 */
        Set<String> activePluginKeys();

        /** 清掉 EPG 缓存，返回是否真的清了东西。 */
        boolean clearEpgCache();

        /** 清掉 MPV HLS 代理缓存，返回是否真的清了东西（idle 时才清）。 */
        boolean clearMpvHlsCache();

        /** 清掉 Glide 磁盘缓存。 */
        void clearGlideDiskCache();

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

    public static void publishCacheChanged() {
        Impl value = impl;
        if (value != null) value.publishCacheChanged();
    }
}
