package com.fongmi.android.tv.player.exo;

import static androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PriorityTaskManager;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheKeyFactory;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.ContentMetadataMutations;
import androidx.media3.datasource.cache.DefaultContentMetadata;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.ts.TsExtractor;

import com.fongmi.android.tv.cache.CacheCenter;
import com.fongmi.android.tv.cache.CacheModuleId;
import com.fongmi.android.tv.cache.CachePolicyStore;
import com.fongmi.android.tv.cache.PlaybackCacheBudget;
import com.fongmi.android.tv.player.exo.ass.AssFontSet;
import com.fongmi.android.tv.player.exo.ass.ExoAssSession;
import com.fongmi.android.tv.player.cache.DiskCacheCapacityPolicy;
import com.fongmi.android.tv.setting.PlaybackPerformanceSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.PreloadSetting;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.core.AppContext;
import com.fongmi.android.tv.trace.StartupTiming;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;
import com.google.common.base.Ascii;

import java.io.File;
import java.util.Collections;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import okhttp3.Call;

public class MediaSourceFactory implements MediaSource.Factory {

    static {
        // Registered here, not called from cache.CacheCleanupManager, so cache never imports
        // player (that was a cache <-> player package cycle). See the Clearer doc there.
        com.fongmi.android.tv.cache.CacheCleanupManager.onClear("exo", MediaSourceFactory::clearCacheIfIdle);
        com.fongmi.android.tv.cache.CacheCleanupManager.onEnforceCapacity("exo", () -> { enforceCapacityNow(); return true; });
    }

    private static final String CONCAT_SOURCE_SEPARATOR = "***";
    private static final String CONCAT_SOURCE_SEPARATOR_REGEX = "\\*\\*\\*";
    private static final String CONCAT_DURATION_SEPARATOR = "|||";
    private static final String CONCAT_DURATION_SEPARATOR_REGEX = "\\|\\|\\|";
    private static final PriorityTaskManager PLAYBACK_PRIORITY_MANAGER = new PriorityTaskManager();
    private static final CacheCapacityState CACHE_CAPACITY_STATE = new CacheCapacityState();
    /** 直播合并源会返回 200 空体，media3 默认不重试这类 manifest 解析失败，这里统一兜一层。 */
    private static final LiveManifestRetryPolicy LIVE_LOAD_ERROR_POLICY = new LiveManifestRetryPolicy();

    private static StandaloneDatabaseProvider databaseProvider;
    // volatile: DelegatingCache reads this outside the class lock on data-source threads.
    private static volatile Cache cache;
    // Guarded by the MediaSourceFactory class lock. Exactly one builder thread may
    // construct a SimpleCache on the cache directory at a time: a second instance on
    // the same folder throws on its file lock, so construction is single-flight.
    private static boolean cacheBuilding;
    private static Thread cacheBuilderThread;
    // Last measured on-disk cache size, so capacity queries never rescan the
    // directory on a playback or UI thread while the cache is not built yet.
    private static long lastKnownExistingBytes;
    private static final Cache DELEGATING_CACHE = new DelegatingCache();

    private final DefaultMediaSourceFactory defaultMediaSourceFactory;
    private OkHttpDataSource.Factory httpDataSourceFactory;
    private DataSource.Factory dataSourceFactory;
    private ExtractorsFactory extractorsFactory;
    @Nullable private final ExoDolbyVisionPlaybackState dolbyVisionPlaybackState;
    @Nullable private final ExoAssSession assSession;

    public MediaSourceFactory() {
        this(null);
    }

    MediaSourceFactory(
            @Nullable ExoDolbyVisionPlaybackState dolbyVisionPlaybackState) {
        this(dolbyVisionPlaybackState, null);
    }

    MediaSourceFactory(@Nullable ExoDolbyVisionPlaybackState dolbyVisionPlaybackState,
            @Nullable ExoAssSession assSession) {
        this.dolbyVisionPlaybackState = dolbyVisionPlaybackState;
        this.assSession = assSession;
        defaultMediaSourceFactory = new DefaultMediaSourceFactory(getDataSourceFactory(), getExtractorsFactory()).setLoadOnlySelectedTracks(PlaybackPerformanceSetting.isLoadOnlySelectedTracksEnabled());
    }

    static DataSource.Factory createUpstreamDataSourceFactory(Map<String, String> headers) {
        OkHttpDataSource.Factory factory = createHttpDataSourceFactory(OkHttp.player(), headers);
        DataSource.Factory upstream = new DefaultDataSource.Factory(AppContext.current().context(), factory);
        // Preload path: its own EOF recoveries must not make preload yield to itself.
        DataSource.Factory recovered = new HttpEofRecoveryDataSource.Factory(upstream, false);
        return new PriorityTaskDataSource.Factory(recovered, PLAYBACK_PRIORITY_MANAGER, C.PRIORITY_PLAYBACK_PRELOAD, true);
    }

    /** The two phases that decide which ceiling applies to the playback cache. */
    private enum CapacityPhase {
        /** A player session is open: the preload setting decides, so playback keeps its headroom. */
        PLAYBACK,
        /** Nothing plays: the total limit decides, so the cache converges once playback ends. */
        IDLE
    }

