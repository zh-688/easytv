package com.fongmi.android.tv.player;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Opaque per-site/host bucket identity for EXO rebuffer learning.
 * Only a truncated hash is ever stored; the raw host/siteKey is never logged.
 */
public final class PlaybackHostIdentityPolicy {

    private static final String NAMESPACE = "webhtv-exo-host-learning-v1:";

    private PlaybackHostIdentityPolicy() {
    }

    public static String digest(String identity) {
        if (identity == null || identity.isBlank()) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((NAMESPACE + identity).getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder(PlaybackNetworkIdentityPolicy.DIGEST_HEX_LENGTH);
            for (int i = 0; i < PlaybackNetworkIdentityPolicy.DIGEST_HEX_LENGTH / 2; i++) {
                value.append(String.format(Locale.US, "%02x", bytes[i] & 0xff));
            }
            return value.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isValidDigest(String value) {
        return PlaybackNetworkIdentityPolicy.isValidDigest(value);
    }

    /** Extracts an identity string from a playback URL; "" when none. Never returns the URL. */
    public static String identityOf(String url) {
        if (url == null || url.isBlank()) return "";
        try {
            URI uri = URI.create(url.trim());
            String host = normalizeHost(uri.getHost());
            if (!host.isEmpty() && !isLoopback(host)) return "host:" + host;
            if (!host.isEmpty()) {
                String query = uri.getRawQuery();
                if (query != null) {
                    String siteKey = "";
                    String upstreamHost = "";
                    for (String pair : query.split("&")) {
                        int eq = pair.indexOf('=');
                        if (eq <= 0) continue;
                        String name = pair.substring(0, eq);
                        String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                        if ("siteKey".equals(name) && !value.isBlank()) siteKey = value.trim();
                        if (upstreamHost.isEmpty()
                                && (value.startsWith("http://") || value.startsWith("https://"))) {
                            upstreamHost = normalizeHost(URI.create(value).getHost());
                        }
                    }
                    if (!siteKey.isEmpty()) return "site:" + siteKey;
                    if (!upstreamHost.isEmpty() && !isLoopback(upstreamHost)) return "host:" + upstreamHost;
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String normalizeHost(String host) {
        if (host == null) return "";
        String value = host.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("[") && value.endsWith("]")) value = value.substring(1, value.length() - 1);
        while (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        return value;
    }

    private static boolean isLoopback(String host) {
        return "localhost".equals(host) || host.startsWith("127.") || "::1".equals(host);
    }
}
