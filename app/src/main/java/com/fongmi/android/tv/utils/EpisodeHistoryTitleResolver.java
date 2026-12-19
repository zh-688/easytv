package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.Episode;

import java.util.Map;

public final class EpisodeHistoryTitleResolver {

    private EpisodeHistoryTitleResolver() {
    }

    public static String resolve(
            Episode episode,
            Map<Integer, String> scrapedTitles,
            boolean showScraped,
            boolean includeFileSize) {
        if (episode == null) return "";
        return episode.getName();
    }
}
