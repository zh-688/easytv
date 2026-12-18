package com.fongmi.android.tv.server;

import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.player.PlaybackRouteRegistry;
import com.fongmi.android.tv.utils.Task;
import android.os.Handler;
import android.os.Looper;

import com.fongmi.android.tv.utils.Notify;
import com.github.catvod.Proxy;
import com.github.catvod.utils.Util;

public class Server {

    static {
        // Register from this side: api.config.BaseConfig only knows a Runnable, so the
        // api -> server edge disappears. See BaseConfig.onServerStart.
        com.fongmi.android.tv.api.config.VodConfig.onServerStart(() -> Server.get().start());
    }

    /** 与 setting.Setting.isServerLan() 同一个键；这里经 core 的 SettingSource 读，避免 server 反向依赖 setting 门面。 */
    private static final String LAN_KEY = "server_lan";
    private static final String LOOPBACK = "127.0.0.1";
    /** 局域网管理开启后自动关闭时长：播放兼容端点仍无鉴权，防开一次忘关长期暴露。 */
    private static final long LAN_AUTO_OFF_MS = 30L * 60 * 1000;
    private final Handler lanHandler = new Handler(Looper.getMainLooper());
    private final Runnable lanAutoOff = this::expireLan;

    private volatile Nano nano;
    private volatile boolean manage;
    /** 当前 nano 实际的绑定范围（true=全部网卡，false=仅回环）；与设置不一致时 start() 会重启对齐。 */
    private volatile boolean lan;
    private PlaybackRouteRegistry.Registration routeRegistration;

    private static class Loader {
        static volatile Server INSTANCE = new Server();
    }

    public static Server get() {
        return Loader.INSTANCE;
    }

    /*
     * The live PlaybackService handle lives on PlaybackService itself, not here. It was
     * stored on Server, which forced service -> server just so the service could publish
     * itself -- a holder inversion: the thing being published was importing its registry.
     * Server keeps these delegating accessors because server-side processors (Action,
     * Media) and the web bridge read the handle; that direction (server -> service) is fine.
     */
    public PlaybackService getService() {
        return PlaybackService.current();
    }

    public void setService(PlaybackService service) {
        PlaybackService.publish(service);
    }

    public void clearService(PlaybackService expected) {
        PlaybackService.unpublish(expected);
    }

    public boolean isRunning() {
        return nano != null;
    }

    /**
     * 用户设置：是否允许局域网访问本地 HTTP 服务。默认关，只绑回环。
     * 读设置失败也按关处理（fail-closed）：冷启动配置加载会经 ensureServer 调到
     * start()，这里绝不能抛错把本地包加载打断，更不能因为异常误开局域网。
     */
    public static boolean isLanEnabled() {
        try {
            return SettingSource.current().getBoolean(LAN_KEY, false);
        } catch (Throwable e) {
            return false;
        }
    }

    /** 当前运行实例是否真的在听局域网（设置刚改、还没重启对齐时与 isLanEnabled() 不同）。 */
    public boolean isLanBound() {
        return nano != null && lan;
    }

    /** NanoHTTPD 的 hostname 参数：null=通配全部网卡，非 null=只绑该地址。 */
    static String bindHost(boolean lan) {
        return lan ? null : LOOPBACK;
    }

    public String getAddress() {
        return getAddress(false);
    }

    /** 推送/文件页地址（二维码与浏览器打开用）：页面与 /action 等端点需令牌，自动拼上。 */
    public String getAddress(int tab) {
        return ServerToken.append(getAddress(false) + "?tab=" + tab);
    }

    public String getAddress(String path) {
        return getAddress(true) + path;
    }

    public String getAddress(boolean local) {
        return "http://" + (local ? "127.0.0.1" : Util.getIp()) + ":" + Proxy.getPort();
    }

    public synchronized void startManage() {
        manage = true;
        start();
    }

    public synchronized void stopManage() {
        manage = false;
        if (PlaybackService.current() == null) stop();
    }

    /**
     * 设置切换后调用：绑定范围与设置不一致就重启服务对齐，一致则什么都不做。
     * 服务没在跑时也不强行拉起——下次 start() 会按新设置绑定。
     */
    public synchronized void applyBindSetting() {
        if (nano != null && lan != isLanEnabled()) restartLocked();
        scheduleLanAutoOff();
    }

    /** 局域网绑定生效时排 30 分钟自动关；已关/未绑则取消计时。重复调用重置计时。 */
    private void scheduleLanAutoOff() {
        lanHandler.removeCallbacks(lanAutoOff);
        if (isLanBound()) lanHandler.postDelayed(lanAutoOff, LAN_AUTO_OFF_MS);
    }

    private void expireLan() {
        synchronized (this) {
            if (!isLanEnabled()) return;
            try {
                SettingSource.current().put(LAN_KEY, false);
            } catch (Throwable ignored) {
            }
            if (nano != null && lan) restartLocked();
        }
        Notify.show("局域网管理已自动关闭（开启满 30 分钟）");
    }

    public synchronized void start() {
        if (nano != null) {
            // 自愈：设置经备份恢复/导入等路径被改掉而没人调 applyBindSetting 时，
            // 下一次任何 start()（管理页保活、配置加载、WebHome…）都会对齐绑定。
            if (lan != isLanEnabled()) restartLocked();
            return;
        }
        startLocked(-1);
    }

    /**
     * 换绑定范围重启。优先复用原端口：已加载配置里嵌着 127.0.0.1:&lt;原端口&gt;/file/…
     * （本地包）和 /spider/… 地址，端口变了冷启动那份配置就连不上，要等重新加载。
     * 重启会断开在途连接（正在走 /proxy 的播放、管理页请求），这是切换绑定的固有代价。
     */
    private void restartLocked() {
        int port = Proxy.getPort();
        stopNow();
        startLocked(port);
    }

    private void startLocked(int preferredPort) {
        boolean targetLan = isLanEnabled();
        // 先试原端口，再扫默认区间；preferredPort 在区间内时跳过重复尝试。
        for (int attempt = 0; attempt < 22; attempt++) {
            int port = attempt == 0 ? preferredPort : 9977 + attempt;
            if (port < 9978 || port > 9998) continue;
            if (attempt > 0 && port == preferredPort) continue;
            try {
                Nano candidate = new Nano(bindHost(targetLan), port);
                candidate.start(500);
                nano = candidate;
                lan = targetLan;
                Proxy.setLan(targetLan);
                Proxy.set(port);
                if (routeRegistration != null) routeRegistration.close();
                routeRegistration = PlaybackRouteRegistry.registerAppService(port, PlaybackRouteRegistry.AppOwner.MAIN_SERVER);
                scheduleLanAutoOff();
                return;
            } catch (Throwable e) {
                nano = null;
            }
        }
        // 全部端口都绑不上：保持未运行，Proxy 端口维持旧值与既有失败行为一致，
        // 下一次 start() 会再试。lan 标志复位，避免 isLanBound() 谎报。
        lan = false;
        Proxy.setLan(false);
    }

    public void stop() {
        Nano expected = nano;
        Task.execute(() -> {
            synchronized (this) {
                if (manage || PlaybackService.current() != null || nano != expected) return;
                stopNow();
            }
        });
    }

    public synchronized void shutdown() {
        manage = false;
        PlaybackService.publish(null);
        stopNow();
    }

    private void stopNow() {
        lanHandler.removeCallbacks(lanAutoOff);
        if (nano != null) nano.stop();
        nano = null;
        lan = false;
        Proxy.setLan(false);
        if (routeRegistration != null) routeRegistration.close();
        routeRegistration = null;
    }
}
