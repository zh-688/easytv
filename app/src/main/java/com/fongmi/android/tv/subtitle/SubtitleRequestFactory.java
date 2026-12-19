package com.fongmi.android.tv.subtitle;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.SettingKeys;
import com.fongmi.android.tv.subtitle.model.SubtitleRequest;
import com.fongmi.android.tv.subtitle.model.SubtitleTrigger;

public class SubtitleRequestFactory {

    /**
     * @param durationMs 当前播放影片的时长，用于和候选字幕标注的时长比对；未知传 0。
     */
    public SubtitleRequest create(String playbackKey, Site site, Vod vod, Episode episode, Result result, SubtitleTrigger trigger, long durationMs) {
        SubtitleRequest request = create(playbackKey, site, vod, episode, result, trigger);
        return request == null ? null : request.withDurationMs(durationMs);
    }

    public SubtitleRequest create(String playbackKey, Site site, Vod vod, Episode episode, Result result, SubtitleTrigger trigger) {
        if (result == null) return null;
        String vodName = vod == null ? "" : vod.getName();
        String episodeName = episode == null ? "" : firstNonEmpty(episode.getDisplayName(), episode.getDesc(), episode.getName());
        int seasonNumber = -1;
        int episodeNumber = episode == null ? -1 : episode.getNumber();

        return SubtitleRequest.builder()
                .playbackKey(playbackKey)
                .siteKey(site == null ? "" : site.getKey())
                .siteName(site == null ? "" : site.getName())
                .vodId(vod == null ? "" : vod.getId())
                .vodName(vodName)
                .vodRemarks(vod == null ? "" : vod.getRemarks())
                .vodYear(vod == null ? "" : vod.getYear())
                .episodeName(episodeName)
                .playUrl(result.getRealUrl())
                .playHeaders(result.getHeader())
                .preferredLanguage(SettingSource.current().getString(SettingKeys.SUBTITLE_PREFERRED_LANGUAGE_KEY, "zh"))
                .trigger(trigger)
                .seasonNumber(seasonNumber)
                .episodeNumber(episodeNumber)
                .build();
    }

    private String firstNonEmpty(String... values) {
        for (String value : values) if (!SubtitleStrings.isEmpty(value)) return value;
        return "";
    }
}
