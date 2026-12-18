package com.fongmi.android.tv.server;

import com.fongmi.android.tv.bean.Device;
import com.fongmi.android.tv.server.impl.Process;
import com.fongmi.android.tv.server.process.Action;
import com.fongmi.android.tv.server.process.Cache;
import com.fongmi.android.tv.server.process.DebugLogs;
import com.fongmi.android.tv.server.process.DriveCheck;
import com.fongmi.android.tv.server.process.Local;
import com.fongmi.android.tv.server.process.M3u8;
import com.fongmi.android.tv.server.process.Manage;
import com.fongmi.android.tv.server.process.Media;
import com.fongmi.android.tv.server.process.Parse;
import com.fongmi.android.tv.server.process.PlaybackHistoryApi;
import com.fongmi.android.tv.server.process.PlaybackProgressApi;
import com.fongmi.android.tv.server.process.PlaybackRecordApi;
import com.fongmi.android.tv.server.process.Proxy;
import com.fongmi.android.tv.server.process.CatMessage;
import com.fongmi.android.tv.server.process.RemoteTrustSetup;
import com.fongmi.android.tv.server.process.SpiderApi;
import com.fongmi.android.tv.server.process.VodApi;
import com.fongmi.android.tv.server.process.WebResourceGateway;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Asset;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import fi.iki.elonen.NanoHTTPD;

public class Nano extends NanoHTTPD {

    private static final String INDEX = "index.html";

    private List<Process> process;

    /**
     * @param hostname 绑定地址：{@code "127.0.0.1"} 只听回环（默认，局域网连不进来）；
     *                 {@code null} 是 NanoHTTPD 的通配绑定，听全部网卡（局域网管理开启时）。
     *                 敏感端点（/manage/*、/upload、/delFile、/action、/debug/*…）
     *                 另有随机令牌校验（见 {@link ServerToken}），但播放兼容端点
     *                 （/proxy、/file、/spider…）仍无鉴权，所以默认必须回环，
     *                 通配只能来自用户在增强设置里显式开启。
     */
    public Nano(String hostname, int port) {
        super(hostname, port);
        addProcess();
    }

    private void addProcess() {
        process = new ArrayList<>();
        process.add(new Action());
        process.add(new Cache());
        process.add(new DebugLogs());
        process.add(new DriveCheck());
        process.add(new Local());
        process.add(new M3u8());
        process.add(new Manage());
        process.add(new Media());
        process.add(new Parse());
        process.add(new PlaybackProgressApi());
        process.add(new PlaybackHistoryApi());
        process.add(new PlaybackRecordApi());
        process.add(new Proxy());
        process.add(new CatMessage());
        process.add(new RemoteTrustSetup());
        process.add(new SpiderApi());
        process.add(new VodApi());
        process.add(new WebResourceGateway());
    }

    public static Response ok() {
        return ok("OK");
    }

