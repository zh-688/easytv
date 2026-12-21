package com.github.catvod.utils;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

import androidx.preference.PreferenceManager;

import com.github.catvod.Init;

public class Prefers {

    private static volatile Context cachedContext;
    private static volatile SharedPreferences cached;

    public static SharedPreferences getPrefers() {
        Context context = Init.context();
        SharedPreferences local = cached;
        if (local != null && cachedContext == context) return local;
        SharedPreferences created = PreferenceManager.getDefaultSharedPreferences(context);
        cachedContext = context;
        cached = created;
        return created;
    }

    /**
     * 独立 prefs 文件（shared_prefs/<name>.xml），与默认 prefs 分开落盘：
     * 大体积/高频写的数据（广告统计、spider Net 持久缓存）放这里，
     * 不再拖慢默认 prefs 的整文件重写与冷启动加载。Android 自带缓存，
     * 不另做缓存层。
     */
    public static SharedPreferences named(String name) {
        return Init.context().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    public static String getString(String key) {
        return getString(key, "");
    }

    public static String getString(String key, String defaultValue) {
        try {
            return getPrefers().getString(key, defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    public static int getInt(String key) {
        return getInt(key, 0);
    }

    public static int getInt(String key, int defaultValue) {
        try {
            return getPrefers().getInt(key, defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    public static long getLong(String key) {
        return getLong(key, 0L);
    }

    public static long getLong(String key, long defaultValue) {
        try {
            return getPrefers().getLong(key, defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    public static float getFloat(String key) {
        return getFloat(key, 0f);
    }

    public static float getFloat(String key, float defaultValue) {
        try {
            return getPrefers().getFloat(key, defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    public static boolean getBoolean(String key) {
        return getBoolean(key, false);
    }

    public static boolean getBoolean(String key, boolean defaultValue) {
        try {
            return getPrefers().getBoolean(key, defaultValue);
        } catch (Exception e) {
            return defaultValue;
        }
    }

    public static boolean contains(String key) {
        try {
            return getPrefers().contains(key);
        } catch (Exception e) {
            return false;
        }
    }

    public static void put(String key, Object obj) {
        if (obj == null) return;
        if (obj instanceof String val) {
            getPrefers().edit().putString(key, val).apply();
        } else if (obj instanceof Boolean val) {
            getPrefers().edit().putBoolean(key, val).apply();
        } else if (obj instanceof Float val) {
            getPrefers().edit().putFloat(key, val).apply();
        } else if (obj instanceof Integer val) {
            getPrefers().edit().putInt(key, val).apply();
        } else if (obj instanceof Long val) {
            getPrefers().edit().putLong(key, val).apply();
        } else if (obj instanceof Number val) {
            if (val.toString().contains(".")) put(key, val.floatValue());
            else put(key, val.intValue());
        }
    }

    public static Set<String> keys() {
        try {
            return new HashSet<>(getPrefers().getAll().keySet());
        } catch (Exception e) {
            return new HashSet<>();
        }
    }

    public static void remove(String key) {
        getPrefers().edit().remove(key).apply();
    }
}
