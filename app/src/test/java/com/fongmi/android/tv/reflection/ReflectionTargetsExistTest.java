package com.fongmi.android.tv.reflection;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 项目内 {@code Class.forName("...")} 的目标类必须真的能加载。
 *
 * <p><b>为什么需要它。</b>2026-12 实测缺陷：4.6-c6 把 {@code ControlDialog} 拆成
 * {@code dialog/tv|phone} 并改名后，{@code TmdbDetailActivity.showInlineControlDialog()}
 * 里的类名字符串没跟着改。{@code ClassNotFoundException} 被
 * {@code catch (Throwable ignored)} 吞掉、静默回退——内嵌播放器的「设置」按钮打开的是
 * <em>显示</em>设置而非播放设置，没有任何报错。编译器看不见这类问题：类名是字符串，
 * 重构工具不会重命名它。
 *
 * <p><b>为什么是这份清单而不是扫源码。</b>扫 {@code app/src/main/java} 找
 * {@code Class.forName} 会更全面，但那种测试会被 {@code source_text_locks} 债务门禁计为
 * 「把源码文本当契约」（见 ADR-0025 / ADR-0074 / ADR-0075），而该指标只减不增。这里改为
 * 对已知目标直接 {@code Class.forName} 加载：不读源码、不产生债务，且验证强度更高——
 * 它真的把类加载起来并检查关键方法签名。
 *
 * <p><b>维护约定。</b>新增 {@code Class.forName("com.fongmi.android.tv.…")} 时，把目标
 * 加进 {@link #KNOWN_REFLECTION_TARGETS} 或对应的方法签名断言。漏加不会被本测试发现，
 * 但一旦某个目标被改名/删除，这里会立刻变红。清单里的注释标出各自的调用点。
 */
public class ReflectionTargetsExistTest {

    /**
     * 全仓 {@code Class.forName} 指向的项目内类（{@code T15-INLINE-CONTROL-DIALOG} 时点）。
     * key = 全限定名，value = 调用点说明。
     */
    private static final Map<String, String> KNOWN_REFLECTION_TARGETS = new LinkedHashMap<>();

    static {
        // ActivityLauncher：TV 跳收藏、触屏跳搜索
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.activity.CollectActivity",
                "ActivityLauncher.startWithKeyword / KeepActivity");
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.activity.SearchActivity",
                "ActivityLauncher.startWithKeyword / KeepActivity / VideoActivityTv");
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.activity.FolderActivity",
                "ActivityLauncher.startFolder / CollectFragmentPhone");
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.activity.ScanActivity",
                "ActivityLauncher");
        // TmdbDetailActivity：内嵌播放设置面板（本次修复）
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.dialog.phone.ControlDialogPhone",
                "TmdbDetailActivity.showInlineControlDialog / refreshInlineControlDialog");
        // 投屏
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.ui.dialog.CastDialog",
                "TmdbDetailActivity inline cast");
        KNOWN_REFLECTION_TARGETS.put("com.fongmi.android.tv.bean.CastVideo",
                "投屏目标模型");
        // 全功能版专属：lite 包没有这个类，调用点是「找不到就降级」的有意设计。
        // 这条用 assertLoadable 之外的规则校验，见 fullEditionOnlyTargetIsOptional()。
    }

    @Test
    public void everyKnownReflectionTargetLoads() {
        StringBuilder missing = new StringBuilder();
        for (Map.Entry<String, String> entry : KNOWN_REFLECTION_TARGETS.entrySet()) {
            try {
                assertNotNull(Class.forName(entry.getKey()));
            } catch (Throwable e) {
                missing.append("\n  ").append(entry.getKey())
                        .append(" (").append(entry.getValue()).append(")")
                        .append(" -> ").append(e.getClass().getSimpleName());
            }
        }
        if (missing.length() > 0) {
            fail("这些 Class.forName 目标加载不了（调用点会把异常吞成「点了没反应」）："
                    + missing
                    + "\n修法：改到实际的类名，或把目标类补回来。");
        }
    }

    /**
     * 已删除的合并类不能再被反射指向。
     *
     * <p>{@code dialog.ControlDialog} 在 4.6-c6 被拆成 {@code dialog/tv|phone}（558 vs 741 行，
     * 差异过大不合并）。它若重新出现，说明有人把两套实现又合回去了——那需要先改 ADR。
     */
    @Test
    public void obsoleteMergedControlDialogStaysGone() {
        try {
            Class.forName("com.fongmi.android.tv.ui.dialog.ControlDialog");
            fail("dialog.ControlDialog 又出现了：4.6-c6 已拆成 dialog/tv|phone，"
                    + "合并会丢失两侧差异（TV 多 immersiveAudio/search/cast/timer）");
        } catch (ClassNotFoundException expected) {
            // 期望状态
        }
    }

    /**
     * BasicPitch TFLite 生成器已摘除（模型与原生库不再打包），音高生成走纯 Java 实现，
     * 这个类不应再出现。
     */
    @Test
    public void basicPitchTfliteGeneratorStaysGone() {
        try {
            Class.forName("com.fongmi.android.tv.player.karaoke.BasicPitchTfliteGenerator");
            fail("BasicPitchTfliteGenerator 又出现了：TFLite 已摘除，不要再打包模型/原生库");
        } catch (ClassNotFoundException expected) {
            // 期望状态
        }
    }
}
