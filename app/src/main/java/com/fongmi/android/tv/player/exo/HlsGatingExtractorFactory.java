package com.fongmi.android.tv.player.exo;

import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.TimestampAdjuster;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsExtractorFactory;
import androidx.media3.exoplayer.hls.HlsMediaChunkExtractor;
import androidx.media3.extractor.DiscardingTrackOutput;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.text.SubtitleParser;

import com.github.catvod.crawler.SpiderDebug;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 解除 HLS 首帧的 sample queue format 门控。
 *
 * <p>fork 的 HlsSampleStreamWrapper 在 chunkful 与 chunkless 两种准备下都要求
 * <b>每个</b> sample queue 的 format 到达后才把队列映射到轨道组，渲染器在此之前
 * 读不到样本。PMT 声明了却迟迟没数据的流（幻影 AAC、稀疏第二音轨）会把首帧拖到
 * 整段首分片下完。fork 还把上游的 MAPPABLE_TYPES 清空、每条声明 ES 都建队列，
 * 放大了这个门控。
 *
 * <p>本工厂在 extractor 输出层丢弃会拖门控的队列：每种音/视频只保留第一条
 * （已学到多音轨的 host 保留额外音轨），且同 host 实测 codecs 明确
 * 无音频时丢弃全部音频队列（幻影流）。元数据/文本轨 format 立即发出，不动。
 * 首次播放即启用，不等 codecs 学习。
 */
final class HlsGatingExtractorFactory implements HlsExtractorFactory {

    private final DefaultHlsExtractorFactory delegate = new DefaultHlsExtractorFactory();
    private final boolean discardAudio;
    private final boolean keepExtraAudio;
    private final GatingState state = new GatingState();

    HlsGatingExtractorFactory(@Nullable String rememberedCodecs, boolean keepExtraAudio) {
        // 未学习时 rememberedCodecs 为空：不能据此判定无音频，只丢额外队列。
        this.discardAudio = rememberedCodecs != null && !rememberedCodecs.isEmpty()
                && !HlsChunklessCodecs.hasAudioCodec(rememberedCodecs);
        this.keepExtraAudio = keepExtraAudio;
    }

    @Override
    public HlsMediaChunkExtractor createExtractor(
            Uri uri,
            Format format,
            @Nullable List<Format> muxedCaptionFormats,
            TimestampAdjuster timestampAdjuster,
            Map<String, List<String>> responseHeaders,
            ExtractorInput sniffingExtractorInput,
            PlayerId playerId) throws IOException {
        HlsMediaChunkExtractor extractor = delegate.createExtractor(
                uri, format, muxedCaptionFormats, timestampAdjuster,
                responseHeaders, sniffingExtractorInput, playerId);
        // 独立音频 rendition 的 format 是纯音频：那条队列是该流的主轨，不能丢。
        if (isAudioOnlyFormat(format)) return extractor;
        return new GatingExtractor(extractor, state, discardAudio, keepExtraAudio);
    }

    @Override
    public HlsMediaChunkExtractor createExtractor(
            Uri uri,
            Format format,
            @Nullable List<Format> muxedCaptionFormats,
            TimestampAdjuster timestampAdjuster,
            Map<String, List<String>> responseHeaders,
            ExtractorInput sniffingExtractorInput,
            PlayerId playerId,
            boolean isSampleAesIdentityEncrypted) throws IOException {
        HlsMediaChunkExtractor extractor = delegate.createExtractor(
                uri, format, muxedCaptionFormats, timestampAdjuster,
                responseHeaders, sniffingExtractorInput, playerId, isSampleAesIdentityEncrypted);
        if (isAudioOnlyFormat(format)) return extractor;
        return new GatingExtractor(extractor, state, discardAudio, keepExtraAudio);
    }

    @Override
    public HlsExtractorFactory setSubtitleParserFactory(SubtitleParser.Factory subtitleParserFactory) {
        delegate.setSubtitleParserFactory(subtitleParserFactory);
        return this;
    }

    @Override
    public HlsExtractorFactory experimentalParseSubtitlesDuringExtraction(
            boolean parseSubtitlesDuringExtraction) {
        delegate.experimentalParseSubtitlesDuringExtraction(parseSubtitlesDuringExtraction);
        return this;
    }

