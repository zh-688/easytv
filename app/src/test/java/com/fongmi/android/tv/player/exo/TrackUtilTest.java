package com.fongmi.android.tv.player.exo;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class TrackUtilTest {

    @Test
    public void returnsTheOnlySelectedFormat() {
        Format selected = video("video/avc", 1920, 1080);

        assertEquals(selected, TrackUtil.onlySelectedFormat(List.of(selected)));
    }

    @Test
    public void adaptiveSelectionWithMultipleCandidatesStaysUnknown() {
        Format low = video("video/avc", 1280, 720);
        Format high = video("video/avc", 3840, 2160);

        assertNull(TrackUtil.onlySelectedFormat(List.of(low, high)));
    }

    /**
     * 自适应选轨会把整组候选都标成 selected（视轨列表因此整列高亮）。播放器报告的
     * 正在解码格式必须把范围收敛回快照里的那一条，且返回的必须是快照内的实例——
     * TrackDialog 按引用比对，equals 会把同规格的两条轨道一起点亮。
     */
    @Test
    public void uniqueActiveFormatCollapsesAdaptiveCandidatesToTheDecodingRendition() {
        Format low = rendition("v-low", 426, 240, 550_000);
        Format mid = rendition("v-mid", 854, 480, 1_570_000);
        Format high = rendition("v-high", 1280, 720, 2_970_000);
        Tracks tracks = adaptiveVideo(low, mid, high);
        Format decoding = rendition("v-high", 1280, 720, 2_970_000);

        Format active = TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, decoding);

        assertSame("must return the snapshot instance, not the player's copy", high, active);
    }

    @Test
    public void uniqueActiveFormatLeavesAnUnambiguousSelectionAlone() {
        Format low = rendition("v-low", 426, 240, 550_000);
        Format high = rendition("v-high", 1280, 720, 2_970_000);
        Tracks tracks = new Tracks(List.of(new Tracks.Group(
                new TrackGroup(low, high), true,
                new int[]{C.FORMAT_HANDLED, C.FORMAT_HANDLED},
                new boolean[]{false, true})));

        assertNull("a single selected candidate needs no narrowing",
                TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, rendition("v-high", 1280, 720, 2_970_000)));
    }

    /** 匹配不上时返回 null，让调用方退回播放器原始标记，而不是让列表一项都不高亮。 */
    @Test
    public void uniqueActiveFormatFallsBackWhenTheDecodingRenditionIsNotInTheCandidates() {
        Tracks tracks = adaptiveVideo(
                rendition("v-low", 426, 240, 550_000),
                rendition("v-mid", 854, 480, 1_570_000));

        assertNull(TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, rendition("v-4k", 3840, 2160, 15_000_000)));
    }

    @Test
    public void uniqueActiveFormatIgnoresOtherTrackTypes() {
        Format video = rendition("v-high", 1280, 720, 2_970_000);
        Tracks tracks = new Tracks(List.of(new Tracks.Group(
                new TrackGroup(video), true,
                new int[]{C.FORMAT_HANDLED},
                new boolean[]{true})));

        assertNull(TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_AUDIO, rendition("v-high", 1280, 720, 2_970_000)));
    }

    /** 渲染器报告的码率与清单 BANDWIDTH 不一致时严格匹配落空，打分仍应收敛到正在播的那条。 */
    @Test
    public void uniqueActiveFormatScoresWhenBitrateDisagreesWithManifest() {
        Format low = rendition("v-low", 426, 240, 550_000);
        Format high = rendition("v-high", 1280, 720, 2_970_000);
        Tracks tracks = adaptiveVideo(low, high);
        Format decoding = rendition(null, 1280, 720, 4_100_000);

        assertSame(high, TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, decoding));
    }

    /** 编码尺寸带裁剪余量（1088 对清单的 1080）时仍应认出正在播的那条。 */
    @Test
    public void uniqueActiveFormatScoresWhenCodedHeightHasCropPadding() {
        Format mid = rendition("v-mid", 1280, 720, 2_970_000);
        Format high = rendition("v-high", 1920, 1080, 5_800_000);
        Tracks tracks = adaptiveVideo(mid, high);
        Format decoding = rendition(null, 1920, 1088, -1);

        assertSame(high, TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, decoding));
    }

    /** 同分辨率同码率、编码信息缺失时无法区分，不乱点，返回 null。 */
    @Test
    public void uniqueActiveFormatStaysUnknownOnAnExactTie() {
        Format first = new Format.Builder().setWidth(1280).setHeight(720).setAverageBitrate(2_970_000).build();
        Format second = new Format.Builder().setWidth(1280).setHeight(720).setAverageBitrate(2_970_000).build();
        Tracks tracks = adaptiveVideo(first, second);
        Format decoding = new Format.Builder().setWidth(1280).setHeight(720).build();

        assertNull(TrackUtil.uniqueActiveFormat(tracks, C.TRACK_TYPE_VIDEO, decoding));
    }

    @Test
    public void sameRenditionMatchesOnWidthHeightAndBitrate() {
        assertTrue(TrackUtil.sameRendition(
                rendition("v-high", 1280, 720, 2_970_000),
                rendition("other-id", 1280, 720, 2_970_000)));
    }

    @Test
    public void sameRenditionMatchesOnTrackIdEvenWhenTheMetadataDisagrees() {
        assertTrue(TrackUtil.sameRendition(
                rendition("v-high", 1280, 720, 2_970_000),
                rendition("v-high", 1920, 1080, 4_000_000)));
    }

    @Test
    public void sameRenditionRejectsTheSameResolutionWithADifferentCodec() {
        assertFalse("同一分辨率可能同时提供 H.264 与 HEVC 两条轨道，编码能比就必须不一致",
                TrackUtil.sameRendition(
                        rendition("v-avc", 1280, 720, 2_970_000, MimeTypes.VIDEO_H264),
                        rendition("v-hevc", 1280, 720, 2_970_000, MimeTypes.VIDEO_H265)));
    }

    @Test
    public void sameRenditionRejectsADifferentBitrateAtTheSameResolution() {
        assertFalse(TrackUtil.sameRendition(
                rendition("v-high", 1280, 720, 2_970_000),
                rendition("v-low", 1280, 720, 1_570_000)));
    }

    /**
     * 挂外挂字幕只重置字幕轨：用户手动锁定的画质 override 必须保留，
     * 否则自适应多 variant 重启后会掉回最低档。字幕的旧 override 与禁用状态则要清掉，
     * 新字幕才能被自动选上。
     */
    @Test
    public void resettingTextTracksKeepsTheLockedVideoQuality() {
        TrackGroup videoGroup = new TrackGroup(
                rendition("v-low", 426, 240, 550_000),
                rendition("v-high", 1280, 720, 2_970_000));
        TrackGroup textGroup = new TrackGroup(new Format.Builder()
                .setId("sub-old")
                .setSampleMimeType(MimeTypes.TEXT_VTT)
                .setLanguage("zh")
                .build());
        TrackSelectionParameters parameters = new TrackSelectionParameters.Builder()
                .setOverrideForType(new TrackSelectionOverride(videoGroup, 1))
                .setOverrideForType(new TrackSelectionOverride(textGroup, 0))
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build();

        TrackSelectionParameters reset = TrackUtil.resetParameters(parameters, C.TRACK_TYPE_TEXT);

        assertEquals("locked video quality must survive a subtitle reset",
                List.of(1), reset.overrides.get(videoGroup).trackIndices);
        assertFalse(reset.overrides.containsKey(textGroup));
        assertFalse(reset.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT));
    }

    /** 手动选画质时清掉自动约束压下的低档上限，否则 ABR 被封顶在最低档。 */
    @Test
    public void manualVideoSelectionClearsAutomaticConstraints() {
        TrackSelectionParameters capped = new TrackSelectionParameters.Builder()
                .setMaxVideoSize(854, 480)
                .setMaxVideoBitrate(1_500_000)
                .setMaxVideoFrameRate(30)
                .setViewportSize(854, 480, true)
                .setForceLowestBitrate(true)
                .build();

        TrackSelectionParameters cleared = TrackUtil.clearVideoConstraints(capped.buildUpon()).build();

        assertEquals(Integer.MAX_VALUE, cleared.maxVideoWidth);
        assertEquals(Integer.MAX_VALUE, cleared.maxVideoHeight);
        assertEquals(Integer.MAX_VALUE, cleared.maxVideoBitrate);
        assertEquals(Integer.MAX_VALUE, cleared.maxVideoFrameRate);
        assertEquals(Integer.MAX_VALUE, cleared.viewportWidth);
        assertFalse(cleared.forceLowestBitrate);
    }

    /** 旧轨道组键的 override 也算手动选择，自动约束不得再压画质。 */
    @Test
    public void manualVideoOverrideIsDetectedAcrossTrackGroups() {
        TrackGroup oldGroup = new TrackGroup(
                rendition("0", 426, 240, 550_000),
                rendition("1", 1280, 720, 2_970_000));
        TrackSelectionParameters parameters = new TrackSelectionParameters.Builder()
                .setOverrideForType(new TrackSelectionOverride(oldGroup, 1))
                .build();

        assertTrue(TrackUtil.hasManualVideoOverride(parameters));
        assertFalse(TrackUtil.hasManualVideoOverride(new TrackSelectionParameters.Builder().build()));
    }

    private static Tracks adaptiveVideo(Format... formats) {
        boolean[] selected = new boolean[formats.length];
        int[] support = new int[formats.length];
        for (int i = 0; i < formats.length; i++) {
            selected[i] = true;
            support[i] = C.FORMAT_HANDLED;
        }
        return new Tracks(List.of(new Tracks.Group(new TrackGroup(formats), true, support, selected)));
    }

    private static Format rendition(String id, int width, int height, int bitrate) {
        return rendition(id, width, height, bitrate, MimeTypes.VIDEO_H264);
    }

    private static Format rendition(String id, int width, int height, int bitrate, String mimeType) {
        return new Format.Builder()
                .setId(id)
                .setSampleMimeType(mimeType)
                .setWidth(width)
                .setHeight(height)
                .setAverageBitrate(bitrate)
                .build();
    }

    private static Format video(String mimeType, int width, int height) {
        return new Format.Builder()
                .setSampleMimeType(mimeType)
                .setWidth(width)
                .setHeight(height)
                .build();
    }
}
