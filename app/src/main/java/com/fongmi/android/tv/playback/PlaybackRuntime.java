package com.fongmi.android.tv.playback;

import androidx.annotation.Nullable;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Site;

/**
 * 当前播放历史的本机内存发布点：播放页经 {@link PlaybackEventCollector}
 * 写入，广告统计等本机消费者读取站点/剧集身份。不落库、不出网。
 */
public final class PlaybackRuntime {

    private static volatile History currentHistory;

    private PlaybackRuntime() {
    }

    static void updateHistory(@Nullable History history) {
        currentHistory = history == null ? null : history.copy();
    }

    static History currentHistory() {
        History history = currentHistory;
        return history == null ? null : history.copy();
    }

    public static SiteIdentity currentSiteIdentity(String fallbackDomain) {
        History history = currentHistory();
        if (history != null) {
            String siteKey = safe(history.getSiteKey()).trim();
            if (!siteKey.isEmpty()) {
                try {
                    Site site = VodConfig.get().getSite(siteKey);
                    String siteName = site == null || site.isEmpty() ? siteKey : site.getDisplayName();
                    return new SiteIdentity(siteKey, siteName, safe(fallbackDomain));
                } catch (Throwable ignored) {
                    return new SiteIdentity(siteKey, siteKey, safe(fallbackDomain));
                }
            }
        }
        return new SiteIdentity("", "未知站点", safe(fallbackDomain));
    }

    public static PlaybackIdentity currentPlaybackIdentity() {
        History history = currentHistory();
        if (history == null) return new PlaybackIdentity("", "", "");
        return new PlaybackIdentity(safe(history.getVodName()), safe(history.getVodFlag()),
                safe(history.getVodRemarks()));
    }

    public record SiteIdentity(String siteKey, String siteName, String siteDomain) {}

    /** Published so api can read the live site identity without importing this package. */
    static {
        com.fongmi.android.tv.api.config.AdBlockStatsStore.playbackSiteIdentity =
                new com.fongmi.android.tv.api.config.AdBlockStatsStore.PlaybackSiteIdentity() {
                    @Override public String siteKey(String d) { return currentSiteIdentity(d).siteKey(); }
                    @Override public String siteName(String d) { return currentSiteIdentity(d).siteName(); }
                    @Override public String siteDomain(String d) { return currentSiteIdentity(d).siteDomain(); }
                };
    }

    public record PlaybackIdentity(String vodName, String lineName, String episodeName) {}

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
