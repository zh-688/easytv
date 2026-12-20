package com.fongmi.android.tv.player.exo;

import androidx.annotation.Nullable;

import com.github.catvod.utils.Prefers;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * HLS 清单分类（起播 OSD 注记）与旧编码学习记录清理。
 *
 * <p>起播编码不记了（2026-12-20 用户决定）：旧实现按清单 host 学习真实
 * codecs 并在下次注入/包装，注入的默认 CODECS 又会被当真实值学习回写
 * （自毒），且同一 host 多种编码（Beeg）按站记必然记不准。现改为每次
 * 起播现解析：master 自带 CODECS 时照常走 Media3 chunkless 准备；
 * master 缺 CODECS 或直达 media 清单时不注入猜测 CODECS、不合成包装，
 * 轨道 format 由首分片 extractor 现解析，sample queue 门控由
 * {@link HlsGatingExtractorFactory} 的合成占位 format 解除、真实
 * format 到达后覆盖。清单内容在此只分类、不改写，master 下层 variant
 * 更不会被包装成 master（2026-12-19 AV01/Beeg 解析失败的根因之一）。
 */
public final class HlsChunklessCodecs {

    /**
     * 门控 extractor 合成占位 format 用的名义 codecs。只解除 sample queue
     * format 门控：合成 format 下不入队任何样本，extractor 恒在首个样本前
     * 发真实 format 覆盖它，解码器不会按此初始化；不写清单、不落盘。
     */
    static final String DEFAULT_CODECS = "avc1.640028,mp4a.40.2";

    private static final String[] VIDEO_CODEC_PREFIXES =
            {"avc1", "avc3", "hev1", "hvc1", "vp08", "vp09", "av01", "dvh1", "dvhe", "mp4v"};

    // 旧编码学习/负记忆 prefs 键（负记忆历经 v1..v5 整表丢弃重来，设备上
    // 可能残留任一版）。升级后首次起播即删除；Backup 的 DEAD_PREFS 同步
    // 列入，旧备份恢复/同步也不会把毒数据带回来。
    private static final String[] LEGACY_PREF_KEYS = {
            "hls_chunkless_codecs_v1",
            "hls_chunkless_generic_disabled_v1",
            "hls_chunkless_generic_disabled_v2",
            "hls_chunkless_generic_disabled_v3",
            "hls_chunkless_generic_disabled_v4",
            "hls_chunkless_generic_disabled_v5"};
    private static final AtomicBoolean LEGACY_CLEARED = new AtomicBoolean(false);

    private HlsChunklessCodecs() {
    }

    /** 删除旧学习记录（每进程一次；prefs 未就绪时下次起播重试）。 */
    public static void clearLegacyLearning() {
        if (LEGACY_CLEARED.get()) return;
        try {
            for (String key : LEGACY_PREF_KEYS) {
                if (Prefers.contains(key)) Prefers.remove(key);
            }
            LEGACY_CLEARED.set(true);
        } catch (RuntimeException ignored) {
            // Init context 未就绪等：不置位，下一次清单/门控创建时再清。
        }
    }

    /**
     * 给一份已清洗清单分类，注记供起播 OSD 显示 chunkless 是否可用。
     * 只读不改：缺 CODECS 时现解析首分片真实 format，不注入猜测值。
     */
    static String classify(@Nullable String manifest) {
        clearLegacyLearning();
        if (manifest == null || !manifest.contains("#EXTM3U")) return "清单:未知";
        if (manifest.contains("#EXT-X-STREAM-INF")) {
            boolean anyVariant = false;
            boolean anyMissingCodecs = false;
            boolean anyHasCodecs = false;
            for (String line : manifest.split("\n", -1)) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("#EXT-X-STREAM-INF")) continue;
                anyVariant = true;
                if (trimmed.toUpperCase(Locale.ROOT).contains("CODECS=")) {
                    anyHasCodecs = true;
                } else {
                    anyMissingCodecs = true;
                }
            }
            if (!anyVariant) return "清单:master(无variant)";
            if (!anyMissingCodecs) return "清单:master有CODECS";
            return anyHasCodecs ? "清单:master部分CODECS现解析" : "清单:master无CODECS现解析";
        }
        if (manifest.contains("#EXTINF")) {
            return manifest.contains("#EXT-X-ENDLIST") ? "清单:media现解析" : "清单:media直播";
        }
        return "清单:未知";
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
}
