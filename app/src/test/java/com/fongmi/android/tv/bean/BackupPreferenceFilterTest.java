package com.fongmi.android.tv.bean;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class BackupPreferenceFilterTest {

    @Test
    public void webHomeExtensionPreferencesFollowWebHomeOption() {
        SyncOptions webHomeOnly = new SyncOptions().config(false).spider(false).webHome(true).settings(false);
        SyncOptions spiderOnly = new SyncOptions().config(false).spider(true).webHome(false).settings(false);

        assertTrue(Backup.include("web_home_extension", webHomeOnly));
        assertTrue(Backup.include("web_home_extension_user_sources", webHomeOnly));
        assertTrue(Backup.include("web_home_ext_enabled_123", webHomeOnly));

        assertFalse(Backup.include("web_home_extension", spiderOnly));
        assertFalse(Backup.include("web_home_extension_user_sources", spiderOnly));
        assertFalse(Backup.include("web_home_ext_enabled_123", spiderOnly));
    }

    @Test
    public void unrelatedWebHomeDisplaySettingRemainsAnAppSetting() {
        SyncOptions webHomeOnly = new SyncOptions().config(false).spider(false).webHome(true).settings(false);
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);

        assertFalse(Backup.include("web_home_fullscreen", webHomeOnly));
        assertFalse(Backup.include("web_home_theme_enabled", webHomeOnly));
        assertFalse(Backup.include("web_home_theme_url", webHomeOnly));
        assertTrue(Backup.include("web_home_fullscreen", settingsOnly));
        assertTrue(Backup.include("web_home_theme_enabled", settingsOnly));
        assertTrue(Backup.include("web_home_theme_url", settingsOnly));
        assertFalse(Backup.include("web_home_theme_trusted_url", settingsOnly));
    }

    @Test
    public void episodeHistoryFollowsSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions spiderOnly = new SyncOptions().config(false).spider(true).webHome(false).settings(false);

        assertTrue(Backup.include("episode_history", settingsOnly));
        assertFalse(Backup.include("episode_history", spiderOnly));
    }

    @Test
    public void touchOptimizationFollowsSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions spiderOnly = new SyncOptions().config(false).spider(true).webHome(false).settings(false);

        assertTrue(Backup.include("touch_optimized", settingsOnly));
        assertFalse(Backup.include("touch_optimized", spiderOnly));
    }

    @Test
    public void playbackOverlayFollowsSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions spiderOnly = new SyncOptions().config(false).spider(true).webHome(false).settings(false);

        assertTrue(Backup.include("playback_overlay_enabled", settingsOnly));
        assertFalse(Backup.include("playback_overlay_enabled", spiderOnly));
    }

    @Test
    public void appearanceModeAndThemeProfileFollowSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions spiderOnly = new SyncOptions().config(false).spider(true).webHome(false).settings(false);

        for (String key : new String[]{
                "theme_mode", "theme_profile_v2_json",
                "theme_profile_v2_last_good", "theme_profile_v2_schema"}) {
            assertTrue(key, Backup.include(key, settingsOnly));
            assertFalse(key, Backup.include(key, spiderOnly));
        }
    }

    @Test
    public void githubProxyPreferencesFollowSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions webHomeOnly = new SyncOptions().config(false).spider(false).webHome(true).settings(false);

        assertTrue(Backup.include("github_proxy", settingsOnly));
        assertTrue(Backup.include("github_proxy_enabled", settingsOnly));
        assertTrue(Backup.include("github_proxy_mode", settingsOnly));
        assertFalse(Backup.include("github_proxy", webHomeOnly));
        assertFalse(Backup.include("github_proxy_enabled", webHomeOnly));
        assertFalse(Backup.include("github_proxy_mode", webHomeOnly));
    }

    @Test
    public void manifestCountCoversSourcesSwitchAndPerExtensionState() {
        Backup backup = new Backup();
        backup.setPrefers(Map.of(
                "web_home_extension", true,
                "web_home_extension_user_sources", "[{\"id\":\"one\"},{\"id\":\"two\"}]",
                "web_home_ext_enabled_123", false,
                "unrelated", "value"
        ));

        assertEquals(3, backup.getWebHomeExtensionPreferenceCount());
        assertEquals(2, backup.getWebHomeExtensionSourceCount());
    }

    @Test
    public void serverAccessTokenNeverLeavesDevice() {
        SyncOptions everything = new SyncOptions()
                .config(true)
                .spider(true)
                .webHome(true)
                .settings(true);

        // 本地 HTTP 服务令牌只属于本机：任何同步选项都不带走，
        // 全量备份写出与恢复落盘共用的 stripExcluded 也必须剔除。
        assertFalse(Backup.include("server_access_token", everything));
        assertTrue(Backup.isClassified("server_access_token"));
        Map<String, Object> source = new HashMap<>();
        source.put("server_access_token", "secret");
        source.put("server_lan", true);
        source.put("theme_mode", 1);
        Map<String, Object> stripped = Backup.stripExcluded(source);
        assertFalse(stripped.containsKey("server_access_token"));
        assertFalse(stripped.containsKey("server_lan"));
        assertTrue(stripped.containsKey("theme_mode"));
    }

    @Test
    public void playbackExperimentStateRemainsDeviceLocal() {
        SyncOptions everything = new SyncOptions()
                .config(true)
                .spider(true)
                .webHome(true)
                .settings(true);

        assertFalse(Backup.include("playback_experiment_schema", everything));
        assertFalse(Backup.include("playback_experiment_enabled", everything));
        assertFalse(Backup.include("playback_experiment_exo", everything));
        assertFalse(Backup.include("playback_experiment_mpv", everything));
        assertFalse(Backup.include("playback_experiment_ijk", everything));
        assertFalse(Backup.include(
                "playback_experiment_exo_frame_schema", everything));
        assertFalse(Backup.include(
                "playback_experiment_exo_frame_device", everything));
        assertFalse(Backup.include(
                "playback_experiment_exo_frame_unit", everything));
        assertFalse(Backup.include(
                "playback_experiment_profile_ab_schema", everything));
        assertFalse(Backup.include(
                "playback_experiment_profile_ab_device", everything));
        assertFalse(Backup.include(
                "playback_experiment_profile_ab_enabled", everything));
        assertFalse(Backup.include(
                "playback_experiment_profile_ab_samples_v1", everything));
        assertFalse(Backup.include(
                "playback_performance_profile_merge_schema", everything));
        assertFalse(Backup.include(
                "playback_performance_profile_merge_rolled_back",
                everything));
        assertFalse(Backup.include(
                "playback_performance_profile_merge_migrated_mask",
                everything));
        assertFalse(Backup.include(
                "playback_performance_profile_auto_light_v1",
                everything));
        assertFalse(Backup.include(
                "playback_experiment_lightweight_assessment_schema",
                everything));
        assertFalse(Backup.include(
                "playback_experiment_lightweight_assessment_device",
                everything));
        assertFalse(Backup.include(
                "playback_experiment_lightweight_assessment_enabled",
                everything));
        assertFalse(Backup.include(
                "playback_experiment_lightweight_assessment_samples_v1",
                everything));
    }

    @Test
    public void dynamicNetworkProtectionFollowsSettingsBackupButRetiredConsentDoesNot() {
        SyncOptions everything = new SyncOptions()
                .config(true)
                .spider(true)
                .webHome(true)
                .settings(true);

        assertTrue(Backup.include(
                "perf_exo_network_protection_mode", everything));
        assertFalse(Backup.include(
                "perf_exo_single_rate_rescue_enabled_v1", everything));
    }

    @Test
    public void themeProfilePreferencesFollowSettingsOption() {
        SyncOptions settingsOnly = new SyncOptions().config(false).spider(false).webHome(false).settings(true);
        SyncOptions webHomeOnly = new SyncOptions().config(false).spider(false).webHome(true).settings(false);

        // The B-safe profile is persisted under the v2 keys only: the legacy v1
        // `theme_profile_*` keys are deliberately never reused as a current profile.
        // But theme_profile_json is still the migration source
        // (ThemeProfileStore.migrateLegacy reads it when no v2 profile exists), so
        // like update_github_proxy it must travel with settings: restoring an old
        // backup has to land it for the migration to run. It must not fall through
        // to spider data either.
        assertTrue(Backup.include("theme_profile_v2_json", settingsOnly));
        assertTrue(Backup.include("theme_profile_v2_last_good", settingsOnly));
        assertTrue(Backup.include("theme_profile_v2_schema", settingsOnly));
        assertTrue(Backup.include("theme_mode", settingsOnly));
        assertFalse(Backup.include("theme_profile_v2_json", webHomeOnly));
        assertTrue(Backup.include("theme_profile_json", settingsOnly));
        assertFalse(Backup.include("theme_profile_json", webHomeOnly));
    }

    @Test
    public void updateDownloadSettingsFollowAppSettingsSync() {
        SyncOptions settings = new SyncOptions().config(false).spider(false).settings(true);

        assertTrue(Backup.include("interface_failover_mode", settings));
        assertTrue(Backup.include("interface_order_vod", settings));
        assertTrue(Backup.include("update_source", settings));
        // 旧键仍要备份：恢复到新版后 Setting.migrateLegacyGithubProxy() 靠它们把
        // 用户当年的代理选择迁成 github_proxy 多源列表，剔掉就等于丢弃而非迁移。
        assertTrue(Backup.include("update_github_proxy", settings));
        assertTrue(Backup.include("update_github_proxy_url", settings));
        assertTrue(Backup.include("update_github_proxy_mode", settings));
        assertTrue(Backup.include("update_oci_mirror", settings));
        assertTrue(Backup.include("update_oci_mirror_url", settings));
        assertFalse(Backup.include("update_channel", settings));
        assertFalse(Backup.include("update_fallback", settings));
    }

    @Test
    public void credentialsAreStrippedFromBackupByDefault() {
        Map<String, Object> source = new HashMap<>();
        source.put("shell_proxy_url", "socks5://user:pass@127.0.0.1:1080");
        source.put("shell_proxy", true);
        source.put("login_state_paths", "app/shared_prefs/x.xml");
        source.put("login_state_snapshot", "{}");
        source.put("quark_cookie", "ck-value");
        source.put("site_token_abc", "token-value");
        source.put("spider_plain_setting", "keep");
        source.put("tmdb_config", "{\"apiKey\":\"k1\",\"apikey\":\"k1\",\"accessToken\":\"t1\","
                + "\"omdbApiKey\":\"o1\",\"language\":\"zh-CN\",\"proxyBase\":\"https://user:pass@proxy.example\"}");
        source.put("playback_remote_sync_config",
                "[{\"id\":\"a\",\"name\":\"n\",\"url\":\"https://example.com/?token=abc\",\"token\":\"tok\"}]");
        source.put("playback_webhook_config",
                "[{\"id\":\"w\",\"url\":\"https://example.com/hook\",\"token\":\"tok\",\"secret\":\"sec\",\"keyId\":\"kid\"}]");
        source.put("github_proxy", "https://user:pass@proxy.example/");
        source.put("theme_mode", 1);

        Map<String, Object> stripped = Backup.stripCredentials(source);

        assertFalse(stripped.containsKey("shell_proxy_url"));
        assertFalse(stripped.containsKey("login_state_paths"));
        assertFalse(stripped.containsKey("login_state_snapshot"));
        assertFalse(stripped.containsKey("quark_cookie"));
        assertFalse(stripped.containsKey("site_token_abc"));
        // 普通设置不误伤
        assertEquals(true, stripped.get("shell_proxy"));
        assertEquals("keep", stripped.get("spider_plain_setting"));
        assertEquals(1, stripped.get("theme_mode"));
        String tmdb = (String) stripped.get("tmdb_config");
        assertFalse(tmdb.contains("k1"));
        assertFalse(tmdb.contains("t1"));
        assertFalse(tmdb.contains("o1"));
        assertFalse(tmdb.contains("user:pass"));
        assertTrue(tmdb.contains("zh-CN"));
        String remote = (String) stripped.get("playback_remote_sync_config");
        assertFalse(remote.contains("tok"));
        assertFalse(remote.contains("token=abc"));
        assertTrue(remote.contains("\"a\""));
        String webhook = (String) stripped.get("playback_webhook_config");
        assertFalse(webhook.contains("tok"));
        assertFalse(webhook.contains("sec"));
        assertFalse(webhook.contains("kid"));
        assertTrue(webhook.contains("example.com/hook"));
        assertEquals("https://proxy.example/", stripped.get("github_proxy"));
    }

    @Test
    public void syncStripsCredentialsUnlessLoginStateChecked() {
        Map<String, Object> source = new HashMap<>();
        source.put("tmdb_config", "{\"apiKey\":\"k1\",\"language\":\"zh-CN\"}");
        source.put("quark_cookie", "ck-value");
        source.put("login_state_paths", "app/x");
        source.put("theme_mode", 1);
        SyncOptions noLogin = new SyncOptions().config(true).spider(true).settings(true).loginState(false);
        SyncOptions withLogin = new SyncOptions().config(true).spider(true).settings(true).loginState(true);

        Map<String, Object> stripped = Backup.filter(source, noLogin);
        assertFalse(((String) stripped.get("tmdb_config")).contains("k1"));
        assertFalse(stripped.containsKey("quark_cookie"));
        assertFalse(stripped.containsKey("login_state_paths"));
        assertEquals(1, stripped.get("theme_mode"));

        Map<String, Object> full = Backup.filter(source, withLogin);
        assertTrue(((String) full.get("tmdb_config")).contains("k1"));
        assertEquals("ck-value", full.get("quark_cookie"));
        assertEquals("app/x", full.get("login_state_paths"));
    }

    @Test
    public void restorePreservesLocalCredentialsWhenBackupHasNone() {
        Map<String, Object> incoming = new HashMap<>();
        incoming.put("tmdb_config", "{\"language\":\"zh-TW\"}");
        incoming.put("playback_webhook_config", "[{\"id\":\"w\",\"url\":\"https://example.com/hook\"}]");
        Map<String, Object> current = new HashMap<>();
        current.put("tmdb_config", "{\"apiKey\":\"mine\",\"language\":\"zh-CN\"}");
        current.put("playback_webhook_config", "[{\"id\":\"w\",\"token\":\"mytok\"},{\"id\":\"other\",\"token\":\"nope\"}]");
        current.put("shell_proxy_url", "socks5://user:pass@127.0.0.1:1080");
        current.put("login_state_paths", "app/x");
        current.put("quark_cookie", "ck-value");

        Backup.mergeCredentials(incoming, current);

        assertTrue(((String) incoming.get("tmdb_config")).contains("mine"));
        assertTrue(((String) incoming.get("tmdb_config")).contains("zh-TW"));
        assertTrue(((String) incoming.get("playback_webhook_config")).contains("mytok"));
        assertEquals("socks5://user:pass@127.0.0.1:1080", incoming.get("shell_proxy_url"));
        assertEquals("app/x", incoming.get("login_state_paths"));
        assertEquals("ck-value", incoming.get("quark_cookie"));
    }

    @Test
    public void restoreWithCredentialsOverwritesLocalOnes() {
        // 含凭据的旧备份照常恢复：非空值覆盖本机
        Map<String, Object> incoming = new HashMap<>();
        incoming.put("tmdb_config", "{\"apiKey\":\"theirs\"}");
        incoming.put("shell_proxy_url", "socks5://other:pass@127.0.0.1:1081");
        Map<String, Object> current = new HashMap<>();
        current.put("tmdb_config", "{\"apiKey\":\"mine\"}");
        current.put("shell_proxy_url", "socks5://user:pass@127.0.0.1:1080");

        Backup.mergeCredentials(incoming, current);

        assertTrue(((String) incoming.get("tmdb_config")).contains("theirs"));
        assertEquals("socks5://other:pass@127.0.0.1:1081", incoming.get("shell_proxy_url"));
    }

    private static SyncOptions everything() {
        return new SyncOptions().config(true).spider(true).webHome(true)
                .settings(true).search(true).loginState(true).mpvConfig(true);
    }

    private static SyncOptions settingsOnly() {
        return new SyncOptions().config(false).spider(false).webHome(false).settings(true);
    }

    @Test
    public void deadKeysOfRemovedFeaturesNeverSyncOrRestore() {
        // 已删功能死键：逐键列明。旧 AI 分组/广告规则是活数据，不在此列（见下）。
        String[] dead = {
                "ai_config", "ai_ad_detection", "ai_recommendation", "ai_title_extraction",
                "ai_group_rule_privacy_ack_v1",
                "subtitle_ai_chunk_count", "subtitle_ai_max_concurrency", "subtitle_realtime_model",
                "git_cloud_accounts", "git_cloud_favorite_repos",
                "theme_color_enabled", "auto_skip_intro_outro",
                "karaoke_basic_pitch_tflite", "play_back_to_detail",
                "danmaku_show_scroll", "danmaku_show_top", "danmaku_show_bottom",
                "danmaku_show_reverse", "danmaku_show_positioned",
                "danmaku_show_subtitle", "danmaku_show_special"};
        Map<String, Object> source = new HashMap<>();
        for (String key : dead) {
            assertFalse(key, Backup.include(key, everything()));
            source.put(key, "legacy");
        }
        source.put("theme_mode", 1);
        // 备份写出与恢复落盘共用 stripExcluded：死键两头都不出现
        assertEquals(Set.of("theme_mode"), Backup.stripExcluded(source).keySet());
    }

    @Test
    public void liveGroupAndAdRulesAreKeptAsSettings() {
        for (String key : new String[]{"ai_group_rules", "user_group_rules", "user_ad_rules",
                "imported_ad_rule_candidates", "disabled_group_rule_ids"}) {
            assertTrue(key, Backup.include(key, settingsOnly()));
            assertFalse(key, Backup.include(key,
                    new SyncOptions().config(false).spider(true).settings(false)));
        }
    }

    @Test
    public void lanDiscoveryAndSubtitleTokensNeverLeaveTheDevice() {
        // 安全决定：局域网管理/设备发现开关与字幕源 token（subtitle_source_environment
        // 内含 ASSRT_TOKEN）默认不同步、不进备份、恢复不落盘。
        String[] local = {"server_lan", "nsd_discovery", "subtitle_assrt_token",
                "subtitle_source_environment", "plugin_environment"};
        Map<String, Object> source = new HashMap<>();
        for (String key : local) {
            assertFalse(key, Backup.include(key, everything()));
            source.put(key, "secret-or-switch");
        }
        source.put("language", 0);
        assertEquals(Set.of("language"), Backup.stripExcluded(source).keySet());
    }

    @Test
    public void deviceLocalStateDoesNotSync() {
        for (String key : new String[]{
                "ad_block_stats", "site_health", "following_work_cleaned",
                "audio_mini_player_x", "desktop_lyrics_y", "player_brightness",
                "crash_restart_skip_config_once", "mpv_vulkan_stable_environment_v1",
                "cache_mgmt_schema_version", "multi_thread_proxy_schema_version",
                "perf_pause_preload_policy_v2_migrated", "player_button_hidden_seeded",
                "web_home_startup_chrome", "web_home_theme_trusted_url",
                "audio_lyric_0123456789abcdef", "plugin_chip_pos:slot1"}) {
            assertFalse(key, Backup.include(key, everything()));
        }
        // 但全量备份保留设备本地状态（stripExcluded 只剔死键与安全本地键）
        assertTrue(Backup.stripExcluded(Map.of("player_brightness", 0.5f))
                .containsKey("player_brightness"));
        // 调试日志开关/分类是设备本地：不同步，全量备份保留
        assertFalse(Backup.include("debug_log", everything()));
        assertFalse(Backup.include("debug_log_categories", everything()));
        assertTrue(Backup.stripExcluded(Map.of("debug_log", true)).containsKey("debug_log"));
    }

    @Test
    public void auditedSettingsAreNotSpiderData() {
        // 审计补齐的在用设置键：内核/语言/界面大小/搜索/字幕等必须随「设置」走，
        // 不能再落到爬虫兜底。
        for (String key : new String[]{
                "player", "language", "ui_scale", "site_column", "episode_column",
                "search_ui", "search_thread", "search_similarity", "search_result_sort",
                "search_detail_page", "search_scope_mode",
                "subtitle_preferred_language", "subtitle_auto_match", "subtitle_manual_source",
                "intro_skip_mode", "intro_skip_kinds", "home_button", "home_history",
                "live_list_style", "live_source_fallback", "auto_backup", "csp_warmup",
                "tmdb_match_mode", "tmdb_detail_style",
                "audio_playlists", "comic_source_config", "novel_source_config",
                "plugin_source_config", "recommendation_not_interested",
                "cache_mgmt_limit_exo", "cache_mgmt_retention_days",
                "lut_preset", "lut_favorites", "perf_dv7_hdr10_fallback", "perf_deferred_cues",
                "multi_thread_proxy_enabled", "multi_thread_proxy_domain_rules",
                "audio_lyric_offset_0123456789abcdef", "karaoke_mode", "desktop_lyrics"}) {
            assertTrue(key, Backup.include(key, settingsOnly()));
            assertFalse(key, Backup.include(key,
                    new SyncOptions().config(false).spider(true).settings(false)));
        }
    }

    @Test
    public void cidKeyedSiteOrderFollowsConfig() {
        SyncOptions configOnly = new SyncOptions().config(true).spider(false).settings(false);
        assertTrue(Backup.include("site_dialog_order_3", configOnly));
        assertTrue(Backup.include("site_group_order_3", configOnly));
        assertFalse(Backup.include("site_dialog_order_3", settingsOnly()));
    }

    /**
     * 防漏：扫描源码里所有 Prefers/SettingSource 的键名（字面量与可解析的
     * static final String 常量，含 PREFIX + "x" 拼接），每一个都必须已被
     * Backup 明确分类；未分类的新设置键会落到爬虫兜底，这里直接失败。
     * 新增键时请登记到 APP_PREFS / DEVICE_LOCAL_PREFS / SECURITY_LOCAL_PREFS
     * 或前缀规则，并说明理由。动态拼键的文件在 DYNAMIC_KEY_FILES 里逐个豁免并注明
     * 其键形；豁免失效（文件不再有未解析调用）也会失败，避免豁免名单烂掉。
     */
    @Test
    public void everyPreferenceKeyInSourceIsClassified() throws Exception {
        Map<String, String> unclassified = new TreeMap<>();
        Set<String> dynamicFilesSeen = new java.util.TreeSet<>();
        for (Path file : mainJavaFiles()) {
            String source = stripComments(Files.readString(file, StandardCharsets.UTF_8));
            Map<String, String> constants = constantsOf(file, source);
            Matcher calls = PREF_CALL.matcher(source);
            while (calls.find()) {
                String arg = calls.group(1).trim();
                String[] parts = arg.split("\\+");
                String head = resolve(parts[0].trim(), constants);
                if (head == null) {
                    dynamicFilesSeen.add(file.getFileName().toString());
                    continue;
                }
                // 动态后缀时用探针键验证前缀分类
                String key = parts.length > 1 ? head + "probe" : head;
                if (!Backup.isClassified(key)) {
                    unclassified.put(key, file.getFileName().toString());
                }
            }
        }
        if (!unclassified.isEmpty()) {
            fail("未分类的设置键（会错分到爬虫数据），请登记到 Backup 的名单/前缀规则: "
                    + unclassified);
        }
        Set<String> unexpectedDynamic = new java.util.TreeSet<>(dynamicFilesSeen);
        unexpectedDynamic.removeAll(DYNAMIC_KEY_FILES.keySet());
        if (!unexpectedDynamic.isEmpty()) {
            fail("新的动态拼键文件，请确认键形已分类并在 DYNAMIC_KEY_FILES 注明理由: "
                    + unexpectedDynamic);
        }
        Set<String> staleExemptions = new java.util.TreeSet<>(DYNAMIC_KEY_FILES.keySet());
        staleExemptions.removeAll(dynamicFilesSeen);
        if (!staleExemptions.isEmpty()) {
            fail("DYNAMIC_KEY_FILES 里已有失效豁免，请删除: " + staleExemptions);
        }
    }

    /** 动态拼键文件 -> 键形与分类依据。键本身由下方探针断言覆盖。 */
    private static final Map<String, String> DYNAMIC_KEY_FILES = Map.ofEntries(
            Map.entry("Backup.java", "遍历 prefers 条目本身"),
            Map.entry("OriginSessionSnapshot.java", "遍历条目"),
            Map.entry("AppCache.java", "cache_ 前缀的网页缓存"),
            Map.entry("LyricUtil.java", "audio_lyric_<md5> 歌词缓存"),
            Map.entry("AudioActivity.java", "audio_lyric_offset_<md5> 逐曲偏移"),
            Map.entry("PlaybackStatsSetting.java", "player_stats_show_<group>"),
            Map.entry("HomeButton.java", "调用方传入 home_button/home_button_sorted"),
            Map.entry("MultiThreadProxySetting.java", "调用方传入 multi_thread_proxy_* 常量"),
            Map.entry("PlaybackPerformanceSetting.java", "playback_performance_*/perf_<kernel>_*"),
            Map.entry("SharedPrefsSettingSource.java", "SettingSource 实现，键由调用方给"),
            Map.entry("SiteOrderStore.java", "site_dialog_order_<cid>"),
            Map.entry("SiteGroupOrderStore.java", "site_group_order_<cid>"),
            Map.entry("MpvConfigStore.java", "mpv_config_*"),
            Map.entry("CachePolicyStore.java", "cache_mgmt_limit_<module>"),
            Map.entry("KernelPerformanceSetting.java", "perf_kernel_*"),
            Map.entry("LoginStateSync.java", "login_state_*"),
            Map.entry("OriginStorageContext.java", "独立 prefs 文件名，非默认 prefs 键"),
            Map.entry("PluginFloatingDock.java", "plugin_chip_pos:<id> 位置"),
            Map.entry("WebHomeExtensionRegistry.java", "web_home_ext_enabled_<id>"));

    @Test
    public void dynamicKeyShapesAreClassified() {
        for (String key : new String[]{
                "cache_probe", "audio_lyric_probe", "audio_lyric_offset_probe",
                "player_stats_show_probe", "home_button", "home_button_sorted",
                "multi_thread_proxy_probe", "playback_performance_probe",
                "perf_exo_probe", "site_dialog_order_1", "site_group_order_1",
                "mpv_config_probe", "cache_mgmt_limit_probe", "perf_kernel_probe",
                "login_state_probe", "plugin_chip_pos:probe",
                "web_home_ext_enabled_probe", "config_0", "hot_probe", "danmaku_probe"}) {
            assertTrue(key, Backup.isClassified(key));
        }
    }

    private static final Pattern PREF_CALL = Pattern.compile(
            "(?:Prefers|SettingSource\\.current\\(\\)|\\beditor|\\bpreferences|\\bprefs)"
                    + "\\s*\\.\\s*(?:getString|getInt|getBoolean|getFloat|getLong|getStringSet"
                    + "|put|putString|putInt|putBoolean|putFloat|putLong|putStringSet"
                    + "|remove|contains)\\s*\\(\\s*([^,\\)]+)");

    private static final Pattern CONSTANT = Pattern.compile(
            "static\\s+final\\s+String\\s+(\\w+)\\s*=\\s*([^;]+);");

    private static final Pattern LITERAL = Pattern.compile("^\"([^\"]*)\"$");

    private static final Pattern QUALIFIED = Pattern.compile("^(?:[\\w]+\\.)*(\\w+)\\.(\\w+)$");

    /** 全仓常量表（类名.常量名 -> 值），供跨文件常量解析。 */
    private static Map<String, String> globalConstants;

    private static List<Path> mainJavaFiles() throws Exception {
        // 单测工作目录可能是 app/ 模块目录，也可能是仓库根
        Path appMain = Path.of("src", "main", "java");
        Path root = Files.isDirectory(appMain) ? Path.of("..") : Path.of(".");
        List<Path> files = new ArrayList<>();
        for (String module : new String[]{"app", "catvod", "core", "cache"}) {
            Path dir = root.resolve(module).resolve("src/main/java");
            assertTrue("找不到源码目录 " + dir, Files.isDirectory(dir));
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
            }
        }
        return files;
    }

    private static Map<String, String> constantsOf(Path file, String source) throws Exception {
        if (globalConstants == null) {
            globalConstants = new HashMap<>();
            for (Path other : mainJavaFiles()) {
                String name = other.getFileName().toString().replace(".java", "");
                String text = stripComments(Files.readString(other, StandardCharsets.UTF_8));
                for (Map.Entry<String, String> entry : localConstants(text).entrySet()) {
                    globalConstants.put(name + "." + entry.getKey(), entry.getValue());
                }
            }
        }
        Map<String, String> constants = new LinkedHashMap<>(localConstants(source));
        // 本文件常量 = 其他类常量（如 KEY = Backup.PREF_WEB_HOME_EXTENSION_SOURCES）
        Matcher matcher = CONSTANT.matcher(source);
        while (matcher.find()) {
            Matcher qualified = QUALIFIED.matcher(matcher.group(2).trim());
            if (qualified.matches()) {
                String value = globalConstants.get(qualified.group(1) + "." + qualified.group(2));
                if (value != null) constants.put(matcher.group(1), value);
            }
        }
        return constants;
    }

    private static Map<String, String> localConstants(String source) {
        Map<String, String> expressions = new LinkedHashMap<>();
        Matcher matcher = CONSTANT.matcher(source);
        while (matcher.find()) expressions.put(matcher.group(1), matcher.group(2).trim());
        Map<String, String> resolved = new HashMap<>();
        for (int round = 0; round < 6; round++) {
            for (Map.Entry<String, String> entry : expressions.entrySet()) {
                if (resolved.containsKey(entry.getKey())) continue;
                StringBuilder value = new StringBuilder();
                boolean ok = true;
                for (String part : entry.getValue().split("\\+")) {
                    Matcher literal = LITERAL.matcher(part.trim());
                    if (literal.matches()) value.append(literal.group(1));
                    else if (resolved.containsKey(part.trim())) value.append(resolved.get(part.trim()));
                    else { ok = false; break; }
                }
                if (ok) resolved.put(entry.getKey(), value.toString());
            }
        }
        return resolved;
    }

    private static String resolve(String arg, Map<String, String> constants) {
        Matcher literal = LITERAL.matcher(arg);
        if (literal.matches()) return literal.group(1);
        if (constants.containsKey(arg)) return constants.get(arg);
        Matcher qualified = QUALIFIED.matcher(arg);
        if (qualified.matches() && globalConstants != null) {
            return globalConstants.get(qualified.group(1) + "." + qualified.group(2));
        }
        return null;
    }

    /** 去掉注释，避免注释里的示例调用被误扫；保留字符串字面量原样。 */
    private static String stripComments(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '"' || c == '\'') {
                out.append(c);
                i++;
                while (i < source.length()) {
                    char d = source.charAt(i);
                    out.append(d);
                    i++;
                    if (d == '\\' && i < source.length()) { out.append(source.charAt(i)); i++; }
                    else if (d == c) break;
                }
            } else if (c == '/' && next == '/') {
                while (i < source.length() && source.charAt(i) != '\n') i++;
            } else if (c == '/' && next == '*') {
                i += 2;
                while (i + 1 < source.length()
                        && !(source.charAt(i) == '*' && source.charAt(i + 1) == '/')) i++;
                i = Math.min(i + 2, source.length());
                out.append(' ');
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }
}
