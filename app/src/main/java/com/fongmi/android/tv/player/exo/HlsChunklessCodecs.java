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
 * 仍走原路径，只多一次学习。学习同时记 spec host 与清单 host（解析/代理地址与
 * CDN 清单 host 常不一致），多音轨标记保留、门控不丢备用音轨。
 */
public final class HlsChunklessCodecs {

    static final String MARKER_PARAM = "__ziying_chunkless";
    private static final String PREF_KEY = "hls_chunkless_codecs_v1";
    // v2：v1 负记忆在门控恒关/键不一致的旧轮次被毒化（实测 media未记忆+学习已记
    // 反复共存、默认包装永不触发），整表丢弃重来；新负记忆只由真注入后出错写入。
    // v5：v4 负记忆被「master 下层 media 被误包装」毒化（包装后解析 malformed
    // 触发 forgetLearned），整表丢弃；误包装已由 variant 路径记录修复。
    private static final String DISABLED_PREF_KEY = "hls_chunkless_generic_disabled_v5";
    private static final long DISABLED_TTL_MS = 7L * 24 * 60 * 60 * 1000;
    // 首播无记忆时的默认声明：国内 CMS HLS 绝大多数是 H264+AAC。声明只影响
    // chunkless 轨道发布与选轨初判，样本真实 format 到达后渲染器按真实编码
    // 工作；声明不符导致轨道发布前出错时记负记忆（7 天），该 host 回原路径。
    static final String DEFAULT_CODECS = "avc1.640028,mp4a.40.2";
    private static final long TTL_MS = 30L * 24 * 60 * 60 * 1000;
    private static final int MAX_ENTRIES = 64;
    private static final String[] VIDEO_CODEC_PREFIXES =
            {"avc1", "avc3", "hev1", "hvc1", "vp08", "vp09", "av01", "dvh1", "dvhe", "mp4v"};

    // 最近一次清单请求的 host（取流层写入）。学习键必须与注入查找键一致：
    // spec 地址可能是解析/代理 host、清单经重定向落在 CDN host，只记 spec host
    // 会导致下次按清单 host 查不到记忆。学习时两个 host 都记。
    private static volatile String lastManifestHost;
    private static volatile long lastManifestHostAtMs;
    // 本次 attempt 见过的所有清单 host（master/variant/rendition/重定向 CDN）：
    // 单值 lastManifestHost 会被后到清单覆盖，学习写错键导致查找恒 miss。
    private static final Map<String, Long> attemptManifestHosts = new LinkedHashMap<>();
    // 本次 attempt 真正注入/包装过的 host：遗忘只对注入过的生效，网络类
    // 轨道前错误不再毒化负记忆。带时间戳过期：旧 attempt 的注入标记若永不过期，
    // 之后无关播放的声明类错误会误毒化该 host（与 attempt host 的 180 秒窗口对齐）。
    private static final Map<String, Long> injectedHosts = new LinkedHashMap<>();
    private static final long INJECTED_TTL_MS = 180_000;
    // prefs 读-改-写锁：学习/遗忘/负记忆在不同线程（轨道回调、取流、错误回调）
    // 并发时整表覆盖会互相丢更新，串行化所有 RMW 序列（锁可重入，嵌套调用安全）。
    private static final Object PREFS_LOCK = new Object();
    // master 声明过的 variant/rendition 清单键（host+路径，去 query；只记路径会让
    // 另一 host 的同路径直达 media 被误判下层而免包装）。这些 media 清单是
    // master 的下层，播放器按 media playlist 解析；再合成包装成 master 会让
    // 解析器报 MALFORMED（实测 AV01/Beeg：master有CODECS 后 media 被包装
    // 280KB->482B，随后解析失败/分片卡死）。包装只适用于直达的 media 清单。
    private static final Map<String, Long> variantPlaylistPaths = new LinkedHashMap<>();
    private static final long VARIANT_PATH_TTL_MS = 30L * 60 * 1000;
    // variant 经重定向后路径可能与 master 声明不一致，路径记录对不上；master
    // 出现后的短窗口内 media 一律视为下层不包装，兜住首个 variant 加载。
    private static volatile long lastMasterAtMs;
    private static final long MASTER_WINDOW_MS = 15_000;

    private HlsChunklessCodecs() {
    }

    public static void recordManifestHost(@Nullable String host) {
        if (host == null || host.isEmpty()) return;
        lastManifestHost = host;
        lastManifestHostAtMs = System.currentTimeMillis();
        synchronized (attemptManifestHosts) {
            attemptManifestHosts.put(host, lastManifestHostAtMs);
            attemptManifestHosts.entrySet().removeIf(
                    e -> lastManifestHostAtMs - e.getValue() > 180_000);
        }
    }

