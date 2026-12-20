package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.Map;

/**
 * 源数据段（spider-local.json）编解码：勾选备份写入、恢复前校验。
 * 旧备份无此段由 AppBackup.restore 以 null 处理（不触碰本机源数据），
 * 这里只覆盖段本身的往返与损坏拒绝。
 */
public class AppBackupSpiderLocalTest {

    @Test
    public void roundTripsSiteValuesIncludingLegacyCacheKeys() throws Exception {
        Map<String, Map<String, String>> spiderLocal = Map.of(
                "spider_local_" + "a".repeat(64),
                Map.of("legacy-cache:token", "\"secret\"", "quality", "1080"),
                "spider_local_0123abcd", Map.of("flag", "true"));
        assertEquals(spiderLocal, AppBackup.parseSpiderLocal(AppBackup.spiderLocalJson(spiderLocal)));
    }

    @Test
    public void emptySegmentMeansIncludedButNoData() throws Exception {
        assertTrue(AppBackup.parseSpiderLocal("{}").isEmpty());
        assertEquals("{}", AppBackup.spiderLocalJson(Map.of()));
    }

    @Test
    public void rejectsMalformedSegments() {
        assertInvalid(null);
        assertInvalid("");
        assertInvalid("not json");
        assertInvalid("[]");
        assertInvalid("null");
        assertInvalid("{\"evil\":{\"k\":\"v\"}}");
        assertInvalid("{\"spider_local_abcd\":null}");
        assertInvalid("{\"spider_local_abcd\":{\"\":\"v\"}}");
        assertInvalid("{\"spider_local_abcd\":{\"k\":null}}");
    }

    private static void assertInvalid(String json) {
        try {
            AppBackup.parseSpiderLocal(json);
            fail("expected IOException for: " + json);
        } catch (IOException expected) {
            // 恢复在改动现状之前整体失败
        }
    }
}
