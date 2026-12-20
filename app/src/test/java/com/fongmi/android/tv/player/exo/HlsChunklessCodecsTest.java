package com.fongmi.android.tv.player.exo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HlsChunklessCodecsTest {

    private static final String CODECS = "avc1.640029,mp4a.40.2";

    @Test
    public void masterWithoutCodecsGetsInjected() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x800\nindex.m3u8\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/master.m3u8", master, CODECS);
        assertTrue(result.injected());
        assertTrue(result.manifest().contains("CODECS=\"" + CODECS + "\""));
        assertTrue(result.manifest().contains("RESOLUTION=1920x800"));
    }

    @Test
    public void masterWithCodecsUnchanged() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"hev1.1.6.L120\"\nindex.m3u8\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/master.m3u8", master, CODECS);
        assertFalse(result.injected());
        assertEquals(master, result.manifest());
    }

    @Test
    public void masterWithoutMemoryUnchanged() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\nindex.m3u8\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/master.m3u8", master, null);
        assertFalse(result.injected());
        assertEquals(master, result.manifest());
        assertTrue(result.note().contains("未记忆"));
    }

    @Test
    public void mediaPlaylistWrappedInSyntheticMaster() {
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/v/index.m3u8?token=abc", media, CODECS);
        assertTrue(result.injected());
        assertTrue(result.manifest().contains("#EXT-X-STREAM-INF:BANDWIDTH=1000000,CODECS=\"" + CODECS + "\""));
        assertTrue(result.manifest().contains(
                "https://cdn.example.test/v/index.m3u8?token=abc&" + HlsChunklessCodecs.MARKER_PARAM + "=1"));
    }

    @Test
    public void variantMediaUnderMasterNotWrapped() {
        String master = "#EXTM3U\n"
                + "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"a\",URI=\"audio/main.m3u8\"\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"avc1.640029,mp4a.40.2\",AUDIO=\"a\"\n"
                + "hd/index.m3u8\n";
        HlsChunklessCodecs.transform(
                "https://cdn.example.test/root/master.m3u8", master, CODECS);
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        HlsChunklessCodecs.Result variant = HlsChunklessCodecs.transform(
                "https://cdn.example.test/root/hd/index.m3u8?access_token=x&segment_path=hls",
                media, CODECS);
        assertFalse(variant.injected());
        assertEquals(media, variant.manifest());
        HlsChunklessCodecs.Result audio = HlsChunklessCodecs.transform(
                "https://cdn.example.test/root/audio/main.m3u8?access_token=x",
                media, CODECS);
        assertFalse(audio.injected());
        assertEquals(media, audio.manifest());
    }

    @Test
    public void liveMediaPlaylistNotWrapped() {
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/live.m3u8", media, CODECS);
        assertFalse(result.injected());
        assertEquals(media, result.manifest());
    }

    @Test
    public void markerStrippedBeforeUpstream() {
        assertEquals("https://cdn.example.test/v/index.m3u8?token=abc",
                HlsChunklessCodecs.stripMarker(
                        "https://cdn.example.test/v/index.m3u8?token=abc&" + HlsChunklessCodecs.MARKER_PARAM + "=1"));
        assertEquals("https://cdn.example.test/v/index.m3u8",
                HlsChunklessCodecs.stripMarker(
                        "https://cdn.example.test/v/index.m3u8?" + HlsChunklessCodecs.MARKER_PARAM + "=1"));
        assertEquals("https://cdn.example.test/v/index.m3u8?token=abc",
                HlsChunklessCodecs.stripMarker("https://cdn.example.test/v/index.m3u8?token=abc"));
    }

    @Test
    public void innerMarkerRequestNotWrappedAgain() {
        String media = "#EXTM3U\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/v/index.m3u8?" + HlsChunklessCodecs.MARKER_PARAM + "=1",
                media, CODECS);
        assertFalse(result.injected());
        assertEquals(media, result.manifest());
    }

    @Test
    public void masterWithoutMemoryGetsGenericCodecsWhenAllowed() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\nindex.m3u8\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/master.m3u8", master, null, true);
        assertTrue(result.injected());
        assertTrue(result.manifest().contains(HlsChunklessCodecs.DEFAULT_CODECS));
        assertTrue(result.note().contains("默认"));
    }

    @Test
    public void mediaWithoutMemoryWrappedWithGenericCodecsWhenAllowed() {
        String media = "#EXTM3U\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://cdn.example.test/v/index.m3u8", media, null, true);
        assertTrue(result.injected());
        assertTrue(result.manifest().contains(HlsChunklessCodecs.DEFAULT_CODECS));
        assertTrue(result.note().contains("默认"));
    }

    @Test
    public void crlfMasterInjectsCodecsBeforeLineEnding() {
        String master = "#EXTM3U\r\n#EXT-X-STREAM-INF:BANDWIDTH=2000000\r\nindex.m3u8\r\n";
        HlsChunklessCodecs.Result result = HlsChunklessCodecs.transform(
                "https://crlf.example.test/master.m3u8", master, CODECS);
        assertTrue(result.injected());
        assertTrue(result.manifest().contains(
                "#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"" + CODECS + "\"\n"));
        assertFalse(result.manifest().contains("\r,CODECS"));
    }

    @Test
    public void variantKeyIncludesHostAndIframeUriRecorded() {
        String master = "#EXTM3U\n"
                + "#EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=100000,CODECS=\"avc1.640029\",URI=\"iframe/index.m3u8\"\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"avc1.640029,mp4a.40.2\"\n"
                + "hd/index.m3u8\n";
        HlsChunklessCodecs.transform(
                "https://variant.example.test/root/master.m3u8", master, CODECS);
        assertTrue(HlsChunklessCodecs.isVariantPlaylist(
                "https://variant.example.test/root/hd/index.m3u8?token=x"));
        assertTrue(HlsChunklessCodecs.isVariantPlaylist(
                "https://variant.example.test/root/iframe/index.m3u8"));
        // 同路径、不同 host 的直达 media 不能被误判为 master 下层。
        assertFalse(HlsChunklessCodecs.isVariantPlaylist(
                "https://other.example.test/root/hd/index.m3u8"));
        assertFalse(HlsChunklessCodecs.isVariantPlaylist(
                "https://other.example.test/root/iframe/index.m3u8"));
    }

    @Test
    public void codecsValidationRequiresVideoCodec() {
        assertTrue(HlsChunklessCodecs.isValidCodecs(CODECS));
        assertTrue(HlsChunklessCodecs.isValidCodecs("hev1.1.6.L120.B0"));
        assertFalse(HlsChunklessCodecs.isValidCodecs("mp4a.40.2"));
        assertFalse(HlsChunklessCodecs.isValidCodecs("avc1.640029\";evil"));
        assertFalse(HlsChunklessCodecs.isValidCodecs(""));
    }
}
