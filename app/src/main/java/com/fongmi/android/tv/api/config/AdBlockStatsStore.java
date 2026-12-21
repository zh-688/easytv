package com.fongmi.android.tv.api.config;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.AdBlockStats;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.bean.RuleHitRecord;
import com.fongmi.android.tv.bean.UserAdRule;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.HlsManifestCleaner;
import com.fongmi.android.tv.utils.RuleIdUtil;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Prefers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 广告拦截统计存储
 * 存储于独立 prefs 文件 ad_block_stats（key 同名），JSON 对象；
 * 不进默认 prefs，避免整文件重写/冷启动加载被统计数据拖大。
 * 写入防抖合并（见 save），明细与计数 map 均有上限（见 trim）。
 */
public class AdBlockStatsStore {

    /** 独立 prefs 文件名；备份文件里仍以同名键出现（见 Backup）。 */
    public static final String PREF_NAME = "ad_block_stats";
    private static final String PREF_KEY = "ad_block_stats";
    private static final int MAX_LOGS = 1000;
    private static final int MAX_MAP_ENTRIES = 512;
    private static final long FLUSH_DELAY_MS = 2000;
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService flusher = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ad-block-stats-flush");
        thread.setDaemon(true);
        return thread;
    });
    private static AdBlockStats cache;
    private static ScheduledFuture<?> pendingFlush;

    /**
     * 加载统计数据
     */
    public static synchronized AdBlockStats load() {
        if (cache != null) return cache;
        try {
            String json = Prefers.named(PREF_NAME).getString(PREF_KEY, "");
            // 一次性迁移/清理：旧版把统计写在默认 prefs。默认 prefs 里
            // 还留有该键（旧版数据或旧备份恢复落盘）就以它为准搬进
            // 独立文件并删掉旧键；之后默认 prefs 不再出现这个键。
            String legacy = Prefers.getString(PREF_KEY, "");
            if (!TextUtils.isEmpty(legacy)) {
                json = legacy;
                Prefers.named(PREF_NAME).edit().putString(PREF_KEY, legacy).apply();
                Prefers.remove(PREF_KEY);
            }
            if (TextUtils.isEmpty(json)) {
                cache = new AdBlockStats();
                return cache;
            }
            cache = App.gson().fromJson(json, AdBlockStats.class);
            if (cache == null) cache = new AdBlockStats();
            trim(cache);
            return cache;
        } catch (Throwable e) {
            SpiderDebug.log("ad-block-stats", "load failed: %s", e.getMessage());
            cache = new AdBlockStats();
            return cache;
        }
    }

    /**
     * 保存统计数据（同步更新缓存，防抖合并后异步写入）。
     * 播放中每条广告切片都可能触发一次 record，原实现每次都全量
     * Gson 序列化并 apply；现在只标记待写，2 秒内多次调用合并为
     * 一次序列化+落盘。进程被杀最多丢最近 2 秒的统计增量。
     */
    public static void save(AdBlockStats stats) {
        if (stats == null) return;
        synchronized (AdBlockStatsStore.class) {
            cache = stats;
            if (pendingFlush != null) pendingFlush.cancel(false);
            pendingFlush = flusher.schedule(AdBlockStatsStore::flush, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** 立即落盘（reset 等不能等防抖的场景）。 */
    private static void flush() {
        AdBlockStats stats;
        synchronized (AdBlockStatsStore.class) {
            pendingFlush = null;
            stats = cache;
        }
        if (stats == null) return;
        try {
            trim(stats);
            Prefers.named(PREF_NAME).edit().putString(PREF_KEY, App.gson().toJson(stats)).apply();
        } catch (Exception e) {
            SpiderDebug.log("ad-block-stats", "save failed: %s", e.getMessage());
        }
    }

    /** 上限：明细条数与各计数 map 条目数，超限丢最旧明细/最小计数。 */
    private static void trim(AdBlockStats stats) {
        List<?> logs = stats.getBlockLogs();
        while (logs.size() > MAX_LOGS) logs.remove(logs.size() - 1);
        trimMap(stats.getSiteBlocked());
        trimMap(stats.getRuleCounts());
        trimMap(stats.getPipelineCounts());
    }

    private static void trimMap(Map<String, Long> map) {
        if (map == null || map.size() <= MAX_MAP_ENTRIES) return;
        map.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> entry.getValue() == null ? 0 : entry.getValue()))
                .limit(map.size() - MAX_MAP_ENTRIES)
                .map(Map.Entry::getKey)
                .collect(Collectors.toList())
                .forEach(map::remove);
    }

    /**
     * 记录一次拦截
     */
    public static void recordBlock(String siteKey, String ruleId) {
        recordBlock(siteKey, "OTHER", ruleId);
    }

    public static void recordBlock(String siteKey, String pipeline, String ruleId) {
        recordBlock(siteKey, pipeline, ruleId, "", 0);
    }

    public static void recordBlock(String siteKeyOrDomain, String pipeline, String ruleId,
                                   String adDomain, double segmentDurationSeconds) {
        SiteIdentity identity = resolveSiteIdentity(siteKeyOrDomain, adDomain);
        executor.execute(() -> {
            AdBlockStats stats = load();
            stats.incrementBlocks(identity.siteKey(), pipeline, ruleId, 1);
            stats.recordBlockLog(System.currentTimeMillis(), identity.siteKey(), identity.siteName(),
                    identity.siteDomain(), pipeline, adDomain, ruleId, 0, segmentDurationSeconds);
            save(stats);
        });
    }

    /** Records a complete HLS-cleaning result atomically on the existing stats executor. */
    public static void recordBlocks(String siteKey, Map<String, Long> ruleCounts, long fallbackCount) {
        recordBlocks(siteKey, "HLS", ruleCounts, fallbackCount);
    }

    public static void recordBlocks(String siteKey, String pipeline, Map<String, Long> ruleCounts, long fallbackCount) {
        recordBlocks(siteKey, pipeline, ruleCounts, fallbackCount, siteKey, 0);
    }

    public static void recordBlocks(String sourceName, String pipeline, Map<String, Long> ruleCounts,
                                    long fallbackCount, String adDomain, double totalDurationSeconds) {
        recordBlocks(sourceName, pipeline, ruleCounts, fallbackCount, adDomain,
                totalDurationSeconds, List.of());
    }

    public static void recordBlocks(String siteKeyOrDomain, String pipeline, Map<String, Long> ruleCounts,
                                    long fallbackCount, String siteDomain, double totalDurationSeconds,
                                    List<HlsManifestCleaner.RemovedSegment> removedSegments) {
        SiteIdentity identity = resolveSiteIdentity(siteKeyOrDomain, siteDomain);
        executor.execute(() -> {
            AdBlockStats stats = load();
            Map<String, Long> detailedCounts = new HashMap<>();
            if (ruleCounts != null) {
                for (Map.Entry<String, Long> entry : ruleCounts.entrySet()) {
                    long count = entry.getValue() == null ? 0 : Math.max(0, entry.getValue());
                    stats.incrementBlocks(identity.siteKey(), pipeline, entry.getKey(), count);
                    if (count > 0) detailedCounts.put(entry.getKey(), count);
                }
            }
            long safeFallbackCount = Math.max(0, fallbackCount);
            stats.incrementBlocks(identity.siteKey(), pipeline, "hls.legacy-fallback", safeFallbackCount);
            if (safeFallbackCount > 0) detailedCounts.put("hls.legacy-fallback", safeFallbackCount);

            long blockedAt = System.currentTimeMillis();
            if (removedSegments != null && !removedSegments.isEmpty()) {
                for (HlsManifestCleaner.RemovedSegment segment : removedSegments) {
                    stats.recordBlockLog(blockedAt, identity.siteKey(), identity.siteName(), identity.siteDomain(),
                            pipeline, segment.adDomain(), segment.ruleId(), segment.startSeconds(), segment.durationSec());
                }
            } else {
                stats.recordBlockLogs(blockedAt, identity.siteKey(), identity.siteName(), identity.siteDomain(),
                        pipeline, siteDomain, detailedCounts, totalDurationSeconds);
            }
            save(stats);
        });
    }

    private static SiteIdentity resolveSiteIdentity(String siteKeyOrDomain, String siteDomain) {
        if (!TextUtils.isEmpty(siteKeyOrDomain)) {
            try {
                Site site = VodConfig.get().getSite(siteKeyOrDomain);
                if (site != null && !site.isEmpty()) {
                    return new SiteIdentity(site.getKey(), site.getDisplayName(), siteDomain);
                }
            } catch (Throwable ignored) {
            }
        }
        SiteIdentity current = currentPlaybackSiteIdentity(siteDomain);
        if (!TextUtils.isEmpty(current.siteKey())) {
            return new SiteIdentity(current.siteKey(), current.siteName(), current.siteDomain());
        }
        String fallbackKey = TextUtils.isEmpty(siteKeyOrDomain) ? siteDomain : siteKeyOrDomain;
        String fallbackName = TextUtils.isEmpty(fallbackKey) ? current.siteName() : fallbackKey;
        return new SiteIdentity(fallbackKey, fallbackName, current.siteDomain());
    }

    public static String getRuleDisplayName(String ruleId) {
        RuleHitRecord record = new RuleHitRecord();
        fillRuleInfo(record, ruleId);
        return TextUtils.isEmpty(record.getRuleName()) ? ruleId : record.getRuleName();
    }

    private record SiteIdentity(String siteKey, String siteName, String siteDomain) {}

    /**
     * 当前播放会话的站点身份由 playback 侧维护。用注册回调读取，避免 {@code api} 依赖
     * {@code playback}：没人注册时返回空身份，调用方本就有「未知站点」兜底分支。
     */
    public static volatile PlaybackSiteIdentity playbackSiteIdentity;

    /** 三字段即可，不引用 playback 的类型；由 playback 注册时转换。 */
    public interface PlaybackSiteIdentity {
        String siteKey(String fallbackDomain);
        String siteName(String fallbackDomain);
        String siteDomain(String fallbackDomain);
    }

    private static SiteIdentity currentPlaybackSiteIdentity(String fallbackDomain) {
        PlaybackSiteIdentity fn = playbackSiteIdentity;
        if (fn == null) return new SiteIdentity("", "未知站点", fallbackDomain);
        return new SiteIdentity(fn.siteKey(fallbackDomain), fn.siteName(fallbackDomain), fn.siteDomain(fallbackDomain));
    }



    /**
     * 获取统计数据
     */
    public static AdBlockStats getStats() {
        return load();
    }

    /**
     * 获取指定站点的拦截次数
     */
    public static long getSiteBlockedCount(String siteKey) {
        return load().getSiteBlockedCount(siteKey);
    }

    /**
     * 获取 Top N 命中规则
     */
    public static List<RuleHitRecord> getTopRules(int limit) {
        AdBlockStats stats = load();
        Map<String, Long> ruleCounts = stats.getRuleCounts();
        if (ruleCounts.isEmpty()) return new ArrayList<>();

        // 收集所有规则信息
        Map<String, RuleHitRecord> records = new HashMap<>();
        for (Map.Entry<String, Long> entry : ruleCounts.entrySet()) {
            String ruleId = entry.getKey();
            long count = toLong(entry.getValue());

            RuleHitRecord record = new RuleHitRecord();
            record.setRuleId(ruleId);
            record.setHitCount(count);

            // 查找规则名称和来源
            fillRuleInfo(record, ruleId);

            records.put(ruleId, record);
        }

        // 按命中次数排序，返回 Top N
        return records.values().stream()
                .sorted(Comparator.comparingLong(RuleHitRecord::getHitCount).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * 填充规则信息（名称、来源）
     */
    private static void fillRuleInfo(RuleHitRecord record, String ruleId) {
        if ("hls.legacy-fallback".equals(ruleId)) {
            record.setRuleName("内置兜底规则（HLS 路径/文件名少数派、不连续短块）");
            record.setRuleSource("HLS");
            return;
        }

        for (HlsRuleConfig.Entry entry : HlsRuleConfig.getEntries()) {
            if (ruleId.equals(entry.id())) {
                record.setRuleName(TextUtils.isEmpty(entry.name()) ? entry.id() : entry.name());
                record.setRuleSource("HLS");
                return;
            }
        }

        if (fillConfiguredRuleInfo(record, ruleId, UserAdRuleStore.load(), RuleConfig.get().getDefaultRules())) return;

        // 未找到规则
        record.setRuleName("未知规则");
        record.setRuleSource("未知");
    }

    static boolean fillConfiguredRuleInfo(RuleHitRecord record, String ruleId,
                                          List<UserAdRule> userRules, List<Rule> defaultRules) {
        // WebView 日志使用 UUID；HLS 清理日志使用由同一自定义规则生成的 legacy 指纹。
        for (UserAdRule rule : userRules) {
            if (ruleId.equals(rule.getId()) || ruleId.equals(HlsRuleConfig.legacyRuleId(rule.toRule()))) {
                record.setRuleName(rule.getName());
                record.setRuleSource("ai".equals(rule.getSource()) ? "AI" : "手动");
                return true;
            }
        }

        // 默认规则兼容 WebView 的原始指纹与 HLS 的 legacy 指纹。
        for (Rule rule : defaultRules) {
            String id = RuleIdUtil.computeRuleId(rule);
            if (ruleId.equals(id) || ruleId.equals(HlsRuleConfig.legacyRuleId(rule))) {
                record.setRuleName(rule.getName());
                record.setRuleSource("默认");
                return true;
            }
        }
        return false;
    }

    /**
     * 重置统计
     */
    public static void reset() {
        executor.execute(() -> {
            synchronized (AdBlockStatsStore.class) {
                cache = new AdBlockStats();
                if (pendingFlush != null) pendingFlush.cancel(false);
                pendingFlush = null;
            }
            // 清零不能等防抖：进程被杀后旧统计复活比丢增量更误导。
            flush();
        });
    }

    /**
     * 清空缓存（用于测试）
     */
    public static void clearCache() {
        synchronized (AdBlockStatsStore.class) {
            cache = null;
            if (pendingFlush != null) pendingFlush.cancel(false);
            pendingFlush = null;
        }
    }

    /**
     * 安全地将 Map 中的值转为 long。
     * Gson 在泛型签名缺失时可能把数字反序列化为 Double，直接拆箱会 ClassCastException，此处兼容处理。
     */
    private static long toLong(Object value) {
        if (value instanceof Number) return ((Number) value).longValue();
        return 0L;
    }
}