    public static Response ok(String text) {
        return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, text);
    }

    public static Response error(String text) {
        return error(Response.Status.INTERNAL_ERROR, text);
    }

    public static Response error(Response.Status status, String text) {
        return newFixedLengthResponse(status, MIME_PLAINTEXT, text);
    }

    @Override
    public Response serve(IHTTPSession session) {
        String url = session.getUri().trim();
        // 敏感端点先验令牌再解析 body：未授权请求不落上传临时文件、不进任何处理器。
        // 令牌走请求头或 query 参数，query 在 parseBody 前已在 getParms 里。
        if (ServerToken.requiresToken(url) && !ServerToken.isAuthorized(session)) {
            SpiderDebug.log("server", "unauthorized %s %s", session.getMethod(), redactUrlForLog(url));
            Response response = error(Response.Status.UNAUTHORIZED,
                    "未授权：链接缺少访问令牌，请从 App 内重新打开或扫码");
            response.addHeader("Cache-Control", "no-store");
            return response;
        }
        Map<String, String> files = new HashMap<>();
        if (session.getMethod() == Method.POST && shouldParseBody(url)) parse(session, files);
        if (shouldLogRequest(url)) SpiderDebug.log("server", "%s %s params=%s", session.getMethod(), redactUrlForLog(url), redactParamsForLog(session.getParms()));
        if (url.startsWith("/device")) return ok(Device.get().toString());
        // 实验室模板从外部目录下载脚本；未放置离线包时退回内置版本，不覆盖用户脚本。
        if ("/file/WebHTV/EnvFiles/T4Proxy.js".equals(url)
                && !com.github.catvod.utils.Path.local(url.substring(5)).isFile()) {
            return getAssets("VodPlus/EnvFiles/T4Proxy.js");
        }
        for (Process process : process) if (process.isRequest(session, url)) return process.doResponse(session, url, files);
        return getAssets(url.substring(1));
    }

    private boolean shouldParseBody(String url) {
        return !"/api/playback/progress".equals(url)
                && !"/api/playback/progress/batch".equals(url)
                && !"/api/playback/progress/delete".equals(url)
                && !"/playback/progress".equals(url)
                && !"/playback/progress/batch".equals(url)
                && !"/playback/progress/delete".equals(url);
    }

    private boolean shouldLogRequest(String url) {
        return !url.startsWith("/debug/");
    }

    // 调试日志脱敏：只影响日志文本，不动业务参数。
    // 敏感键的值整体替换为 ***；普通值截断，避免把整包备份 JSON、
    // 登录态等大段内容写进日志；值里内嵌的 token=… 查询串同样脱敏。
    private static final int LOG_VALUE_MAX = 160;
    private static final Pattern SENSITIVE_PAIR = Pattern.compile(
            "(?i)(token|password|passwd|pwd|cookie|authorization|secret|credential|session|api[-_]?key|access[-_]?key|private[-_]?key)=[^&\\s\"']*");

    private static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.contains("token") || lower.contains("password") || lower.contains("passwd")
                || lower.equals("pwd") || lower.contains("cookie") || lower.contains("authorization")
                || lower.contains("secret") || lower.contains("credential") || lower.contains("session")
                || lower.contains("api_key") || lower.contains("apikey")
                || lower.contains("access_key") || lower.contains("private_key");
    }

    private static String redactValueForLog(String value) {
        if (value == null) return "null";
        String redacted = SENSITIVE_PAIR.matcher(value).replaceAll("$1=***");
        if (redacted.length() <= LOG_VALUE_MAX) return redacted;
        return redacted.substring(0, LOG_VALUE_MAX) + "…(" + value.length() + " chars)";
    }

    /** 参数表脱敏后的日志文本，形如 {do=sync, token=***}。 */
    public static String redactParamsForLog(Map<String, String> params) {
        if (params == null) return "null";
        StringBuilder builder = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!first) builder.append(", ");
            first = false;
            builder.append(entry.getKey()).append('=');
            builder.append(isSensitiveKey(entry.getKey()) ? "***" : redactValueForLog(entry.getValue()));
        }
        return builder.append('}').toString();
    }

    /** URL 脱敏：查询串里敏感键的值替换为 ***，整串截断。 */
    public static String redactUrlForLog(String url) {
        if (url == null) return "null";
        String redacted = SENSITIVE_PAIR.matcher(url).replaceAll("$1=***");
        if (redacted.length() <= LOG_VALUE_MAX) return redacted;
        return redacted.substring(0, LOG_VALUE_MAX) + "…(" + url.length() + " chars)";
    }

    private void parse(IHTTPSession session, Map<String, String> files) {
        try {
            String ct = session.getHeaders().get("content-type");
            if (ct != null) session.getHeaders().put("content-type", ct.replace("multipart/form-data", "multipart/form-data; charset=utf-8"));
            session.parseBody(files);
        } catch (Exception ignored) {
        }
    }

    private Response getAssets(String path) {
        try {
            if (path.isEmpty()) path = INDEX;
            if ("m".equals(path)) path = "manage.html";
            InputStream is = Asset.open(path);
            return newFixedLengthResponse(Response.Status.OK, getMimeTypeForFile(path), is, -1);
        } catch (Exception e) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_HTML, null, 0);
        }
    }
}
