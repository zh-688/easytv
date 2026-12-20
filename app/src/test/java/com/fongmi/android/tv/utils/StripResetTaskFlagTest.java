package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * {@link Util#stripResetTaskFlag}：转发壳只剥 {@code RESET_TASK_IF_NEEDED}，其余 flag 原样保留。
 *
 * <p><b>为什么必须剥。</b>桌面图标发出的 Intent 带 {@code 0x10200000}
 * （{@code NEW_TASK | RESET_TASK_IF_NEEDED}）。{@code HomeActivity} /
 * {@code VideoActivity} 这三个转发壳用 {@code new Intent(getIntent())} 原样复制后，系统把这次
 * 转发当成「重置任务栈」处理：真身的启动请求被丢弃，壳自己 {@code finish()} 后 task 变空被移除。
 * 表现是点图标闪一下回桌面——进程还活着，所以既没有 {@code FATAL EXCEPTION} 也没有 crash 日志。
 * 暖启动（task 仍在后台）不触发，因此只在「划掉后台再点图标」时复现。设备上做过 A/B：
 * 单带 {@code 0x00200000} 失败、单带 {@code 0x10000000} 正常。
 *
 * <p><b>为什么在这里测而不是读壳的源码文本。</b>这段取舍是纯 Intent 位运算，直接驱动
 * {@code Util.stripResetTaskFlag} 就能覆盖每一位；读源码字符串既更弱，又会被
 * {@code source_text_locks} 债务门禁计为「把源码文本当契约」（ADR-0025 / 0074 / 0075）。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StripResetTaskFlagTest {

    /** 桌面图标实际发出的组合。 */
    private static final int LAUNCHER_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED;

    @Test
    public void launcherFlagsLoseOnlyTheResetBit() {
        Intent forwarded = Util.stripResetTaskFlag(new Intent().addFlags(LAUNCHER_FLAGS));

        assertEquals("RESET_TASK_IF_NEEDED 必须被清掉，否则冷启动的转发请求会被丢弃",
                0, forwarded.getFlags() & Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        assertNotEquals("NEW_TASK 必须保留，真身仍需落在独立任务里",
                0, forwarded.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /**
     * 应用内「回到首页」依赖这些 flag 的语义，不能被顺带清掉。
     * 调用方：{@code HistoryActivity}、{@code KeepActivity}、
     * {@code TmdbDetailActivity} 都用 {@code CLEAR_TOP | SINGLE_TOP}（部分还带 {@code NEW_TASK}）。
     */
    @Test
    public void inAppNavigationFlagsSurvive() {
        int original = Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP;
        Intent intent = Util.stripResetTaskFlag(new Intent().addFlags(original));
        assertEquals("没有 RESET 位时不应改动任何一位", original, intent.getFlags());
    }

    @Test
    public void resetBitIsClearedFromAnyCombination() {
        int all = Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TASK;
        Intent intent = Util.stripResetTaskFlag(new Intent().addFlags(all));

        assertEquals(0, intent.getFlags() & Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        assertEquals("除 RESET 外其余位一个都不能少",
                all & ~Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED, intent.getFlags());
    }

    @Test
    public void zeroFlagsStayZero() {
        assertEquals(0, Util.stripResetTaskFlag(new Intent()).getFlags());
    }

    /** 就地处理，不破坏 extra / action / data——壳转发时这些都要原样带给真身。 */
    @Test
    public void payloadSurvives() {
        Intent intent = new Intent(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_TEXT, "https://example.com/v/1")
                .addFlags(LAUNCHER_FLAGS);

        Util.stripResetTaskFlag(intent);

        assertEquals(0, intent.getFlags() & Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        assertTrue("NEW_TASK 必须保留", (intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertEquals(Intent.ACTION_SEND, intent.getAction());
        assertEquals("https://example.com/v/1", intent.getStringExtra(Intent.EXTRA_TEXT));
    }

    /** null 安全：壳的早退路径上可能传 null。 */
    @Test
    public void toleratesNull() {
        assertNull(Util.stripResetTaskFlag(null));
    }
}
