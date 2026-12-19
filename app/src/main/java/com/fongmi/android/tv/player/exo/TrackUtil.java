package com.fongmi.android.tv.player.exo;

import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.C;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.playstate.PlayerHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TrackUtil {

    public static int count(Tracks tracks, int type) {
        return tracks.getGroups().stream().filter(trackGroup -> trackGroup.getType() == type).mapToInt(trackGroup -> trackGroup.length).sum();
    }

    public static Format selectedFormat(Tracks tracks, int type) {
        if (tracks == null || tracks.isEmpty()) return null;
        Format first = null;
        Format supported = null;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                Format format = group.getTrackFormat(i);
                if (first == null) first = format;
                if (supported == null && group.isTrackSupported(i)) supported = format;
                if (group.isTrackSelected(i)) return format;
            }
        }
        return supported != null ? supported : first;
    }

    public static Format explicitlySelectedFormat(Tracks tracks, int type) {
        if (tracks == null || tracks.isEmpty()) return null;
        List<Format> selected = new ArrayList<>();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSelected(i)) continue;
                selected.add(group.getTrackFormat(i));
                if (selected.size() > 1) return null;
            }
        }
        return onlySelectedFormat(selected);
    }

    static Format onlySelectedFormat(List<Format> selected) {
        return selected != null && selected.size() == 1 ? selected.get(0) : null;
    }

    /**
     * 自适应选轨会把同一组里的多条轨道同时标记为已选中，轨道列表因此会高亮出多项，用户看不出
     * 当前到底在播哪一条。这里用播放器正在解码的格式把范围收敛到一条；匹配不上时返回 null，
     * 让调用方退回原始的选中标记，而不是让列表一项都不高亮。
     */
    public static Format uniqueActiveFormat(Tracks tracks, int type, Format active) {
        if (tracks == null || tracks.isEmpty() || active == null) return null;
        List<Format> selected = selectedFormats(tracks, type);
        if (selected.size() < 2) return null;
        for (Format format : selected) if (sameRendition(format, active)) return format;
        // 严格匹配在真机上经常落空：渲染器报告的格式来自分片，码率可能与清单的 BANDWIDTH
        // 不一致，编码尺寸也可能带裁剪余量（如 1088 对 1080）。落空就退回原始标记会让整列
        // 轨道一起高亮，所以这里再按相似度打分，取唯一最高分的那一条；分数太低或并列
        // （同规格不同编码且编码信息缺失）时仍返回 null，不乱点。
        Format best = null;
        int bestScore = 0;
        int secondScore = 0;
        for (Format format : selected) {
            int score = renditionScore(format, active);
            if (score > bestScore) {
                secondScore = bestScore;
                bestScore = score;
                best = format;
            } else if (score > secondScore) {
                secondScore = score;
            }
        }
        return bestScore >= 4 && bestScore > secondScore ? best : null;
    }

    static int renditionScore(Format candidate, Format active) {
        if (candidate == null || active == null) return 0;
        int score = 0;
        if (candidate.width > 0 && active.width > 0 && candidate.height > 0 && active.height > 0) {
            if (candidate.width == active.width && candidate.height == active.height) score += 4;
            else if (candidate.height == active.height) score += 3;
            else if (Math.abs(candidate.height - active.height) <= 16 && Math.abs(candidate.width - active.width) <= 16) score += 3;
            else if (candidate.width == active.width) score += 2;
            else score -= 4;
        }
        Boolean codec = codecMatch(candidate, active);
        if (codec != null) score += codec ? 2 : -4;
        // 音轨没有宽高，靠采样率/声道/语言区分。
        if (candidate.sampleRate > 0 && active.sampleRate > 0) score += candidate.sampleRate == active.sampleRate ? 2 : -2;
        if (candidate.channelCount > 0 && active.channelCount > 0) score += candidate.channelCount == active.channelCount ? 2 : -2;
        if (candidate.language != null && active.language != null) score += candidate.language.equals(active.language) ? 1 : -1;
        int candidateBitrate = getBitrate(candidate);
        int activeBitrate = getBitrate(active);
        if (candidateBitrate > 0 && activeBitrate > 0) {
            double ratio = (double) Math.max(candidateBitrate, activeBitrate) / Math.min(candidateBitrate, activeBitrate);
            if (ratio <= 1.1) score += 2;
            else if (ratio <= 1.35) score += 1;
            else if (ratio > 2.0) score -= 1;
        }
        return score;
    }

    static List<Format> selectedFormats(Tracks tracks, int type) {
        List<Format> selected = new ArrayList<>();
        if (tracks == null) return selected;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i)) selected.add(group.getTrackFormat(i));
            }
        }
        return selected;
    }

    static boolean sameRendition(Format candidate, Format active) {
        if (candidate == null || active == null) return false;
        if (candidate.equals(active)) return true;
        if (candidate.id != null && candidate.id.equals(active.id)) return true;
        if (candidate.width != active.width || candidate.height != active.height) return false;
        int candidateBitrate = getBitrate(candidate);
        int activeBitrate = getBitrate(active);
        boolean bitrateComparable = candidateBitrate > 0 && activeBitrate > 0;
        if (bitrateComparable && candidateBitrate != activeBitrate) return false;
        // 同一分辨率可能同时提供 H.264 和 HEVC 两条轨道，编码能比就必须一致。
        Boolean codecMatch = codecMatch(candidate, active);
        if (codecMatch != null) return codecMatch;
        // 编码无从比较时只能靠码率区分；两边码率都未知就判定不匹配，
        // 让调用方退回播放器的选中标记，而不是高亮到错的一条。
        return bitrateComparable;
    }

    /** 返回编码是否一致，两边信息不足以比较时返回 null。 */
    private static Boolean codecMatch(Format candidate, Format active) {
        if (candidate.sampleMimeType != null && active.sampleMimeType != null) {
            return candidate.sampleMimeType.equals(active.sampleMimeType);
        }
        if (candidate.codecs != null && active.codecs != null) {
            return candidate.codecs.equals(active.codecs);
        }
        return null;
    }

    private static int getBitrate(Format format) {
        return Math.max(format.averageBitrate, format.peakBitrate);
    }

    public static void reset(Player player) {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
    }

    /**
     * 只重置一种轨道的选轨状态。
     *
     * <p>挂外挂字幕时只需要清掉旧字幕轨的 override / 禁用状态；若连视频、音频的
     * 手动锁定一起 clearOverrides，自适应多 variant 会在重启后失去用户选定的画质，
     * 回到 ABR 重新估算（通常先落到最低档）。
     */
    public static void reset(Player player, int type) {
        player.setTrackSelectionParameters(resetParameters(player.getTrackSelectionParameters(), type));
    }

    static TrackSelectionParameters resetParameters(TrackSelectionParameters parameters, int type) {
        return parameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type, false).build();
    }

    public static void enable(Player player, int type) {
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, false).build());
    }

    private static TrackInfo find(Player player, Track track) {
        Tracks currentTracks = player.getCurrentTracks();
        if (track.getPlayerId() != null) {
            // format.id 在多 variant / 多组之间并不保证唯一（HLS 音视频共用 variant id，
            // 冗余组也会重复）。只按 id 取第一个命中会把手动选择落到第一条（通常是
            // 最低档）；先要求 id 与格式描述同时命中，id 唯一时才只凭 id。
            TrackInfo onlyIdMatch = null;
            int idMatches = 0;
            for (Tracks.Group group : currentTracks.getGroups()) {
                if (group.getType() != track.getType()) continue;
                for (int i = 0; i < group.length; i++) {
                    Format format = group.getTrackFormat(i);
                    if (!track.getPlayerId().equals(format.id)) continue;
                    idMatches++;
                    onlyIdMatch = new TrackInfo(group, i);
                    if (track.getFormat() != null
                            && track.getFormat().equals(PlayerHelper.describeFormat(format))) {
                        return onlyIdMatch;
                    }
                }
            }
            if (idMatches == 1) return onlyIdMatch;
        }
        if (track.getFormat() == null) return null;
        for (Tracks.Group trackGroup : currentTracks.getGroups()) {
            if (trackGroup.getType() != track.getType()) continue;
            for (int i = 0; i < trackGroup.length; i++) {
                Format format = trackGroup.getTrackFormat(i);
                if (track.getFormat().equals(PlayerHelper.describeFormat(format))) {
                    return new TrackInfo(trackGroup, i);
                }
            }
        }
        return null;
    }

    /**
     * 手动选定的轨道当前是否真的以 override 形式生效。
     *
     * <p>挂字幕重启后轨道组会重建，旧 override 以旧 TrackGroup 为键会失效
     * （DefaultTrackSelector 按组相等匹配），播放器随即回到 ABR 并落到最低档；
     * 此时需要按当前轨道组重新下发。找不到目标轨道时返回 true，避免无意义重试。
     */
    public static boolean hasSelectionInEffect(Player player, Track track) {
        if (player == null || track == null || track.isDisabled() || !track.isSelected()) return true;
        TrackInfo info = find(player, track);
        if (info == null) return true;
        TrackSelectionOverride override = player.getTrackSelectionParameters().overrides
                .get(info.trackGroup.getMediaTrackGroup());
        return override != null && override.trackIndices.contains(info.trackIndex);
    }

    /** 是否存在任意手动视频 override（哪怕键是重建前的旧轨道组）。 */
    public static boolean hasManualVideoOverride(TrackSelectionParameters parameters) {
        if (parameters == null) return false;
        for (TrackSelectionOverride override : parameters.overrides.values()) {
            if (override.getType() == C.TRACK_TYPE_VIDEO && !override.trackIndices.isEmpty()) return true;
        }
        return false;
    }

    /**
     * 手动选画质时清掉自动约束留下的视频上限。
     *
     * <p>挂字幕重启期间的重缓冲/掉帧会让自动约束控制器把 maxVideoSize /
     * maxVideoBitrate / viewport 压到低档；这些上限不清掉，override 一旦失效
     * ABR 就被封顶在最低档，用户怎么选都上不去。手动选择优先于自动约束。
     */
    static TrackSelectionParameters.Builder clearVideoConstraints(
            TrackSelectionParameters.Builder builder) {
        return builder
                .setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE)
                .setMaxVideoBitrate(Integer.MAX_VALUE)
                .setMaxVideoFrameRate(Integer.MAX_VALUE)
                .clearViewportSizeConstraints()
                .setForceLowestBitrate(false);
    }

    /** Resolves a current runtime id first, falling back to a persisted format preference. */
    public static TrackSelectionOverride findOverride(Player player, Track track) {
        TrackInfo info = find(player, track);
        return info == null ? null : new TrackSelectionOverride(info.trackGroup.getMediaTrackGroup(), info.trackIndex);
    }

    public static void setTrackSelection(Player player, List<Track> tracks) {
        Map<Integer, TrackGroup> mediaGroupMapByType = new HashMap<>();
        Map<Integer, Integer> selectedIndexMapByType = new HashMap<>();
        for (Track track : tracks) {
            if (track.isDisabled()) {
                mediaGroupMapByType.put(track.getType(), null);
                continue;
            }
            TrackInfo info = find(player, track);
            if (info == null) continue;
            // 单档视频组下发 override 毫无意义，却会把 Adaptive 选择换成 Fixed，
            // HLS wrapper 判 dirty 后丢弃已缓冲分片整轮重下，起播白等一轮传输。
            if (info.trackGroup.getType() == C.TRACK_TYPE_VIDEO
                    && track.isSelected() && info.trackGroup.length == 1) continue;
            int type = info.trackGroup.getType();
            mediaGroupMapByType.put(type, info.trackGroup.getMediaTrackGroup());
            if (track.isSelected()) selectedIndexMapByType.put(type, info.trackIndex);
        }
        TrackSelectionParameters.Builder builder = player.getTrackSelectionParameters().buildUpon();
        if (selectedIndexMapByType.containsKey(C.TRACK_TYPE_VIDEO)) clearVideoConstraints(builder);
        if (builder instanceof DefaultTrackSelector.Parameters.Builder exoBuilder) {
            exoBuilder.setExceedRendererCapabilitiesIfNecessary(true);
            exoBuilder.setExceedVideoConstraintsIfNecessary(true);
            exoBuilder.setExceedAudioConstraintsIfNecessary(true);
        }
        mediaGroupMapByType.forEach((type, mediaGroup) -> {
            builder.setTrackTypeDisabled(type, mediaGroup == null);
            if (mediaGroup == null) return;
            Integer selectedIndex = selectedIndexMapByType.get(type);
            List<Integer> indices = selectedIndex != null ? List.of(selectedIndex) : List.of();
            builder.setOverrideForType(new TrackSelectionOverride(mediaGroup, indices));
        });
        player.setTrackSelectionParameters(builder.build());
    }

    private record TrackInfo(Tracks.Group trackGroup, int trackIndex) {
    }
}
