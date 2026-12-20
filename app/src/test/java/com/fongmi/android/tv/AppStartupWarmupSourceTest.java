package com.fongmi.android.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 冷启动播放页时，主线程曾花约 0.9s 同步启动 CPython
 * （SubtitleProviderRegistry -> SubtitleSourceManager -> PythonSubtitleScriptRuntime -> Loader），
 * 因为这条链挂在 VideoActivity / TmdbDetailActivity 的构造期。
 * 中间曾改为「App 启动时后台线程预热」，但预热本身仍等于冷启动就拉起 CPython 与三个内置
 * py 字幕源，用户要求任何未被使用的 py 源都不应被初始化。
 *
 * <p><b>契约已按方案 B（完全按需）反转</b>：本测试过去断言预热存在，现在断言它不再存在。
 * 这不是「测试被削弱」——它仍然锁定同一条性能契约，只是目标从「预热过」变成「启动不做」。
 * 真正的按需触发由 {@code SubtitleMatchService} 的懒访问器承担，那部分由
 * {@code SubtitleProviderRegistryLazyInitTest} 锁定。
 */
public class AppStartupWarmupSourceTest {

    @Test
    public void theApplicationNoLongerWarmsSubtitleProvidersUp() throws Exception {
        String source = readSource();
        assertFalse("App 不得再预热字幕注册表：预热会无条件启动 CPython 并初始化三个内置 py 源",
                source.contains("warmSubtitleProviders"));
        assertFalse("App 不得直接解析字幕注册表",
                source.contains("SubtitleProviderRegistry"));
    }

    @Test
    public void onCreateKeepsTheRemainingStartupOrder() throws Exception {
        String body = methodBody(readSource(), "public void onCreate()");
        int deferred = body.indexOf("post(() -> CacheScheduler.get().start()");
        assertTrue("the deferred cache starter must stay", deferred >= 0);
        assertTrue("the existing startup contract must stay intact",
                body.contains("ThemeController.applyNightModeToApp();"));
        assertTrue("the existing startup contract must stay intact",
                body.contains("Proxy.setStarter"));
        assertTrue("the badge warmup must stay (it is not a script runtime)",
                body.contains("warmMediaBadgePatterns();"));
    }

    private static String readSource() throws Exception {
        Path moduleRelative = Path.of("src", "main", "java", "com", "fongmi", "android", "tv", "App.java");
        Path path = Files.exists(moduleRelative) ? moduleRelative : Path.of("app").resolve(moduleRelative);
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String methodBody(String source, String signature) {
        int start = source.indexOf(signature);
        assertTrue("source is missing " + signature, start >= 0);
        int open = source.indexOf('{', start + signature.length());
        assertTrue("source is missing the body of " + signature, open > start);
        int depth = 0;
        for (int i = open; i < source.length(); i++) {
            char current = source.charAt(i);
            if (current == '{') depth++;
            else if (current == '}' && --depth == 0) return source.substring(start, i + 1);
        }
        throw new AssertionError("unclosed body for " + signature);
    }
}
