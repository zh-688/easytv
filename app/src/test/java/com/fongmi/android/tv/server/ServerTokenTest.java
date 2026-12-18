package com.fongmi.android.tv.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 本地 HTTP 服务敏感端点令牌的钉住测试。
 *
 * <p>分类表是安全边界：写操作/导出/管理端点漏进「不加」一侧等于没加令牌，
 * 播放兼容端点误进「加」一侧会断播放（播放器/Spider 没有带令牌的通道）。
 * 两侧都逐个钉住，新增端点时这里会提醒先分类。
 */
public class ServerTokenTest {

    @Test
    public void sensitiveEndpointsRequireToken() {
        for (String url : new String[]{
                "/", "/index.html", "/m", "/manage.html",
                "/manage", "/manage/session", "/manage/devices", "/manage/action",
                "/manage/config/use", "/manage/config/delete", "/manage/login-state",
                "/manage/login-state/file", "/manage/sync/start", "/manage/file/archive",
                "/manage/remote/upload", "/manage/remote/delFile", "/manage/csp",
                "/action", "/actionXYZ",
                "/upload", "/newFolder", "/delFolder", "/delFile",
                "/debug", "/debug/logs", "/debug/logs.txt", "/debug/stream",
                "/debug/enable", "/debug/disable", "/debug/clear",
                "/debug/diag/status", "/debug/diag/export",
                "/remote/trust/setup"}) {
            assertTrue(url + " 必须校验令牌", ServerToken.requiresToken(url));
        }
    }

    @Test
    public void playbackAndSpiderEndpointsStayOpen() {
        for (String url : new String[]{
                "/proxy", "/proxy?do=py", "/file/WebHTV/api.json", "/file",
                "/spider", "/spider/config", "/vod/api", "/vod/api/site1",
                "/m3u8", "/webResource", "/parse", "/cache", "/msg",
                "/media", "/device", "/pan/check",
                "/api/playback/current", "/api/playback/history",
                "/api/playback/progress", "/api/playback/progress/delete",
                "/js/manage.js", "/js/script.js", "/css/ui.css",
                "/reader.html", "/parse.html", "/favicon.ico"}) {
            assertFalse(url + " 是播放/爬虫兼容路径，不能加令牌", ServerToken.requiresToken(url));
        }
        assertFalse(ServerToken.requiresToken(null));
    }

    @Test
    public void matchesRejectsEmptyAndWrongTokens() {
        String token = ServerToken.generate();
        assertTrue(ServerToken.matches(token, token));
        assertFalse(ServerToken.matches(null, token));
        assertFalse(ServerToken.matches("", token));
        assertFalse(ServerToken.matches(token, null));
        assertFalse(ServerToken.matches(token, ""));
        assertFalse(ServerToken.matches(ServerToken.generate(), token));
        assertFalse("前缀相同也不能通过", ServerToken.matches(token.substring(0, 32), token));
    }

    @Test
    public void generatedTokenIsLongHexAndRandom() {
        String first = ServerToken.generate();
        String second = ServerToken.generate();
        assertEquals(64, first.length());
        assertTrue(first.matches("[0-9a-f]{64}"));
        assertNotEquals(first, second);
    }
}
