package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import com.github.catvod.utils.Path;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

public final class AppCache {

    public static final String KEY_MEDIA_TITLE_LEARNING = "media_title_learning";

    private static final String DIR = "app_cache";
    private static final String WEB_CACHE_PREFIX = "cache_";

    private AppCache() {
    }

    public static String key(String rule, String key) {
        return WEB_CACHE_PREFIX + (TextUtils.isEmpty(rule) ? "" : rule + "_") + safe(key);
    }

    public static String get(String key) {
        if (TextUtils.isEmpty(key)) return "";
        try {
            File file = file(key);
            return file.exists() ? Path.read(file) : "";
        } catch (Throwable e) {
            return "";
        }
    }

    public static String get(String rule, String key) {
        return get(key(rule, key));
    }

    public static void put(String key, String value) {
        if (TextUtils.isEmpty(key) || value == null) return;
        try {
            Path.write(file(key), value.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    public static void put(String rule, String key, String value) {
        put(key(rule, key), value);
    }

    public static void remove(String key) {
        if (TextUtils.isEmpty(key)) return;
        try {
            Path.clear(file(key));
        } catch (Throwable ignored) {
        }
    }

    public static void remove(String rule, String key) {
        remove(key(rule, key));
    }

    private static File file(String key) {
        File dir = Path.cache(DIR);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, md5(key) + ".txt");
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String md5(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte value : bytes) builder.append(String.format(Locale.US, "%02x", value));
            return builder.toString();
        } catch (Throwable e) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
