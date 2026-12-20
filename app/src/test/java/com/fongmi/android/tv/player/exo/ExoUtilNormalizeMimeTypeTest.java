package com.fongmi.android.tv.player.exo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import androidx.media3.common.MimeTypes;

import org.junit.Test;

public class ExoUtilNormalizeMimeTypeTest {

    @Test
    public void shortNamesAndAliasesNormalize() {
        assertEquals(MimeTypes.APPLICATION_M3U8, ExoUtil.normalizeMimeType("hls"));
        assertEquals(MimeTypes.APPLICATION_M3U8, ExoUtil.normalizeMimeType(".M3U8"));
        assertEquals(MimeTypes.APPLICATION_M3U8,
                ExoUtil.normalizeMimeType("application/vnd.apple.mpegurl; charset=utf-8"));
        assertEquals(MimeTypes.APPLICATION_M3U8,
                ExoUtil.normalizeMimeType("audio/x-mpegurl"));
        assertEquals(MimeTypes.APPLICATION_MPD, ExoUtil.normalizeMimeType("mpd"));
        assertEquals(MimeTypes.APPLICATION_MPD,
                ExoUtil.normalizeMimeType("application/dash+xml"));
        assertEquals(MimeTypes.VIDEO_MP4, ExoUtil.normalizeMimeType("mp4"));
        assertEquals(MimeTypes.VIDEO_MATROSKA, ExoUtil.normalizeMimeType("mkv"));
        assertEquals(MimeTypes.VIDEO_MP2T, ExoUtil.normalizeMimeType("ts"));
        assertEquals(MimeTypes.AUDIO_MPEG, ExoUtil.normalizeMimeType("mp3"));
        assertEquals(MimeTypes.AUDIO_AAC, ExoUtil.normalizeMimeType("audio/aac"));
    }

    @Test
    public void unknownShortNameFallsBackToSniffing() {
        assertNull(ExoUtil.normalizeMimeType(null));
        assertNull(ExoUtil.normalizeMimeType(""));
        assertNull(ExoUtil.normalizeMimeType("unknown-format"));
        assertNull(ExoUtil.normalizeMimeType("rtmp"));
    }

    @Test
    public void unknownMimeTypeIsKeptNormalized() {
        assertEquals("video/custom", ExoUtil.normalizeMimeType(" Video/Custom; codecs=avc1 "));
    }
}
