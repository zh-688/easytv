package com.fongmi.android.tv.utils;

import java.util.regex.Pattern;

public final class EpisodeSeasonPolicy {

    private static final Pattern SPECIAL_SEASON = Pattern.compile("(?i)(?:第\\s*0\\s*[季部]|season\\s*0\\b|(?<![A-Za-z0-9])s0{1,2}(?:[-._\\s]*e[0-9]{1,3})?\\b|特别篇|特別篇|\\bspecials\\b)");

    private EpisodeSeasonPolicy() {
    }

    public static int resolveSourceSeason(String... candidates) {
        return resolveSourceSeason(true, candidates);
    }

    /** Use for source-line labels and episode names, where trailing digits are ordinals rather than seasons. */
    public static int resolveExplicitSourceSeason(String... candidates) {
        return resolveSourceSeason(false, candidates);
    }

    private static int resolveSourceSeason(boolean allowTrailingSeason, String... candidates) {
        if (candidates == null || candidates.length == 0) return -1;
        MediaTitleParser parser = new MediaTitleParser();
        for (String candidate : candidates) {
            if (candidate == null || candidate.trim().isEmpty()) continue;
            if (SPECIAL_SEASON.matcher(candidate).find()) return 0;
            int season = allowTrailingSeason
                    ? parser.parse(MediaTitleRequest.builder().rawTitle(candidate).build()).getSeasonNumber()
                    : parser.seasonNumber(candidate);
            if (season > 0) return season;
        }
        return -1;
    }

    public static String episodePositionCacheKey(int season, String episodeName) {
        String name = episodeName == null ? "" : episodeName;
        if (season < 0 || name.isEmpty()) return name;
        String prefix = "S" + season + "|";
        return name.startsWith(prefix) ? name : prefix + name;
    }

    public static int linearEpisodeNumber(int sourceEpisodeNumber, int zeroBasedIndex) {
        // 文件名有明确集号时，直接使用它，不要被列表位置覆盖
        if (sourceEpisodeNumber > 0) return sourceEpisodeNumber;
        // 文件名无集号时，用列表位置推断（index + 1）
        return zeroBasedIndex >= 0 ? zeroBasedIndex + 1 : -1;
    }
}
