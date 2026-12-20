package com.fongmi.android.tv.utils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

public final class DanmakuUrlPolicy {

    private static final int MAX_LOG_PATH_LENGTH = 64;
    private static final int MAX_LOG_QUERY_VALUE_LENGTH = 32;

    private DanmakuUrlPolicy() {
    }

    public static SourceType classify(String url) {
        if (url == null || url.isBlank()) return SourceType.EMPTY;
        try {
            URI uri = URI.create(url.trim());
            String scheme = lower(uri.getScheme());
            if ("http".equals(scheme) || "https".equals(scheme)) return validNetworkUri(uri) ? SourceType.STATIC : SourceType.UNSUPPORTED;
            if ("ws".equals(scheme) || "wss".equals(scheme)) return validNetworkUri(uri) ? SourceType.LIVE : SourceType.UNSUPPORTED;
            if ("file".equals(scheme)) return uri.getPath() == null || uri.getPath().isBlank() ? SourceType.UNSUPPORTED : SourceType.STATIC;
            if ("content".equals(scheme)) return uri.getRawAuthority() == null || uri.getRawAuthority().isBlank() ? SourceType.UNSUPPORTED : SourceType.STATIC;
            return SourceType.UNSUPPORTED;
        } catch (IllegalArgumentException e) {
            return SourceType.UNSUPPORTED;
        }
    }