    @Override
    public HlsExtractorFactory experimentalSetCodecsToParseWithinGopSampleDependencies(
            @C.VideoCodecFlags int codecsToParseWithinGopSampleDependencies) {
        delegate.experimentalSetCodecsToParseWithinGopSampleDependencies(
                codecsToParseWithinGopSampleDependencies);
        return this;
    }

    @Override
    public Format getOutputTextFormat(Format sourceFormat) {
        return delegate.getOutputTextFormat(sourceFormat);
    }

    private static boolean isAudioOnlyFormat(@Nullable Format format) {
        if (format == null || format.codecs == null || format.height > 0) return false;
        return HlsChunklessCodecs.hasAudioCodec(format.codecs)
                && !HlsChunklessCodecs.hasVideoCodec(format.codecs);
    }

    /** 跨分片 extractor 重建共享：同一 track id 的保留/丢弃判定必须一致。 */
    private static final class GatingState {
        private final Set<Integer> keptTrackIds = new HashSet<>();
        private final Set<Integer> discardedTrackIds = new HashSet<>();
        private boolean keptVideo;
        private boolean keptAudio;
    }

    private static final class GatingExtractor implements HlsMediaChunkExtractor {

        private final HlsMediaChunkExtractor delegate;
        private final GatingState state;
        private final boolean discardAudio;
        private final boolean keepExtraAudio;

        GatingExtractor(HlsMediaChunkExtractor delegate, GatingState state,
                        boolean discardAudio, boolean keepExtraAudio) {
            this.delegate = delegate;
            this.state = state;
            this.discardAudio = discardAudio;
            this.keepExtraAudio = keepExtraAudio;
        }

        @Override
        public void init(ExtractorOutput extractorOutput) {
            delegate.init(new GatingOutput(extractorOutput, state, discardAudio, keepExtraAudio));
        }

        @Override
        public boolean read(ExtractorInput extractorInput) throws IOException {
            return delegate.read(extractorInput);
        }

        @Override
        public boolean isPackedAudioExtractor() {
            return delegate.isPackedAudioExtractor();
        }

        @Override
        public boolean isReusable() {
            return delegate.isReusable();
        }

        @Override
        public HlsMediaChunkExtractor recreate() {
            return new GatingExtractor(delegate.recreate(), state, discardAudio, keepExtraAudio);
        }

        @Override
        public void onTruncatedSegmentParsed() {
            delegate.onTruncatedSegmentParsed();
        }
    }

    private static final class GatingOutput implements ExtractorOutput {

        private final ExtractorOutput delegate;
        private final GatingState state;
        private final boolean discardAudio;
        private final boolean keepExtraAudio;

        GatingOutput(ExtractorOutput delegate, GatingState state,
                     boolean discardAudio, boolean keepExtraAudio) {
            this.delegate = delegate;
            this.state = state;
            this.discardAudio = discardAudio;
            this.keepExtraAudio = keepExtraAudio;
        }

        @Override
        public TrackOutput track(int id, int type) {
            synchronized (state) {
                if (state.keptTrackIds.contains(id)) return delegate.track(id, type);
                if (state.discardedTrackIds.contains(id)) return new DiscardingTrackOutput();
                boolean discard = false;
                if (type == C.TRACK_TYPE_VIDEO) {
                    discard = state.keptVideo;
                    state.keptVideo = true;
                } else if (type == C.TRACK_TYPE_AUDIO) {
                    discard = discardAudio || (state.keptAudio && !keepExtraAudio);
                    state.keptAudio = true;
                }
                if (discard) {
                    state.discardedTrackIds.add(id);
                    if (SpiderDebug.isEnabled()) {
                        SpiderDebug.log("hls-gating", "discard track id=%d type=%d discardAudio=%s",
                                id, type, discardAudio);
                    }
                    return new DiscardingTrackOutput();
                }
                state.keptTrackIds.add(id);
                return delegate.track(id, type);
            }
        }

        @Override
        public void endTracks() {
            delegate.endTracks();
        }

        @Override
        public void seekMap(SeekMap seekMap) {
            delegate.seekMap(seekMap);
        }
    }

}
