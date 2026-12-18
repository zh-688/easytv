package com.fongmi.android.tv.bean;

import android.text.TextUtils;

import com.fongmi.android.tv.api.loader.BaseLoader;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.HlsRuleConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.core.RefreshHooks;
import com.fongmi.android.tv.following.Following;
import com.fongmi.android.tv.following.FollowingBackupCodec;
import com.fongmi.android.tv.following.FollowingDatabase;
import com.fongmi.android.tv.following.FollowingSource;
import com.fongmi.android.tv.bean.PlaybackConfigIdentity;
import com.github.catvod.utils.Prefers;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.ToNumberPolicy;
import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

public class Backup {

    public static final String PREF_WEB_HOME_EXTENSION = "web_home_extension";
    public static final String PREF_WEB_HOME_EXTENSION_SOURCES = "web_home_extension_user_sources";

    /**
     * 随「设置」同步/备份的应用设置键白名单。未在此名单、也不匹配 {@link #category}
     * 的前缀规则的键会被当成爬虫数据（spider 兜底），所以新增设置键必须在这里登记，
     * 或登记进 DEVICE_LOCAL_PREFS / SECURITY_LOCAL_PREFS 并说明理由；
     * BackupPreferenceFilterTest 的源码扫描会让未分类的新键直接失败。
     *
     * <p>其中 update_github_proxy* / update_oci_mirror* / theme_profile_json 是已废弃
     * 的旧键，但必须继续随「设置」走：从旧版备份恢复时它们要落盘，
     * Setting.migrateLegacyGithubProxy() / ThemeProfileStore.migrateLegacy() 才会触发
     * 并把用户当年的选择迁到新键。剔掉它们等于把那个选择丢弃而非迁移。
     */
    private static final Set<String> APP_PREFS = Set.of(
            "doh", "ua", "wall", "wall_type", "reset",
            "site_block_keys", "site_names", "search_column", "sync_mode", "sync_paths", "incognito",
            "touch_optimized", "playback_overlay_enabled", "drive_check", "drive_check_cache", "compact_episode_title", "web_home_fullscreen",
            "web_home_theme_enabled", "web_home_theme_url", "audio_config", "short_drama_config", "tmdb_enabled", "tmdb_config",
            "tmdb_model", "user_ad_rules", "user_group_rules", "disabled_group_rule_ids", "disabled_default_rule_ids", "builtin_hls_rule_overrides",
            "detail_open_mode", "detail_interaction_mode", "detail_theme_mode", "tmdb_detail_theme", "tmdb_detail_backdrop_slide", "personal_recommendation",
            "episode_history", "global_history_mode", "history_aggregation_by_tmdb", "viewing_record_sync_enabled", "viewing_record_sync_local_write",
            "playback_remote_sync_config", "playback_webhook_config", "playback_webhook_privacy_accepted", "shell_proxy", "shell_proxy_rules", "shell_proxy_url",
            "shell_proxy_hosts", "github_proxy", "github_proxy_enabled", "github_proxy_mode", "update", "adblock",
            "zhuyin", "theme_mode", "theme_color", "theme_profile_v2_json", "theme_profile_v2_last_good", "theme_profile_v2_schema",
            "wall_color", "crash", "render", "pad_live_mode", "size", "scale",
            "custom_aspect_width", "custom_aspect_height", "buffer", "buffer_bytes", "back_buffer", "play_cache",
            "preload", "preload_threads", "preload_size", "preload_time", "player_auto_change", "player_failure_fallback",
            "background", "speed", "play_speed", "caption", "tunnel", "exo_4k_compat",
            "playback_performance_profile", "playback_performance_initialized", "perf_codec_async_queueing", "perf_dynamic_scheduling", "perf_video_duration_progress", "perf_late_drop_input",
            "perf_load_only_selected_tracks", "perf_surface_fixed_size", "perf_decoder_fallback", "perf_soft_video_tune", "perf_high_buffer", "perf_bandwidth_meter",
            "perf_exo_network_protection_mode", "player_button_order", "player_button_hidden", "audio_prefer", "video_prefer", "prefer_aac",
            "subtitle_text_size", "subtitle_position", "display_time", "display_traffic", "display_size", "display_progress",
            "display_mini", "display_title", "player_osd_title", "player_osd_resolution", "player_osd_time", "player_osd_progress",
            "player_osd_traffic", "player_osd_mini", "player_osd_diagnostics", "player_stats_show_error", "player_stats_show_video", "player_stats_show_audio",
            "player_stats_show_network", "player_stats_show_network_protection", "player_stats_show_mpv_render", "player_stats_show_mpv_runtime", "player_stats_show_gpu", "player_stats_show_cpu",
            "player_stats_show_memory", "player_stats_show_frame_timing", "player_stats_show_playback", "player_stats_show_config", "player_stats_show_startup", "player_stats_show_conclusion",
            "player_stats_show_device", "player_stats_show_system", "player_stats_show_chip", "player_stats_show_screen", "player_stats_show_webview", "player_stats_show_network_env",
            "player_stats_font_sp", "player_osd_media_badges", "player_osd_media_badge_position", "player_osd_media_badges_persist", "boot_live", "across",
            "change", "invert", "scale_live", "live_epg_url", "live_epg_history", "update_source",
            "update_github_proxy", "update_github_proxy_url", "update_github_proxy_mode", "update_oci_mirror", "update_oci_mirror_url", "playback_bluray_menu",
            "perf_track_limit", "perf_adaptive_downgrade", "interface_failover_mode", "interface_order_vod", "following_enabled", "following_notifications",
            "following_source_probe", "following_server_import", "nav_history", "nav_keep", "nav_live", "nav_order", "page_transition_animation",
            // 以下为审计补齐：此前不在名单里，被错分到爬虫数据
            "ai_group_rules", "app_branding_icon", "audio_background", "audio_background_decorated", "audio_background_decoration_seed", "audio_background_light_effect",
            "audio_background_seed", "audio_book_notification", "audio_cover_background", "audio_music_notification", "audio_pass_through", "audio_playlist_active",
            "audio_playlist_metadata", "audio_playlists", "auto_backup", "comic_source_config", "csp_warmup", "csp_warmup_mode",
            "csp_warmup_sites", "desktop_lyrics", "episode_column", "fullscreen_menu_key",
            "home_button", "home_button_sorted", "home_history", "home_menu_key", "home_site_lock", "home_vod_auto_load",
            "immersive_audio_mode", "immersive_audio_playback", "imported_ad_rule_candidates", "intro_skip_kinds", "intro_skip_mode",
            "karaoke_difficulty", "karaoke_github_sources", "karaoke_mic_delay", "karaoke_mode", "language", "live_list_style",
            "live_source_fallback", "lyrics_rows", "lyrics_source_mode", "lyrics_text_size", "lyrics_time_offset", "mpv_render",
            "night_mode_default", "night_mode_level", "novel_source_config", "playback_artwork_wall", "player",
            "player_auto_play", "player_defer_flag_switch", "player_remember_brightness", "plugin_source_config", "recommendation_not_interested", "search_detail_page",
            "search_result_sort", "search_scope_mode", "search_similarity", "search_thread", "search_ui", "site_column",
            "site_health_dialog_sort", "site_health_sort", "subtitle_auto_match", "subtitle_manual_source", "subtitle_preferred_language",
            "theme_profile_json", "tmdb_detail_style", "tmdb_episode_file_size", "tmdb_episode_grid_mode", "tmdb_episode_show_scraped_name", "tmdb_match_dialog",
            "tmdb_match_mode", "ui_scale", "http_cache");

