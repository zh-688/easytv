package com.fongmi.android.tv.player.exo;

import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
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
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.ParsableByteArray;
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
 *
 * <p>保留的第一条音/视频队列仍可能拖门控：PMT 已声明、extractor 已建轨，
 * 但 format 要等首个 PES（音频 ADTS 头 / 视频 SPS）才发出。首段是无声片头、
 * 音频交织靠后或首个关键帧不在段首时，format 迟到数秒（实测轨道等 3 秒、
 * 已下 1.3MB、open=8 连下多段），已变快的源 format 在首段前部即到达。
 * 对策：队列创建时先发一份按实测/默认 codecs 合成的 format 解除门控；
 * extractor 恒在首个样本前发真实 format 并覆盖它，合成 format 下不会有
 * 任何样本入队，解码器不会按合成参数初始化。
 */
final class HlsGatingExtractorFactory implements HlsExtractorFactory {

    private final DefaultHlsExtractorFactory delegate = new DefaultHlsExtractorFactory();
    private final boolean discardAudio;
    private final boolean keepExtraAudio;
    private final String codecs;
    private final GatingState state = new GatingState();

    HlsGatingExtractorFactory(@Nullable String rememberedCodecs, boolean keepExtraAudio) {
        // 未学习时 rememberedCodecs 为空：不能据此判定无音频，只丢额外队列。
        this.discardAudio = rememberedCodecs != null && !rememberedCodecs.isEmpty()
                && !HlsChunklessCodecs.hasAudioCodec(rememberedCodecs);
        this.keepExtraAudio = keepExtraAudio;
        // 合成 format 用的 codecs：实测值优先，未学习时用与清单注入相同的默认值。
        this.codecs = rememberedCodecs != null && !rememberedCodecs.isEmpty()
                ? rememberedCodecs : HlsChunklessCodecs.DEFAULT_CODECS;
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
        return new GatingExtractor(extractor, state, discardAudio, keepExtraAudio, codecs);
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
        return new GatingExtractor(extractor, state, discardAudio, keepExtraAudio, codecs);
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
        // 已发合成 format / 已见真实 format 的 track id：extractor 重建时同 id
        // 再次 track() 不能在真实 format 之后重发合成 format 覆盖回去。
        private final Set<Integer> preFormattedTrackIds = new HashSet<>();
        private final Set<Integer> realFormatTrackIds = new HashSet<>();
        private boolean keptVideo;
        private boolean keptAudio;
    }

    private static final class GatingExtractor implements HlsMediaChunkExtractor {

        private final HlsMediaChunkExtractor delegate;
        private final GatingState state;
        private final boolean discardAudio;
        private final boolean keepExtraAudio;
        private final String codecs;

        GatingExtractor(HlsMediaChunkExtractor delegate, GatingState state,
                        boolean discardAudio, boolean keepExtraAudio, String codecs) {
            this.delegate = delegate;
            this.state = state;
            this.discardAudio = discardAudio;
            this.keepExtraAudio = keepExtraAudio;
            this.codecs = codecs;
        }