    public static void markInjected(@Nullable String host) {
        if (host == null || host.isEmpty()) return;
        long now = System.currentTimeMillis();
        synchronized (injectedHosts) {
            injectedHosts.entrySet().removeIf(e -> now - e.getValue() > INJECTED_TTL_MS);
            injectedHosts.remove(host);
            injectedHosts.put(host, now);
            while (injectedHosts.size() > MAX_ENTRIES) {
                injectedHosts.remove(injectedHosts.keySet().iterator().next());
            }
        }
    }

    private static java.util.Set<String> attemptHosts(@Nullable String specHost) {
        java.util.Set<String> hosts = new java.util.HashSet<>();
        if (specHost != null) hosts.add(specHost);
        long now = System.currentTimeMillis();
        synchronized (attemptManifestHosts) {
            attemptManifestHosts.forEach((host, at) -> {
                if (now - at <= 180_000) hosts.add(host);
            });
        }
        String recent = recentManifestHost();
        if (recent != null) hosts.add(recent);
        return hosts;
    }

    @Nullable
    private static String recentManifestHost() {
        String host = lastManifestHost;
        if (host == null) return null;
        return System.currentTimeMillis() - lastManifestHostAtMs <= 180_000 ? host : null;
    }

    record Result(String manifest, String note, boolean injected) {
    }

    /**
     * 对一份已清洗的清单做 chunkless 变换。rememberedCodecs 为空时只分类不改内容，
     * note 供起播 OSD 显示清单类型与注入状态。
     */
    static Result transform(String url, String manifest, @Nullable String rememberedCodecs) {
        return transform(url, manifest, rememberedCodecs, false);
    }

    static Result transform(String url, String manifest, @Nullable String rememberedCodecs,
                            boolean genericAllowed) {
        if (manifest == null || !manifest.contains("#EXTM3U")) {
            return new Result(manifest, "清单:未知", false);
        }
        if (hasMarker(url)) {
            return new Result(manifest, "清单:media(包装内层)", false);
        }
        if (manifest.contains("#EXT-X-STREAM-INF")) {
            return transformMaster(url, manifest, rememberedCodecs, genericAllowed);
        }
        if (manifest.contains("#EXTINF")) {
            return transformMedia(url, manifest, rememberedCodecs, genericAllowed);
        }
        return new Result(manifest, "清单:未知", false);
    }

