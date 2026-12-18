package com.fongmi.android.tv;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.HandlerCompat;

import com.fongmi.android.tv.bean.Device;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.server.proxy.MultiThreadProxy;
import com.fongmi.android.tv.cache.CacheScheduler;
import com.fongmi.android.tv.playback.PlaybackRemoteSyncer;
import com.fongmi.android.tv.player.MediaBadgeCatalog;
import com.fongmi.android.tv.player.PlaybackMemoryMonitor;
import com.fongmi.android.tv.player.PlaybackSystemConditionMonitor;
import com.fongmi.android.tv.playstate.PlaybackRecoveryMonitor;
import com.fongmi.android.tv.plugin.PluginBootstrap;
import com.fongmi.android.tv.plugin.PluginController;
import com.fongmi.android.tv.plugin.PluginHostEvents;
import com.fongmi.android.tv.setting.AppBranding;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.ProxySetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.utils.CrashReport;
import com.fongmi.android.tv.utils.DanmakuSearchListFocusFixer;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PreviousProcessCrashRecovery;
import com.fongmi.android.tv.utils.PreviousProcessExitLogger;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.WebViewDataDirectoryGuard;
import com.fongmi.hook.Hook;
import com.github.catvod.crawler.DebugLogStore;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.Init;
import com.google.gson.Gson;
import me.jessyan.autosize.AutoSize;

import java.io.File;

public class App extends Application implements Application.ActivityLifecycleCallbacks {

    private static volatile App instance;

    private final Handler handler;
    private final Gson gson;
    private final long time;

    private final Runnable backgroundServicesStarter = () -> Task.execute(this::startBackgroundServicesNow);
    private volatile boolean backgroundServicesWanted;

    private volatile Activity activity;
    private volatile int foregroundActivities;
    private volatile Context originContext;
    private Hook hook;
    private volatile boolean lightweightProcess = true;
    /** Only the crash page process skips language resources; recovery helpers keep the old path. */
    private volatile boolean crashPageProcess;

    /** 同一语言上语言更新连续失败的次数上限，超过后放弃该语言，避免热路径无限重试。 */
    private static final int MAX_RESOURCES_APPLY_ATTEMPTS = 3;

    private final Object resourcesLock = new Object();
    private volatile Resources resources;
    private volatile int resourcesLanguage = Integer.MIN_VALUE;
    private int resourcesFailedLanguage = Integer.MIN_VALUE;
    private int resourcesFailures;

    public App() {
        instance = this;
        gson = new Gson();
        time = System.currentTimeMillis();
        handler = HandlerCompat.createAsync(Looper.getMainLooper());
    }

    public static App get() {
        return instance;
    }

    public static Gson gson() {
        return get().gson;
    }

    public static long time() {
        return get().time;
    }

    public static Activity activity() {
        return get().activity;
    }

    public static boolean isForeground() {
        App app = get();
        return app != null && app.foregroundActivities > 0;
    }

    public static void post(Runnable runnable) {
        get().handler.post(runnable);
    }

    public static void post(Runnable runnable, long delayMillis) {
        get().handler.removeCallbacks(runnable);
        if (delayMillis >= 0) get().handler.postDelayed(runnable, delayMillis);
    }

    public static void removeCallbacks(Runnable runnable) {
        get().handler.removeCallbacks(runnable);
    }

    public static void removeCallbacks(Runnable... runnable) {
        for (Runnable r : runnable) get().handler.removeCallbacks(r);
    }