    /**
     * Builds the playback cache on a background thread ahead of first playback.
     *
     * <p>First construction recursively scans the cache directory for its size and
     * then SimpleCache loads its index and evicts down to capacity; on a full cache
     * that is a long main-thread stall if it happens inside player creation. Called
     * from App startup and from playback-page entry; idempotent and single-flight.
     * Playback never waits for it: {@link #getCache()} hands out a delegating cache
     * that reads as empty until the real cache is published, then forwards to it, so
     * even the item that raced the build gains cache hits for its later segments.</p>
     */
    public static void prewarmCache() {
        synchronized (MediaSourceFactory.class) {
            if (cache != null || cacheBuilding) return;
            ensureBuildingLocked(CapacityPhase.PLAYBACK, "prewarm");
        }
    }

    /**
     * The cache every playback consumer uses, always for the playback phase:
     * playback is the only reason a cache exists, and the idle phase is requested
     * explicitly wherever nothing plays. Never blocks on construction.
     */
    static synchronized Cache getCache() {
        if (cache != null) return cache;
        ensureBuildingLocked(CapacityPhase.PLAYBACK, "playback-demand");
        return DELEGATING_CACHE;
    }

    /** Caller holds the class lock and has checked {@code cache == null}. */
    private static void ensureBuildingLocked(CapacityPhase phase, String reason) {
        if (cacheBuilding) return;
        cacheBuilding = true;
        Thread builder = new Thread(() -> buildAndPublishCache(phase, reason), "exo-cache-build");
        builder.setDaemon(true);
        cacheBuilderThread = builder;
        builder.start();
    }

    /**
     * Scan + construct outside the class lock so no playback, capacity query or
     * session acquire/release ever queues behind directory IO; only the publish
     * step takes the lock.
     */
    private static void buildAndPublishCache(CapacityPhase phase, String reason) {
        long start = System.currentTimeMillis();
        try {
            CreatedCache created = createCache(phase);
            synchronized (MediaSourceFactory.class) {
                cache = created.cache();
                lastKnownExistingBytes = created.existingBytes();
                CACHE_CAPACITY_STATE.recordCreated(created.capacityBytes());
                cacheBuilding = false;
                cacheBuilderThread = null;
            }
            if (SpiderDebug.isEnabled()) SpiderDebug.log("exo-cache", "created reason=%s costMs=%d capacityBytes=%d phase=%s policy=%s existingBytes=%d", reason, System.currentTimeMillis() - start, created.capacityBytes(), phase, created.decision().state(), created.existingBytes());
        } catch (RuntimeException | Error error) {
            synchronized (MediaSourceFactory.class) {
                cacheBuilding = false;
                cacheBuilderThread = null;
            }
            // Playback keeps running on the delegating (empty) cache; the next
            // prewarm or playback demand retries construction.
            if (SpiderDebug.isEnabled()) SpiderDebug.log("exo-cache", "build-failed reason=%s phase=%s error=%s", reason, phase, error.getClass().getSimpleName());
        }
    }

    private record CreatedCache(Cache cache, long capacityBytes, long existingBytes,
                                DiskCacheCapacityPolicy.Decision decision) {
    }

    /** The expensive part: recursive size scan plus SimpleCache index load/eviction. */
    private static CreatedCache createCache(CapacityPhase phase) {
        File dir = Path.exoCache();
        long existingBytes = FileUtil.getDirectorySize(dir);
        DiskCacheCapacityPolicy.Decision decision = resolveCapacity(dir, existingBytes, phase);
        long capacityBytes = initialCapacityBytes(decision);
        Cache created = new SimpleCache(dir, new LeastRecentlyUsedCacheEvictor(capacityBytes), getDatabaseProvider());
        return new CreatedCache(created, capacityBytes, existingBytes, decision);
    }

    public static synchronized void acquireCacheSession() {
        // Never scans or constructs here: engine creation is on the playback start
        // path. A missing cache builds in the background and the delegating cache
        // covers this session until it is published.
        if (cache == null) {
            ensureBuildingLocked(CapacityPhase.PLAYBACK, "next-player-session");
        } else {
            DiskCacheCapacityPolicy.Decision decision = refreshPendingCacheCapacity(CapacityPhase.PLAYBACK);
            if (isReliable(decision) && CACHE_CAPACITY_STATE.canReleasePending()) scheduleRebuildLocked("next-player-session", CapacityPhase.PLAYBACK);
        }
        CACHE_CAPACITY_STATE.acquireSession();
    }

    /**
     * Converges the cache once the last player session ends.
     *
     * <p>This is where the total limit takes effect for the playback cache. Rebuilding with the
     * smaller idle capacity makes SimpleCache evict down to it while it loads its index, so the
     * shrink happens on the builder thread rather than at the next write.</p>
     */
    public static synchronized void releaseCacheSession() {
        CACHE_CAPACITY_STATE.releaseSession();
        if (cache == null) return;
        DiskCacheCapacityPolicy.Decision decision = refreshPendingCacheCapacity(CapacityPhase.IDLE);
        // The shrink still happens, just on the builder thread: rebuilding loads the
        // index and evicts, which must not stall the thread tearing the player down.
        if (isReliable(decision) && CACHE_CAPACITY_STATE.canReleasePending()) scheduleRebuildLocked("last-player-release", CapacityPhase.IDLE);
    }

