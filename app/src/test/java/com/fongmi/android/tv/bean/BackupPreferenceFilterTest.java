package com.fongmi.android.tv.bean;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.Assert.assertTrue;

/**
 * 防漏登记：扫描生产源码里写进默认 prefs 的设置键，断言每个键都已在
 * {@link Backup} 分类（白名单 / 死键 / 安全本地 / 设备本地 / 前缀规则），
 * 而不是落到爬虫兜底。新增设置键未登记时本测试失败，迫使作者先想清楚
 * 它随哪一类同步、要不要带凭据，而不是默认被当成爬虫数据带走。
 */
public class BackupPreferenceFilterTest {

    /** Prefers / SettingSource 的字面量键。 */
    private static final Pattern PREF_CALL = Pattern.compile(
            "(?:Prefers|SettingSource\\.current\\(\\))"
                    + "\\.(?:get\\w*|put\\w*|remove|contains)\\(\\s*\"([^\"]+)\"");

    /** KEY_* / *_KEY 字符串常量（其中混有非 prefs 键，见 EXCLUSIONS）。 */
    private static final Pattern KEY_CONSTANT = Pattern.compile(
            "\\b(?:KEY_\\w+|\\w+_KEY)\\s*=\\s*\"([^\"]+)\"");

    private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]+)\"");

    /**
     * 误报排除名单：这些常量不是默认 prefs 键。新增排除必须写明理由，
     * 不许用排除名单掩盖真漏登记的设置键。
     */
    private static final Map<String, String> EXCLUSIONS = Map.of(
            // Intent extra，不是 prefs
            "play_flag_key", "VideoActivityPhone EXTRA_PLAY_FLAG_KEY",
            "resume_history_key", "VideoActivityPhone EXTRA_RESUME_HISTORY_KEY",
            "detail_vod_cache_key", "VideoActivityPhone EXTRA_DETAIL_VOD_CACHE_KEY",
            "origin_history_key", "OriginHistoryPlayback EXTRA_KEY",
            // savedInstanceState 键，不是 prefs
            "playback:ownershipKey", "PlaybackActivity STATE_PLAYBACK_KEY",
            // HLS 规则 id，不是 prefs
            "hls.legacy-fallback", "HlsRuleConfig LEGACY_FALLBACK_KEY",
            // 运行时身份键的命名空间前缀，不落盘
            "webhtv-exo-decoder-key-v1:", "ExoDecoderRuntimeKey KEY_NAMESPACE",
            "webhtv-ijk-runtime-key-v1:", "IjkRuntimeProfileKey KEY_NAMESPACE");

    @Test
    public void everySourcePreferenceKeyIsClassified() throws Exception {
        Map<String, Set<String>> keys = scanPreferenceKeys();
        // 扫描本身失效（路径不对/正则写坏）时不能假绿。
        assertTrue("scan found only " + keys.size() + " keys", keys.size() > 200);

        Set<String> unclassified = new TreeSet<>();
        for (Map.Entry<String, Set<String>> entry : keys.entrySet()) {
            if (EXCLUSIONS.containsKey(entry.getKey())) continue;
            if (!Backup.isClassified(entry.getKey())) {
                unclassified.add(entry.getKey() + " <- " + entry.getValue());
            }
        }
        assertTrue("unclassified preference keys (register in Backup "
                + "APP_PREFS/DEAD_PREFS/SECURITY_LOCAL_PREFS/DEVICE_LOCAL_PREFS "
                + "or a prefix rule): " + unclassified, unclassified.isEmpty());
    }

    private static Map<String, Set<String>> scanPreferenceKeys() throws Exception {
        Path root = sourceRoot();
        Map<String, Set<String>> keys = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                collect(keys, PREF_CALL, text, file);
                collect(keys, KEY_CONSTANT, text, file);
                if (file.getFileName().toString().equals("SettingKeys.java")) {
                    collect(keys, STRING_LITERAL, text, file);
                }
            }
        }
        return keys;
    }

    private static void collect(Map<String, Set<String>> keys, Pattern pattern,
                                String text, Path file) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            keys.computeIfAbsent(matcher.group(1), k -> new TreeSet<>())
                    .add(file.getFileName().toString());
        }
    }

    /** 单元测试工作目录通常是 app 模块目录；从仓库根跑时退到 app/ 前缀。 */
    private static Path sourceRoot() {
        for (String candidate : new String[]{
                "src/main/java", "app/src/main/java"}) {
            Path path = Path.of(candidate);
            if (Files.isDirectory(path)) return path;
        }
        throw new IllegalStateException("cannot locate app/src/main/java from "
                + Path.of("").toAbsolutePath());
    }
}
