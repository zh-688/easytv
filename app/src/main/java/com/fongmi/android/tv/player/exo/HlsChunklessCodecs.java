package com.fongmi.android.tv.player.exo;

import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;

import com.github.catvod.utils.Prefers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 无 CODECS 清单的 chunkless 准备补救。
 *
 * <p>Media3 的 HLS chunkless preparation（不等首分片下载就发布轨道）要求 master
 * 清单的 variant 带 CODECS 属性，且硬解（fork 内 mediaItem.decode==1）。不少源站
 * master 不写 CODECS、或直接给 media playlist，准备就退回 chunkful：必须等首分片
 * extractor 把每个 sample queue 的 format 都发出来；PMT 声明了却迟迟没数据的流
 * （如声明 AAC 无音频）会把轨道发布拖到整段分片下完，起播多等数秒。
 *
 * <p>对策：首次播放成功后按清单 host 记住真实轨道的 codecs 串；之后同一 host 的
 * master 缺 CODECS 时注入记住的值，media playlist 则合成一层带 CODECS 的 master
 * 包装（variant 指回原地址加标记参数，标记在取流层剥掉不发给源站）。声明与真实
 * 编码不一致的风险由「只用同 host 实测值 + 出错即忘 + 30 天过期」控制；首次播放
 * 仍走原路径，只多一次学习。
 */
public final class HlsChunklessCodecs {

    static final String MARKER_PARAM = "__ziying_chunkless";
    private static final String PREF_KEY = "hls_chunkless_codecs_v1";
    private static final long TTL_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAX_ENTRIES = 64;
    private static final String[] VIDEO_CODEC_PREFIXES =
            {"avc1", "avc3", "hev1", "hvc1", "vp08", "vp09", "av01", "dvh1", "dvhe", "mp4v"};

    private HlsChunklessCodecs() {
    }

    record Result(String manifest, String note, boolean injected) {
    }

    /**
     * 对一份已清洗的清单做 chunkless 变换。rememberedCodecs 为空时只分类不改内容，
     * note 供起播 OSD 显示清单类型与注入状态。
     */
    static Result transform(String url, String manifest, @Nullable String rememberedCodecs) {
        if (manifest == null || !manifest.contains("#EXTM3U")) {
            return new Result(manifest, "清单:未知", false);
        }
        if (hasMarker(url)) {
            return new Result(manifest, "清单:media(包装内层)", false);
        }
        if (manifest.contains("#EXT-X-STREAM-INF")) {
            return transformMaster(manifest, rememberedCodecs);
        }
        if (manifest.contains("#EXTINF")) {
            return transformMedia(url, manifest, rememberedCodecs);
        }
        return new Result(manifest, "清单:未知", false);
    }

