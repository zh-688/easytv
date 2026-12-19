package com.fongmi.android.tv.title;

import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.MediaTitleParser;
import com.fongmi.android.tv.utils.MediaTitleLearningExample;
import com.fongmi.android.tv.utils.MediaTitleRequest;
import com.fongmi.android.tv.utils.MediaTitleResolution;
import com.github.catvod.crawler.SpiderDebug;

import java.util.ArrayList;
import java.util.List;

public final class MediaTitleResolver {

    private final MediaTitleParser parser;

    public MediaTitleResolver() {
        this(new MediaTitleParser());
    }

    MediaTitleResolver(MediaTitleParser parser) {
        this.parser = parser;
    }

    public MediaTitleResolution resolve(MediaTitleRequest request) {
        return resolveInternal(request);
    }

    /** Rule-only resolution for fallback title searches. */
    public MediaTitleResolution resolveFallback(MediaTitleRequest request) {
        return resolveInternal(request);
    }

    private MediaTitleResolution resolveInternal(MediaTitleRequest request) {
        MediaTitleRequest safe = enrichLearning(request);
        MediaTitleResolution resolution = parser.parse(safe);
        SpiderDebug.log("media-title", "rule source=%s ruleSource=%s raw=%s canonical=%s confidence=%.2f context=%.2f/%d breakdown=%s degradation=%s candidates=%s",
                resolution.getSource(), resolution.getRuleSource(), safe.getRawTitle(), resolution.getCanonicalTitle(), resolution.getConfidence(),
                resolution.getContextConfidence(), resolution.getContextGroupSize(), resolution.getConfidenceBreakdown(), resolution.getDegradationReason(), resolution.queryTitles());
        return resolution;
    }

    public List<String> queryTitles(MediaTitleRequest request, int limit) {
        return queryTitles(resolve(request), limit);
    }

    public List<String> queryFallbackTitles(MediaTitleRequest request, int limit) {
        return queryTitles(resolveFallback(request), limit);
    }

    public List<String> queryCleanedTitles(MediaTitleRequest request, int limit) {
        List<String> result = new ArrayList<>();
        for (String title : parser.cleanSearchTitles(request)) {
            if (title.isEmpty()) continue;
            boolean exists = false;
            for (String item : result) if (item.equalsIgnoreCase(title)) { exists = true; break; }
            if (!exists) result.add(title);
            if (result.size() >= limit) break;
        }
        return result;
    }

    private List<String> queryTitles(MediaTitleResolution resolution, int limit) {
        List<String> result = new ArrayList<>();
        for (String title : resolution.queryTitles()) {
            if (title.isEmpty()) continue;
            boolean exists = false;
            for (String item : result) if (item.equalsIgnoreCase(title)) { exists = true; break; }
            if (!exists) result.add(title);
            if (result.size() >= limit) break;
        }
        return result;
    }

    private MediaTitleRequest enrichLearning(MediaTitleRequest request) {
        MediaTitleRequest safe = request == null ? MediaTitleRequest.builder().build() : request;
        List<MediaTitleLearningExample> examples = new ArrayList<>(safe.getLearningExamples());
        examples.addAll(MediaTitleLearningStore.load().find(safe, 5));
        examples.addAll(Setting.getDanmakuMatchCache().learningExamples(parser.cleanTitle(safe.getRawTitle())));
        List<String> contextTitles = new ArrayList<>(safe.getContextTitles());
        addContextTitle(contextTitles, safe.getSearchKeyword(), safe.getRawTitle());
        return MediaTitleRequest.builder()
                .siteKey(safe.getSiteKey())
                .vodId(safe.getVodId())
                .rawTitle(safe.getRawTitle())
                .rawRemarks(safe.getRawRemarks())
                .searchKeyword(safe.getSearchKeyword())
                .vodYear(safe.getVodYear())
                .episodeName(safe.getEpisodeName())
                .flag(safe.getFlag())
                .source(safe.getSource())
                .folderName(safe.getFolderName())
                .contextTitles(contextTitles)
                .learningExamples(examples)
                .build();
    }

    private void addContextTitle(List<String> values, String candidate, String rawTitle) {
        if (candidate == null || candidate.trim().isEmpty() || candidate.equalsIgnoreCase(rawTitle)) return;
        for (String value : values) if (value.equalsIgnoreCase(candidate)) return;
        values.add(candidate);
    }



}
