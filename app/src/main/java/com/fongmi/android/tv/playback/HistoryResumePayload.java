package com.fongmi.android.tv.playback;

import android.text.TextUtils;

import com.fongmi.android.tv.bean.History;
import com.google.gson.Gson;

public final class HistoryResumePayload {

    private static final String LEGACY_PREFIX = "tmdb-season:";
    private static final Gson GSON = new Gson();

    private HistoryResumePayload() {
    }

    public static String encode(com.fongmi.android.tv.bean.HistoryView history) {
        return history == null ? "" : history.identity();
    }

    public static History restore(int cid, String payload) {
        String key = keyOf(payload);
        if (TextUtils.isEmpty(key)) return null;
        return History.find(cid, key);
    }

    private static String keyOf(String payload) {
        if (TextUtils.isEmpty(payload)) return "";
        if (!payload.startsWith(LEGACY_PREFIX)) return payload;
        try {
            Reference reference = GSON.fromJson(payload.substring(LEGACY_PREFIX.length()), Reference.class);
            return reference == null ? "" : reference.key;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static final class Reference {
        String key;
    }
}