    public static boolean clearCacheIfIdle() {
        // A background build owns the cache directory until it publishes; deleting
        // files under it would corrupt the index it is loading. Wait for it outside
        // the class lock (its publish step needs the lock), then clear normally.
        Thread builder;
        synchronized (MediaSourceFactory.class) {
            if (CACHE_CAPACITY_STATE.activeSessions() > 0) return false;
            builder = cacheBuilding ? cacheBuilderThread : null;
        }
        if (builder != null) {
            try {
                builder.join(10_000L);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        synchronized (MediaSourceFactory.class) {
            if (CACHE_CAPACITY_STATE.activeSessions() > 0 || cacheBuilding) return false;
            if (!releaseCacheLocked("manual-cache-clear") && cache != null) return false;
            cacheBuilding = true;
        }
        try {
            Path.clear(Path.exoCache());
            CreatedCache created = createCache(CapacityPhase.IDLE);
            synchronized (MediaSourceFactory.class) {
                cache = created.cache();
                lastKnownExistingBytes = created.existingBytes();
                CACHE_CAPACITY_STATE.recordCreated(created.capacityBytes());
                cacheBuilding = false;
            }
            return true;
        } catch (RuntimeException | Error error) {
            synchronized (MediaSourceFactory.class) {
                cacheBuilding = false;
            }
            if (SpiderDebug.isEnabled()) SpiderDebug.log("exo-cache", "manual-clear-rebuild-failed error=%s", error.getClass().getSimpleName());
            return false;
        }
    }

    private static StandaloneDatabaseProvider getDatabaseProvider() {
        if (databaseProvider == null) databaseProvider = new StandaloneDatabaseProvider(AppContext.current().context());
        return databaseProvider;
    }

    private static DiskCacheCapacityPolicy.Decision resolveCapacity(File dir, long existingCacheBytes, CapacityPhase phase) {
        FileUtil.StorageSpace storage = FileUtil.getStorageSpace(dir);
        return DiskCacheCapacityPolicy.resolve(storage.available(), desiredCapacityBytes(phase), existingCacheBytes, storage.availableBytes(), storage.totalBytes());
    }

    /**
     * The ceiling for the requested phase.
     *
     * <p>Playback answers to the preload setting so buffering, seeking and re-buffering keep the
     * headroom the user configured. The total limit answers for the idle phase instead, where it is
     * what makes the largest cache on the device converge as soon as playback ends.</p>
     */
    private static long desiredCapacityBytes(CapacityPhase phase) {
        return PlaybackCacheBudget.capacityBytes(
                phase == CapacityPhase.PLAYBACK,
                CachePolicyStore.getTotalLimitBytes(),
                playbackCeilingBytes(),
                CacheCenter.get().cachedOthersBytes(CacheModuleId.EXO));
    }

    /**
     * The preload ceiling, lowered by the playback limit the cache panel stores.
     *
     * <p>The panel row would otherwise persist a preference that no code reads: the capacity the
     * player computes is the only thing that bounds this cache. An unset limit reports zero and
     * leaves the preload setting deciding alone.</p>
     */
    private static long playbackCeilingBytes() {
        return PlaybackCacheBudget.ceilingBytes(
                PreloadSetting.getPreloadSizeBytes(PlayerSetting.EXO),
                CachePolicyStore.getLimit(CacheModuleId.EXO));
    }

    private static long initialCapacityBytes(DiskCacheCapacityPolicy.Decision decision) {
        if (!isReliable(decision)) return decision.existingCacheBytes();
        return decision.effectiveCapacityBytes();
    }

    static synchronized long getCacheCapacityBytes() {
        DiskCacheCapacityPolicy.Decision decision = refreshPendingCacheCapacity(CapacityPhase.PLAYBACK);
        return cache == null ? initialCapacityBytes(decision) : CACHE_CAPACITY_STATE.actualCapacityBytes();
    }

    static synchronized long getPendingCacheCapacityBytes() {
        refreshPendingCacheCapacity(CapacityPhase.IDLE);
        return CACHE_CAPACITY_STATE.pendingCapacityBytes();
    }

    /**
     * The capacity the cache converges to once playback ends, for display.
     *
     * <p>Always answers with the idle figure: that is the number the panel promises, and it must
     * not depend on whether a player currently holds a larger playback-phase capacity. Never scans
     * the disk, so the settings panel can call it on the UI thread.</p>
     */
    public static synchronized long targetCapacityBytes() {
        return desiredCapacityBytes(CapacityPhase.IDLE);
    }

    /**
     * Applies a freshly configured limit without waiting for the next player release.
     *
     * <p>Refuses while any player session holds the cache: shrinking a SimpleCache a running
     * player is reading would cut the buffering headroom it was promised. The release path
     * converges later instead.</p>
     */
    public static synchronized boolean enforceCapacityNow() {
        if (cache == null) return false;
        DiskCacheCapacityPolicy.Decision decision = refreshPendingCacheCapacity(CapacityPhase.IDLE);
        if (!isReliable(decision) || !CACHE_CAPACITY_STATE.canReleasePending()) return false;
        scheduleRebuildLocked("limit-changed", CapacityPhase.IDLE);
        return true;
    }

    static synchronized ExoCacheWritePolicy.Decision getCacheWriteDecision() {
        DiskCacheCapacityPolicy.Decision capacity = refreshPendingCacheCapacity(CapacityPhase.PLAYBACK);
        long actualCapacityBytes = cache == null ? 0 : CACHE_CAPACITY_STATE.actualCapacityBytes();
        return ExoCacheWritePolicy.resolve(capacity, actualCapacityBytes);
    }

    private static DiskCacheCapacityPolicy.Decision refreshPendingCacheCapacity(CapacityPhase phase) {
        // No directory scan: callers include player creation and the settings panel.
        // Before the first build finishes, the last measured size (0 on a cold
        // process) stands in; the builder measures the real size off-thread and
        // every later refresh reads the live cache.
        long existingCacheBytes = cache == null ? lastKnownExistingBytes : cache.getCacheSpace();
        if (cache != null) lastKnownExistingBytes = existingCacheBytes;
        DiskCacheCapacityPolicy.Decision decision = resolveCapacity(Path.exoCache(), existingCacheBytes, phase);
        if (isReliable(decision)) CACHE_CAPACITY_STATE.report(decision.effectiveCapacityBytes());
        return decision;
    }

    private static boolean isReliable(DiskCacheCapacityPolicy.Decision decision) {
        return decision.state() != DiskCacheCapacityPolicy.State.UNAVAILABLE;
    }

    /** Releases the current cache and rebuilds at the new capacity in the background. */
    private static void scheduleRebuildLocked(String reason, CapacityPhase phase) {
        if (!releaseCacheLocked(reason)) return;
        ensureBuildingLocked(phase, reason);
    }

    private static boolean releaseCacheLocked(String reason) {
        if (cache == null) return false;
        Cache releasing = cache;
        lastKnownExistingBytes = releasing.getCacheSpace();
        long actual = CACHE_CAPACITY_STATE.actualCapacityBytes();
        long pending = CACHE_CAPACITY_STATE.pendingCapacityBytes();
        try {
            releasing.release();
            cache = null;
            CACHE_CAPACITY_STATE.recordReleased();
            if (SpiderDebug.isEnabled()) SpiderDebug.log("exo-cache", "released reason=%s actualCapacityBytes=%d pendingCapacityBytes=%d activeSessions=%d", reason, actual, pending, CACHE_CAPACITY_STATE.activeSessions());
            return true;
        } catch (RuntimeException e) {
            if (SpiderDebug.isEnabled()) SpiderDebug.log("exo-cache", "release-failed reason=%s error=%s activeSessions=%d", reason, e.getClass().getSimpleName(), CACHE_CAPACITY_STATE.activeSessions());
            return false;
        }
    }

    public static boolean isConcatenatingUrl(String url) {
        return url != null && url.contains(CONCAT_SOURCE_SEPARATOR) && url.contains(CONCAT_DURATION_SEPARATOR);
    }

    @NonNull
    @Override
    public MediaSource.Factory setDrmSessionManagerProvider(@NonNull DrmSessionManagerProvider drmSessionManagerProvider) {
        return this;
    }

    @NonNull
    @Override
    public MediaSource.Factory setLoadErrorHandlingPolicy(@NonNull LoadErrorHandlingPolicy loadErrorHandlingPolicy) {
        return this;
    }

    @NonNull
    @Override
    public @C.ContentType int[] getSupportedTypes() {
        return defaultMediaSourceFactory.getSupportedTypes();
    }

    @NonNull
    @Override
    public MediaSource createMediaSource(@NonNull MediaItem mediaItem) {
        Map<String, String> headers = ExoUtil.extractHeaders(mediaItem);
        DefaultMediaSourceFactory itemFactory = createItemMediaSourceFactory(headers);
        String url = mediaItem.requestMetadata.mediaUri != null ? mediaItem.requestMetadata.mediaUri.toString() : "";
        AssFontSet fonts = assSession == null ? null : assSession.beginMediaFonts();
        if (fonts != null || mediaItem.localConfiguration != null
                && mediaItem.localConfiguration.tag instanceof com.fongmi.android.tv.player.PlaybackDiagnosticCollector.Context) {
            itemFactory = createItemMediaSourceFactory(headers, fonts, mediaItem);
        }
        if (isConcatenatingUrl(url)) return createConcatenatingMediaSource(mediaItem, url, itemFactory);
        MediaSource gated = createGatedHlsMediaSource(mediaItem, url, headers, fonts);
        if (gated != null) return gated;
        return itemFactory.createMediaSource(mediaItem);
    }

    /**
     * HLS 走带门控 extractor 的源：丢弃幻影/额外音视频队列，解除首帧 sample
     * queue format 门控（见 HlsGatingExtractorFactory）。首次播放即启用、不等
     * codecs 学习——等学习正是此前「搞来搞去没效果」的原因之一。已学到多音轨
     * 的 host 保留额外音轨；未学到时首次丢弃第二音轨、学到后下次保留。
     * 绕过 DefaultMediaSourceFactory 会丢字幕合并/裁剪/广告包装，故仅在无外挂
     * 字幕、无裁剪、无广告配置、无 ASS 字体时启用，其余走原路径并注记原因。
     */
    @Nullable
    private MediaSource createGatedHlsMediaSource(
            MediaItem mediaItem, String url, Map<String, String> headers, @Nullable AssFontSet fonts) {
        if (mediaItem.localConfiguration == null) return null;
        boolean isHls = MimeTypes.APPLICATION_M3U8.equals(mediaItem.localConfiguration.mimeType)
                || ExoHlsAdblockDataSource.isManifestUrl(url);
        if (!isHls) return null;
        // ASS 字体只用于 MKV 附件字体提取，HLS 分片不带字体附件；fonts 在
        // 64 位设备恒非空，曾把门控恒堵死。外挂字幕仍由下一道检查拦截。
        if (!mediaItem.localConfiguration.subtitleConfigurations.isEmpty()) {
            StartupTiming.setGatingNote("门控:外挂字幕未开");
            return null;
        }
        if (mediaItem.localConfiguration.adsConfiguration != null
                || mediaItem.clippingConfiguration.startPositionUs != 0
                || mediaItem.clippingConfiguration.endPositionUs != C.TIME_END_OF_SOURCE) {
            StartupTiming.setGatingNote("门控:裁剪广告未开");
            return null;
        }
        String host = HlsChunklessCodecs.hostOf(url);
        String remembered = HlsChunklessCodecs.rememberedCodecs(host);
        boolean keepExtraAudio = HlsChunklessCodecs.rememberedMultiAudio(host);
        StartupTiming.setGatingNote(keepExtraAudio ? "门控:开(多音轨保留)" : "门控:开");
        return new HlsMediaSource.Factory(getDataSourceFactory(headers))
                .setExtractorFactory(new HlsGatingExtractorFactory(remembered, keepExtraAudio))
                // fork 的 HlsMediaSource.Factory 无 setLoadOnlySelectedTracks
                // （该方法只在 DefaultMediaSourceFactory 上），门控 HLS 不设。
                .setLoadErrorHandlingPolicy(LIVE_LOAD_ERROR_POLICY)
                .createMediaSource(mediaItem);
    }

    private MediaSource createConcatenatingMediaSource(
            MediaItem mediaItem, String url, DefaultMediaSourceFactory itemFactory) {
        ConcatenatingMediaSource2.Builder builder = new ConcatenatingMediaSource2.Builder();
        DefaultMediaSourceFactory sourceFactory = new DefaultMediaSourceFactory(getDataSourceFactory(),
                Media3DiagnosticBridge.extractors(getExtractorsFactory(), mediaItem))
                .setLoadOnlySelectedTracks(PlaybackPerformanceSetting.isLoadOnlySelectedTracksEnabled());
        for (String split : url.split(CONCAT_SOURCE_SEPARATOR_REGEX)) {
            String[] info = split.split(CONCAT_DURATION_SEPARATOR_REGEX);
            if (info.length >= 2) {
                builder.add(itemFactory.createMediaSource(
                        mediaItem.buildUpon().setUri(UrlUtil.uri(info[0])).build()),
                        Long.parseLong(info[1]));
            }
        }
        return builder.build();
    }

    private ExtractorsFactory getExtractorsFactory() {
        if (extractorsFactory == null) extractorsFactory = buildExtractorsFactory(null);
        return extractorsFactory;
    }

    private ExtractorsFactory buildExtractorsFactory(@Nullable AssFontSet fonts) {
            ExtractorsFactory defaults = new DefaultExtractorsFactory()
                    .setTsExtractorFlags(FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
                    .setTsExtractorTimestampSearchBytes(
                            TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES * 10);
            ExtractorsFactory withApe = new ExtractorsFactory() {
                @Override
                public androidx.media3.extractor.Extractor[] createExtractors() {
                    return prependApe(defaults.createExtractors());
                }

                @Override
                public androidx.media3.extractor.Extractor[] createExtractors(
                        Uri uri, Map<String, List<String>> responseHeaders) {
                    return prependApe(defaults.createExtractors(uri, responseHeaders));
                }
            };
            return new DolbyVisionP81ExtractorsFactory(withApe, dolbyVisionPlaybackState, fonts);
    }

    private static androidx.media3.extractor.Extractor[] prependApe(
            androidx.media3.extractor.Extractor[] defaults) {
        androidx.media3.extractor.Extractor[] extractors =
                new androidx.media3.extractor.Extractor[defaults.length + 1];
        extractors[0] = new ApeExtractor();
        System.arraycopy(defaults, 0, extractors, 1, defaults.length);
        return extractors;
    }

    private DataSource.Factory getDataSourceFactory() {
        if (dataSourceFactory == null) {
            DataSource.Factory cacheDataSource = getCacheDataSource(
                    new DefaultDataSource.Factory(AppContext.current().context(), getHttpDataSourceFactory()),
                    Map.of());
            DataSource.Factory adblockDataSource = new ExoHlsAdblockDataSource.Factory(cacheDataSource);
            DataSource.Factory trackedDataSource = new PlaybackBytePositionDataSource.Factory(adblockDataSource);
            dataSourceFactory = new PriorityTaskDataSource.Factory(trackedDataSource, PLAYBACK_PRIORITY_MANAGER, C.PRIORITY_PLAYBACK, false);
        }
        return dataSourceFactory;
    }

    private DataSource.Factory getDataSourceFactory(Map<String, String> headers) {
        OkHttpDataSource.Factory httpFactory = createHttpDataSourceFactory(OkHttp.player(), headers);
        DataSource.Factory upstreamFactory = new DefaultDataSource.Factory(AppContext.current().context(), httpFactory);
        DataSource.Factory cacheDataSource = getCacheDataSource(upstreamFactory, headers);
        DataSource.Factory adblockDataSource = new ExoHlsAdblockDataSource.Factory(cacheDataSource);
        DataSource.Factory trackedDataSource = new PlaybackBytePositionDataSource.Factory(adblockDataSource);
        return new PriorityTaskDataSource.Factory(
                trackedDataSource, PLAYBACK_PRIORITY_MANAGER, C.PRIORITY_PLAYBACK, false);
    }

    private DefaultMediaSourceFactory createItemMediaSourceFactory(Map<String, String> headers) {
        return createItemMediaSourceFactory(headers, null, null);
    }

    private DefaultMediaSourceFactory createItemMediaSourceFactory(
            Map<String, String> headers, @Nullable AssFontSet fonts, @Nullable MediaItem mediaItem) {
        ExtractorsFactory itemExtractors = fonts != null || mediaItem != null
                && mediaItem.localConfiguration != null
                && mediaItem.localConfiguration.tag instanceof com.fongmi.android.tv.player.PlaybackDiagnosticCollector.Context
                ? Media3DiagnosticBridge.extractors(buildExtractorsFactory(fonts), mediaItem)
                : getExtractorsFactory();
        return new DefaultMediaSourceFactory(getDataSourceFactory(headers), itemExtractors)
                .setLoadErrorHandlingPolicy(LIVE_LOAD_ERROR_POLICY)
                .setLoadOnlySelectedTracks(PlaybackPerformanceSetting.isLoadOnlySelectedTracksEnabled());
    }

    private CacheDataSource.Factory getCacheDataSource(DataSource.Factory upstreamFactory) {
        return getCacheDataSource(upstreamFactory, Map.of());
    }

    private CacheDataSource.Factory getCacheDataSource(
            DataSource.Factory upstreamFactory, Map<String, String> headers) {
        return new CacheDataSource.Factory()
                .setCache(getCache())
                // Foreground path: these recoveries are the signal preload yields to.
                .setUpstreamDataSourceFactory(new HttpEofRecoveryDataSource.Factory(upstreamFactory, true))
                .setCacheWriteDataSinkFactory(null)
                .setCacheKeyFactory(cacheKeyFactory(headers))
                .setEventListener(PlaybackCacheMetrics.listener())
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    private OkHttpDataSource.Factory getHttpDataSourceFactory() {
        if (httpDataSourceFactory == null) httpDataSourceFactory = new OkHttpDataSource.Factory(OkHttp.player());
        return httpDataSourceFactory;
    }

    private static void applyHeaders(OkHttpDataSource.Factory factory, Map<String, String> headers) {
        Map<String, String> sanitized = sanitizeHeaders(headers);
        String userAgent = removeUserAgentHeader(sanitized);
        factory.setUserAgent(userAgent).setDefaultRequestProperties(sanitized);
    }

    static OkHttpDataSource.Factory createHttpDataSourceFactory(
            Call.Factory client, Map<String, String> headers) {
        // Keep the player's CookieJar, redirect policy, proxy and connection pool unchanged.
        OkHttpDataSource.Factory factory = new OkHttpDataSource.Factory(client);
        applyHeaders(factory, headers);
        return factory;
    }

    /**
     * 剥掉 fork OkHttpDataSource 对无后缀分片强制加的 {@code Range: bytes=0-}：
     * 不少 CDN 对全量 GET 命中边缘缓存、对 open-ended range 回源拉取，首字节
     * 恒定慢数秒（实测慢源分片无后缀、首分片 TTFB 约 3 秒；快源 .ts 不带
     * Range 首分片 525ms）。只删 position=0 的 open-ended 形式，有限长度与
     * position>0 的 Range（seek/EOF 恢复）原样保留。
     */
    static Call.Factory stripOpenEndedRange(Call.Factory client) {
        return request -> {
            String range = request.header("Range");
            if ("bytes=0-".equals(range)) {
                request = request.newBuilder().removeHeader("Range").build();
            }
            return client.newCall(request);
        };
    }

    /**
     * Builds a cache namespace from request headers without putting credentials into the cache
     * key. The namespace is shared by the foreground MediaSource and any future item-scoped
     * preload for the same immutable request snapshot.
     */
    static String cacheNamespace(Map<String, String> headers) {
        Map<String, String> sanitized = sanitizeHeaders(headers);
        String userAgent = removeUserAgentHeader(sanitized);
        if (userAgent != null) sanitized.put("User-Agent", userAgent);
        // No request identity was added: retain the existing URL/custom-key cache hits.
        if (sanitized.isEmpty()) return "";
        TreeMap<String, String> normalized = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        normalized.putAll(sanitized);
        boolean hasCaseVariants = normalized.size() != sanitized.size();
        // Media3 retains case variants until OkHttp builds the request. Do not guess which
        // credential wins or silently discard one when computing its cache identity.
        if (hasCaseVariants) normalized = new TreeMap<>(sanitized);
        StringBuilder value = new StringBuilder();
        value.append(hasCaseVariants ? 'D' : 'S');
        for (Map.Entry<String, String> entry : normalized.entrySet()) {
            String name = hasCaseVariants ? entry.getKey() : Ascii.toLowerCase(entry.getKey());
            // Length-prefix fields: cache lookup happens before HTTP validation, so newline
            // delimiters would allow even a rejected header to alias valid cached credentials.
            value.append(name.length()).append(':').append(name)
                    .append(entry.getValue().length()).append(':').append(entry.getValue());
        }
        return sha256(value.toString());
    }

    static CacheKeyFactory cacheKeyFactory(Map<String, String> headers) {
        String namespace = cacheNamespace(headers);
        return dataSpec -> cacheKey(namespace, dataSpec.key == null ? dataSpec.uri.toString() : dataSpec.key);
    }

    static String cacheKey(Map<String, String> headers, String resourceKey) {
        return cacheKey(cacheNamespace(headers), resourceKey);
    }

    private static String cacheKey(String namespace, String resourceKey) {
        return namespace.isEmpty() ? resourceKey : namespace + "|" + resourceKey;
    }

    /**
     * Gives Media3's PreCacheHelper an item-scoped view of the shared cache.  PreCacheHelper does
     * not expose CacheKeyFactory, so the scope has to be applied at the Cache boundary.  The
     * foreground CacheDataSource uses the same {@link #cacheKey(Map, String)} contract.
     */
    static Cache scopedCache(Map<String, String> headers) {
        return scopedCache(getCache(), headers);
    }

    static Cache scopedCache(Cache delegate, Map<String, String> headers) {
        return new ScopedCache(delegate, cacheNamespace(headers));
    }

    /**
     * The cache handed out while the real one is still building in the background.
     *
     * <p>Until publication every read is a miss and every write is refused, so
     * playback streams straight from upstream instead of waiting for the directory
     * scan and index load; the foreground data source is read-only with
     * FLAG_IGNORE_CACHE_ON_ERROR, and preload is separately gated off by
     * {@link #getCacheWriteDecision()} reporting no active capacity. Once the real
     * cache is published this same instance forwards to it, so an item that started
     * during the build picks up cache hits for its later segments, and a later
     * capacity rebuild is followed instead of pinning a released instance.</p>
     */
    private static final class DelegatingCache implements Cache {

        private Cache delegate() {
            return cache;
        }

        @Override
        public long getUid() {
            Cache delegate = delegate();
            return delegate == null ? 0 : delegate.getUid();
        }

        @Override
        public void release() {
            // The process cache is shared; only the capacity lifecycle releases it.
        }

        @Override
        public NavigableSet<CacheSpan> addListener(String key, Listener listener) {
            Cache delegate = delegate();
            return delegate == null ? Collections.emptyNavigableSet() : delegate.addListener(key, listener);
        }

        @Override
        public void removeListener(String key, Listener listener) {
            Cache delegate = delegate();
            if (delegate != null) delegate.removeListener(key, listener);
        }

        @Override
        public NavigableSet<CacheSpan> getCachedSpans(String key) {
            Cache delegate = delegate();
            return delegate == null ? Collections.emptyNavigableSet() : delegate.getCachedSpans(key);
        }

        @Override
        public Set<String> getKeys() {
            Cache delegate = delegate();
            return delegate == null ? Collections.emptySet() : delegate.getKeys();
        }

        @Override
        public long getCacheSpace() {
            Cache delegate = delegate();
            return delegate == null ? 0 : delegate.getCacheSpace();
        }

        @Override
        public CacheSpan startReadWrite(String key, long position, long length)
                throws InterruptedException, CacheException {
            Cache delegate = delegate();
            return delegate == null ? new CacheSpan(key, position, length)
                    : delegate.startReadWrite(key, position, length);
        }

        @Override
        public CacheSpan startReadWriteNonBlocking(String key, long position, long length)
                throws CacheException {
            Cache delegate = delegate();
            return delegate == null ? new CacheSpan(key, position, length)
                    : delegate.startReadWriteNonBlocking(key, position, length);
        }

        @Override
        public File startFile(String key, long position, long length) throws CacheException {
            Cache delegate = delegate();
            if (delegate == null) throw new CacheException("exo cache is still building");
            return delegate.startFile(key, position, length);
        }

        @Override
        public void commitFile(File file, long length) throws CacheException {
            Cache delegate = delegate();
            if (delegate == null) throw new CacheException("exo cache is still building");
            delegate.commitFile(file, length);
        }

        @Override
        public void releaseHoleSpan(CacheSpan holeSpan) {
            Cache delegate = delegate();
            if (delegate != null && holeSpan.isCached) delegate.releaseHoleSpan(holeSpan);
        }

        @Override
        public void removeResource(String key) {
            Cache delegate = delegate();
            if (delegate != null) delegate.removeResource(key);
        }

        @Override
        public void removeSpan(CacheSpan span) {
            Cache delegate = delegate();
            if (delegate != null && span.isCached) delegate.removeSpan(span);
        }

        @Override
        public boolean isCached(String key, long position, long length) {
            Cache delegate = delegate();
            return delegate != null && delegate.isCached(key, position, length);
        }

        @Override
        public long getCachedLength(String key, long position, long length) {
            Cache delegate = delegate();
            return delegate == null ? 0 : delegate.getCachedLength(key, position, length);
        }

        @Override
        public long getCachedBytes(String key, long position, long length) {
            Cache delegate = delegate();
            return delegate == null ? 0 : delegate.getCachedBytes(key, position, length);
        }

        @Override
        public void applyContentMetadataMutations(String key, ContentMetadataMutations mutations)
                throws CacheException {
            Cache delegate = delegate();
            if (delegate != null) delegate.applyContentMetadataMutations(key, mutations);
        }

        @Override
        public ContentMetadata getContentMetadata(String key) {
            Cache delegate = delegate();
            return delegate == null ? DefaultContentMetadata.EMPTY : delegate.getContentMetadata(key);
        }
    }

    private static final class ScopedCache implements Cache {

        private final Cache delegate;
        private final String namespace;
        private final String prefix;

        private ScopedCache(Cache delegate, String namespace) {
            this.delegate = delegate;
            this.namespace = namespace;
            this.prefix = namespace.isEmpty() ? "" : namespace + "|";
        }

        private String key(String rawKey) {
            return cacheKey(namespace, rawKey);
        }

        @Override
        public long getUid() {
            return delegate.getUid();
        }

        @Override
        public void release() {
            // The process cache is shared by foreground playback and other sessions.
        }

        @Override
        public NavigableSet<CacheSpan> addListener(String rawKey, Listener listener) {
            return delegate.addListener(key(rawKey), listener);
        }

        @Override
        public void removeListener(String rawKey, Listener listener) {
            delegate.removeListener(key(rawKey), listener);
        }

        @Override
        public NavigableSet<CacheSpan> getCachedSpans(String rawKey) {
            return delegate.getCachedSpans(key(rawKey));
        }

        @Override
        public Set<String> getKeys() {
            Set<String> keys = new TreeSet<>();
            for (String key : delegate.getKeys()) {
                if (key.startsWith(prefix)) keys.add(key.substring(prefix.length()));
            }
            return keys;
        }

        @Override
        public long getCacheSpace() {
            return delegate.getCacheSpace();
        }

        @Override
        public CacheSpan startReadWrite(String rawKey, long position, long length)
                throws InterruptedException, CacheException {
            return delegate.startReadWrite(key(rawKey), position, length);
        }

        @Override
        public CacheSpan startReadWriteNonBlocking(String rawKey, long position, long length)
                throws CacheException {
            return delegate.startReadWriteNonBlocking(key(rawKey), position, length);
        }

        @Override
        public File startFile(String rawKey, long position, long length) throws CacheException {
            return delegate.startFile(key(rawKey), position, length);
        }

        @Override
        public void commitFile(File file, long length) throws CacheException {
            delegate.commitFile(file, length);
        }

        @Override
        public void releaseHoleSpan(CacheSpan holeSpan) {
            delegate.releaseHoleSpan(holeSpan);
        }

        @Override
        public void removeResource(String rawKey) {
            delegate.removeResource(key(rawKey));
        }

        @Override
        public void removeSpan(CacheSpan span) {
            delegate.removeSpan(span);
        }

        @Override
        public boolean isCached(String rawKey, long position, long length) {
            return delegate.isCached(key(rawKey), position, length);
        }

        @Override
        public long getCachedLength(String rawKey, long position, long length) {
            return delegate.getCachedLength(key(rawKey), position, length);
        }

        @Override
        public long getCachedBytes(String rawKey, long position, long length) {
            return delegate.getCachedBytes(key(rawKey), position, length);
        }

        @Override
        public void applyContentMetadataMutations(String rawKey, ContentMetadataMutations mutations)
                throws CacheException {
            delegate.applyContentMetadataMutations(key(rawKey), mutations);
        }

        @Override
        public ContentMetadata getContentMetadata(String rawKey) {
            return delegate.getContentMetadata(key(rawKey));
        }
    }

    private static String sha256(String value) {
        try {
            // Preserve every code unit, including malformed headers that HTTP will reject.
            // UTF-8's replacement of unpaired surrogates would alias a literal '?' credential.
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < value.length(); i++) {
                hash.update((byte) (value.charAt(i) >>> 8));
                hash.update((byte) value.charAt(i));
            }
            byte[] digest = hash.digest();
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) result.append(String.format(Locale.ROOT, "%02x", item));
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("SHA-256 is required by the Android runtime", e);
        }
    }

    static Map<String, String> sanitizeHeaders(Map<String, String> headers) {
        Map<String, String> sanitized = new LinkedHashMap<>();
        if (headers == null || headers.isEmpty()) return sanitized;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) continue;
            String key = entry.getKey().trim();
            if (key.isEmpty()) continue;
            // 源站 headers 常带浏览器抄来的 Accept-Encoding，会杀掉 OkHttp 对
            // 清单的透明 gzip（整表体积放大 5-10 倍）。剔除后清单由 Bridge 加
            // gzip 并解压，分片仍被 OkHttpDataSource 强制 identity，语义完整。
            if ("Accept-Encoding".equalsIgnoreCase(key)) continue;
            sanitized.put(key, entry.getValue().trim());
        }
        return sanitized;
    }

    static String removeUserAgentHeader(Map<String, String> headers) {
        String userAgent = null;
        Iterator<Map.Entry<String, String>> iterator = headers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, String> entry = iterator.next();
            if (!"User-Agent".equalsIgnoreCase(entry.getKey())) continue;
            String value = entry.getValue().trim();
            if (!value.isEmpty()) userAgent = value;
            iterator.remove();
        }
        return userAgent;
    }
}
