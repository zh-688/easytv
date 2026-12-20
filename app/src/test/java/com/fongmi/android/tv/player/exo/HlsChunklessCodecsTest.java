package com.fongmi.android.tv.player.exo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 起播编码不记、现解析：清单只分类注记，永不注入/包装猜测 CODECS。
 * classify 顺带清旧学习 prefs，单元测试无 Android context 时应静默跳过。
 */
public class HlsChunklessCodecsTest {

    @Test
    public void masterWithCodecsClassifiedForChunkless() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"hev1.1.6.L120\"\nindex.m3u8\n";
        assertEquals("清单:master有CODECS", HlsChunklessCodecs.classify(master));
    }

    @Test
    public void masterWithoutCodecsClassifiedAsParseNow() {
        // 缺 CODECS 不注入默认值：注记现解析，轨道 format 等首分片真实值。
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x800\nindex.m3u8\n";
        assertEquals("清单:master无CODECS现解析", HlsChunklessCodecs.classify(master));
    }

    @Test
    public void masterWithPartialCodecsClassifiedAsParseNow() {
        String master = "#EXTM3U\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"avc1.640029,mp4a.40.2\"\nhd/index.m3u8\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=800000\nsd/index.m3u8\n";
        assertEquals("清单:master部分CODECS现解析", HlsChunklessCodecs.classify(master));
    }

    @Test
    public void crlfMasterCodecsStillDetected() {
        String master = "#EXTM3U\r\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS=\"avc1.640029\"\r\nindex.m3u8\r\n";
        assertEquals("清单:master有CODECS", HlsChunklessCodecs.classify(master));
    }

    @Test
    public void directMediaPlaylistClassifiedAsParseNowNotWrapped() {
        // 直达 media 不再合成 master 包装：现解析首分片真实 format。
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        assertEquals("清单:media现解析", HlsChunklessCodecs.classify(media));
    }

    @Test
    public void variantMediaUnderMasterClassifiedAsMedia() {
        // master 下层 variant 是 media 清单，分类为 media、内容原样透传，
        // 不会被包装成 master（2026-12-19 AV01/Beeg 解析失败回归防线）。
        String media = "#EXTM3U\n#EXTINF:6,\nseg1.ts\n#EXT-X-ENDLIST\n";
        assertEquals("清单:media现解析", HlsChunklessCodecs.classify(media));
    }

    @Test
    public void liveMediaPlaylistClassifiedLive() {
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\nseg1.ts\n";
        assertEquals("清单:media直播", HlsChunklessCodecs.classify(media));
    }

    @Test
    public void unknownManifestClassifiedUnknown() {
        assertEquals("清单:未知", HlsChunklessCodecs.classify(null));
        assertEquals("清单:未知", HlsChunklessCodecs.classify("not a playlist"));
        assertEquals("清单:未知", HlsChunklessCodecs.classify("#EXTM3U\n#EXT-X-VERSION:3\n"));
    }

    @Test
    public void codecKindDetectionForGating() {
        assertTrue(HlsChunklessCodecs.hasVideoCodec("avc1.640029,mp4a.40.2"));
        assertTrue(HlsChunklessCodecs.hasVideoCodec("hev1.1.6.L120.B0"));
        assertFalse(HlsChunklessCodecs.hasVideoCodec("mp4a.40.2"));
        assertFalse(HlsChunklessCodecs.hasVideoCodec(null));
        assertTrue(HlsChunklessCodecs.hasAudioCodec("avc1.640029,mp4a.40.2"));
        assertFalse(HlsChunklessCodecs.hasAudioCodec("avc1.640029"));
        assertFalse(HlsChunklessCodecs.hasAudioCodec(null));
    }
}