    private static Result transformMaster(String manifest, @Nullable String rememberedCodecs) {
        String[] lines = manifest.split("\n", -1);
        boolean anyVariant = false;
        boolean anyMissingCodecs = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("#EXT-X-STREAM-INF")) continue;
            anyVariant = true;
            if (!trimmed.toUpperCase(Locale.ROOT).contains("CODECS=")) anyMissingCodecs = true;
        }
        if (!anyVariant) return new Result(manifest, "清单:master(无variant)", false);
        if (!anyMissingCodecs) return new Result(manifest, "清单:master有CODECS", false);
        if (rememberedCodecs == null || rememberedCodecs.isEmpty()) {
            return new Result(manifest, "清单:master无CODECS未记忆", false);
        }
        StringBuilder output = new StringBuilder(manifest.length() + 64);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("#EXT-X-STREAM-INF")
                    && !trimmed.toUpperCase(Locale.ROOT).contains("CODECS=")) {
                line = line + ",CODECS=\"" + rememberedCodecs + "\"";
            }
            output.append(line);
            if (i < lines.length - 1) output.append('\n');
        }
        return new Result(output.toString(), "清单:master无CODECS已注入", true);
    }

    private static Result transformMedia(String url, String manifest, @Nullable String rememberedCodecs) {
        boolean vod = manifest.contains("#EXT-X-ENDLIST");
        if (!vod) return new Result(manifest, "清单:media直播", false);
        if (rememberedCodecs == null || rememberedCodecs.isEmpty()) {
            return new Result(manifest, "清单:media未记忆", false);
        }
        // 合成 master：variant 指回原 media 地址加标记参数。取流层见到标记会剥掉
        // 再请求源站（签名 URL 不受影响），且不再二次包装。BANDWIDTH 为名义值，
        // 单 variant 不参与 ABR 选择，真实码率以分片 format 为准。
        String variantUrl = url + (url.contains("?") ? "&" : "?") + MARKER_PARAM + "=1";
        String master = "#EXTM3U\n"
                + "#EXT-X-VERSION:3\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=1000000,CODECS=\"" + rememberedCodecs + "\"\n"
                + variantUrl + "\n";
        return new Result(master, "清单:media已包装", true);
    }

    static boolean hasMarker(String url) {
        return url != null && url.contains(MARKER_PARAM + "=");
    }

    /** 剥掉包装标记参数，得到发给源站的原地址；无标记时原样返回。 */
    static String stripMarker(String url) {
        if (!hasMarker(url)) return url;
        int query = url.indexOf('?');
        if (query < 0) return url;
        String base = url.substring(0, query);
        String rest = url.substring(query + 1);
        int fragment = rest.indexOf('#');
        String fragmentPart = fragment >= 0 ? rest.substring(fragment) : "";
        if (fragment >= 0) rest = rest.substring(0, fragment);
        List<String> kept = new ArrayList<>();
        for (String pair : rest.split("&", -1)) {
            if (!pair.startsWith(MARKER_PARAM + "=")) kept.add(pair);
        }
        if (kept.isEmpty()) return base + fragmentPart;
        return base + "?" + String.join("&", kept) + fragmentPart;
    }

    @Nullable
    public static String hostOf(@Nullable String url) {
        if (url == null || url.isEmpty()) return null;
        try {
            String host = Uri.parse(url).getHost();
            return host == null || host.isEmpty() ? null : host.toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    static String rememberedCodecs(@Nullable String host) {
        if (host == null) return null;
        Entry entry = load().get(host);
        if (entry == null) return null;
        if (System.currentTimeMillis() - entry.learnedAtMs > TTL_MS) {
            forget(host);
            return null;
        }
        return entry.codecs;
    }

    /** 轨道发布后学习真实 codecs；只记含视频编码的串，音频-only 不注入。 */
    public static void learnFromTracks(@Nullable String url, @Nullable Tracks tracks) {
        String host = hostOf(url);
        if (host == null || tracks == null) return;
        String videoCodecs = null;
        String audioCodecs = null;
        int audioGroupCount = 0;
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() == C.TRACK_TYPE_AUDIO && group.length > 0) audioGroupCount++;
            for (int i = 0; i < group.length; i++) {
                Format format = group.getTrackFormat(i);
                if (format.codecs == null || format.codecs.isEmpty()) continue;
                if (group.getType() == C.TRACK_TYPE_VIDEO && videoCodecs == null) {
                    videoCodecs = format.codecs;
                } else if (group.getType() == C.TRACK_TYPE_AUDIO && audioCodecs == null) {
                    audioCodecs = format.codecs;
                }
            }
        }
        // 多音轨源不学习：注入/门控会丢弃备用音轨，宁可保持原起播路径。
        if (videoCodecs == null || audioGroupCount > 1) return;
        String combined = videoCodecs.contains(",") || audioCodecs == null
                ? videoCodecs : videoCodecs + "," + audioCodecs;
        if (!isValidCodecs(combined)) return;
        Map<String, Entry> entries = load();
        Entry previous = entries.get(host);
        if (previous != null && previous.codecs.equals(combined)) return;
        entries.put(host, new Entry(combined, System.currentTimeMillis()));
        save(entries);
    }

    public static void forget(@Nullable String host) {
        if (host == null) return;
        Map<String, Entry> entries = load();
        if (entries.remove(host) != null) save(entries);
    }

    static boolean hasVideoCodec(@Nullable String codecs) {
        if (codecs == null) return false;
        for (String part : codecs.split(",", -1)) {
            String value = part.trim().toLowerCase(Locale.ROOT);
            for (String prefix : VIDEO_CODEC_PREFIXES) {
                if (value.startsWith(prefix)) return true;
            }
        }
        return false;
    }

    static boolean hasAudioCodec(@Nullable String codecs) {
        if (codecs == null) return false;
        for (String part : codecs.split(",", -1)) {
            String value = part.trim().toLowerCase(Locale.ROOT);
            if (value.startsWith("mp4a") || value.startsWith("ac-3") || value.startsWith("ec-3")
                    || value.startsWith("ac-4") || value.startsWith("dts") || value.startsWith("opus")
                    || value.startsWith("flac") || value.startsWith("mp3") || value.startsWith("alac")) {
                return true;
            }
        }
        return false;
    }

    static boolean isValidCodecs(String codecs) {
        if (codecs == null || codecs.isEmpty() || codecs.length() > 128) return false;
        boolean hasVideo = false;
        for (String part : codecs.split(",", -1)) {
            String value = part.trim().toLowerCase(Locale.ROOT);
            if (!value.matches("[a-z0-9][a-z0-9._-]*")) return false;
            for (String prefix : VIDEO_CODEC_PREFIXES) {
                if (value.startsWith(prefix)) hasVideo = true;
            }
        }
        return hasVideo;
    }

    private record Entry(String codecs, long learnedAtMs) {
    }

    private static Map<String, Entry> load() {
        Map<String, Entry> entries = new LinkedHashMap<>();
        String raw = Prefers.getString(PREF_KEY, "");
        if (raw == null || raw.isEmpty()) return entries;
        long now = System.currentTimeMillis();
        for (String line : raw.split("\n", -1)) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 3) continue;
            try {
                long learnedAt = Long.parseLong(parts[2]);
                if (now - learnedAt <= TTL_MS && isValidCodecs(parts[1])) {
                    entries.put(parts[0], new Entry(parts[1], learnedAt));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return entries;
    }

    private static void save(Map<String, Entry> entries) {
        List<Map.Entry<String, Entry>> sorted = new ArrayList<>(entries.entrySet());
        sorted.sort((a, b) -> Long.compare(b.getValue().learnedAtMs, a.getValue().learnedAtMs));
        StringBuilder output = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, Entry> entry : sorted) {
            if (count++ >= MAX_ENTRIES) break;
            if (output.length() > 0) output.append('\n');
            output.append(entry.getKey()).append('\t')
                    .append(entry.getValue().codecs).append('\t')
                    .append(entry.getValue().learnedAtMs);
        }
        Prefers.put(PREF_KEY, output.toString());
    }
}