    private static Result transformMaster(String url, String manifest,
                                          @Nullable String rememberedCodecs,
                                          boolean genericAllowed) {
        lastMasterAtMs = System.currentTimeMillis();
        recordVariantPaths(url, manifest);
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
        boolean generic = rememberedCodecs == null || rememberedCodecs.isEmpty();
        if (generic && !genericAllowed) {
            return new Result(manifest, "清单:master无CODECS未记忆", false);
        }
        String codecs = generic ? DEFAULT_CODECS : rememberedCodecs;
        StringBuilder output = new StringBuilder(manifest.length() + 64);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("#EXT-X-STREAM-INF")
                    && !trimmed.toUpperCase(Locale.ROOT).contains("CODECS=")) {
                // CRLF 清单的行尾带 \r，直接拼接会把 CODECS 拼到 \r 之后，
                // 解析器读不到该属性；剥掉行尾空白/\r 再拼（其余行保持原样）。
                line = stripLineEnding(line) + ",CODECS=\"" + codecs + "\"";
            }
            output.append(line);
            if (i < lines.length - 1) output.append('\n');
        }
        return new Result(output.toString(),
                generic ? "清单:master无CODECS已注入(默认)" : "清单:master无CODECS已注入", true);
    }

    private static Result transformMedia(String url, String manifest,
                                         @Nullable String rememberedCodecs, boolean genericAllowed) {
        boolean vod = manifest.contains("#EXT-X-ENDLIST");
        if (!vod) return new Result(manifest, "清单:media直播", false);
        // master 的下层 variant/rendition 清单不包装：chunkless 已由 master 的
        // CODECS（原有或注入）满足，包装成 master 会被 media 解析器拒绝。
        if (isVariantPlaylist(url)
                || System.currentTimeMillis() - lastMasterAtMs <= MASTER_WINDOW_MS) {
            return new Result(manifest, "清单:media(master下层)", false);
        }
        boolean generic = rememberedCodecs == null || rememberedCodecs.isEmpty();
        if (generic && !genericAllowed) {
            return new Result(manifest, "清单:media未记忆", false);
        }
        String codecs = generic ? DEFAULT_CODECS : rememberedCodecs;
        // 合成 master：variant 指回原 media 地址加标记参数。取流层见到标记会剥掉
        // 再请求源站（签名 URL 不受影响），且不再二次包装。BANDWIDTH 为名义值，
        // 单 variant 不参与 ABR 选择，真实码率以分片 format 为准。
        String variantUrl = url + (url.contains("?") ? "&" : "?") + MARKER_PARAM + "=1";
        String master = "#EXTM3U\n"
                + "#EXT-X-VERSION:3\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=1000000,CODECS=\"" + codecs + "\"\n"
                + variantUrl + "\n";
        return new Result(master, generic ? "清单:media已包装(默认)" : "清单:media已包装", true);
    }

    private static String stripLineEnding(String line) {
        int end = line.length();
        while (end > 0) {
            char c = line.charAt(end - 1);
            if (c != '\r' && c != ' ' && c != '\t') break;
            end--;
        }
        return line.substring(0, end);
    }

    /** 记录 master 声明的 variant 与 rendition 清单键，供下层 media 免包装判定。 */
    private static void recordVariantPaths(String masterUrl, String manifest) {
        long now = System.currentTimeMillis();
        synchronized (variantPlaylistPaths) {
            variantPlaylistPaths.entrySet().removeIf(
                    e -> now - e.getValue() > VARIANT_PATH_TTL_MS);
            boolean expectVariantUri = false;
            for (String line : manifest.split("\n", -1)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("#EXT-X-STREAM-INF")) {
                    expectVariantUri = true;
                    continue;
                }
                if (trimmed.startsWith("#EXT-X-MEDIA:")
                        || trimmed.startsWith("#EXT-X-I-FRAME-STREAM-INF")) {
                    // rendition 与 I-frame 清单的 URI 在属性里；I-frame media
                    // 同样是 master 下层，漏记会被合成包装成 master 而解析失败。
                    String uri = attributeValue(trimmed, "URI");
                    if (uri != null) {
                        String key = resolveVariantKey(masterUrl, uri);
                        if (key != null) variantPlaylistPaths.put(key, now);
                    }
                    continue;
                }
                if (expectVariantUri && !trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    String key = resolveVariantKey(masterUrl, trimmed);
                    if (key != null) variantPlaylistPaths.put(key, now);
                    expectVariantUri = false;
                }
            }
            while (variantPlaylistPaths.size() > 256) {
                String eldest = variantPlaylistPaths.keySet().iterator().next();
                variantPlaylistPaths.remove(eldest);
            }
        }
    }

    static boolean isVariantPlaylist(String url) {
        String key = variantKey(hostOf(url), pathOf(url));
        if (key == null) return false;
        long now = System.currentTimeMillis();
        synchronized (variantPlaylistPaths) {
            Long at = variantPlaylistPaths.get(key);
            if (at != null && now - at > VARIANT_PATH_TTL_MS) {
                variantPlaylistPaths.remove(key);
                return false;
            }
            return at != null;
        }
    }

    @Nullable
    private static String variantKey(@Nullable String host, @Nullable String path) {
        if (path == null) return null;
        return (host == null ? "" : host) + "\n" + path;
    }

    @Nullable
    private static String attributeValue(String line, String name) {
        String needle = name + "=\"";
        int from = 0;
        while (true) {
            int start = line.indexOf(needle, from);
            if (start < 0) return null;
            // 属性名须以 ':' 或 ',' 分隔，避免命中其他以 URI 结尾的属性名。
            if (start > 0 && (line.charAt(start - 1) == ':' || line.charAt(start - 1) == ',')) {
                start += needle.length();
                int end = line.indexOf('"', start);
                return end < 0 ? null : line.substring(start, end);
            }
            from = start + 1;
        }
    }

    /** 把 variant URI（绝对/相对）解析成 host+路径键（去 query/fragment）。 */
    @Nullable
    private static String resolveVariantKey(String baseUrl, String uri) {
        if (uri == null || uri.isEmpty()) return null;
        String clean = stripQueryAndFragment(uri.trim());
        if (clean.contains("://")) return variantKey(hostOf(clean), pathOf(clean));
        if (clean.startsWith("//")) {
            String absolute = "https:" + clean;
            return variantKey(hostOf(absolute), pathOf(absolute));
        }
        String basePath = pathOf(baseUrl);
        if (basePath == null) return null;
        String path;
        if (clean.startsWith("/")) {
            path = normalizePath(clean);
        } else {
            int slash = basePath.lastIndexOf('/');
            String dir = slash >= 0 ? basePath.substring(0, slash + 1) : "/";
            path = normalizePath(dir + clean);
        }
        // 相对/根相对 URI 继承 master 的 host。
        return variantKey(hostOf(baseUrl), path);
    }

    @Nullable
    private static String pathOf(@Nullable String url) {
        if (url == null || url.isEmpty()) return null;
        String clean = stripQueryAndFragment(url);
        int scheme = clean.indexOf("://");
        if (scheme >= 0) {
            int slash = clean.indexOf('/', scheme + 3);
            return slash >= 0 ? clean.substring(slash) : "/";
        }
        return clean.startsWith("/") ? clean : "/" + clean;
    }

    private static String stripQueryAndFragment(String url) {
        int end = url.length();
        int query = url.indexOf('?');
        if (query >= 0) end = Math.min(end, query);
        int fragment = url.indexOf('#');
        if (fragment >= 0) end = Math.min(end, fragment);
        return url.substring(0, end);
    }

    private static String normalizePath(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
            } else {
                parts.add(part);
            }
        }
        return "/" + String.join("/", parts);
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
            if (host != null && !host.isEmpty()) return host.toLowerCase(Locale.ROOT);
        } catch (RuntimeException ignored) {
        }
        return hostOfManually(url);
    }

    /** Uri 解析不到 host 时的手工兜底（去 userinfo/端口，IPv6 保留括号内地址）。 */
    @Nullable
    private static String hostOfManually(String url) {
        int scheme = url.indexOf("://");
        int start = scheme >= 0 ? scheme + 3 : (url.startsWith("//") ? 2 : -1);
        if (start < 0) return null;
        int end = url.length();
        for (int i = start; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        String authority = url.substring(start, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) authority = authority.substring(at + 1);
        String host;
        if (authority.startsWith("[")) {
            int close = authority.indexOf(']');
            if (close < 0) return null;
            host = authority.substring(1, close);
        } else {
            int colon = authority.indexOf(':');
            host = colon >= 0 ? authority.substring(0, colon) : authority;
        }
        return host.isEmpty() ? null : host.toLowerCase(Locale.ROOT);
    }

    @Nullable
    static String rememberedCodecs(@Nullable String host) {
        if (host == null) return null;
        synchronized (PREFS_LOCK) {
            Entry entry = load().get(host);
            if (entry == null) return null;
            if (System.currentTimeMillis() - entry.learnedAtMs > TTL_MS) {
                forget(host);
                return null;
            }
            return entry.codecs;
        }
    }

    static boolean rememberedMultiAudio(@Nullable String host) {
        if (host == null) return false;
        Entry entry = load().get(host);
        return entry != null && entry.multiAudio;
    }

    /**
     * 轨道发布后学习真实 codecs；只记含视频编码的串，音频-only 不注入。
     * 返回学习结果注记供起播 OSD 显示，未学到的原因必须可见。
     * 多音轨也学习（注入仍可走 chunkless），但标记 multiAudio，
     * 门控 extractor 据此保留额外音轨、不丢备用音轨。
     */
    public static String learnFromTracks(@Nullable String url, @Nullable Tracks tracks) {
        String specHost = hostOf(url);
        String manifestHost = recentManifestHost();
        if ((specHost == null && manifestHost == null) || tracks == null) {
            return "学习:无host未记";
        }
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
        if (videoCodecs == null) return "学习:无视频编码未记";
        String combined = videoCodecs.contains(",") || audioCodecs == null
                ? videoCodecs : videoCodecs + "," + audioCodecs;
        if (!isValidCodecs(combined)) return "学习:编码无效未记";
        boolean multiAudio = audioGroupCount > 1;
        long now = System.currentTimeMillis();
        synchronized (PREFS_LOCK) {
            Map<String, Entry> entries = load();
            for (String host : attemptHosts(specHost)) {
                entries.put(host, new Entry(combined, now, multiAudio));
                clearGenericDisabled(host);
                // 学习成功说明本次注入无误，清注入标记，避免之后无关出错误毒化。
                synchronized (injectedHosts) {
                    injectedHosts.remove(host);
                }
            }
            save(entries);
        }
        return multiAudio ? "学习:多音轨已记" : "学习:已记";
    }

    /**
     * 轨道发布前出错时忘掉 spec 与清单两个 host 的记忆，并记负记忆：
     * 默认 CODECS 注入可能与真实编码不符，该 host 7 天内不再默认注入，
     * 回原 chunkful 路径，避免每次首播重复出错。
     */
    public static void forgetLearned(@Nullable String url, int errorCode) {
        // 只对声明可归因的错误毒化：解码器初始化/格式不支持/容器与清单解析类。
        // IO/HTTP/超时等网络错误与 CODECS 声明无关，此前一律毒化全部 attempt
        // host 并删 learned，造成 media未记忆+学习已记反复共存、默认包装永不触发。
        if (!isDeclarationError(errorCode)) return;
        String specHost = hostOf(url);
        java.util.Set<String> hosts = attemptHosts(specHost);
        java.util.Set<String> injected = new java.util.HashSet<>();
        long now = System.currentTimeMillis();
        synchronized (injectedHosts) {
            injectedHosts.entrySet().removeIf(e -> now - e.getValue() > INJECTED_TTL_MS);
            for (String host : hosts) if (injectedHosts.containsKey(host)) injected.add(host);
            injectedHosts.keySet().removeAll(hosts);
        }
        // 只毒化本次实际注入的 host，不波及 180 秒内其他源的 host。
        synchronized (PREFS_LOCK) {
            for (String host : injected) {
                forget(host);
                markGenericDisabled(host);
            }
        }
    }

    private static boolean isDeclarationError(int errorCode) {
        return errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED;
    }

    static boolean isGenericDisabled(@Nullable String host) {
        if (host == null) return true;
        String raw = Prefers.getString(DISABLED_PREF_KEY, "");
        if (raw == null || raw.isEmpty()) return false;
        long now = System.currentTimeMillis();
        for (String line : raw.split("\n", -1)) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 2 || !parts[0].equals(host)) continue;
            try {
                return now - Long.parseLong(parts[1]) <= DISABLED_TTL_MS;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static void markGenericDisabled(@Nullable String host) {
        synchronized (PREFS_LOCK) {
            markGenericDisabledLocked(host);
        }
    }

    private static void markGenericDisabledLocked(@Nullable String host) {
        if (host == null) return;
        long now = System.currentTimeMillis();
        StringBuilder output = new StringBuilder();
        String raw = Prefers.getString(DISABLED_PREF_KEY, "");
        if (raw != null) {
            for (String line : raw.split("\n", -1)) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 2 || parts[0].equals(host)) continue;
                try {
                    if (now - Long.parseLong(parts[1]) > DISABLED_TTL_MS) continue;
                } catch (NumberFormatException ignored) {
                    continue;
                }
                if (output.length() > 0) output.append('\n');
                output.append(line);
            }
        }
        if (output.length() > 0) output.append('\n');
        output.append(host).append('\t').append(now);
        Prefers.put(DISABLED_PREF_KEY, output.toString());
    }

    private static void clearGenericDisabled(@Nullable String host) {
        synchronized (PREFS_LOCK) {
            clearGenericDisabledLocked(host);
        }
    }

    private static void clearGenericDisabledLocked(@Nullable String host) {
        if (host == null || !isGenericDisabled(host)) return;
        String raw = Prefers.getString(DISABLED_PREF_KEY, "");
        StringBuilder output = new StringBuilder();
        if (raw != null) {
            for (String line : raw.split("\n", -1)) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 2 || parts[0].equals(host)) continue;
                if (output.length() > 0) output.append('\n');
                output.append(line);
            }
        }
        Prefers.put(DISABLED_PREF_KEY, output.toString());
    }

    public static void forget(@Nullable String host) {
        if (host == null) return;
        synchronized (PREFS_LOCK) {
            Map<String, Entry> entries = load();
            if (entries.remove(host) != null) save(entries);
        }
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

    private record Entry(String codecs, long learnedAtMs, boolean multiAudio) {
    }

    private static Map<String, Entry> load() {
        Map<String, Entry> entries = new LinkedHashMap<>();
        String raw = Prefers.getString(PREF_KEY, "");
        if (raw == null || raw.isEmpty()) return entries;
        long now = System.currentTimeMillis();
        for (String line : raw.split("\n", -1)) {
            String[] parts = line.split("\t", -1);
            if (parts.length != 3 && parts.length != 4) continue;
            try {
                long learnedAt = Long.parseLong(parts[2]);
                if (now - learnedAt <= TTL_MS && isValidCodecs(parts[1])) {
                    boolean multiAudio = parts.length == 4 && "1".equals(parts[3]);
                    entries.put(parts[0], new Entry(parts[1], learnedAt, multiAudio));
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
                    .append(entry.getValue().learnedAtMs).append('\t')
                    .append(entry.getValue().multiAudio ? "1" : "0");
        }
        Prefers.put(PREF_KEY, output.toString());
    }
}
