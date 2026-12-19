package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.Episode;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;

public class EpisodeHistoryTitleResolverTest {

    @Test
    public void returnsSourceEpisodeName() {
        Episode episode = Episode.create("S01E01.mkv", "https://example.com/1");
        episode.setDisplayName(null);

        assertEquals("S01E01.mkv", EpisodeHistoryTitleResolver.resolve(
                episode, Map.of(1, "初次相遇"), true, false));
    }

    @Test
    public void ignoresScrapedTitlesAndFileSizeFlag() {
        Episode episode = Episode.create("[5.37G] S01E05.mkv", "https://example.com/5");

        assertEquals("[5.37G] S01E05.mkv", EpisodeHistoryTitleResolver.resolve(
                episode, Map.of(5, "最终章"), true, true));
    }
}
