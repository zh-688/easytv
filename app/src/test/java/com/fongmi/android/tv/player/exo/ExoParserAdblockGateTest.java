package com.fongmi.android.tv.player.exo;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 给 Exo 打补丁版 ad parser 打开广告过滤，必须<b>同时</b>满足 master 广告过滤开关
 * 与 legacy 回退 toggle，且 DataSource 层接不住这份清单（地址无 .m3u8 后缀）时才开：
 * 带后缀的清单已由 ExoHlsAdblockDataSource 单层清洗（规则 + legacy 兜底 + 统计），
 * fork 层再扫一遍只是重复整表扫描。
 *
 * <p>本测试原先读 {@code ExoUtil.java} 的源码文本，断言四条字符串的有无，
 * 其中两条是「别再回到这两个 bug」：<br>
 * ① {@code getBoolean(SettingKeys.ADBLOCK, false)} —— 默认值被静默翻成 false，
 *    等于所有用户默认关掉广告过滤；<br>
 * ② {@code builder.setAdblock(getBoolean(...))} 少了 fallback toggle 那一半。
 *
 * <p>现在判定被提成 {@link ExoUtil#shouldEnableAdblock(boolean, boolean, boolean)}，
 * 两条 bug 都能用真值表直接兜住，不再依赖文本形态。
 */
public class ExoParserAdblockGateTest {

    @Test
    public void parserAdblockRequiresMasterSwitchAndFallbackToggle() {
        assertTrue("两个开关都打开且 DataSource 接不住时必须启用",
                ExoUtil.shouldEnableAdblock(true, true, false));
        assertFalse("master 开关关闭时必须禁用",
                ExoUtil.shouldEnableAdblock(false, true, false));
        assertFalse("fallback toggle 关闭时必须禁用",
                ExoUtil.shouldEnableAdblock(true, false, false));
        assertFalse("两个都关闭时必须禁用",
                ExoUtil.shouldEnableAdblock(false, false, false));
    }

    /**
     * 带 .m3u8 后缀的清单由 DataSource 层单层清洗，fork 层不得再叠跑；
     * 无后缀清单 DataSource 可能透传，必须保留 fork 层安全网防漏广告。
     */
    @Test
    public void dataSourceCoveredManifestSkipsParserLayer() {
        assertFalse("DataSource 已覆盖时 fork 层必须关，避免整表扫两遍",
                ExoUtil.shouldEnableAdblock(true, true, true));
        assertTrue("DataSource 覆盖不了时 fork 层必须开，防漏",
                ExoUtil.shouldEnableAdblock(true, true, false));
    }

    /**
     * master 开关为假时，无论其余参数是什么，结果必须是假。
     *
     * <p>这条替代原文本断言「不能再写成只看 toggle」：只要实现里漏掉
     * {@code adblockEnabled &&} 这一半，本用例立即红。
     */
    @Test
    public void masterSwitchAlwaysWins() {
        for (boolean fallback : new boolean[]{true, false}) {
            for (boolean covered : new boolean[]{true, false}) {
                assertFalse("master=false 时 fallback=" + fallback + " covered=" + covered + " 也必须为假",
                        ExoUtil.shouldEnableAdblock(false, fallback, covered));
            }
        }
    }
}