    /**
     * 已删除功能的死键黑名单：备份、恢复、同步共用，逐键列明，永不写出、永不落盘。
     * 每一键都已确认现仓无读取方（旧 AI 分组/广告规则 ai_group_rules、user_group_rules、
     * user_ad_rules 是活数据，不在此列）。旧备份里若还带着这些键，恢复时会被剔掉，
     * 不会再把已删功能（尤其可能含旧 API Key 的 ai_config）复活。
     */
    private static final Set<String> DEAD_PREFS = Set.of(
            // AI 服务已删除（AiConfig/SettingAi/Ai*Service 等）
            "ai_config", "ai_ad_detection", "ai_recommendation", "ai_title_extraction",
            "ai_group_rule_privacy_ack_v1",
            // AI 字幕翻译/实时字幕（sherpa-onnx）已删除
            "subtitle_ai_chunk_count", "subtitle_ai_max_concurrency", "subtitle_realtime_model",
            // gitcloud 已删除（账号与收藏仓库；token 在独立 prefs 文件里，不走默认 prefs）
            "git_cloud_accounts", "git_cloud_favorite_repos",
            // site_mode 无任何读取方（getSiteMode 已删）
            "site_mode",
            // 远程托管已删除（含中转令牌，旧备份恢复不复活）
            "remote_trust_store",
            // theme_color_enabled 无写入方、无读取方（isThemeColorEnabled 已删）
            "theme_color_enabled",
            // 弹幕分类型开关无 UI、无写入方，恒为默认 true（DanmakuSetting 已删对应方法，
            // getConfig 直接写 true；底部固定恒 false 与原行为一致）
            "danmaku_show_scroll", "danmaku_show_top", "danmaku_show_bottom",
            "danmaku_show_reverse", "danmaku_show_positioned", "danmaku_show_subtitle",
            "danmaku_show_special",
            // 以下三键全仓零引用：跳过片头片尾实际读 intro_skip_mode，
            // karaoke_basic_pitch_tflite / play_back_to_detail 无任何读写方
            "auto_skip_intro_outro", "karaoke_basic_pitch_tflite", "play_back_to_detail");
    // 解析包（Thunder/Force/JianPian/TVBus）与 YouTube/NewPipe 已删除，
    // 经核查它们不写默认 prefs，无死键可列。

    /**
     * 安全决定：默认不同步、也不进备份文件、恢复也不落盘的键。
     * 局域网管理/设备发现是本机暴露面开关，同步到另一台设备等于替它开门；
     * server_access_token 是本地 HTTP 服务敏感端点的访问令牌，只属于本机，
     * 带走等于把本机管理权交给拿到备份的人；subtitle_source_environment 是
     * 字幕源参数 JSON，内含 ASSRT_TOKEN 等 token（subtitle_assrt_token 是其旧键），
     * plugin_environment 是用户给插件填的参数，同样可能含密钥。
     * 整键排除，不做部分同步；换机后需在本机重新开启/填写，令牌在本机重新生成。
     */
    private static final Set<String> SECURITY_LOCAL_PREFS = Set.of(
            "server_lan", "nsd_discovery", "server_access_token",
            "subtitle_assrt_token", "subtitle_source_environment", "plugin_environment");

    /**
     * 设备本地状态：不同步（同步恢复不写），但全量备份保留，
     * 以便同机恢复时位置/标记不丢。包括窗口位置、统计、一次性标记、
     * 迁移/种子标记、设备环境探测结果与本机信任决定。
     */
    private static final Set<String> DEVICE_LOCAL_PREFS = Set.of(
            "ad_block_stats", "site_health",
            "audio_mini_player_positioned", "audio_mini_player_x", "audio_mini_player_y",
            "desktop_lyrics_x", "desktop_lyrics_y", "player_brightness",
            "crash_restart_skip_config_once", "debug_last_process_exit_timestamp",
            // 调试日志开关与分类是本机诊断状态：同步过去等于替另一台设备开日志，
            // 故不同步；全量备份保留，同机恢复不丢（与 SECURITY_LOCAL 的区别见上）
            "debug_log", "debug_log_categories",
            "following_work_cleaned",
            "mpv_vulkan_stable_environment_v1",
            "cache_mgmt_schema_version", "multi_thread_proxy_schema_version",
            // 观影记录同步默认关的一次性重置标记（ViewingRecordSyncStore）：
            // 本机标记不随同步走，接收设备自己重置一次；全量备份保留，
            // 同机恢复不重复重置用户后来手动开启的选择
            "viewing_record_sync_default_off_v1",
            "perf_pause_preload_policy_v2_migrated", "player_brightness_migrated",
            "player_button_hidden_seeded",
            "playback_performance_profile_auto_light_v1",
            "perf_exo_single_rate_rescue_enabled_v1",
            "web_home_startup_chrome", "web_home_startup_config_url",
            "web_home_startup_home_key", "web_home_startup_user_chrome",
            // 本机对主题 URL 的信任决定，换机需重新确认
            "web_home_theme_trusted_url");

