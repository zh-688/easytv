package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import java.util.Locale;

/**
 * Pure-audio stream detection for the normal video player.
 *
 * <p>The music/audiobook pages are gone; what remains is the URL check the MPV
 * surface gate uses to tell an audio-only stream (no video track will ever
 * arrive) from a video stream that is still loading.
 */
public class AudioUtil {

    private static final String[] EXTENSIONS = {".mp3", ".flac", ".m4a", ".aac", ".wav", ".ogg", ".oga", ".opus", ".ape", ".wma", ".amr", ".mka"};

    public static boolean isAudioUrl(String url) {
        String text = normalize(url);
        if (text.startsWith("mp3://") || text.startsWith("music://")) return true;
        int query = text.indexOf('?');
        if (query != -1) text = text.substring(0, query);
        int fragment = text.indexOf('#');
        if (fragment != -1) text = text.substring(0, fragment);
        for (String extension : EXTENSIONS) if (text.endsWith(extension)) return true;
        return false;
    }

    private static String normalize(String url) {
        return TextUtils.isEmpty(url) ? "" : url.trim().toLowerCase(Locale.ROOT);
    }
}