        @Override
        public void init(ExtractorOutput extractorOutput) {
            delegate.init(new GatingOutput(extractorOutput, state, discardAudio, keepExtraAudio, codecs));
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
            return new GatingExtractor(delegate.recreate(), state, discardAudio, keepExtraAudio, codecs);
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
        private final String codecs;

        GatingOutput(ExtractorOutput delegate, GatingState state,
                     boolean discardAudio, boolean keepExtraAudio, String codecs) {
            this.delegate = delegate;
            this.state = state;
            this.discardAudio = discardAudio;
            this.keepExtraAudio = keepExtraAudio;
            this.codecs = codecs;
        }

        @Override
        public TrackOutput track(int id, int type) {
            synchronized (state) {
                if (state.keptTrackIds.contains(id)) {
                    return wrapKept(id, type, delegate.track(id, type));
                }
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
                return wrapKept(id, type, delegate.track(id, type));
            }
        }

        /**
         * 保留的音/视频队列先发合成 format 解除门控（见类注释）。同一 id 只发
         * 一次，且真实 format 已到后不再发；其余类型原样透传。
         */
        private TrackOutput wrapKept(int id, int type, TrackOutput output) {
            if (type != C.TRACK_TYPE_VIDEO && type != C.TRACK_TYPE_AUDIO) return output;
            if (!state.realFormatTrackIds.contains(id)
                    && state.preFormattedTrackIds.add(id)) {
                Format synthetic = syntheticFormat(type, codecs);
                if (synthetic != null) {
                    output.format(synthetic);
                    if (SpiderDebug.isEnabled()) {
                        SpiderDebug.log("hls-gating", "pre-format track id=%d type=%d codecs=%s",
                                id, type, codecs);
                    }
                }
            }
            return new PreFormatTrackOutput(output, state, id);
        }

        @Nullable
        private static Format syntheticFormat(int type, String codecs) {
            for (String part : codecs.split(",", -1)) {
                String codec = part.trim();
                String value = codec.toLowerCase(java.util.Locale.ROOT);
                if (type == C.TRACK_TYPE_VIDEO) {
                    String mime = videoMime(value);
                    if (mime != null) {
                        return new Format.Builder()
                                .setSampleMimeType(mime)
                                .setCodecs(codec)
                                .build();
                    }
                } else {
                    String mime = audioMime(value);
                    if (mime != null) {
                        return new Format.Builder()
                                .setSampleMimeType(mime)
                                .setCodecs(codec)
                                .setChannelCount(2)
                                .setSampleRate(48000)
                                .build();
                    }
                }
            }
            return null;
        }

        @Nullable
        private static String videoMime(String codec) {
            if (codec.startsWith("avc1") || codec.startsWith("avc3")) return MimeTypes.VIDEO_H264;
            if (codec.startsWith("hev1") || codec.startsWith("hvc1")) return MimeTypes.VIDEO_H265;
            if (codec.startsWith("av01")) return MimeTypes.VIDEO_AV1;
            if (codec.startsWith("vp09")) return MimeTypes.VIDEO_VP9;
            if (codec.startsWith("vp08")) return MimeTypes.VIDEO_VP8;
            if (codec.startsWith("dvh1") || codec.startsWith("dvhe")) return MimeTypes.VIDEO_DOLBY_VISION;
            if (codec.startsWith("mp4v")) return MimeTypes.VIDEO_MP4V;
            return null;
        }

        @Nullable
        private static String audioMime(String codec) {
            if (codec.startsWith("mp4a")) return MimeTypes.AUDIO_AAC;
            if (codec.startsWith("ac-3")) return MimeTypes.AUDIO_AC3;
            if (codec.startsWith("ec-3")) return MimeTypes.AUDIO_E_AC3;
            if (codec.startsWith("ac-4")) return MimeTypes.AUDIO_AC4;
            if (codec.startsWith("opus")) return MimeTypes.AUDIO_OPUS;
            if (codec.startsWith("flac")) return MimeTypes.AUDIO_FLAC;
            if (codec.startsWith("mp3")) return MimeTypes.AUDIO_MPEG;
            if (codec.startsWith("alac")) return MimeTypes.AUDIO_ALAC;
            if (codec.startsWith("dts")) return MimeTypes.AUDIO_DTS;
            return null;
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


    /** 转发真实 format 并记录已见，避免重建时合成 format 覆盖真实 format。 */
    private static final class PreFormatTrackOutput implements TrackOutput {

        private final TrackOutput delegate;
        private final GatingState state;
        private final int trackId;

        PreFormatTrackOutput(TrackOutput delegate, GatingState state, int trackId) {
            this.delegate = delegate;
            this.state = state;
            this.trackId = trackId;
        }

        @Override
        public void format(Format format) {
            synchronized (state) {
                state.realFormatTrackIds.add(trackId);
            }
            delegate.format(format);
        }

        @Override
        public int sampleData(DataReader input, int length, boolean allowEndOfInput,
                              @SampleDataPart int sampleDataPart) throws IOException {
            return delegate.sampleData(input, length, allowEndOfInput, sampleDataPart);
        }

        @Override
        public void sampleData(ParsableByteArray data, int length,
                               @SampleDataPart int sampleDataPart) {
            delegate.sampleData(data, length, sampleDataPart);
        }

        @Override
        public void sampleMetadata(long timeUs, @C.BufferFlags int flags, int size, int offset,
                                   @Nullable CryptoData cryptoData) {
            delegate.sampleMetadata(timeUs, flags, size, offset, cryptoData);
        }
    }
}
