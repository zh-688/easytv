package com.fongmi.android.tv.api.config;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.CatSource;
import com.fongmi.android.tv.api.CspWarmup;
import com.fongmi.android.tv.api.Decoder;
import com.fongmi.android.tv.api.TmdbSourceCredentialIngress;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.GroupRule;
import com.fongmi.android.tv.bean.HlsAdRule;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.TmdbConfig;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.CustomCspSetting;
import com.fongmi.android.tv.setting.InterfaceFailoverPolicy;
import com.fongmi.android.tv.setting.InterfaceFailoverState;
import com.fongmi.android.tv.setting.GroupRuleConfig;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.SettingKeys;
import com.fongmi.android.tv.core.UiNavigationHooks;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.api.webhome.WebHomeExtensionRegistry;
import com.fongmi.android.tv.core.AppContext;
import com.github.catvod.bean.Doh;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Path;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class VodConfig extends BaseConfig {

    /**
     * Starts the local HTTP server before a config load. Injected by the server side at
     * startup rather than called statically, because {@code api -> server} was a
     * bidirectional package edge and starting a server is not config loading.
     */
    private static volatile Runnable serverStarter;

    public static void onServerStart(Runnable starter) {
        serverStarter = starter;
    }

    static void ensureServer() {
        Runnable starter = serverStarter;
        if (starter != null) starter.run();
    }

    private static final String TAG = VodConfig.class.getSimpleName();

    private Site home;
    private String wall;
    private Parse parse;
    private List<Doh> doh;
    private List<Rule> rules;
    private List<HlsAdRule> hlsRules;
    private List<Site> sites;
    private List<String> ads;
    private List<String> flags;
    private List<Parse> parses;
    private volatile FailoverRound failoverRound;
    private volatile Object failoverDialog;

    public static VodConfig get() {
        return Loader.INSTANCE;
    }

    public static int getCid() {
        return get().getConfig().getId();
    }

    public static String getUrl() {
        return get().getConfig().getUrl();
    }

    public static String getDesc() {
        return get().getConfig().getDesc();
    }

    public static int getHomeIndex() {
        return get().getSites().indexOf(get().getHome());
    }

    public static boolean hasParse() {
        return !get().getParses().isEmpty();
    }

    public static void load(Config config, Callback callback) {
        get().startNewLoad(config, callback, "vod-config-load");
    }

    public static void selectConfig(Config config, Callback callback) {
        if (config == null) return;
        get().startNewLoad(config, callback, "vod-config-select");
    }

    public static void cancelFailover() {
        get().stopFailover();
    }

    private void startNewLoad(Config config, Callback callback, String reason) {
        abandonFailover();
        clear(reason).config(config);
        super.load(callback);
    }

    @Override
    public void load(Callback callback) {
        abandonFailover();
        super.load(callback);
    }

    /** Load with the default no-op callback; avoids callers constructing one (bean -> impl). */
    public void load() {
        load(new Callback());
    }

    private void loadFailoverAttempt(Config config, Callback callback) {
        clear("vod-config-failover").config(config);
        super.load(callback);
    }

    public VodConfig init() {
        return config(Config.vod());
    }

    public VodConfig config(Config config) {
        if (config != null) SubscriptionTmdbCredentialStore.beginSubscription(config.getId(), config.getUrl(), "vod-config");
        this.config = config;
        return this;
    }

    public VodConfig clear() {
        return clear("vod-config-clear");
    }

    public VodConfig clear(String reason) {
        ads = null;
        doh = null;
        home = null;
        wall = null;
        parse = null;
        sites = null;
        flags = null;
        rules = null;
        hlsRules = null;
        parses = null;
        WebHomeExtensionRegistry.get().setGlobalSources(null, "");
        BaseLoader.get().clear(reason);
        RuleConfig.get().invalidate();
        HlsRuleConfig.invalidate();
        GroupRuleConfig.setInterfaceRules(List.of());
        return this;
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Config defaultConfig() {
        return Config.vod();
    }

    @Override
    protected void postEvent() {
        if (failoverRound != null) return;
        super.postEvent();
        ConfigEvent.vod();
    }

    @Override
    protected void load(Config config) throws Throwable {
        // 猫源填的是 bundle 地址（.js.md5），要先在本机把 Node 服务跑起来，再读它的 /config
        String url;
        String json;
        if (isOriginPrivateLoad() && !CatSource.isBundle(config.getUrl()) && isLocalConfig(config.getUrl())) {
            // 原源 worker 禁主 Server，file:// 不能经 Server 转 HTTP：直接在私有进程内只读原文件。
            java.io.File file;
            try { file = new java.io.File(java.net.URI.create(config.getUrl())); }
            catch (IllegalArgumentException legacy) { file = com.github.catvod.utils.Path.local(config.getUrl()); }
            if (!file.isFile()) throw new java.io.FileNotFoundException(config.getUrl());
            url = file.toURI().toString();
            json = com.github.catvod.utils.Path.read(file);
        } else {
            url = CatSource.isBundle(config.getUrl()) ? CatSource.serve(config.getUrl()) : UrlUtil.convert(config.getUrl());
            json = Decoder.getJson(url, TAG);
        }
        TmdbSourceCredentialIngress.Ingress ingress = TmdbSourceCredentialIngress.extractRootAndStrip(json);
        JsonObject object = CatSource.normalize(url, Json.parse(ingress.getSanitizedJson()));
        checkJson(config, object);
        if (!isLoaded()) throw new Exception("VOD sites is empty");
        acceptSubscriptionCredential(ingress.getCandidateKey(), config);
        // 远程接口成功后落盘缓存：接口站抽风/断网冷启动时用上次成功配置兜底。
        // 本地 file 配置本身就在盘上，不缓存；仓库（urls）型跳过，缓存的是最终配置。
        if (!isOriginPrivateLoad() && !object.has("urls")) saveConfigCache(config, json);
    }

    public void loadOriginConfig(Config origin) throws Throwable {
        if (!com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.isWorker()
                || com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.storage() == null) {
            throw new IllegalStateException("ISOLATION_ERROR: private origin context required");
        }
        setOriginPrivateLoad(true);
        config(origin);
        beforeLoad();
        load(origin);
    }

    private static boolean isLocalConfig(String value) {
        if (TextUtils.isEmpty(value)) return false;
        String trimmed = value.trim();
        if (trimmed.startsWith("file:")) return true;
        return !trimmed.contains("://");
    }

    private static void acceptSubscriptionCredential(String candidateApiKey, Config config) {
        if (candidateApiKey == null || candidateApiKey.isEmpty() || config == null) {
            SpiderDebug.log("tmdb-credential", "config-candidate skip candidate=%s config=%s", candidateApiKey != null && !candidateApiKey.isEmpty(), config != null);
            return;
        }
        boolean userReady = TmdbConfig.objectFrom(SettingSource.current().getString(SettingKeys.TMDB_CONFIG, "")).isReady();
        SubscriptionTmdbCredentialStore.Scope scope = SubscriptionTmdbCredentialStore.currentScope();
        boolean urlMatch = scope.isAvailable() && scope.getConfigUrl().equals(normalizeConfigUrl(config.getUrl()));
        SpiderDebug.log("tmdb-credential", "config-candidate present=true userReady=%s scopeAvailable=%s scopeId=%d configId=%d urlMatch=%s",
                userReady, scope.isAvailable(), scope.getConfigId(), config.getId(), urlMatch);
        if (userReady) {
            SubscriptionTmdbCredentialStore.discardCredential();
            return;
        }
        if (!scope.isAvailable() || scope.getConfigId() != config.getId() || !scope.getConfigUrl().equals(normalizeConfigUrl(config.getUrl()))) return;
        if (TmdbConfig.objectFrom(SettingSource.current().getString(SettingKeys.TMDB_CONFIG, "")).isReady()) {
            SubscriptionTmdbCredentialStore.discardCredential();
            return;
        }
        boolean accepted = SubscriptionTmdbCredentialStore.accept(candidateApiKey, scope.getConfigId(), scope.getConfigUrl(),
                scope.getEpoch(), "subscription-config", config.getUrl());
        SpiderDebug.log("tmdb-credential", "config-candidate accept=%s epoch=%d", accepted, scope.getEpoch());
    }

    private static String normalizeConfigUrl(String value) {
        String normalized = value == null ? "" : value.trim();
        while (normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }

    @Override
    protected boolean isLoaded() {
        return !getSites().isEmpty();
    }

    /** 原源 worker 专用：私有加载模式，禁主 Server／失败切换／主进程副作用。 */
    public static void setOriginPrivateLoad(boolean enabled) {
        BaseConfig.setOriginPrivateLoad(enabled);
    }

    public static boolean isOriginPrivateLoad() {
        return BaseConfig.isOriginPrivateLoad();
    }

    @Override
    protected void beforeLoad() {
        CspWarmup.reset();
    }

    @Override
    protected void onLoadSuccess() {
        if (isOriginPrivateLoad()) return;
        CspWarmup.schedule("vod-config-loaded");
        InterfaceAdRuleLearningService.schedule(getConfig().getDesc(), getConfig().getUrl(), getAds(), getRules());
    }

    private void checkJson(Config config, JsonObject object) throws Throwable {
        if (object.has("msg")) {
            throw new Exception(object.get("msg").getAsString());
        } else if (object.has("urls")) {
            parseDepot(config, object);
        } else {
            parseConfig(config, object);
        }
    }

    private void parseDepot(Config config, JsonObject object) throws Throwable {
        List<Depot> items = Depot.arrayFrom(object.getAsJsonArray("urls").toString());
        List<Config> configs = new ArrayList<>();
        for (Depot item : items) configs.add(Config.find(item, VOD));
        if (configs.isEmpty()) throw new Exception("Depot urls is empty");
        load(this.config = configs.get(0));
        Config.delete(config.getUrl());
    }

    private void parseConfig(Config config, JsonObject object) {
        CustomCspSetting.inject(object);
        initList(object);
        initLive(config, object);
        initWall(config, object);
        initSite(config, object);
        initParse(config, object);
        WebHomeExtensionRegistry.get().setGlobalSources(object.get("webHomeExtensions"), config.getUrl());
        config.setLogo(Json.safeString(object, "logo"));
        config.setNotice(Json.safeString(object, "notice"));
        config.setDanmaku(Json.safeString(object, "danmaku"));
    }

    void onConfigFailure(Config config, Callback callback, Throwable error) {
        FailoverRound current = failoverRound;
        String message = configErrorMessage(error);
        // 原源私有加载绝不接管当前配置的失败切换：加载失败就是 CONFIG_LOAD_FAILED。
        if (isOriginPrivateLoad()) {
            App.post(() -> callback.error(message));
            return;
        }
        if (current != null && callback == current.attemptCallback) {
            current.lastError = message;
            App.post(() -> onAttemptFailure(current));
            return;
        }

        int mode = Setting.getInterfaceFailoverMode();
        if (!InterfaceFailoverPolicy.shouldFailover(mode)) {
            if (!tryCachedConfig(config, callback)) App.post(() -> callback.error(message));
            return;
        }

        String originUrl = config.getUrl();
        List<String> addresses = config.getUrls();
        int limit = InterfaceFailoverPolicy.fallbackLimit(addresses.size());
        List<Config> remaining = new ArrayList<>();
        for (String address : addresses) {
            if (remaining.size() >= limit || TextUtils.equals(address, originUrl)) continue;
            remaining.add(copyWithUrl(config, address));
        }
        if (remaining.isEmpty()) {
            if (!tryCachedConfig(config, callback)) App.post(() -> callback.error(message));
            return;
        }

        FailoverRound round = new FailoverRound(config, config.getDesc(), remaining, callback, message,
                new InterfaceFailoverState(mode, originUrl, urls(remaining)));
        failoverRound = round;
        if (InterfaceFailoverPolicy.isConfirm(mode)) {
            App.post(() -> showConfirmDialog(round));
        } else {
            App.post(this::startNextAttempt);
        }
    }

    private void onAttemptFailure(FailoverRound round) {
        if (failoverRound != round) return;
        int mode = Setting.getInterfaceFailoverMode();
        if (!InterfaceFailoverPolicy.shouldFailover(mode) || !round.state.shouldContinueAfterFailure()) {
            finishFailure(round, round.lastError);
            return;
        }
        startNextAttempt();
    }

    private void startNextAttempt() {
        FailoverRound round = failoverRound;
        if (round == null) return;
        if (!InterfaceFailoverPolicy.shouldFailover(Setting.getInterfaceFailoverMode())) {
            finishFailure(round, round.lastError);
            return;
        }
        String nextUrl = round.state.nextAutomatic();
        if (nextUrl == null) {
            finishFailure(round, round.lastError);
            return;
        }
        Config next = findCandidate(round.candidates, nextUrl);
        if (next == null) {
            finishFailure(round, round.lastError);
            return;
        }
        Notify.show(ResUtil.getString(R.string.interface_failover_next, next.getDesc()));
        round.attemptCallback = new Callback() {
            @Override
            public void success() {
                if (round.attemptCallback != this) return;
                finishSuccess(round);
            }

            @Override
            public void error(String msg) {
                if (round.attemptCallback != this) return;
                round.lastError = msg;
                App.post(() -> {
                    if (round.attemptCallback == this) onAttemptFailure(round);
                });
            }
        };
        loadFailoverAttempt(next, round.attemptCallback);
    }

    private void startSelectedAttempt(FailoverRound round, int index) {
        if (failoverRound != round || index < 0 || index >= round.candidates.size()) return;
        if (!InterfaceFailoverPolicy.shouldFailover(Setting.getInterfaceFailoverMode())) {
            finishFailure(round, round.lastError);
            return;
        }
        Config selected = round.candidates.get(index);
        String selectedUrl = round.state.select(index);
        if (selectedUrl == null) {
            finishFailure(round, round.lastError);
            return;
        }
        Notify.show(ResUtil.getString(R.string.interface_failover_next, selected.getDesc()));
        round.attemptCallback = new Callback() {
            @Override
            public void success() {
                if (round.attemptCallback != this) return;
                finishSuccess(round);
            }

            @Override
            public void error(String msg) {
                if (round.attemptCallback != this) return;
                round.lastError = msg;
                App.post(() -> {
                    if (round.attemptCallback == this) onAttemptFailure(round);
                });
            }
        };
        loadFailoverAttempt(selected, round.attemptCallback);
    }

    private void showConfirmDialog(FailoverRound round) {
        if (failoverRound != round) return;
        android.app.Activity activity = App.activity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            finishFailure(round, round.lastError);
            return;
        }
        CharSequence[] labels = new CharSequence[round.candidates.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = round.candidates.get(i).getDesc();
        // 统一选择弹窗（药丸行+选中态）经 :core 契约弹出，api 不直引 ui.dialog。
        // resolved 区分「点按钮确认/取消」与「划掉/返回键取消」：后者只走 onDismiss，
        // 语义与旧裸列表弹窗的 OnCancelListener 一致。stop/cancel/abandon 主动关闭时
        // 先把 failoverDialog 置空，onDismiss 见句柄对不上便不再重复取消。
        final boolean[] resolved = {false};
        final Object[] handle = new Object[1];
        handle[0] = UiNavigationHooks.showSingleConfirmChoice(activity,
                ResUtil.getString(R.string.interface_failover_title),
                ResUtil.getString(R.string.interface_failover_message, round.originDesc),
                labels, 0,
                ResUtil.getString(R.string.interface_failover_switch),
                ResUtil.getString(R.string.dialog_cancel),
                new UiNavigationHooks.ChoiceCallback() {
                    @Override public void onPositive(int selected) {
                        resolved[0] = true;
                        startSelectedAttempt(round, selected);
                    }
                    @Override public void onNegative() {
                        resolved[0] = true;
                        cancelFailover(round);
                    }
                    @Override public void onDismiss() {
                        if (failoverDialog == handle[0]) failoverDialog = null;
                        else return;
                        if (!resolved[0]) cancelFailover(round);
                    }
                });
        if (handle[0] == null) {
            finishFailure(round, round.lastError);
            return;
        }
        failoverDialog = handle[0];
    }

    private void cancelFailover(FailoverRound round) {
        if (failoverRound != round) return;
        cancelRound(round);
        Notify.show(R.string.interface_failover_cancelled);
    }

    private void stopFailover() {
        FailoverRound round = failoverRound;
        if (round == null) return;
        round.state.cancel();
        boolean loading = round.attemptCallback != null;
        if (loading) cancelLoad(true);
        failoverRound = null;
        Object dialog = failoverDialog;
        failoverDialog = null;
        UiNavigationHooks.dismissChoice(dialog);
        round.callback.error(errorMessage(round.lastError));
    }

    private void cancelRound(FailoverRound round) {
        if (failoverRound != round) return;
        round.state.cancel();
        if (round.attemptCallback != null) cancelLoad(true);
        failoverRound = null;
        Object dialog = failoverDialog;
        failoverDialog = null;
        UiNavigationHooks.dismissChoice(dialog);
        round.callback.error(errorMessage(round.lastError));
    }

    private void finishSuccess(FailoverRound round) {
        if (failoverRound != round) return;
        Config loaded = getConfig();
        if (loaded != null && round.origin != null && loaded.getId() == round.origin.getId()) {
            round.origin.url(loaded.getUrl()).update();
            config(round.origin);
        }
        failoverRound = null;
        super.postEvent();
        ConfigEvent.vod();
        round.callback.success();
    }

    private void finishFailure(FailoverRound round, String message) {
        if (failoverRound != round) return;
        failoverRound = null;
        // 故障转移也全失败时，最后用上次成功缓存兜底进首页。
        if (tryCachedConfig(round.origin, round.callback)) return;
        super.postEvent();
        ConfigEvent.vod();
        round.callback.error(errorMessage(message));
    }

    /** 错误文案区分证书/超时/网络/HTTP/解析，用户能分清是网、接口还是格式问题。 */
    private static String configErrorMessage(Throwable error) {
        // 配置源自签/过期证书或被中间人拦截时严格校验会拒，先于其它分类给出可判断文案。
        if (com.github.catvod.net.OkHttp.isCertificateError(error))
            return ResUtil.getString(R.string.error_config_certificate);
        for (Throwable e = error; e != null; e = e.getCause()) {
            String name = e.getClass().getSimpleName();
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (e instanceof java.net.SocketTimeoutException || name.contains("Timeout"))
                return ResUtil.getString(R.string.error_config_timeout);
            if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException)
                return ResUtil.getString(R.string.error_config_network);
            if (msg.matches(".*\\bHTTP [45]\\d\\d\\b.*") || name.contains("Http"))
                return ResUtil.getString(R.string.error_config_http, msg);
            if (name.contains("Json") || name.contains("Syntax") || msg.contains("sites is empty"))
                return ResUtil.getString(R.string.error_config_parse);
        }
        return Notify.getError(R.string.error_config_get, error);
    }

    private static java.io.File configCacheFile() {
        return new java.io.File(Path.files(), "vod-config-cache.json");
    }

    private static boolean isRemoteConfig(String url) {
        return url != null && (url.startsWith("http://") || url.startsWith("https://"));
    }

    private void saveConfigCache(Config config, String json) {
        if (config == null || !isRemoteConfig(config.getUrl()) || json == null || json.length() > 8 * 1024 * 1024) return;
        try {
            JsonObject cache = new JsonObject();
            cache.addProperty("url", config.getUrl());
            cache.addProperty("time", System.currentTimeMillis());
            cache.addProperty("json", json);
            java.io.File file = configCacheFile();
            java.io.File tmp = new java.io.File(file.getParentFile(), file.getName() + ".tmp");
            java.nio.file.Files.write(tmp.toPath(), cache.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (!tmp.renameTo(file)) {
                java.nio.file.Files.copy(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                tmp.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 加载失败兜底：缓存与当前接口地址一致时，用上次成功配置解析进首页并提示。
     * 返回 true 表示已接管回调（异步解析，成功 success、失败 error），false 表示无可用缓存。
     */
    private boolean tryCachedConfig(Config config, Callback callback) {
        if (config == null || callback == null || isOriginPrivateLoad() || !isRemoteConfig(config.getUrl())) return false;
        java.io.File file = configCacheFile();
        if (!file.isFile() || file.length() == 0 || file.length() > 16 * 1024 * 1024) return false;
        // 同步窥探头部 url（写缓存时 url 在最前）：地址对不上就别接管回调，
        // 让原失败流程（故障转移提示/错误文案）照常走。
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            byte[] head = in.readNBytes(4096);
            String text = new String(head, java.nio.charset.StandardCharsets.UTF_8);
            if (!text.contains("\"url\":\"" + config.getUrl() + "\"")
                    && !text.contains(normalizeConfigUrl(config.getUrl()))) return false;
        } catch (Throwable e) {
            return false;
        }
        Task.submit(() -> {
            try {
                JsonObject cache = Json.parse(Path.read(file)).getAsJsonObject();
                if (!normalizeConfigUrl(config.getUrl()).equals(normalizeConfigUrl(Json.safeString(cache, "url"))))
                    throw new IllegalStateException("cache url mismatch");
                String json = Json.safeString(cache, "json");
                if (TextUtils.isEmpty(json)) throw new IllegalStateException("cache empty");
                clear("vod-config-cache-fallback").config(config);
                TmdbSourceCredentialIngress.Ingress ingress = TmdbSourceCredentialIngress.extractRootAndStrip(json);
                checkJson(config, CatSource.normalize(config.getUrl(), Json.parse(ingress.getSanitizedJson())));
                if (!isLoaded()) throw new Exception("VOD sites is empty");
                onLoadSuccess();
                App.post(() -> {
                    Notify.show(R.string.config_cache_fallback);
                    super.postEvent();
                    ConfigEvent.vod();
                    callback.success();
                });
            } catch (Throwable e) {
                App.post(() -> callback.error(Notify.getError(R.string.error_config_get, e)));
            }
        });
        return true;
    }

    private String errorMessage(String message) {
        return TextUtils.isEmpty(message) ? Notify.getError(R.string.error_config_get, new Exception("Configuration get failed")) : message;
    }

    private void abandonFailover() {
        if (failoverRound != null) {
            failoverRound.state.cancel();
            cancelLoad(false);
        }
        failoverRound = null;
        Object dialog = failoverDialog;
        failoverDialog = null;
        if (dialog != null) App.post(() -> UiNavigationHooks.dismissChoice(dialog));
    }

    private List<String> urls(List<Config> configs) {
        List<String> urls = new ArrayList<>();
        for (Config config : configs) urls.add(config.getUrl());
        return urls;
    }

    private Config findCandidate(List<Config> configs, String url) {
        for (Config config : configs) if (TextUtils.equals(config.getUrl(), url)) return config;
        return null;
    }

    private Config copyWithUrl(Config source, String url) {
        Config copy = Config.objectFrom(source.toString());
        copy.setUrl(url);
        return copy;
    }

    private static final class FailoverRound {

        private final String originDesc;
        private final Config origin;
        private final List<Config> candidates;
        private final Callback callback;
        private final InterfaceFailoverState state;
        private String lastError;
        private Callback attemptCallback;

        private FailoverRound(Config origin, String originDesc, List<Config> candidates, Callback callback, String lastError,
                              InterfaceFailoverState state) {
            this.originDesc = originDesc;
            this.origin = origin;
            this.candidates = candidates;
            this.callback = callback;
            this.lastError = lastError;
            this.state = state;
        }
    }

    private void initList(JsonObject object) {
        setHeaders(Header.arrayFrom(fetchArray(object, "headers")));
        setProxy(Proxy.arrayFrom(fetchArray(object, "proxy")));
        setRules(Rule.arrayFrom(fetchArray(object, "rules")));
        setHlsRules(HlsAdRule.arrayFrom(fetchArray(object, "hlsRules")));
        setGroupRules(GroupRule.arrayFrom(fetchArray(object, "groupRules")));
        setDoh(Doh.arrayFrom(fetchArray(object, "doh")));
        setFlags(Json.safeListString(object, "flags"));
        setHosts(Json.safeListString(object, "hosts"));
        setAds(Json.safeListString(object, "ads"));
    }

    private void initLive(Config config, JsonObject object) {
        if (Json.isEmpty(object, "lives")) return;
        Config temp = Config.find(config, LIVE).save();
        boolean sync = LiveConfig.get().needSync(config.getUrl());
        if (sync) LiveConfig.get().config(temp.update()).parse(object);
    }

    private void initWall(Config config, JsonObject object) {
        if (Json.isEmpty(object, "wallpaper")) return;
        this.wall = Json.safeString(object, "wallpaper");
        Config temp = Config.find(wall, config.getName(), WALL).save();
        boolean sync = WallConfig.get().needSync(wall);
        if (sync) WallConfig.get().config(temp.update());
    }

    private void initSite(Config config, JsonObject object) {
        String spider = Json.safeString(object, "spider");
        BaseLoader.get().parseJar(spider, true);
        setSites(Json.safeListElement(object, "sites").stream().map(e -> Site.objectFrom(e, spider)).distinct().collect(Collectors.toCollection(ArrayList::new)));
        Map<String, Site> items = Site.findAll().stream().collect(Collectors.toMap(Site::getKey, Function.identity()));
        getSites().forEach(site -> site.sync(items.get(site.getKey())));
        CustomCspSetting.Result custom = CustomCspSetting.inject(getSites());
        Site home = !custom.home().isEmpty() ? custom.home() : getSites().stream().filter(item -> item.getKey().equals(config.getHome())).findFirst().orElse(getSites().isEmpty() ? new Site() : getSites().get(0));
        setHome(config, home, false);
    }

    private void initParse(Config config, JsonObject object) {
        setParses(Json.safeListElement(object, "parses").stream().map(Parse::objectFrom).distinct().collect(Collectors.toCollection(ArrayList::new)));
        setParse(config, getParses().isEmpty() ? new Parse() : getParses().stream().filter(item -> item.getName().equals(config.getParse())).findFirst().orElse(getParses().get(0)), false);
    }

    public List<Site> getSites() {
        return sites == null ? Collections.emptyList() : sites;
    }

    private void setSites(List<Site> sites) {
        this.sites = sites;
    }

    public List<Parse> getParses() {
        return parses == null ? Collections.emptyList() : parses;
    }

    private void setParses(List<Parse> parses) {
        if (!parses.isEmpty()) parses.add(0, Parse.god());
        this.parses = parses;
    }

    public List<Doh> getDoh() {
        List<Doh> items = Doh.get(AppContext.current().context());
        if (doh == null) return items;
        items.removeAll(doh);
        items.addAll(doh);
        return items;
    }

    private void setDoh(List<Doh> doh) {
        this.doh = doh;
    }

    public List<Rule> getRules() {
        return rules == null ? Collections.emptyList() : rules;
    }

    public List<HlsAdRule> getHlsRules() {
        return hlsRules == null ? Collections.emptyList() : hlsRules;
    }

    private void setHlsRules(List<HlsAdRule> rules) {
        this.hlsRules = rules;
        HlsRuleConfig.invalidate();
    }

    private void setGroupRules(List<GroupRule> rules) {
        GroupRuleConfig.setInterfaceRules(rules);
    }

    private void setRules(List<Rule> rules) {
        this.rules = rules;
        RuleConfig.get().invalidate();
    }

    public List<Parse> getParses(int type) {
        return getParses().stream().filter(item -> item.getType() == type).toList();
    }

    public List<Parse> getParses(int type, String flag) {
        List<Parse> items = getParses(type);
        List<Parse> filter = items.stream().filter(item -> item.getExt().getFlag().contains(flag)).toList();
        return filter.isEmpty() ? items : filter;
    }

    public List<String> getFlags() {
        return flags == null ? Collections.emptyList() : flags;
    }

    private void setFlags(List<String> flags) {
        this.flags = flags;
    }

    public List<String> getAds() {
        return ads == null ? Collections.emptyList() : ads;
    }

    private void setAds(List<String> ads) {
        this.ads = ads;
        RuleConfig.get().invalidate();
    }

    public Parse getParse() {
        return parse == null ? new Parse() : parse;
    }

    public void setParse(Parse parse) {
        setParse(getConfig(), parse, true);
    }

    public Site getHome() {
        return home == null ? new Site() : home;
    }

    public void setHome(Site site) {
        setHome(getConfig(), site, true);
        RefreshEvent.home();
    }

    public String getWall() {
        return TextUtils.isEmpty(wall) ? "" : wall;
    }

    public Parse getParse(String name) {
        return getParses().stream().filter(item -> item.getName().equals(name)).findFirst().orElse(new Parse());
    }

    public Site getSite(String key) {
        Site exact = getSites().stream().filter(item -> item.getKey().equals(key)).findFirst().orElse(null);
        if (exact != null) return exact;
        // Following and history identities intentionally normalize source keys to lowercase. Preserve
        // compatibility with saved routes when a current configuration changes only key case.
        return getSites().stream().filter(item -> item.getKey().equalsIgnoreCase(key)).findFirst().orElse(new Site());
    }

    private void setParse(Config config, Parse parse, boolean save) {
        this.parse = parse;
        this.parse.setSelected(true);
        config.setParse(parse.getName());
        getParses().forEach(item -> item.setSelected(parse));
        if (save) config.save();
    }

    private void setHome(Config config, Site site, boolean save) {
        home = site;
        home.setSelected(true);
        config.setHome(home.getKey());
        if (save) config.save();
        getSites().forEach(item -> item.setSelected(home));
    }

    private static class Loader {
        static volatile VodConfig INSTANCE = new VodConfig();
    }
}