    /**
     * 凭据类偏好：默认不进备份文件（手动/自动/恢复前快照都一样），手动备份时
     * 用户勾选「包含登录态与凭据」才写入；一键同步则由登录态勾选（默认不勾）
     * 一并门控。备份 zip 落在公共 /TV/ 目录，分享备份不应等于分享登录态。
     * 与 SECURITY_LOCAL_PREFS 的区别：那批永不离开本机；这批是用户可主动
     * 选择带走的凭据，恢复旧备份（含凭据）时照常落盘。
     *
     * <p>整键排除：shell_proxy_url 可能带代理账号密码；login_state_* 是登录态
     * 学习结果（路径/快照/候选），与 login-state.zip 同进同退。
     * shell_proxy_rules 不整键排除，只剥每条代理 URL 的账号密码（见 URL_PREFS）。
     */
    private static final Set<String> CREDENTIAL_PREFS = Set.of("shell_proxy_url");

    /**
     * JSON 配置里只抹凭据子字段、保留其余普通设置（语言/站点规则/开关等），
     * 避免为排除一个 Key 把整份配置丢掉。字段名含各配置的历史别名。
     */
    private static final Map<String, Set<String>> CREDENTIAL_JSON_FIELDS = Map.of(
            "tmdb_config", Set.of("apiKey", "apikey", "api_key", "tmdbApiKey", "key",
                    "accessToken", "token", "readAccessToken", "bearerToken",
                    "omdbApiKey", "omdbKey", "imdbApiKey"),
            "playback_remote_sync_config", Set.of("token"),
            "playback_webhook_config", Set.of("token", "secret", "keyId"));

    /**
     * URL 类设置：只剥掉 userinfo（user:pass@），地址本身是普通设置。
     * shell_proxy_rules 是多条代理规则的集合（JSON
     * {@code {"proxy":[{"hosts":[...],"urls":["socks5://user:pass@host:port"]}]}}，
     * 或旧版多行「域名 代理地址」文本），规则本体（域名/地址/端口）是普通设置，
     * 只有每条代理 URL 里的账号密码是凭据；stripUrlCredentials 的正则全局替换，
     * 一次覆盖全部出现处。恢复时 mergeCredentials 的 URL 分支同理：
     * 备份里是脱敏版且与本机现值脱敏后一致时，保留本机带密码的原值不被覆盖。
     * 与 shell_proxy_url 整键排除的区别：默认代理地址整条就是凭据载体，
     * 规则集则保留结构、只抹密码，换机恢复后补填密码即可用。
     */
    private static final Set<String> URL_PREFS = Set.of(
            "github_proxy", "update_github_proxy_url", "update_oci_mirror_url",
            "live_epg_url", "web_home_theme_url", "doh", "shell_proxy_rules");

    /** JSON 配置里同样只剥 userinfo 与敏感查询参数的 URL 子字段。 */
    private static final Set<String> CREDENTIAL_JSON_URL_FIELDS = Set.of(
            "url", "proxyBase", "apiBase");

    @SerializedName("site")
    private List<Site> site;
    @SerializedName("live")
    private List<Live> live;
    @SerializedName("keep")
    private List<Keep> keep;
    @SerializedName("config")
    private List<Config> config;
    @SerializedName("history")
    private List<History> history;
    @SerializedName("tmdbSeasonProgress")
    private List<TmdbSeasonProgress> tmdbSeasonProgress;
    @SerializedName("following")
    private List<Following> following;
    @SerializedName("followingSource")
    private List<FollowingSource> followingSource;
    @SerializedName("followingSchemaVersion")
    private Integer followingSchemaVersion;
    @SerializedName("track")
    private List<Track> track;
    @SerializedName("device")
    private List<Device> device;
    @SerializedName("prefers")
    private Map<String, ?> prefers;

    /** 全量备份，默认不含凭据（见 CREDENTIAL_PREFS）。 */
    public static Backup create() {
        return create(false);
    }

    public static Backup create(boolean includeCredentials) {
        Backup backup = new Backup();
        // 全量备份也不带死键与安全本地键（见 DEAD_PREFS / SECURITY_LOCAL_PREFS）；
        // 凭据只在用户手动勾选时写入，自动备份/恢复前快照走默认 false。
        Map<String, Object> prefers = stripExcluded(Prefers.getPrefers().getAll());
        backup.setPrefers(includeCredentials ? prefers : stripCredentials(prefers));
        backup.setSite(AppDatabase.get().getSiteDao().findAll());
        backup.setLive(AppDatabase.get().getLiveDao().findAll());
        backup.setKeep(AppDatabase.get().getKeepDao().findAll());
        backup.setConfig(AppDatabase.get().getConfigDao().findAll());
        backup.setHistory(AppDatabase.get().getHistoryDao().findAll());
        backup.setTmdbSeasonProgress(AppDatabase.get().getTmdbSeasonProgressDao().findAll());
        FollowingBackupCodec.Payload payload = FollowingBackupCodec.capture();
        backup.setFollowing(payload.following());
        backup.setFollowingSource(payload.sources());
        backup.setFollowingSchemaVersion(FollowingDatabase.VERSION);
        backup.setTrack(AppDatabase.get().getTrackDao().findAll());
        backup.setDevice(AppDatabase.get().getDeviceDao().findAll());
        return backup;
    }

