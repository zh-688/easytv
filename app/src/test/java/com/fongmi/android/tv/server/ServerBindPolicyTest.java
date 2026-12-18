package com.fongmi.android.tv.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.Proxy;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * 本地 HTTP 服务绑定范围的钉住测试。
 *
 * <p><b>要防的是什么。</b>Nano 的敏感端点（/manage/*、/upload、/delFile、/action、
 * /debug/*…）有令牌校验（见 ServerTokenTest），但播放兼容端点（/proxy、/file、
 * /spider…）仍无鉴权，绑定地址仍是它们唯一的访问控制。默认必须只绑
 * 127.0.0.1，局域网通配绑定只能来自用户在增强设置里显式开启「局域网管理访问」。
 * 如果有人把默认值改成开、把 bindHost 改回通配、或让 Setting 与 Server 读的键名
 * 对不上（设置开了服务却没听局域网，或反过来），这里要红。
 *
 * <p>同时钉住回环用途不被误伤：LAN 关闭时 catvod {@link Proxy#getUrl(boolean)}
 * 即使传 local=false 也给回环地址，JS 爬虫 js2Proxy(dynamic) 生成的本机播放
 * 代理 URL 才不会拼出连不上的局域网 IP。
 */
@RunWith(RobolectricTestRunner.class)
public class ServerBindPolicyTest {

    @After
    public void tearDown() {
        SettingSource.current().remove("server_lan");
        Proxy.setLan(false);
        Proxy.set(-1);
    }

    @Test
    public void lanAccessDefaultsOff() {
        SettingSource.current().remove("server_lan");
        assertFalse("未设置时局域网访问必须默认关", Setting.isServerLan());
        assertFalse("Server 读到的默认值必须同样是关", Server.isLanEnabled());
    }

    @Test
    public void settingAndServerReadTheSameKey() {
        Setting.putServerLan(true);
        assertTrue(Setting.isServerLan());
        assertTrue("Setting 写入后 Server 必须读到同一个键", Server.isLanEnabled());
        Setting.putServerLan(false);
        assertFalse(Server.isLanEnabled());
    }

    @Test
    public void bindHostIsLoopbackUnlessLanEnabled() {
        assertEquals("127.0.0.1", Server.bindHost(false));
        assertNull("NanoHTTPD hostname=null 才是通配全部网卡", Server.bindHost(true));
    }

    @Test
    public void proxyUrlStaysLoopbackWhenLanOff() {
        Proxy.set(9978);
        Proxy.setLan(false);
        assertEquals("http://127.0.0.1:9978/proxy", Proxy.getUrl(true));
        assertEquals("LAN 关时 local=false 也不能拼局域网 IP，本机播放会连不上",
                "http://127.0.0.1:9978/proxy", Proxy.getUrl(false));
        Proxy.setLan(true);
        assertEquals("http://127.0.0.1:9978/proxy", Proxy.getUrl(true));
        assertFalse("LAN 开时 local=false 应给局域网地址", Proxy.getUrl(false).startsWith("http://127.0.0.1"));
    }
}