    public static String normalize(String apiUrl, String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) return "";
        String source = sourceUrl.trim();
        if (apiUrl == null || apiUrl.isBlank()) return source;
        try {
            URI api = URI.create(apiUrl.trim());
            URI result = URI.create(source);
            if (!"https".equalsIgnoreCase(api.getScheme()) || !sameAuthority(api, result)) return source;
            String scheme = lower(result.getScheme());
            if ("http".equals(scheme)) return withScheme(result, "https");
            if ("ws".equals(scheme)) return withScheme(result, "wss");
            return source;
        } catch (IllegalArgumentException | URISyntaxException e) {
            return source;
        }
    }

    public static String logSummary(String url) {
        if (url == null || url.isBlank()) return "source=EMPTY";
        String value = url.trim();
        SourceType type = classify(value);
        try {
            URI uri = URI.create(value);
            StringBuilder builder = new StringBuilder();
            builder.append("source=").append(type);
            builder.append(" scheme=").append(safeScheme(uri.getScheme()));
            builder.append(" host=").append(safeHost(uri.getHost()));
            if (uri.getPort() > 0) builder.append(" port=").append(uri.getPort());
            String path = uri.getRawPath();
            if (path != null && !path.isBlank()) builder.append(" path=").append(limit(path, MAX_LOG_PATH_LENGTH));
            appendAllowedQuery(builder, uri.getRawQuery(), "site");
            appendAllowedQuery(builder, uri.getRawQuery(), "room_id");
            builder.append(" len=").append(value.length());
            return builder.toString();
        } catch (IllegalArgumentException e) {
            return "source=UNSUPPORTED scheme=other host=unknown len=" + value.length();
        }
    }

    public static boolean isLoopback(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            return isLoopbackHost(URI.create(url.trim()).getHost());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * 回环弹幕地址是否已失效：与当前配置的弹幕接口同 authority 的是本地
     * spider/本地包现役接口返回的地址（如手动匹配缓存 xml），必须放行；
     * 其余回环地址视为已删除 Node bundle 的残留。
     */
    /**
     * 本地服务端口段（Server 在 9978–9998 内选空闲端口）。弹幕 spider 常把
     * 9978 写死进返回地址，端口被其他应用占用时本机服务实际在 9979+，
     * 写死端口与当前端口对不上就会被误杀；这类 /proxy、/file 地址改写到
     * 当前端口即可正常加载。
     */
    public static String rewriteLocalPort(String url, int localPort) {
        if (url == null || url.isBlank() || localPort <= 0 || !isLoopback(url)) return url;
        try {
            URI uri = URI.create(url.trim());
            int port = uri.getPort();
            if (port == localPort || !isLocalServicePort(port) || !isLocalServicePath(uri.getRawPath())) return url;
            // 只换 authority 里的端口，其余原样保留，避免 URI 重组把已编码的
            // 路径/query 二次编码。
            String value = url.trim();
            int authorityStart = value.indexOf("://");
            if (authorityStart < 0) return url;
            authorityStart += 3;
            int authorityEnd = value.length();
            for (int i = authorityStart; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == '/' || c == '?' || c == '#') {
                    authorityEnd = i;
                    break;
                }
            }
            String authority = value.substring(authorityStart, authorityEnd);
            int colon = authority.lastIndexOf(':');
            if (colon < 0) return url;
            return value.substring(0, authorityStart) + authority.substring(0, colon + 1) + localPort + value.substring(authorityEnd);
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    private static boolean isLocalServicePort(int port) {
        return port >= 9978 && port <= 9998;
    }

    private static boolean isLocalServicePath(String path) {
        return path != null && (path.startsWith("/proxy") || path.startsWith("/file"));
    }

    private static boolean isLocalDanmakuService(URI uri) {
        if (uri.getPort() != 5266) return false;
        String path = lower(uri.getRawPath());
        return path.equals("/danmu") || path.startsWith("/danmu/")
                || path.equals("/fishdanmu") || path.startsWith("/fishdanmu/")
                || path.equals("/danmaku") || path.startsWith("/danmaku/")
                || path.startsWith("/alllive/danmaku/");
    }

    public static boolean isStaleLoopback(String url, String apiUrl, int localPort) {
        if (!isLoopback(url)) return false;
        try {
            URI result = URI.create(url.trim());
            // file://、proxy:// 经 UrlUtil.convert 变成当前本地服务端口的回环地址，
            // 与弹幕接口 authority 无关；只比接口会把这类现役地址误杀。
            if (localPort > 0 && result.getPort() == localPort) return false;
            // spider 写死 9978 等本地服务段端口的 /proxy、/file 地址是现役地址，
            // 已由 rewriteLocalPort 改到当前端口；改写不了时也放行让加载报错，
            // 不要静默清掉。
            if (isLocalServicePort(result.getPort()) && isLocalServicePath(result.getRawPath())) return false;
            // 本地弹幕服务（fishdanmu 等）固定监听 5266，手动匹配返回
            // /danmu/...、/fishdanmu/... 回环地址，与弹幕接口 authority、
            // 本机服务端口都无关，是现役地址，必须放行（2026-12-20 日志实锤）。
            if (isLocalDanmakuService(result)) return false;
            if (apiUrl == null || apiUrl.isBlank()) return true;
            URI api = URI.create(apiUrl.trim());
            if (sameAuthority(api, result)) return false;
            // 127.0.0.1 与 localhost 同端口是同一本机服务。
            return !(isLoopbackHost(api.getHost()) && api.getPort() == result.getPort());
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    public static boolean isDirectHost(String host) {
        return isLoopbackHost(host) || isPrivateIpv4(host) || isPrivateIpv6(host);
    }

    private static boolean validNetworkUri(URI uri) {
        String host = uri.getHost();
        int port = uri.getPort();
        return host != null && !host.isBlank() && uri.getRawUserInfo() == null && port <= 65535;
    }

    private static boolean isLoopbackHost(String host) {
        return host != null && ("localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host));
    }

    private static boolean isPrivateIpv4(String host) {
        if (host == null) return false;
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        int[] values = new int[4];
        try {
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].isEmpty()) return false;
                values[i] = Integer.parseInt(parts[i]);
                if (values[i] < 0 || values[i] > 255) return false;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return values[0] == 10
                || (values[0] == 172 && values[1] >= 16 && values[1] <= 31)
                || (values[0] == 192 && values[1] == 168)
                || (values[0] == 169 && values[1] == 254);
    }

    private static boolean isPrivateIpv6(String host) {
        if (host == null || host.isBlank()) return false;
        String value = lower(host);
        if (!value.contains(":")) return false;
        return value.startsWith("fc") || value.startsWith("fd")
                || value.startsWith("fe8") || value.startsWith("fe9")
                || value.startsWith("fea") || value.startsWith("feb");
    }

    private static boolean sameAuthority(URI first, URI second) {
        String firstHost = first.getHost();
        String secondHost = second.getHost();
        return firstHost != null
                && secondHost != null
                && firstHost.equalsIgnoreCase(secondHost)
                && first.getPort() == second.getPort();
    }

    private static String withScheme(URI uri, String scheme) throws URISyntaxException {
        return new URI(scheme, uri.getRawUserInfo(), uri.getHost(), uri.getPort(), uri.getRawPath(), uri.getRawQuery(), uri.getRawFragment()).toString();
    }

    private static void appendAllowedQuery(StringBuilder builder, String rawQuery, String name) {
        if (rawQuery == null || rawQuery.isBlank()) return;
        for (String part : rawQuery.split("&")) {
            int separator = part.indexOf('=');
            String key = separator < 0 ? part : part.substring(0, separator);
            if (!name.equalsIgnoreCase(key)) continue;
            String queryValue = separator < 0 ? "" : part.substring(separator + 1);
            builder.append(' ').append(name).append('=').append(safeQueryValue(queryValue));
            return;
        }
    }

    private static String safeQueryValue(String value) {
        if (value == null || value.isBlank()) return "empty";
        String limited = limit(value, MAX_LOG_QUERY_VALUE_LENGTH);
        return limited.matches("[A-Za-z0-9._%+-]+") ? limited : "redacted";
    }

    private static String safeScheme(String scheme) {
        String value = lower(scheme);
        return switch (value) {
            case "http", "https", "ws", "wss", "file", "content" -> value;
            default -> "other";
        };
    }

    private static String safeHost(String host) {
        if (host == null || host.isBlank()) return "unknown";
        return limit(host, 96);
    }

    private static String limit(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + "...";
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    public enum SourceType {
        EMPTY,
        STATIC,
        LIVE,
        UNSUPPORTED;

        public boolean isStatic() {
            return this == STATIC;
        }

        public boolean isLive() {
            return this == LIVE;
        }

        public boolean isSupported() {
            return isStatic() || isLive();
        }
    }
}