    public static Backup create(SyncOptions options) {
        Backup backup = new Backup();
        if (options.isConfig()) {
            backup.setSite(AppDatabase.get().getSiteDao().findAll());
            backup.setLive(AppDatabase.get().getLiveDao().findAll());
            backup.setConfig(AppDatabase.get().getConfigDao().findAll());
        }
        if (options.isKeep()) backup.setKeep(AppDatabase.get().getKeepDao().findAll());
        if (options.isHistory()) {
            backup.setHistory(AppDatabase.get().getHistoryDao().findAll());
            backup.setTmdbSeasonProgress(AppDatabase.get().getTmdbSeasonProgressDao().findAll());
        }
        if (options.isFollow()) {
            FollowingBackupCodec.Payload payload = FollowingBackupCodec.capture();
            backup.setFollowing(payload.following());
            backup.setFollowingSource(payload.sources());
            backup.setFollowingSchemaVersion(FollowingDatabase.VERSION);
        }
        backup.setPrefers(filter(Prefers.getPrefers().getAll(), options));
        return backup;
    }

    public static Backup objectFrom(String json) {
        try {
            Gson gson = new GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LAZILY_PARSED_NUMBER).create();
            Backup backup = gson.fromJson(json, Backup.class);
            return backup == null ? new Backup() : backup;
        } catch (Exception e) {
            return new Backup();
        }
    }

    public void restore() {
        restore(true);
    }

    public void restore(boolean preserveMissingWebHomePrefs) {
        // 主库整表替换包进单个事务：中途失败整体回滚，不留清了一半的库。
        // 不用 clearAllTables()：它删完还要做 WAL checkpoint + VACUUM，
        // VACUUM 不能在事务内执行，嵌进 runInTransaction 会直接抛错；
        // 改为事务内逐表 DELETE（等价的整表清空，只是不回收文件空间）。
        // PlaybackDeleteTombstoneDao 没有全删方法，deleteBefore(MAX) 即全删。
        AppDatabase.get().runInTransaction(() -> {
            AppDatabase.get().getSiteDao().delete();
            AppDatabase.get().getLiveDao().delete();
            AppDatabase.get().getKeepDao().deleteAll();
            AppDatabase.get().getConfigDao().delete();
            AppDatabase.get().getHistoryDao().delete();
            AppDatabase.get().getTmdbSeasonProgressDao().deleteAll();
            AppDatabase.get().getTrackDao().deleteAll();
            AppDatabase.get().getDeviceDao().delete();
            AppDatabase.get().getPlaybackDeleteTombstoneDao().deleteBefore(Long.MAX_VALUE);
            AppDatabase.get().getSiteDao().insertOrUpdate(getSite());
            AppDatabase.get().getLiveDao().insertOrUpdate(getLive());
            AppDatabase.get().getKeepDao().insertOrUpdate(getKeep());
            AppDatabase.get().getConfigDao().insertOrUpdate(getConfig());
            AppDatabase.get().getHistoryDao().insertOrUpdate(getHistory());
            restoreTmdbSeasonProgress(Collections.emptyMap());
            AppDatabase.get().getTrackDao().insertOrUpdate(getTrack());
            AppDatabase.get().getDeviceDao().insertOrUpdate(getDevice());
        });
        // 恢复是直接写 DAO 的整表替换，绕开了 Config 的写路径，必须自己失效播放身份缓存，
        // 否则 KEY_CACHE/NAME_CACHE 会一直回放恢复前的 cid→interfaceKey 映射。
        // 放在事务提交之后：回滚时缓存映射仍然有效，不能提前失效。
        PlaybackConfigIdentity.invalidateAll();
        // 追更是独立数据库（自带事务），SharedPreferences 也不是主库的一部分，
        // 两者都在主库事务之外；失败时的兜底是恢复前的 pre-restore 快照。
        if (hasFollowingPayload()) FollowingBackupCodec.restoreFull(following, followingSource);
        restorePrefers(getPrefers(), true, preserveMissingWebHomePrefs);
    }

    public void restore(SyncOptions options, boolean force) {
        Map<Integer, Integer> cids = new HashMap<>();
        List<Config> restoredConfigs = new ArrayList<>();
        // 主库部分（配置/收藏/历史）包进单个事务，中途失败整体回滚；
        // 追更合并是独立数据库、偏好与配置重载在事务外，顺序不变。
        AppDatabase.get().runInTransaction(() -> {
            if (options.isConfig()) {
                if (force) {
                    AppDatabase.get().getSiteDao().delete();
                    AppDatabase.get().getLiveDao().delete();
                    AppDatabase.get().getConfigDao().delete();
                }
                AppDatabase.get().getSiteDao().insertOrUpdate(getSite());
                AppDatabase.get().getLiveDao().insertOrUpdate(getLive());
                cids.putAll(restoreConfig(restoredConfigs));
            }
            if (options.isKeep()) {
                if (force) AppDatabase.get().getKeepDao().deleteAll();
                for (Keep item : getKeep()) if (cids.containsKey(item.getCid())) item.setCid(cids.get(item.getCid()));
                AppDatabase.get().getKeepDao().insertOrUpdate(getKeep());
            }
            if (options.isHistory()) {
                if (force) AppDatabase.get().getHistoryDao().delete();
                if (force) AppDatabase.get().getTmdbSeasonProgressDao().deleteAll();
                for (History item : getHistory()) if (cids.containsKey(item.getCid())) item.setCid(cids.get(item.getCid()));
                AppDatabase.get().getHistoryDao().insertOrUpdate(getHistory());
                restoreTmdbSeasonProgress(cids);
            }
        });
        // 事务提交后才失效播放身份缓存，回滚时旧映射仍然有效；
        // resolveSaved 是异步读库的，也必须等提交后才能看到恢复的配置。
        if (options.isConfig()) PlaybackConfigIdentity.invalidateAll();
        for (Config item : restoredConfigs) com.fongmi.android.tv.playback.PlaybackIdentityResolver.resolveSaved(item);
        if (options.isFollow() && hasFollowingPayload()) FollowingBackupCodec.merge(following, followingSource);
        Map<String, ?> prefers = filter(getPrefers(), options);
        if (options.isMpvConfig()) clearMpvConfigPreferences();
        restorePrefers(prefers, false, false);
        if (options.isConfig() || options.isSpider() || options.isWebHome() || options.isLoginState()) BaseLoader.get().clear();
        if (options.isConfig() || options.isSpider() || options.isWebHome() || options.isLoginState()) reloadConfig();
        if (options.isWebHome()) refreshWebHomeExtensions();
        if (options.isKeep()) RefreshHooks.keep();
        if (options.isHistory()) RefreshHooks.history();
        RefreshHooks.home();
    }

    private void reloadConfig() {
        VodConfig.get().clear("sync-restore").init().load();
        LiveConfig.get().clear().init().load();
        WallConfig.get().initPreservingSelection().load();
        RefreshHooks.configCommon();
    }

    private Map<Integer, Integer> restoreConfig(List<Config> restoredConfigs) {
        Map<Integer, Integer> cids = new HashMap<>();
        for (Config item : getConfig()) {
            int source = item.getId();
            Config current = TextUtils.isEmpty(item.getInterfaceKey()) ? null
                    : AppDatabase.get().getConfigDao().findByInterfaceKey(item.getInterfaceKey(), item.getType());
            if (current == null) current = AppDatabase.get().getConfigDao().find(item.getUrl(), item.getType());
            if (current != null) {
                item.interfaceKey(current.getInterfaceKey()).mergeUrls(current.getUrls()).addLegacyConfigKeys(current.getLegacyConfigKeys()).addAddressMatchAliases(current.getAddressMatchAliases());
            } else {
                item.ensureInterfaceKey();
            }
            item.setId(current == null ? 0 : current.getId());
            long id = AppDatabase.get().getConfigDao().insert(item);
            if (id == -1) AppDatabase.get().getConfigDao().update(item);
            else item.setId(Math.toIntExact(id));
            restoredConfigs.add(item);
            if (source > 0) cids.put(source, item.getId());
        }
        return cids;
    }

    private void restoreTmdbSeasonProgress(Map<Integer, Integer> cids) {
        List<TmdbSeasonProgress> items = sanitizeTmdbSeasonProgress(getTmdbSeasonProgress());
        if (!items.isEmpty()) {
            for (TmdbSeasonProgress item : items) {
                if (cids.containsKey(item.cid)) item.cid = cids.get(item.cid);
            }
            AppDatabase.get().getTmdbSeasonProgressDao().insertOrUpdate(items);
            return;
        }
        AppDatabase.get().getTmdbSeasonProgressDao().insertOrUpdate(
                latestTmdbSeasonProgress(getHistory()));
    }

    static List<TmdbSeasonProgress> latestTmdbSeasonProgress(List<History> histories) {
        Map<String, TmdbSeasonProgress> latest = new LinkedHashMap<>();
        if (histories == null) return List.of();
        for (History history : histories) {
            TmdbSeasonProgress progress = com.fongmi.android.tv.playback.TmdbSeasonProgressStore.fromHistory(history);
            if (progress == null) continue;
            TmdbSeasonProgress previous = latest.get(progress.identityKey());
            if (previous == null || progress.updatedAt > previous.updatedAt) {
                latest.put(progress.identityKey(), progress);
            }
        }
        return new ArrayList<>(latest.values());
    }

    private static void normalize(TmdbSeasonProgress item) {
        if (item == null) return;
        item.mediaType = TmdbSeasonProgress.normalizeMediaType(item.mediaType);
        if (item.sourceFlag == null) item.sourceFlag = "";
        if (item.sourceEpisodeName == null) item.sourceEpisodeName = "";
        if (item.sourceEpisodeUrl == null) item.sourceEpisodeUrl = "";
        if (item.sourceHistoryKey == null) item.sourceHistoryKey = "";
        if (item.sourceBindingKey == null) item.sourceBindingKey = "";
    }

    static List<TmdbSeasonProgress> sanitizeTmdbSeasonProgress(List<TmdbSeasonProgress> source) {
        List<TmdbSeasonProgress> result = new ArrayList<>();
        if (source == null) return result;
        for (TmdbSeasonProgress item : source) {
            if (item == null) continue;
            normalize(item);
            if (!"tv".equals(item.mediaType) || item.tmdbId <= 0 || item.seasonNumber < 0
                    || item.episodeNumber <= 0 || item.sourceHistoryKey.isEmpty()) continue;
            result.add(item);
        }
        return result;
    }

    static Map<String, Object> filter(Map<String, ?> source, SyncOptions options) {
        Map<String, Object> result = new HashMap<>();
        for (Map.Entry<String, ?> entry : source.entrySet()) {
            if (entry.getValue() != null && include(entry.getKey(), options)) result.put(entry.getKey(), entry.getValue());
        }
        // 同步与备份共用凭据门控：登录态未勾选（默认）时，设置/爬虫数据里夹带的
        // TMDB Key、同步/Webhook Token、代理密码、爬虫 Cookie 一并抹掉，
        // 不因勾了「设置」就经局域网明文带走；勾选登录态才完整同步。
        return options.isLoginState() ? result : stripCredentials(result);
    }

    /** 同步分类。SPIDER 是兜底：只有爬虫自己写的动态键才应落到这里。 */
    private enum Category {NEVER, CONFIG, CONFIG_OR_SETTINGS, SEARCH, WEB_HOME, LOGIN, MPV, SETTINGS, SPIDER}

    private static Category category(String key) {
        if (DEAD_PREFS.contains(key) || SECURITY_LOCAL_PREFS.contains(key)
                || DEVICE_LOCAL_PREFS.contains(key)) return Category.NEVER;
        if (key.startsWith("playback_experiment_")
                || key.startsWith("playback_performance_profile_merge_")
                || key.startsWith("plugin_chip_pos:")) return Category.NEVER;
        // 歌词缓存不带走；逐曲歌词偏移是用户数据，随设置走（须先于 audio_lyric_ 判断）
        if (key.startsWith("audio_lyric_") && !key.startsWith("audio_lyric_offset_")) {
            return Category.NEVER;
        }
        // cache_mgmt_* 是用户可调的缓存限额/保留天数（设置），不是缓存数据本身；
        // 其 schema_version 标记已在 DEVICE_LOCAL_PREFS 里先行排除。
        if (key.startsWith("cache_mgmt_")) return Category.SETTINGS;
        if (key.startsWith("cache_")) return Category.NEVER;
        if (isWebHomeExtensionPref(key)) return Category.WEB_HOME;
        // 站点/分组排序键带 cid，只随配置走
        if (key.startsWith("config_") || key.startsWith("site_dialog_order_")
                || key.startsWith("site_group_order_")) return Category.CONFIG;
        if ("site_names".equals(key)) return Category.CONFIG_OR_SETTINGS;
        if ("keyword".equals(key) || "hot".equals(key) || key.startsWith("hot_")) {
            return Category.SEARCH;
        }
        if (key.startsWith("login_state_")) return Category.LOGIN;
        if (key.startsWith("mpv_config_")) return Category.MPV;
        if (isAppPref(key)) return Category.SETTINGS;
        return Category.SPIDER;
    }

    static boolean include(String key, SyncOptions options) {
        return switch (category(key)) {
            case NEVER -> false;
            case CONFIG -> options.isConfig();
            case CONFIG_OR_SETTINGS -> options.isConfig() || options.isSettings();
            case SEARCH -> options.isSearch();
            case WEB_HOME -> options.isWebHome();
            case LOGIN -> options.isLoginState();
            case MPV -> options.isMpvConfig();
            case SETTINGS -> options.isSettings();
            case SPIDER -> options.isSpider();
        };
    }

    /**
     * 键是否已被明确分类（不是爬虫兜底）。防漏测试用它扫描源码里的设置键：
     * 新增设置键若未登记到任一名单/前缀规则，这里为 false，测试失败。
     */
    static boolean isClassified(String key) {
        return category(key) != Category.SPIDER;
    }

    /**
     * 剔除死键与安全本地键。全量备份写出与任何恢复落盘都先过这里，
     * 保证备份/恢复/同步共用同一份黑名单；设备本地状态不在此列（全量备份保留）。
     */
    static Map<String, Object> stripExcluded(Map<String, ?> source) {
        Map<String, Object> result = new HashMap<>();
        if (source == null) return result;
        for (Map.Entry<String, ?> entry : source.entrySet()) {
            if (entry.getValue() == null) continue;
            if (DEAD_PREFS.contains(entry.getKey())
                    || SECURITY_LOCAL_PREFS.contains(entry.getKey())) continue;
            result.put(entry.getKey(), entry.getValue());
        }
        return result;
    }

    /**
     * 键本身就是凭据（整键排除）：代理 URL、登录态学习结果，以及爬虫自己写进
     * 默认 prefs 的 Cookie/Token 类动态键（键名命中凭据词）。爬虫普通设置键
     * 不命中，照常备份；命中但其实是开关类键（如 cookie_mode）会被多排除，
     * 恢复时保留本机现值（见 mergeCredentials），同机不受影响。
     */
    static boolean isCredentialPref(String key) {
        if (key == null) return false;
        if (CREDENTIAL_PREFS.contains(key) || key.startsWith("login_state_")) return true;
        return category(key) == Category.SPIDER && credentialName(key);
    }

    private static boolean credentialName(String key) {
        String name = key.toLowerCase(java.util.Locale.ROOT);
        return name.contains("token") || name.contains("cookie")
                || name.contains("password") || name.contains("passwd")
                || name.contains("secret") || name.contains("apikey")
                || name.contains("api_key") || name.contains("credential")
                || name.contains("private_key") || name.contains("authorization")
                || name.contains("passport") || name.contains("session_id")
                || name.contains("sessionid") || name.contains("_auth")
                || name.startsWith("auth_") || name.equals("ck")
                || name.endsWith("_ck");
    }

    /**
     * 写出前抹掉凭据：整键凭据删除，JSON 配置只删凭据子字段，URL 只剥
     * userinfo/敏感查询参数。JSON 解析失败时整键删除（宁可丢配置不漏凭据）。
     */
    static Map<String, Object> stripCredentials(Map<String, ?> source) {
        Map<String, Object> result = new HashMap<>();
        if (source == null) return result;
        for (Map.Entry<String, ?> entry : source.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null || isCredentialPref(key)) continue;
            if (CREDENTIAL_JSON_FIELDS.containsKey(key) && value instanceof String) {
                String redacted = redactCredentialJson(key, (String) value);
                if (redacted != null) result.put(key, redacted);
            } else if (URL_PREFS.contains(key) && value instanceof String) {
                result.put(key, stripUrlCredentials((String) value));
            } else {
                result.put(key, value);
            }
        }
        return result;
    }

    private static String redactCredentialJson(String key, String json) {
        if (json == null || json.isBlank()) return json;
        try {
            JsonElement element = JsonParser.parseString(json);
            redactCredentialElement(key, element);
            return element.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    private static void redactCredentialElement(String key, JsonElement element) {
        if (element == null) return;
        if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) redactCredentialElement(key, item);
            return;
        }
        if (!element.isJsonObject()) return;
        JsonObject object = element.getAsJsonObject();
        for (String field : CREDENTIAL_JSON_FIELDS.getOrDefault(key, Set.of())) object.remove(field);
        for (String field : CREDENTIAL_JSON_URL_FIELDS) {
            JsonElement url = object.get(field);
            if (url != null && url.isJsonPrimitive() && url.getAsJsonPrimitive().isString()) {
                object.addProperty(field, stripUrlCredentials(url.getAsString()));
            }
        }
    }

    /**
     * 剥掉 URL 的 user:pass@ 与 token/key/secret 等敏感查询参数，其余原样。
     * 全局替换，一次覆盖文本里全部 URL（shell_proxy_rules 的多条规则即靠此）。
     * userinfo 段贪婪匹配到主机前的最后一个 @：密码里含未编码的 @ 时
     * 非贪婪写法只剥到第一个 @，会残留半截密码；字符类排除 /、空白与引号，
     * 保证不跨路径段、不跨 JSON 字符串边界误吞相邻条目。
     */
    static String stripUrlCredentials(String value) {
        if (value == null || value.isEmpty()) return value;
        String result = value.replaceAll("://[^/\\s\"']*@", "://");
        result = result.replaceAll("(?i)([?&](?:token|access_token|api_key|apikey|key|secret|password|passwd|auth)=)[^&#\\s]*", "$1");
        return result;
    }

    /**
     * 恢复落盘前把本机现值补回备份里缺失的凭据：不含凭据的新备份恢复到同机时，
     * 不能把已填的 TMDB Key/Token/登录态清掉；含凭据的旧备份里非空值照常覆盖。
     * 代价：发送方主动清空的凭据不会同步清空接收方（与登录态未勾选时保留本机
     * 一致）。数组型配置（远程同步/Webhook）按 id 对应补回，不串到别的条目。
     */
    static Map<String, Object> mergeCredentials(Map<String, Object> values, Map<String, ?> current) {
        if (current == null || current.isEmpty()) return values;
        for (Map.Entry<String, ?> entry : current.entrySet()) {
            String key = entry.getKey();
            Object currentValue = entry.getValue();
            if (currentValue == null) continue;
            if (isCredentialPref(key) || CREDENTIAL_JSON_FIELDS.containsKey(key)) {
                if (!values.containsKey(key)) values.put(key, currentValue);
            } else if (URL_PREFS.contains(key) && currentValue instanceof String
                    && values.get(key) instanceof String) {
                String incoming = (String) values.get(key);
                if (stripUrlCredentials((String) currentValue).equals(incoming)) {
                    values.put(key, currentValue);
                }
            }
        }
        for (String key : CREDENTIAL_JSON_FIELDS.keySet()) {
            if (values.get(key) instanceof String && current.get(key) instanceof String) {
                String merged = mergeCredentialJson(key, (String) values.get(key), (String) current.get(key));
                if (merged != null) values.put(key, merged);
            }
        }
        return values;
    }

    private static String mergeCredentialJson(String key, String incomingJson, String currentJson) {
        try {
            JsonElement incoming = JsonParser.parseString(incomingJson);
            JsonElement current = JsonParser.parseString(currentJson);
            mergeCredentialElement(key, incoming, current);
            return incoming.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    private static void mergeCredentialElement(String key, JsonElement incoming, JsonElement current) {
        if (incoming == null || current == null) return;
        if (incoming.isJsonArray() && current.isJsonArray()) {
            Map<String, JsonObject> currentById = new HashMap<>();
            for (JsonElement item : current.getAsJsonArray()) {
                if (item.isJsonObject()) {
                    JsonElement id = item.getAsJsonObject().get("id");
                    if (id != null && id.isJsonPrimitive()) currentById.put(id.getAsString(), item.getAsJsonObject());
                }
            }
            for (JsonElement item : incoming.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonElement id = item.getAsJsonObject().get("id");
                JsonObject match = id != null && id.isJsonPrimitive() ? currentById.get(id.getAsString()) : null;
                if (match != null) mergeCredentialObject(key, item.getAsJsonObject(), match);
            }
            return;
        }
        if (incoming.isJsonObject() && current.isJsonObject()) {
            mergeCredentialObject(key, incoming.getAsJsonObject(), current.getAsJsonObject());
        }
    }

    private static void mergeCredentialObject(String key, JsonObject incoming, JsonObject current) {
        for (String field : CREDENTIAL_JSON_FIELDS.getOrDefault(key, Set.of())) {
            JsonElement value = incoming.get(field);
            boolean empty = value == null || (value.isJsonPrimitive() && value.getAsString().isEmpty());
            JsonElement currentValue = current.get(field);
            if (empty && currentValue != null && currentValue.isJsonPrimitive()
                    && !currentValue.getAsString().isEmpty()) {
                incoming.add(field, currentValue.deepCopy());
            }
        }
        for (String field : CREDENTIAL_JSON_URL_FIELDS) {
            JsonElement value = incoming.get(field);
            JsonElement currentValue = current.get(field);
            if (value != null && currentValue != null
                    && value.isJsonPrimitive() && currentValue.isJsonPrimitive()
                    && stripUrlCredentials(currentValue.getAsString()).equals(value.getAsString())
                    && !currentValue.getAsString().equals(value.getAsString())) {
                incoming.add(field, currentValue.deepCopy());
            }
        }
    }

    static boolean isWebHomeExtensionPref(String key) {
        return PREF_WEB_HOME_EXTENSION.equals(key) || key.startsWith("web_home_extension_") || key.startsWith("web_home_ext_enabled_");
    }

    private static boolean isAppPref(String key) {
        return APP_PREFS.contains(key)
                // 设置命名空间前缀：perf_*（含 perf_exo_/perf_mpv_/perf_ijk_/perf_kernel_，
                // 其迁移/实验标记已在上方先行排除）、弹幕、播放性能、播放参数显示、
                // LUT、多线程代理、逐曲歌词偏移。
                || key.startsWith("danmaku_") || key.startsWith("playback_performance_")
                || key.startsWith("perf_") || key.startsWith("player_stats_")
                || key.startsWith("lut_") || key.startsWith("multi_thread_proxy_")
                || key.startsWith("audio_lyric_offset_");
    }

    private static void restorePrefers(Map<String, ?> rawValues, boolean clear, boolean preserveMissingWebHomePrefs) {
        // 旧备份可能带着死键/安全本地键，落盘前统一剔除，不复活已删功能、不替本机开门
        Map<String, Object> values = stripExcluded(rawValues);
        // 不含凭据的备份不清空本机凭据；含凭据的旧备份非空值照常覆盖（见 mergeCredentials）
        mergeCredentials(values, Prefers.getPrefers().getAll());
        Map<String, Object> preserved = new HashMap<>();
        if (clear) {
            for (Map.Entry<String, ?> entry : Prefers.getPrefers().getAll().entrySet()) {
                // 安全本地键永不从备份文件导入，但全量恢复的 clear 不应顺手关掉
                // 本机已开的局域网管理/已填的 token：保留本机现值。
                if (SECURITY_LOCAL_PREFS.contains(entry.getKey())) {
                    preserved.put(entry.getKey(), entry.getValue());
                } else if (preserveMissingWebHomePrefs
                        && isWebHomeExtensionPref(entry.getKey())
                        && !values.containsKey(entry.getKey())) {
                    preserved.put(entry.getKey(), entry.getValue());
                }
            }
        }
        SharedPreferences.Editor editor = Prefers.getPrefers().edit();
        if (clear) editor.clear();
        if (containsPlaybackPerformanceProfile(values)) {
            editor.remove("playback_performance_profile_auto_light_v1");
        }
        putPrefers(editor, preserved);
        putPrefers(editor, values);
        editor.commit();
        HlsRuleConfig.invalidate();
    }

    private static void clearMpvConfigPreferences() {
        SharedPreferences preferences = Prefers.getPrefers();
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (String key : preferences.getAll().keySet()) {
            if (key.startsWith("mpv_config_")) {
                editor.remove(key);
                changed = true;
            }
        }
        if (changed) editor.commit();
    }

    private static boolean containsPlaybackPerformanceProfile(
            Map<String, ?> values) {
        return values.containsKey("playback_performance_profile")
                || values.containsKey("perf_exo_profile")
                || values.containsKey("perf_mpv_profile")
                || values.containsKey("perf_ijk_profile");
    }

    private static void putPrefers(SharedPreferences.Editor editor, Map<String, ?> values) {
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String) editor.putString(entry.getKey(), (String) value);
            else if (value instanceof Boolean) editor.putBoolean(entry.getKey(), (Boolean) value);
            else if (value instanceof Float) editor.putFloat(entry.getKey(), (Float) value);
            else if (value instanceof Integer) editor.putInt(entry.getKey(), (Integer) value);
            else if (value instanceof Long) editor.putLong(entry.getKey(), (Long) value);
            else if (value instanceof Number) {
                Number number = (Number) value;
                if (number.toString().contains(".")) editor.putFloat(entry.getKey(), number.floatValue());
                else editor.putInt(entry.getKey(), number.intValue());
            }
        }
    }

    /**
     * Post-restore WebHome refresh hook. The web layer registers itself at startup instead of
     * being imported here, because {@code bean -> web} was one of the bidirectional package
     * edges (master plan §2.3): a restore is bean/db work, and reloading extension registries
     * is web work. Keeping the call direction one-way is what lets {@code bean} stay a leaf.
     */
    private static final List<Runnable> WEB_HOME_REFRESH_LISTENERS = new CopyOnWriteArrayList<>();

    public static void onWebHomeRestored(Runnable listener) {
        if (listener != null) WEB_HOME_REFRESH_LISTENERS.add(listener);
    }

    public static void refreshWebHomeExtensions() {
        for (Runnable listener : WEB_HOME_REFRESH_LISTENERS) listener.run();
    }

    public int getWebHomeExtensionPreferenceCount() {
        int count = 0;
        for (String key : getPrefers().keySet()) if (isWebHomeExtensionPref(key)) count++;
        return count;
    }

    public int getWebHomeExtensionSourceCount() {
        Object value = getPrefers().get(PREF_WEB_HOME_EXTENSION_SOURCES);
        if (!(value instanceof String) || ((String) value).isEmpty()) return 0;
        try {
            JsonElement element = new Gson().fromJson((String) value, JsonElement.class);
            return element != null && element.isJsonArray() ? element.getAsJsonArray().size() : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    public List<Site> getSite() {
        return site == null ? Collections.emptyList() : site;
    }

    public void setSite(List<Site> site) {
        this.site = site;
    }

    public List<Live> getLive() {
        return live == null ? Collections.emptyList() : live;
    }

    public void setLive(List<Live> live) {
        this.live = live;
    }

    public List<Keep> getKeep() {
        return keep == null ? Collections.emptyList() : keep;
    }

    public void setKeep(List<Keep> keep) {
        this.keep = keep;
    }

    public List<Config> getConfig() {
        return config == null ? Collections.emptyList() : config;
    }

    public void setConfig(List<Config> config) {
        this.config = config;
    }

    public List<History> getHistory() {
        return history == null ? Collections.emptyList() : history;
    }

    public void setHistory(List<History> history) {
        this.history = history;
    }

    public List<TmdbSeasonProgress> getTmdbSeasonProgress() {
        return tmdbSeasonProgress == null ? Collections.emptyList() : tmdbSeasonProgress;
    }

    public void setTmdbSeasonProgress(List<TmdbSeasonProgress> progress) {
        this.tmdbSeasonProgress = progress;
    }

    public List<Following> getFollowing() {
        return following == null ? Collections.emptyList() : following;
    }

    public void setFollowing(List<Following> following) {
        this.following = following;
    }

    public List<FollowingSource> getFollowingSource() {
        return followingSource == null ? Collections.emptyList() : followingSource;
    }

    public void setFollowingSource(List<FollowingSource> followingSource) {
        this.followingSource = followingSource;
    }

    public Integer getFollowingSchemaVersion() {
        return followingSchemaVersion;
    }

    public void setFollowingSchemaVersion(Integer followingSchemaVersion) {
        this.followingSchemaVersion = followingSchemaVersion;
    }

    public boolean hasFollowingPayload() {
        return following != null && followingSchemaVersion != null && followingSchemaVersion > 0;
    }

    public List<Track> getTrack() {
        return track == null ? Collections.emptyList() : track;
    }

    public void setTrack(List<Track> track) {
        this.track = track;
    }

    public List<Device> getDevice() {
        return device == null ? Collections.emptyList() : device;
    }

    public void setDevice(List<Device> device) {
        this.device = device;
    }

    public Map<String, ?> getPrefers() {
        return prefers == null ? new HashMap<>() : prefers;
    }

    public void setPrefers(Map<String, ?> prefers) {
        this.prefers = prefers;
    }

    @NonNull
    @Override
    public String toString() {
        return App.gson().toJson(this);
    }
}
