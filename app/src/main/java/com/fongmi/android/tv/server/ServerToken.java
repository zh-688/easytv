package com.fongmi.android.tv.server;

import com.fongmi.android.tv.core.setting.SettingSource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD.IHTTPSession;

/**
 * 本地 HTTP 服务敏感端点的访问令牌。
 *
 * <p><b>为什么需要。</b>服务默认只绑 127.0.0.1，但回环不是鉴权：本机任何 App、
 * 以及浏览器里任意网页的简单跨域 POST 都能打到 /action、/delFile、/upload、
 * /manage/* 等写操作/导出端点。令牌让「能连上端口」不再等于「能操作」；
 * 局域网管理开启（通配绑定）时同样挡住局域网内未授权设备。
 *
 * <p><b>令牌从哪来。</b>首次使用时 SecureRandom 生成 32 字节（64 位十六进制），
 * 持久化在默认 SharedPreferences 的 {@code server_access_token} 键。该键登记在
 * {@code Backup.SECURITY_LOCAL_PREFS}：永不进备份/同步、恢复不落盘、全量恢复
 * 的 clear 也保留本机现值——令牌只属于这台设备，换机/恢复后旧链接失效需重新扫码。
 *
 * <p><b>怎么带。</b>请求头 {@code X-Server-Token} 或 query 参数 {@code token}
 * 任一即可。App 内生成的链接/二维码（管理页、推送页、调试日志、中转设置）
 * 自动拼上 query；管理页/推送页 JS 从 URL 读出后改走请求头，后续请求不再
 * 把令牌留在地址栏以外的 URL 里。校验用常数时间比较。
 *
 * <p><b>哪些端点不加。</b>播放与爬虫兼容路径保持原样（/proxy、/file、/spider、
 * /vod/api、/m3u8、/webResource、/parse、/cache、/msg、/media、/device、
 * /pan/check、观影记录 API 与静态资源）：它们被播放器、Spider、外部 T4 客户端
 * 或 WebHome 直接依赖，没有带令牌的通道，加了会断播放。分类见
 * {@link #requiresToken(String)}，改动前先想清楚调用方是谁。
 */
public final class ServerToken {

    /** SharedPreferences 键；必须与 Backup.SECURITY_LOCAL_PREFS 里的登记一致。 */
    static final String KEY = "server_access_token";
    /** query 参数名。 */
    public static final String PARAM = "token";
    /** 请求头名（小写形式，NanoHTTPD 把请求头名统一转小写）。 */
    public static final String HEADER = "x-server-token";

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile String cached;

    private ServerToken() {
    }

    /** 当前令牌；不存在或不合规时生成并持久化。进程内缓存，持久化失败也保持一致。 */
    public static String current() {
        String token = cached;
        if (isValid(token)) return token;
        synchronized (ServerToken.class) {
            token = cached;
            if (isValid(token)) return token;
            try {
                token = SettingSource.current().getString(KEY, "");
            } catch (Throwable ignored) {
                token = "";
            }
            if (!isValid(token)) {
                token = generate();
                try {
                    SettingSource.current().put(KEY, token);
                } catch (Throwable ignored) {
                    // 持久化失败（如存储未就绪）时退化为进程内令牌：
                    // 本次运行内链接自洽，重启后换新令牌、旧链接失效。
                }
            }
            cached = token;
            return token;
        }
    }

    static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        StringBuilder builder = new StringBuilder(TOKEN_BYTES * 2);
        for (byte b : bytes) builder.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        return builder.toString();
    }

    private static boolean isValid(String token) {
        if (token == null || token.length() < TOKEN_BYTES * 2) return false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    /** 常数时间比较；空候选一律不通过。 */
    static boolean matches(String candidate, String expected) {
        if (candidate == null || candidate.isEmpty() || expected == null || expected.isEmpty()) return false;
        return MessageDigest.isEqual(
                candidate.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    /** 请求是否带了正确令牌：请求头优先，其次 query 参数。 */
    public static boolean isAuthorized(IHTTPSession session) {
        Map<String, String> headers = session.getHeaders();
        String candidate = headers.get(HEADER);
        if (candidate == null) candidate = headers.get("X-Server-Token");
        if (candidate == null) candidate = session.getParms().get(PARAM);
        return matches(candidate, current());
    }

    /** 给 App 内生成的链接/二维码拼上令牌参数。 */
    public static String append(String url) {
        if (url == null) return null;
        return url + (url.contains("?") ? "&" : "?") + PARAM + "=" + current();
    }

    /**
     * 敏感端点分类：写操作、导出、管理与控制类必须带令牌。
     * 前缀匹配与各 Process.isRequest 的匹配方式保持一致，
     * 避免 /actionXYZ 这类变体绕过校验却仍被处理器接住。
     */
    public static boolean requiresToken(String url) {
        if (url == null) return false;
        // 管理页与推送/文件页本体（静态 JS/CSS 不含数据，不加）
        if (url.equals("/") || url.equals("/index.html")
                || url.equals("/m") || url.equals("/manage.html")) return true;
        // 管理 API 全量（含配置 use/delete、登录态导出、同步、远端转发）
        if (url.equals("/manage") || url.startsWith("/manage/")) return true;
        // 动作：同步恢复、推送/投屏、装 APK、改配置、控制播放等
        if (url.startsWith("/action")) return true;
        // 本地文件写操作（/file 只读下载是播放依赖，不加）
        if (url.startsWith("/upload") || url.startsWith("/newFolder")
                || url.startsWith("/delFolder") || url.startsWith("/delFile")) return true;
        // 调试日志导出与诊断控制
        if (url.equals("/debug") || url.startsWith("/debug/")) return true;
        // 中转服务设置（写入远程托管配置）
        return url.equals("/remote/trust/setup");
    }
}
