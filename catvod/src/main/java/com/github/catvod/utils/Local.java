package com.github.catvod.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Keep;

import com.github.catvod.Runtime;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Per-site key/value storage for new-style spiders, isolated by a
 * hash of the site key so sites cannot read each other's values.
 * Values are JSON text (the python adapter encodes/decodes).
 */
@Keep
public final class Local {

    private final String name;

    public Local(String siteKey) {
        if (siteKey == null || siteKey.isEmpty()) throw new IllegalArgumentException("Local requires a site key");
        name = "spider_local_" + sha256(siteKey);
    }

    @Keep
    public String get(String key) {
        return prefs().getString(requireKey(key), null);
    }

    @Keep
    public void set(String key, String value) {
        prefs().edit().putString(requireKey(key), value).apply();
    }

    @Keep
    public void delete(String key) {
        prefs().edit().remove(requireKey(key)).apply();
    }

    @Keep
    public void clear() {
        prefs().edit().clear().apply();
    }

    private SharedPreferences prefs() {
        Context context = Runtime.context();
        if (context == null) throw new IllegalStateException("Local requires an app context");
        return context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    private String requireKey(String key) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("Local requires a nonempty key");
        return key;
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : digest) builder.append(String.format("%02x", b));
            return builder.toString();
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
