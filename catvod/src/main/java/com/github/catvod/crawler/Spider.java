package com.github.catvod.crawler;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import com.github.catvod.Proxy;
import com.github.catvod.Runtime;
import com.github.catvod.net.Net;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Dialog;
import com.github.catvod.utils.Js;
import com.github.catvod.utils.Local;

import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import okhttp3.Dns;
import okhttp3.OkHttpClient;

public abstract class Spider implements AutoCloseable {

    public String siteKey;
    /** New-style host tools, bound by the runtime before init(). */
    public volatile Net net;
    public Local local;
    public volatile Js js = new Js();
    private volatile Dialog dialog = new Dialog();
    private final Object hostLock = new Object();

    public JSONObject dialog(JSONObject options) throws Exception {
        return dialog.show(options, null);
    }

    public JSONObject dialog(JSONObject options, Dialog.Callback callback) throws Exception {
        return dialog.show(options, callback);
    }

    public final void closeDialog() {
        Dialog current;
        synchronized (hostLock) {
            current = dialog;
            // A dismissed dialog must not poison later dialog() calls:
            // swap in a fresh one, close the old outside the lock.
            dialog = new Dialog();
        }
        current.close();
    }

    /**
     * Rebuild host tools closed by a previous destroy()/close() so a
     * re-init of the same spider instance works, and bind net/local
     * to the current siteKey (a net bound to another site is closed
     * and replaced rather than reused with a stale identity).
     */
    public final void ensureHostTools() {
        synchronized (hostLock) {
            if (js == null || js.isClosed()) js = new Js();
            if (dialog == null || dialog.isClosed()) dialog = new Dialog();
            if (net != null && (net.isClosed() || !net.siteKey().equals(siteKey == null ? "" : siteKey))) {
                net.close();
                net = null;
            }
            if (siteKey != null && !siteKey.isEmpty()) {
                if (net == null) net = new Net(null, siteKey);
                local = new Local(siteKey);
            }
        }
    }

    public Activity getActivity() {
        return Runtime.activity();
    }

    public String proxyUrl() {
        return proxyUrl(Collections.emptyMap());
    }

    public String proxyUrl(Map<String, String> params) {
        return proxyUrl(params, true);
    }

    public String proxyUrl(Map<String, String> params, boolean local) {
        if (params == null) params = Collections.emptyMap();
        Uri.Builder url = Uri.parse(Proxy.getUrl(local)).buildUpon();
        url.appendQueryParameter("do", "jar");
        url.appendQueryParameter("siteKey", siteKey);
        for (Map.Entry<?, ?> entry : params.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !(entry.getValue() instanceof String text))
                throw new IllegalArgumentException("Proxy parameters require string keys and values");
            if (name.equals("do") || name.equals("siteKey"))
                throw new IllegalArgumentException("Reserved proxy parameter");
            url.appendQueryParameter(name, text);
        }
        return url.build().toString();
    }

    public String danmakuUrl(String id) {
        return danmakuUrl(siteKey, id);
    }

    public static String danmakuUrl(String siteKey, String id) {
        if (siteKey == null || siteKey.isEmpty() || id == null || id.isEmpty())
            throw new IllegalArgumentException("Danmaku requires a site key and ID");
        return new Uri.Builder().scheme("spider").authority(siteKey).appendPath(id).build().toString();
    }

    public AutoCloseable danmaku(String id, Consumer<JSONObject> emit) throws Exception {
        throw new UnsupportedOperationException("Spider does not support live danmaku");
    }

    @Override
    public void close() {
        Dialog currentDialog;
        Js currentJs;
        Net currentNet;
        synchronized (hostLock) {
            currentDialog = dialog;
            currentJs = js;
            currentNet = net;
        }
        try {
            if (currentDialog != null) currentDialog.close();
        } catch (RuntimeException | Error ignored) {
        }
        try {
            if (currentJs != null) currentJs.close();
        } catch (RuntimeException | Error ignored) {
        }
        try {
            if (currentNet != null) currentNet.close();
        } catch (RuntimeException | Error ignored) {
        }
    }

    public static Dns safeDns() {
        return OkHttp.dns();
    }

    public static OkHttpClient client() {
        return OkHttp.client();
    }

    public void init(Context context) throws Exception {
        ensureHostTools();
    }

    public void init(Context context, String extend) throws Exception {
        init(context);
    }

    public String homeContent(boolean filter) throws Exception {
        return "";
    }

    public String homeVideoContent() throws Exception {
        return "";
    }

    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) throws Exception {
        return "";
    }

    public String detailContent(List<String> ids) throws Exception {
        return "";
    }

    public String searchContent(String key, boolean quick) throws Exception {
        return "";
    }

    public String searchContent(String key, boolean quick, String pg) throws Exception {
        return "";
    }

    public String playerContent(String flag, String id, List<String> vipFlags) throws Exception {
        return "";
    }

    public String liveContent(String url) throws Exception {
        return "";
    }

    public boolean manualVideoCheck() throws Exception {
        return false;
    }

    public boolean isVideoFormat(String url) throws Exception {
        return false;
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        return null;
    }

    public String action(String action) throws Exception {
        return null;
    }

    public void destroy() {
        close();
    }
}
