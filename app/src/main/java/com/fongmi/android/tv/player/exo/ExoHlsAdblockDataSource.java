package com.fongmi.android.tv.player.exo;

import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.AdBlockStatsStore;
import com.fongmi.android.tv.utils.HlsAdblockNotice;
import com.fongmi.android.tv.utils.HlsAdblockPipeline;
import com.fongmi.android.tv.utils.HlsManifestCleaner;
import com.fongmi.android.tv.api.config.HlsRuleConfig;
import com.fongmi.android.tv.setting.SettingKeys;
import com.fongmi.android.tv.trace.StartupTiming;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.utils.Notify;
import com.github.catvod.crawler.SpiderDebug;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ExoHlsAdblockDataSource implements DataSource {

    private static final String TAG = "exo-hls-adblock";
    private static final long MAX_BUFFERED_MANIFEST_BYTES = 4L * 1024 * 1024;
    private final DataSource upstream;
    private byte[] manifest;
    private int position;
    // 伪装成 .m3u8 的分片探头缓冲：探明不是播放列表后先吐这段，再流式读上游，
    // 不整段 readAll——否则首分片要下完才出帧，起播多等整段传输时间。
    private byte[] prefix;
    private int prefixLength;
    private int prefixPosition;
    // 本次 open 的请求分类（响应头判定）：计时标记与分片字节只认非清单请求，
    // 避免无后缀清单被标成首分片、清单字节被标成首数据。
    private boolean manifestRequest;
    // 本次请求是 chunkless 合成 master 的内层 variant（标记已剥给源站）。
    private boolean hasChunklessMarker;
    // 合成包装时已整表下载的 media 清单内存缓存：内层 variant 请求直接命中，
    // 不再二次整表下载（大表 pacing 时二次下载等于起播时间翻倍）。访问序 LRU
    // 加条数/总字节双上限并过期清理：无上限时每播一个新源就常驻一份整表。
    private static final int WRAPPED_CACHE_MAX_ENTRIES = 16;
    private static final long WRAPPED_CACHE_MAX_BYTES = 8L * 1024 * 1024;
    private static final long WRAPPED_CACHE_TTL_MS = 120_000;
    private static final Map<String, CachedManifest> WRAPPED_MANIFEST_CACHE =
            new java.util.LinkedHashMap<>(16, 0.75f, true);
    private boolean servedFromCache;
    // 缓存命中时上游未 open，getUri 须返回包装时保存的最终（重定向后）URI，
    // 内层清单的相对分片地址才能按真实清单位置解析。
    private Uri servedFinalUri;

    record CachedManifest(byte[] bytes, long atMs, @Nullable String finalUri) {
    }

    /** 只有从头整表读（position=0 且未限长）才能用整表缓存应答。 */
    static boolean canServeWrappedCache(long position, long length) {
        return position == 0 && length == C.LENGTH_UNSET;
    }

    @Nullable
    static CachedManifest getWrappedManifest(String key, long nowMs) {
        synchronized (WRAPPED_MANIFEST_CACHE) {
            purgeWrappedCacheLocked(nowMs);
            return WRAPPED_MANIFEST_CACHE.get(key);
        }
    }

    static void putWrappedManifest(String key, byte[] bytes,
                                   @Nullable String finalUri, long nowMs) {
        if (key == null || bytes == null || bytes.length > WRAPPED_CACHE_MAX_BYTES) return;
        synchronized (WRAPPED_MANIFEST_CACHE) {
            purgeWrappedCacheLocked(nowMs);
            WRAPPED_MANIFEST_CACHE.put(key, new CachedManifest(bytes, nowMs, finalUri));
            long totalBytes = 0;
            for (CachedManifest entry : WRAPPED_MANIFEST_CACHE.values()) {
                totalBytes += entry.bytes().length;
            }
            java.util.Iterator<Map.Entry<String, CachedManifest>> iterator =
                    WRAPPED_MANIFEST_CACHE.entrySet().iterator();
            while (iterator.hasNext()
                    && (WRAPPED_MANIFEST_CACHE.size() > WRAPPED_CACHE_MAX_ENTRIES
                    || totalBytes > WRAPPED_CACHE_MAX_BYTES)) {
                totalBytes -= iterator.next().getValue().bytes().length;
                iterator.remove();
            }
        }
    }

    private static void purgeWrappedCacheLocked(long nowMs) {
        WRAPPED_MANIFEST_CACHE.entrySet().removeIf(
                e -> nowMs - e.getValue().atMs() > WRAPPED_CACHE_TTL_MS);
    }

    static void clearWrappedManifestCache() {
        synchronized (WRAPPED_MANIFEST_CACHE) {
            WRAPPED_MANIFEST_CACHE.clear();
        }
    }

    ExoHlsAdblockDataSource(DataSource upstream) {
        this.upstream = upstream;
    }

    @Override
    public void addTransferListener(TransferListener transferListener) {
        upstream.addTransferListener(transferListener);
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        // chunkless 合成 master 的 variant 带标记参数：剥掉再请求源站，签名 URL
        // 看到的仍是原地址；内层 media 清单也不再二次包装。
        String requestUrl = dataSpec.uri.toString();
        hasChunklessMarker = HlsChunklessCodecs.hasMarker(requestUrl);
        // 分片请求发出时刻：分片 URL 常无后缀（实测起播行无「分片请求」段），
        // 不能只认后缀。清单已见过之后的 position=0 请求即首分片请求入口，
        // 与响应头时刻（首分片）切开 loader 调度与 TTFB。
        if (!hasChunklessMarker && dataSpec.position == 0
                && (isSegmentUrl(requestUrl)
                || StartupTiming.hasStage(StartupTiming.Stage.MANIFEST_CLEAN))) {
            StartupTiming.mark(StartupTiming.Stage.SEGMENT_REQ);
            StartupTiming.countSegmentOpen();
        }
        if (hasChunklessMarker && canServeWrappedCache(dataSpec.position, dataSpec.length)) {
            String cacheKey = HlsChunklessCodecs.stripMarker(requestUrl);
            CachedManifest cached = getWrappedManifest(cacheKey, System.currentTimeMillis());
            if (cached != null) {
                manifestRequest = true;
                servedFromCache = true;
                servedFinalUri = cached.finalUri() == null
                        ? null : Uri.parse(cached.finalUri());
                manifest = cached.bytes();
                position = 0;
                StartupTiming.mark(StartupTiming.Stage.MANIFEST);
                HlsChunklessCodecs.recordManifestHost(HlsChunklessCodecs.hostOf(
                        cached.finalUri() != null ? cached.finalUri() : cacheKey));
                return manifest.length;
            }
        }
        if (hasChunklessMarker) {
            dataSpec = dataSpec.buildUpon()
                    .setUri(Uri.parse(HlsChunklessCodecs.stripMarker(requestUrl)))
                    .build();
            requestUrl = dataSpec.uri.toString();
        }
        long upstreamLength = upstream.open(dataSpec);
        manifestRequest = isManifestRequest(requestUrl, upstream.getResponseHeaders());
        // 无 .m3u8 后缀且 Content-Type 不明（octet-stream/text/plain/缺失）的清单
        // 会被误判成分片：去广告、CODECS 注入/包装、清单注记全不触发（实测本地包
        // jar 源起播行无「首清单」段）。这类请求探头看正文，#EXTM3U 即按清单处理；
        // 不是清单则探头字节走 prefix 流式透传，不整段缓冲。
        // 首份清单已清洗后，后续 position=0 请求是分片/key，不再探头：
        // 探头在 open 阶段先读分片头，把首字节失败提前计入 load error，
        // webhtv 无此层。仅 .m3u8 后缀的 variant 清单仍探。
        boolean probe = !manifestRequest && shouldProbeForManifest(dataSpec, requestUrl,
                upstream.getResponseHeaders())
                && (!StartupTiming.hasStage(StartupTiming.Stage.MANIFEST_CLEAN)
                || isManifestUrl(requestUrl));
        if (!manifestRequest && !probe) {
            StartupTiming.mark(StartupTiming.Stage.SEGMENT);
            return upstreamLength;
        }
        List<HlsManifestCleaner.Rule> rules = List.of();
        boolean legacyFallback = false;
        if (SettingSource.current().getBoolean(SettingKeys.ADBLOCK, true)) {
            rules = HlsRuleConfig.getRules();
            legacyFallback = HlsRuleConfig.isLegacyFallbackEnabled();
        }
        try {
            // 先探头：分片地址会顶着 .m3u8 后缀返回 TS 字节（实测 2026-10 本地包直播，
            // 形如 /xxx.m3u8?ts=<base64 的 .ts>）。探明不是播放列表就流式透传，
            // 只缓冲探头几字节；整段 readAll 会让首分片下完才出帧。
            byte[] head = readHead();
            // Content-Type 已明示 HLS 但正文缺 #EXTM3U 头（部分代理/源站清单
            // 直接以 #EXT-X- 开头）：补头按清单处理，否则透传给 Hls 解析器
            // 必报 MANIFEST_MALFORMED。分片伪装清单的类型不是 HLS，不受影响。
            if (!looksLikePlaylist(head)
                    && Boolean.TRUE.equals(hlsContentType(upstream.getResponseHeaders()))
                    && looksLikePlaylistBody(head)) {
                byte[] magic = "#EXTM3U\n".getBytes(StandardCharsets.UTF_8);
                byte[] repaired = new byte[magic.length + head.length];
                System.arraycopy(magic, 0, repaired, 0, magic.length);
                System.arraycopy(head, 0, repaired, magic.length, head.length);
                head = repaired;
            }
            // 正文被 JSON 编码的清单（"#EXTM3U\n..."，宿主 cachedText 旧 bug
            // 或源站误编码）：Content-Type 明示 HLS 时按清单处理并在整表
            // 读取后解码，否则透传给 Hls 解析器必报 MANIFEST_MALFORMED。
            boolean jsonEncoded = !looksLikePlaylist(head)
                    && Boolean.TRUE.equals(hlsContentType(upstream.getResponseHeaders()))
                    && isJsonEncodedPlaylist(head);
            if (!looksLikePlaylist(head) && !jsonEncoded) {
                // 伪装清单的分片/探头非清单：分类纠正为分片，探头字节计入分片字节。
                manifestRequest = false;
                StartupTiming.mark(StartupTiming.Stage.SEGMENT);
                prefix = head;
                prefixLength = head.length;
                prefixPosition = 0;
                if (SpiderDebug.isEnabled()) SpiderDebug.log(TAG, "not-a-playlist stream head=%s url=%s", headPreview(head), dataSpec.uri);
                return upstreamLength;
            }
            manifestRequest = true;
            StartupTiming.mark(StartupTiming.Stage.MANIFEST);
            HlsChunklessCodecs.recordManifestHost(HlsChunklessCodecs.hostOf(requestUrl));
            // 清单统一整表缓冲：去广告清洗之外还要做 chunkless CODECS 注入/合成包装
            // 并给起播 OSD 标注清单类型。清单体积小，解析器本就要读全表；超大清单
            // （异常源）探头后流式透传，避免整表读入拖慢起播，注记写明原因。
            if (upstreamLength > MAX_BUFFERED_MANIFEST_BYTES) {
                if (!hasChunklessMarker) StartupTiming.setManifestNote("清单:过大未处理");
                prefix = head;
                prefixLength = head.length;
                prefixPosition = 0;
                return upstreamLength;
            }
            byte[] original = readRestCapped(head);
            if (original == null) {
                // chunked/未知长度清单整表读超上限：已读部分走 prefix、其余
                // 流式透传（readRestCapped 已设好 prefix），不整表入内存。
                if (!hasChunklessMarker) StartupTiming.setManifestNote("清单:过大未处理");
                return upstreamLength;
            }
            StartupTiming.mark(StartupTiming.Stage.MANIFEST_BODY);
            String text = new String(original, StandardCharsets.UTF_8);
            if (jsonEncoded) text = decodeJsonEncodedPlaylist(text);
            HlsAdblockPipeline.Outcome outcome = HlsAdblockPipeline.apply(
                    requestUrl, text, rules, legacyFallback);
            // 去广告之后再做 chunkless 变换：master 缺 CODECS 时注入同 host
            // 实测记忆值，media 清单合成带 CODECS 的 master 包装。标记内层
            // 请求（requestUrl 已剥标记）靠原始 dataSpec 判定不二次包装。
            String host = HlsChunklessCodecs.hostOf(requestUrl);
            String remembered = HlsChunklessCodecs.rememberedCodecs(host);
            HlsChunklessCodecs.Result chunkless = HlsChunklessCodecs.transform(
                    hasChunklessMarker ? requestUrl + "?" + HlsChunklessCodecs.MARKER_PARAM + "=1" : requestUrl,
                    outcome.manifest(), remembered,
                    host == null || !HlsChunklessCodecs.isGenericDisabled(host));
            StartupTiming.mark(StartupTiming.Stage.MANIFEST_CLEAN);
            if (chunkless.injected()) {
                HlsChunklessCodecs.markInjected(host);
                // media 合成包装：内层清单已在手，缓存供内层请求命中免二次下载。
                if (chunkless.note().contains("media已包装")) {
                    Uri finalUri = upstream.getUri();
                    putWrappedManifest(requestUrl,
                            outcome.manifest().getBytes(StandardCharsets.UTF_8),
                            finalUri == null ? null : finalUri.toString(),
                            System.currentTimeMillis());
                }
            }
            // 内层 media 请求不覆盖外层合成 master 的注记，OSD 保留「已包装」。
            if (!hasChunklessMarker) {
                StartupTiming.setManifestNote(chunkless.note()
                        + " 清单" + (original.length / 1024) + "KB");
            }
            manifest = chunkless.manifest().getBytes(StandardCharsets.UTF_8);
            position = 0;
            recordAndNotify(dataSpec.uri, outcome);
            if (SpiderDebug.isEnabled()) {
                SpiderDebug.log(TAG, "manifest bytes=%d rewritten=%d removed=%d structured=%s legacy=%s chunkless=%s url=%s",
                        original.length, manifest.length, outcome.removedSegments(), outcome.structured(),
                        outcome.legacy(), chunkless.note(), dataSpec.uri);
            }
            return manifest.length;
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (prefix != null && prefixPosition < prefixLength) {
            int count = Math.min(length, prefixLength - prefixPosition);
            System.arraycopy(prefix, prefixPosition, buffer, offset, count);
            prefixPosition += count;
            if (prefixPosition >= prefixLength) prefix = null;
            if (!manifestRequest && count > 0) StartupTiming.addSegmentBytes(count);
            return count;
        }
        if (manifest == null) {
            int count = upstream.read(buffer, offset, length);
            if (!manifestRequest && count > 0) StartupTiming.addSegmentBytes(count);
            return count;
        }
        if (position >= manifest.length) return C.RESULT_END_OF_INPUT;
        int count = Math.min(length, manifest.length - position);
        System.arraycopy(manifest, position, buffer, offset, count);
        position += count;
        return count;
    }

    @Nullable
    @Override
    public Uri getUri() {
        if (servedFromCache && servedFinalUri != null) return servedFinalUri;
        return upstream.getUri();
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return upstream.getResponseHeaders();
    }

    @Override
    public void close() throws IOException {
        manifest = null;
        position = 0;
        prefix = null;
        prefixLength = 0;
        prefixPosition = 0;
        manifestRequest = false;
        hasChunklessMarker = false;
        if (!servedFromCache) upstream.close();
        servedFromCache = false;
        servedFinalUri = null;
    }

    private static final String[] SEGMENT_SUFFIXES = {
            ".ts", ".m4s", ".mp4", ".m4v", ".mov", ".aac", ".mp3", ".m4a",
            ".jpg", ".jpeg", ".png", ".webp", ".vtt", ".srt", ".ass", ".key"};

    /**
     * 是否探头判清单：仅 position=0、Content-Type 不明、地址不是已知分片后缀时。
     * Content-Type 已明示分片（video/mp2t 等）或清单时不探，分片热路径零开销。
     */
    static boolean isSegmentUrl(String url) {
        if (url == null) return false;
        int query = url.indexOf('?');
        int fragment = url.indexOf('#');
        int end = url.length();
        if (query >= 0) end = Math.min(end, query);
        if (fragment >= 0) end = Math.min(end, fragment);
        String path = url.substring(0, end).toLowerCase(Locale.ROOT);
        for (String suffix : SEGMENT_SUFFIXES) {
            if (path.endsWith(suffix)) return true;
        }
        return false;
    }

    static boolean shouldProbeForManifest(DataSpec dataSpec, String url,
                                          Map<String, List<String>> responseHeaders) {
        if (dataSpec.position != 0) return false;
        if (hlsContentType(responseHeaders) != null) return false;
        if (url == null) return false;
        int query = url.indexOf('?');
        int fragment = url.indexOf('#');
        int end = url.length();
        if (query >= 0) end = Math.min(end, query);
        if (fragment >= 0) end = Math.min(end, fragment);
        String path = url.substring(0, end).toLowerCase(Locale.ROOT);
        for (String suffix : SEGMENT_SUFFIXES) {
            if (path.endsWith(suffix)) return false;
        }
        return true;
    }

    static boolean isManifestUrl(String url) {
        if (url == null) return false;
        int query = url.indexOf('?');
        int fragment = url.indexOf('#');
        int end = url.length();
        if (query >= 0) end = Math.min(end, query);
        if (fragment >= 0) end = Math.min(end, fragment);
        return url.substring(0, end).toLowerCase(Locale.ROOT).endsWith(".m3u8");
    }

    static boolean isManifestRequest(String url, Map<String, List<String>> responseHeaders) {
        Boolean byContentType = hlsContentType(responseHeaders);
        // 显式 CONTENT-TYPE 是权威证据：分片会以 .m3u8 后缀 + TS/二进制类型返回。
        if (byContentType != null) return byContentType;
        return isManifestUrl(url);
    }

    /** 只有真正以 {@code #EXTM3U} 开头的正文才按播放列表处理，其余一律当分片透传。 */
    static boolean looksLikePlaylist(byte[] body) {
        if (body == null) return false;
        int index = 0;
        if (body.length >= 3 && (body[0] & 0xFF) == 0xEF && (body[1] & 0xFF) == 0xBB && (body[2] & 0xFF) == 0xBF) index = 3;
        while (index < body.length && (body[index] == ' ' || body[index] == '\r' || body[index] == '\n' || body[index] == '\t')) index++;
        return index + 7 <= body.length
                && body[index] == '#' && body[index + 1] == 'E' && body[index + 2] == 'X'
                && body[index + 3] == 'T' && body[index + 4] == 'M' && body[index + 5] == '3'
                && body[index + 6] == 'U';
    }

    /** 探头首字节预览（仅调试日志，定位清单头异常）。 */
    private static String headPreview(byte[] head) {
        if (head == null || head.length == 0) return "empty";
        int count = Math.min(head.length, 16);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            int b = head[i] & 0xFF;
            out.append(b >= 32 && b < 127 ? (char) b : '.');
        }
        return out.toString();
    }

    /** 正文以 #EXT- 标签开头（缺 #EXTM3U 头的清单）。 */
    static boolean looksLikePlaylistBody(byte[] body) {
        if (body == null) return false;
        int index = 0;
        if (body.length >= 3 && (body[0] & 0xFF) == 0xEF && (body[1] & 0xFF) == 0xBB && (body[2] & 0xFF) == 0xBF) index = 3;
        while (index < body.length && (body[index] == ' ' || body[index] == '\r' || body[index] == '\n' || body[index] == '\t')) index++;
        return index + 5 <= body.length
                && body[index] == '#' && body[index + 1] == 'E' && body[index + 2] == 'X'
                && body[index + 3] == 'T' && body[index + 4] == '-';
    }

    /** 正文是 JSON 编码的清单字符串（以 {@code "#EXT} 开头）。 */
    static boolean isJsonEncodedPlaylist(byte[] body) {
        if (body == null) return false;
        int index = 0;
        while (index < body.length && (body[index] == ' ' || body[index] == '\r' || body[index] == '\n' || body[index] == '\t')) index++;
        return index + 6 <= body.length
                && body[index] == '"' && body[index + 1] == '#'
                && body[index + 2] == 'E' && body[index + 3] == 'X'
                && body[index + 4] == 'T' && (body[index + 5] == 'M' || body[index + 5] == '-');
    }

    /** 解码 JSON 编码的清单；解码失败或结果不是清单时原样返回。 */
    static String decodeJsonEncodedPlaylist(String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.length() < 2 || trimmed.charAt(0) != '"' || trimmed.charAt(trimmed.length() - 1) != '"') return text;
        try {
            String decoded = new com.google.gson.Gson().fromJson(trimmed, String.class);
            if (decoded == null) return text;
            String body = decoded.startsWith("#EXTM3U") ? decoded : "#EXTM3U\n" + decoded;
            return looksLikePlaylist(body.getBytes(StandardCharsets.UTF_8)) ? body : text;
        } catch (RuntimeException e) {
            return text;
        }
    }

    @Nullable
    private static Boolean hlsContentType(Map<String, List<String>> responseHeaders) {
        if (responseHeaders == null) return null;
        Boolean result = null;
        for (Map.Entry<String, List<String>> header : responseHeaders.entrySet()) {
            if (header.getKey() == null || !"content-type".equalsIgnoreCase(header.getKey())) continue;
            for (String value : header.getValue()) {
                if (value == null) continue;
                if (isHlsContentType(value)) return Boolean.TRUE;
                if (isSegmentContentType(value)) result = Boolean.FALSE;
            }
        }
        return result;
    }

    private static boolean isSegmentContentType(String value) {
        String type = value.toLowerCase(Locale.ROOT);
        if (isHlsContentType(type)) return false;
        // application/octet-stream 不能当「分片」证据：不少静态服务器没配 m3u8 的 MIME，
        // 真播放列表也返回 octet-stream。把它留给 URL 后缀 + looksLikePlaylist 正文明判，
        // 既不影响分片透传，也不会让这类服务器的广告过滤整体失效。
        return type.contains("mp2t") || type.startsWith("video/") || type.startsWith("audio/");
    }

    private static boolean isHlsContentType(String value) {
        if (value == null) return false;
        String type = value.toLowerCase(Locale.ROOT);
        return type.contains("application/vnd.apple.mpegurl")
                || type.contains("application/x-mpegurl")
                || type.contains("audio/mpegurl")
                || type.contains("audio/x-mpegurl");
    }

    static Result cleanForTest(String url, String manifest) {
        HlsManifestCleaner.Rule rule = HlsManifestCleaner.Rule.builder()
                .id("test-ad-path")
                .segmentUrlPatterns(List.of("(^|/)ad/"))
                .build();
        HlsAdblockPipeline.Outcome outcome = HlsAdblockPipeline.apply(
                url, manifest, List.of(rule), true);
        return new Result(outcome.manifest(), outcome.structured() || outcome.legacy(), notice(outcome));
    }

    /** 读够判定 #EXTM3U 的探头字节（BOM+空白+7 字节）即停，不等整段。 */
    private byte[] readHead() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        while (output.size() < 16) {
            int count = upstream.read(buffer, 0, buffer.length);
            if (count == C.RESULT_END_OF_INPUT) break;
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    /**
     * 整表读清单并设上限：已知长度超限在 open 前段已透传，这里兜住 chunked/
     * 未知长度——读超上限即把已读字节转 prefix 流式透传并返回 null，内存
     * 占用封顶在上限加一个读块，不随源站清单体积无限增长。
     */
    @Nullable
    private byte[] readRestCapped(byte[] head) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(head, 0, head.length);
        byte[] buffer = new byte[65536];
        int count;
        while ((count = upstream.read(buffer, 0, buffer.length)) != C.RESULT_END_OF_INPUT) {
            if (count > 0) output.write(buffer, 0, count);
            if (output.size() > MAX_BUFFERED_MANIFEST_BYTES) {
                prefix = output.toByteArray();
                prefixLength = prefix.length;
                prefixPosition = 0;
                return null;
            }
        }
        return output.toByteArray();
    }

    private static void recordAndNotify(Uri uri, HlsAdblockPipeline.Outcome outcome) {
        if (!outcome.structured() && !outcome.legacy()) return;
        long fallbackCount = outcome.legacy() ? Math.max(1, outcome.removedSegments()) : 0;
        AdBlockStatsStore.recordBlocks(uri.getHost(), "EXO", outcome.ruleCounts(), fallbackCount,
                uri.getHost(), outcome.removedDurationSec(), outcome.removedSegmentDetails());
        if (!HlsAdblockNotice.shouldNotify(uri.toString(), System.currentTimeMillis())) return;
        String message = notice(outcome);
        App.post(() -> Notify.show(message));
    }

    private static String notice(HlsAdblockPipeline.Outcome outcome) {
        int removed = outcome.removedSegments() > 0 ? outcome.removedSegments() : (outcome.legacy() ? 1 : 0);
        return HlsAdblockNotice.message(removed, outcome.removedDurationSec());
    }

    record Result(String manifest, boolean changed, String notice) {}

    static final class Factory implements DataSource.Factory {
        private final DataSource.Factory upstreamFactory;

        Factory(DataSource.Factory upstreamFactory) {
            this.upstreamFactory = upstreamFactory;
        }

        @Override
        public DataSource createDataSource() {
            return new ExoHlsAdblockDataSource(upstreamFactory.createDataSource());
        }
    }
}
