package com.github.catvod;

import com.github.catvod.utils.Util;

public class Proxy {

    private static int port = -1;
    private static volatile boolean lan;
    private static volatile Runnable starter;

    /** app 侧注册本地服务器启动器；真正需要本地地址时才拉起，不在冷启动无条件启动。 */
    public static void setStarter(Runnable starter) {
        Proxy.starter = starter;
    }

    /** 确保本地服务器已启动（未注册启动器时空转，如原源 worker）。 */
    public static void ensureStarted() {
        Runnable value = starter;
        if (port < 0 && value != null) value.run();
    }

    public static void set(int port) {
        Proxy.port = port;
    }

    public static int getPort() {
        return port;
    }

    /**
     * 本地 HTTP 服务当前是否听局域网（由 app 侧 Server 在启动/切换绑定时写入）。
     *
     * <p>默认 false：服务只绑 127.0.0.1。此时 {@link #getUrl(boolean)} 即使传
     * {@code local=false} 也必须给回环地址——JS 爬虫的 js2Proxy(dynamic) 生成的
     * 是给本机播放器用的代理 URL，若拼局域网 IP，本机连自己的局域网地址会被
     * 回环绑定拒绝，播放直接失败。投屏时 CastVideo/CastDialog 会把 127.0.0.1
     * 换成局域网 IP 交给渲染器，那条路径本来就要求用户开启局域网访问。
     */
    public static void setLan(boolean lan) {
        Proxy.lan = lan;
    }

    public static boolean isLan() {
        return lan;
    }

    public static String getUrl(boolean local) {
        ensureStarted();
        return "http://" + (local || !lan ? "127.0.0.1" : Util.getIp()) + ":" + getPort() + "/proxy";
    }
}