    public void setHook(Hook hook) {
        this.hook = hook;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // Registered first: the origin worker path below and every other process kind reach the
        // three hook methods through core.AppHooks instead of App.get() (batch 2.2 close-out).
        com.fongmi.android.tv.core.AppHooks.install(new com.fongmi.android.tv.core.AppHooks.Impl() {
            @Override public void setHook(com.fongmi.hook.Hook hook) { App.this.setHook(hook); }
            @Override public void installOriginContext(Context context) { App.this.installOriginContext(context); }
            @Override public void invalidateResources() { App.this.invalidateResources(); }
            @Override public Context applicationContext() { return App.this; }
        });
        com.fongmi.android.tv.core.AppContext.install(this);
        // New-style spider host hooks (FongMi upstream parity): context,
        // foreground activity, toast and the unified spider dialog.
        com.github.catvod.Runtime.set(base);
        com.github.catvod.Runtime.setActivity(App::activity);
        com.github.catvod.Runtime.setToast(text -> App.post(() -> com.fongmi.android.tv.utils.Notify.showShort(text)));
        com.github.catvod.Runtime.setDialog(com.fongmi.android.tv.ui.dialog.SpiderDialog::show);
        // 下层（player）需要打开播放页 / 恢复页时经这里回调；实现留在 ui 层，
        // 使 player 不再 import 任何 ui.*（断开 `player ↔ ui` 双向依赖，ADR-0029）。
        // ADR-0051：SettingSource 已下沉到 :core，不能再自引用 setting 包的实现，
        // 改为在此注册。必须先于任何 Setting.* 读取。
        com.fongmi.android.tv.core.setting.SettingSource.install(
                new com.fongmi.android.tv.setting.SharedPrefsSettingSource());
        // 接口响应磁盘缓存开关（默认开）注入 catvod 网络层；须先于任何 client 派生，
        // 拦截器逐请求读这个值，设置页切换后立即生效。
        com.github.catvod.net.OkHttp.setHttpCacheEnabled(com.fongmi.android.tv.setting.Setting.isHttpCache());
        // ADR-0055：utils 的 4 处 api 依赖收口（AppBackup / AudioUtil / ImgUtil / Sniffer），
        // 断掉 api <-> utils 这对双向依赖。Site/Rule 以 Object 传递，因为 :core 不能依赖 bean。
        com.fongmi.android.tv.core.ConfigHooks.install(new com.fongmi.android.tv.core.ConfigHooks.Impl() {
            @Override public Object findSite(String key) { return com.fongmi.android.tv.api.config.VodConfig.get().getSite(key); }
            @Override public String configLogo() {
                com.fongmi.android.tv.bean.Config config = com.fongmi.android.tv.api.config.VodConfig.get().getConfig();
                return config == null || config.getLogo() == null ? "" : config.getLogo();
            }
            @Override public java.util.List<Object> sniffRules() {
                return new java.util.ArrayList<>(com.fongmi.android.tv.api.config.RuleConfig.get().getRules());
            }
            @Override public int backgroundPlaybackMode() {
                return com.fongmi.android.tv.setting.PlayerSetting.getBackground();
            }
            @Override public float customAspectRatio() {
                return com.fongmi.android.tv.setting.PlayerSetting.getCustomAspectRatio();
            }
            @Override public void reloadConfigsAfterRestore() {
                com.fongmi.android.tv.api.config.VodConfig.get().clear("app-backup").init().load(null);
                com.fongmi.android.tv.api.config.LiveConfig.get().clear().init().load();
                com.fongmi.android.tv.api.config.WallConfig.get().initPreservingSelection().load();
            }
        });
        com.fongmi.android.tv.core.JsonHooks.install(gson());
        com.fongmi.android.tv.core.ThreadingHooks.install(new com.fongmi.android.tv.core.ThreadingHooks.Impl() {
            @Override public void post(Runnable runnable) { App.post(runnable); }
            @Override public java.util.concurrent.Future<?> submit(Runnable task) { return com.fongmi.android.tv.utils.Task.submit(task); }
        });
        // cache 模块的 12 条出边收口（ADR-0043）：11 处 App.post 走 ThreadingHooks，
        com.fongmi.android.tv.core.RefreshHooks.install(new com.fongmi.android.tv.core.RefreshHooks.Impl() {
            @Override public void keep() { com.fongmi.android.tv.event.RefreshEvent.keep(); }
            @Override public void history() { com.fongmi.android.tv.event.RefreshEvent.history(); }
            @Override public void home() { com.fongmi.android.tv.event.RefreshEvent.home(); }
            @Override public void configCommon() { com.fongmi.android.tv.event.ConfigEvent.common(); }
        });
        // 其余 8 个能力调用走这里。实现在此注册，cache 只依赖 :core。
        com.fongmi.android.tv.core.CacheHooks.install(new com.fongmi.android.tv.core.CacheHooks.Impl() {
            @Override public boolean isUpdating() { return com.fongmi.android.tv.Updater.isDownloading(); }
            @Override public boolean isApkPushActive() { return com.fongmi.android.tv.server.process.ApkUrlPush.isActive(); }
            @Override public java.util.Set<String> activePluginKeys() { return com.fongmi.android.tv.api.loader.BaseLoader.get().activePluginKeys(); }
            @Override public boolean clearWebHomeExtensions() {
                com.fongmi.android.tv.api.webhome.WebHomeExtensionRegistry.get().clear();
                return true;
            }
            @Override public boolean clearWebHomeRawCache() { return com.fongmi.android.tv.web.WebHomeRawAdapter.clearCache(); }
            @Override public boolean clearEpgCache() { return com.fongmi.android.tv.api.parser.EpgParser.clearCache(); }
            @Override public boolean clearMpvHlsCache() {
                return androidx.media3.mpvplayer.MpvHlsCacheCoordinator
                        .shared(com.github.catvod.utils.Path.cache("mpv_hls")).clearIfIdle();
            }
            @Override public void clearGlideDiskCache() {
                com.bumptech.glide.Glide.get(App.this).clearDiskCache();
            }
            @Override public void clearPluginAuditLog() { com.fongmi.android.tv.plugin.PluginAuditLog.get().clear(); }
            @Override public void publishCacheChanged() { com.fongmi.android.tv.event.RefreshEvent.cache(); }
        });
        com.fongmi.android.tv.core.UiNavigationHooks.install(new com.fongmi.android.tv.core.UiNavigationHooks.Impl() {
            @Override public void openPlayback(Activity activity, String url) {
                com.fongmi.android.tv.ui.activity.VideoActivity.start(activity, url);
            }
            @Override public Object showWebSnifferDialog(android.view.View parent, boolean tv) {
                return tv
                        ? com.fongmi.android.tv.ui.dialog.tv.WebDialog.create(parent).show()
                        : com.fongmi.android.tv.ui.dialog.phone.WebDialog.create(parent).show();
            }
            @Override public void applyDialogShell(androidx.appcompat.app.AlertDialog dialog) {
                com.fongmi.android.tv.ui.dialog.LightDialog.apply(dialog);
            }
            @Override public Object showSingleConfirmChoice(Activity activity, CharSequence title, CharSequence message,
                    CharSequence[] items, int selected, String positive, String negative,
                    com.fongmi.android.tv.core.UiNavigationHooks.ChoiceCallback callback) {
                if (!(activity instanceof androidx.fragment.app.FragmentActivity fragmentActivity)) return null;
                return com.fongmi.android.tv.ui.dialog.ChoiceDialog.showSingleConfirm(
                        fragmentActivity.getSupportFragmentManager(), title, message, items, selected, positive, negative,
                        which -> { if (callback != null) callback.onPositive(which); },
                        () -> { if (callback != null) callback.onNegative(); },
                        () -> { if (callback != null) callback.onDismiss(); });
            }
            @Override public Object showMultiChoice(Activity activity, CharSequence title, CharSequence[] items,
                    boolean[] checked, com.fongmi.android.tv.core.UiNavigationHooks.ChoiceCallback callback) {
                if (!(activity instanceof androidx.fragment.app.FragmentActivity fragmentActivity)) return null;
                return com.fongmi.android.tv.ui.dialog.ChoiceDialog.showMulti(
                        fragmentActivity.getSupportFragmentManager(), title, items, checked,
                        result -> { if (callback != null) callback.onApply(result); });
            }
            @Override public void dismissChoice(Object handle) {
                if (handle instanceof androidx.fragment.app.DialogFragment fragment) fragment.dismissAllowingStateLoss();
            }
            @Override public void openRecovery(Context context, String token) {
                context.startActivity(new Intent(context, com.fongmi.android.tv.ui.activity.PlaybackRecoveryActivity.class)
                        .putExtra(PlaybackRecoveryMonitor.EXTRA_TOKEN, token)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        // 原源子进程必须先被识别：它的私有 Context 只在租约 open 时安装，此前不得做任何主进程初始化。
        if (com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.identify(base)) return;
        boolean errorProcess = CrashReport.isErrorProcess(base);
        crashPageProcess = errorProcess;
        lightweightProcess = errorProcess || PlaybackRecoveryMonitor.isRecoveryProcess(base);
        if (lightweightProcess) {
            if (errorProcess) Init.set(base);
            return;
        }
        CrashReport.install(base);
        // Helper processes must not publish recovery state on behalf of the default process.
        if (CrashReport.isMainProcess(base)) PreviousProcessCrashRecovery.initialize(base);
        WebViewDataDirectoryGuard.clearStaleLock(base);
        Init.set(base);
    }

    /** 仅原源 worker 在 lease open 后调用：持有私有 Context 并显式代理目录查询，绝不二次 setBaseContext。 */
    public void installOriginContext(Context context) {
        originContext = context;
    }

    private Context storage() {
        Context value = originContext;
        return value == null ? getBaseContext() : value;
    }

    @Override
    public Context getApplicationContext() {
        return originContext == null ? super.getApplicationContext() : originContext;
    }

    @Override public java.io.FileInputStream openFileInput(String name) throws java.io.FileNotFoundException { return storage().openFileInput(name); }
    @Override public java.io.FileOutputStream openFileOutput(String name, int mode) throws java.io.FileNotFoundException { return storage().openFileOutput(name, mode); }
    @Override public boolean deleteFile(String name) { return storage().deleteFile(name); }
    @Override public String[] fileList() { return storage().fileList(); }
    @Override public File getDataDir() { return storage().getDataDir(); }
    @Override public android.content.pm.ApplicationInfo getApplicationInfo() { return originContext == null ? super.getApplicationInfo() : originContext.getApplicationInfo(); }
    @Override public File getExternalFilesDir(String type) { return storage().getExternalFilesDir(type); }
    @Override public File[] getExternalFilesDirs(String type) { return storage().getExternalFilesDirs(type); }
    @Override public File getExternalCacheDir() { return storage().getExternalCacheDir(); }
    @Override public File[] getExternalCacheDirs() { return storage().getExternalCacheDirs(); }

    @Override
    public File getFilesDir() {
        return storage().getFilesDir();
    }

    @Override
    public File getCacheDir() {
        return storage().getCacheDir();
    }

    @Override
    public File getCodeCacheDir() {
        return storage().getCodeCacheDir();
    }

    @Override
    public File getNoBackupFilesDir() {
        return storage().getNoBackupFilesDir();
    }

    @Override
    public File getDir(String name, int mode) {
        return storage().getDir(name, mode);
    }

    @Override
    public File getDatabasePath(String name) {
        return storage().getDatabasePath(name);
    }

    @Override
    public SharedPreferences getSharedPreferences(String name, int mode) {
        return storage().getSharedPreferences(name, mode);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.isWorker()) return;
        if (lightweightProcess) return;
        PlaybackMemoryMonitor.process().initialize(this);
        PlaybackSystemConditionMonitor.process().initialize(this);
        // 单包化（4.6-c2）：autosize 的 InitProvider 已在 main 清单里 tools:node="remove" 掉，
        // 这里接替它的初始化。checkAndInit 与 InitProvider.onCreate 逐字节等价
        // （setLog(true) -> init(app) -> setUseDeviceSize(false)），且自带"只 init 一次"保护。
        // 必须按 isTv() 守卫：手机端没有设计尺寸语义，全局密度缩放会让整机 UI 缩小。
        if (DeviceModePolicy.current().isTv()) AutoSize.checkAndInit(this);
        Setting.applyLanguage();
        ThemeController.applyNightModeToApp();
        AppBranding.applyLauncherIcon(this);
        DebugLogStore.restoreEnabled();
        if (DebugLogStore.isEnabled()) {
            PlaybackRecoveryMonitor.logPreviousResult(this);
            Setting.logDebugEnvironment("restore");
            PreviousProcessExitLogger.log(this);
        }
        Notify.createChannel();
        ProxySetting.apply();
        registerActivityLifecycleCallbacks(this);
        registerContentHandlers();
        // 配置加载前必须先注册本地服务器启动器：file:// 配置经 UrlUtil.convert 改写为
        // http://127.0.0.1:<port>/file/...，端口由 Server.start() 写入 Proxy。
        // 原先靠 Server 类静态块注册，但 Server 只在延迟 1200ms 的后台服务 Runnable
        // 和 onDestroy 里被引用，冷启动加载配置时类还没加载、starter 为 null，
        // ensureServer() 空转，端口保持 -1，报 Invalid URL port: "-1"；
        // 手动重选时服务器已起，所以又能加载。这里显式注册，不依赖类加载时机。
        com.fongmi.android.tv.api.config.VodConfig.onServerStart(() -> Server.get().start());
        resumeBackgroundServices();
        warmDeviceIdentity();
        // 字幕提供方注册表改为按需：过去这里预热一次会无条件启动 CPython 并 import 三个内置 py
        // 字幕源（约 0.9s），现在推迟到用户真正查字幕时（SubtitleMatchService 的懒访问器）。
        warmMediaBadgePatterns();
        // 插件装载会读盘并初始化脚本引擎（阻塞），必须离开主线程；失败也已在本层吞掉。
        Task.execute(PluginBootstrap::installAndReloadQuietly);
        post(() -> CacheScheduler.get().start(), 30_000L);
    }

    /**
     * 设备身份的首次探测要 spawn 一个 shell 子进程取 ro.serialno，再枚举两次网卡读 MAC，
     * 全是阻塞调用；过去第一次发生在播放页进场窗口里（设备实测在主线程 tid 上抓到该 shell 命令）。
     * 现在同样提前到 App 启动的后台线程，等主线程真正需要身份时缓存已就绪。
     */
    private void warmDeviceIdentity() {
        Task.execute(Device::warmIdentity);
    }

    /**
     * 徽标清单里 127 条正则的首次编译是同步的（源码注释估约 55ms），过去发生在
     * 播放页进场窗口的主线程上（debuggerd 栈：MediaBadgeCatalog.patterns
     * <- MediaBadgeResolver.addSourceBadges <- resolve <- PlayerOsdController.setMediaBadges）。
     * 现在同样提前到 App 启动的后台线程，首次渲染 OSD 时 patterns() 直接命中缓存。
     */
    private void warmMediaBadgePatterns() {
        // 总开关关上时 setMediaBadges() 会在解析前就返回，127 条正则永远不会编译，
        // 这时预热只是白白在后台跑一遍编译。
        if (!PlayerSetting.isDisplayMediaBadges()) return;
        Task.execute(MediaBadgeCatalog::patterns);
    }

    private void registerContentHandlers() {
        // 猫源动作项排最前：它的判定最便宜（只比字符串），且命中就该直接开网页，
        // 不该让音频/阅读器 handler 先按站点规则把它认走
        com.fongmi.android.tv.content.ContentDispatcher.registerHandler(new com.fongmi.android.tv.content.CatActionContentHandler());
        com.fongmi.android.tv.content.ContentDispatcher.registerHandler(new com.fongmi.android.tv.content.GameContentHandler());
        com.fongmi.android.tv.content.ContentDispatcher.registerHandler(new com.fongmi.android.tv.content.AudioContentHandler());
        com.fongmi.android.tv.content.ContentDispatcher.registerHandler(new com.fongmi.android.tv.content.ReaderContentHandler());
        registerReaderFallback();
    }

    private void registerReaderFallback() {
        Product.registerReaderFallback();
    }

    @Override
    public void onTrimMemory(int level) {
        if (!lightweightProcess && !com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.isWorker()) PlaybackMemoryMonitor.process().onTrimMemory(level);
        super.onTrimMemory(level);
    }

    @Override
    public void onLowMemory() {
        if (!lightweightProcess && !com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.isWorker()) PlaybackMemoryMonitor.process().onLowMemory();
        super.onLowMemory();
    }

    private void startBackgroundServicesNow() {
        if (!backgroundServicesWanted) return;
        SpiderDebug.log("startup", "background services start cost=%sms", System.currentTimeMillis() - time);
        Server.get().start();
        startMultiThreadProxy();
        PlaybackRemoteSyncer.start();
        cleanupRemoteTrustLegacy();
        com.fongmi.android.tv.lab.LabAutoStart.start(this);
        SpiderDebug.log("startup", "background services ready cost=%sms", System.currentTimeMillis() - time);
    }

    /** 远程托管已删除：一次性清理旧令牌（prefs 键 + 公共存储镜像），幂等、无权限静默跳过。 */
    private void cleanupRemoteTrustLegacy() {
        try {
            com.github.catvod.utils.Prefers.remove("remote_trust_store");
            if (!Setting.hasFileAccess()) return;
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), "WebHTV/RemoteTrust");
            new File(dir, "profile.json").delete();
            new File(dir, "profile.json.tmp").delete();
            dir.delete();
        } catch (Throwable ignored) {
        }
    }

    private void startMultiThreadProxy() {
        try {
            var snapshot = MultiThreadProxy.applyStored();
            SpiderDebug.log("proxy",
                    "multi-thread proxy enabled=%s ready=%s port=%s revision=%s",
                    snapshot.config().enabled(),
                    snapshot.ready(),
                    snapshot.actualPort(),
                    snapshot.configRevision());
        } catch (Exception e) {
            SpiderDebug.log("proxy", "multi-thread proxy start failed error=%s", e.getMessage());
        }
    }

    public static void resumeBackgroundServices() {
        if (com.fongmi.android.tv.playback.origin.OriginSessionBootstrap.isWorker()) return;
        get().backgroundServicesWanted = true;
        removeCallbacks(get().backgroundServicesStarter);
        DanmakuSearchListFocusFixer.start();
        post(get().backgroundServicesStarter, 1200);
    }

    public static void stopBackgroundServices() {
        get().backgroundServicesWanted = false;
        removeCallbacks(get().backgroundServicesStarter);
        DanmakuSearchListFocusFixer.stop();
        MultiThreadProxy.stop();
        PlaybackRemoteSyncer.stop();
    }

    @Override
    public PackageManager getPackageManager() {
        return hook != null ? hook : getBaseContext().getPackageManager();
    }

    @Override
    public String getPackageName() {
        return hook != null ? hook.getPackageName() : getBaseContext().getPackageName();
    }

    /**
     * 全应用的语言资源入口：{@code ResUtil} 与几乎所有界面都经由这里取 Resources，
     * 并且调用方可能来自任意线程（包括 Task 线程池），所以这里必须是非阻塞安全的。
     * <p>
     * 语言切换会把新 Configuration 写进框架自己持有的 Resources，而
     * {@code updateConfiguration} 不是线程安全的：缓存未命中时若无锁，两个线程会同时改写同一个
     * Resources，WebView 在 Android 9 挂到这个 AssetManager 上的资源包就可能被写坏。
     * 另外这条路径一旦抛异常，异常会穿透每一个取资源的调用点（含系统回调），所以更新失败只记日志并
     * 继续返回框架 Resources，让界面以系统语言降级显示，而不是把异常散播到全应用。
     * <p>
     * 更新失败时<b>不</b>把语言记成已应用：否则同一语言的后续调用会命中快路径，
     * 失败将被永久固化到下次切语言或重启。这里只缓存 Resources（避免反复 super.getResources()），
     * 语言标记留在未命中态，下次取资源时自动重试。
     * <p>
     * 但重试必须有限：{@code getResources()} 是热路径（每个 TextView 都可能调用），
     * 若该语言的更新恒定失败，无限重试等于每次取资源都重算 Configuration 并刷一条日志。
     * 因此同一语言连续失败 {@link #MAX_RESOURCES_APPLY_ATTEMPTS} 次后放弃该项语言：
     * 认领该语言、固定返回框架 Resources，让热路径恢复成一次 volatile 读。放弃状态在语言变化
     * （{@link #resourcesFailedLanguage} 随之失配）或被 {@link #invalidateResources()} 显式重置后才解除。
     */
    @Override
    @SuppressWarnings("deprecation")
    public Resources getResources() {
        if (crashPageProcess) return super.getResources();
        int language = Setting.getLanguage();
        Resources cached = resources;
        if (cached != null && resourcesLanguage == language) return cached;
        synchronized (resourcesLock) {
            if (resources != null && resourcesLanguage == language) return resources;
            if (shouldRetryResourcesApply(language)) {
                Resources resources = super.getResources();
                try {
                    Configuration configuration = Setting.wrapLanguage(getBaseContext()).getResources().getConfiguration();
                    // WebView adds its resource package to the framework-owned AssetManager on Android 9.
                    resources.updateConfiguration(configuration, resources.getDisplayMetrics());
                    resourcesFailedLanguage = Integer.MIN_VALUE;
                    resourcesFailures = 0;
                    this.resources = resources;
                    resourcesLanguage = language;
                } catch (RuntimeException e) {
                    recordResourcesApplyFailure(language, e);
                    // 失败只缓存 Resources 本身、不认领语言：下一轮同语言调用会再试一次。
                    this.resources = resources;
                    resourcesLanguage = Integer.MIN_VALUE;
                    if (resourcesFailures >= MAX_RESOURCES_APPLY_ATTEMPTS) {
                        // 放弃该语言：认领语言让热路径恢复为一次 volatile 读，避免每次取资源都重算并刷日志。
                        SpiderDebug.log("resources", "apply language gave up language=%s attempts=%d", language, resourcesFailures);
                        resourcesLanguage = language;
                    }
                }
                return resources;
            }
            // 已放弃该语言：不再重算 Configuration，直接返回框架 Resources。
            Resources fallback = this.resources != null ? this.resources : super.getResources();
            this.resources = fallback;
            resourcesLanguage = language;
            return fallback;
        }
    }

    /** 该语言是否还值得再尝试一次；同一语言连续失败到上限后放弃，直到语言变化或显式失效。 */
    private boolean shouldRetryResourcesApply(int language) {
        return resourcesFailedLanguage != language || resourcesFailures < MAX_RESOURCES_APPLY_ATTEMPTS;
    }

    private void recordResourcesApplyFailure(int language, RuntimeException e) {
        if (resourcesFailedLanguage == language) {
            resourcesFailures++;
        } else {
            resourcesFailedLanguage = language;
            resourcesFailures = 1;
        }
        SpiderDebug.log("resources", "apply language failed language=%s attempt=%d error=%s", language, resourcesFailures, e.getMessage());
    }

    public void invalidateResources() {
        synchronized (resourcesLock) {
            resources = null;
            resourcesLanguage = Integer.MIN_VALUE;
            resourcesFailedLanguage = Integer.MIN_VALUE;
            resourcesFailures = 0;
        }
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        if (activity != activity()) this.activity = activity;
        PluginHostEvents.appForeground();
        PluginController.safeOnResumed(activity);
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (activity == activity()) this.activity = null;
        PluginHostEvents.appBackground();
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
        PluginHostEvents.activityCreated(activity);
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        PluginHostEvents.activityDestroyed(activity);
        PluginController.safeOnDestroyed(activity);
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        foregroundActivities++;
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        foregroundActivities = Math.max(0, foregroundActivities - 1);
    }
}
