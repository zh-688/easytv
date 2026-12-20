package com.fongmi.chaquo;

import android.content.Context;

import androidx.annotation.Keep;

import com.chaquo.python.PyObject;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.net.Net;
import com.github.catvod.utils.Local;
import com.github.catvod.utils.Path;
import com.github.catvod.utils.UriUtil;
import com.github.catvod.utils.Util;
import com.google.gson.Gson;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class Spider extends com.github.catvod.crawler.Spider {

    private static final String TAG = "python-spider";

    private final PyObject app;
    private final PyObject obj;
    private final String api;
    private final Gson gson;
    private Streams streams = new Streams();
    private final UserAgent userAgent = new UserAgent(Net::defaultUserAgent);

    public Spider(PyObject app, PyObject obj, String api) {
        this.gson = new Gson();
        this.app = app;
        this.obj = obj;
        this.api = api;
    }

    @Override
    public void init(Context context, String extend) {
        PyObject dependence = app.callAttr("getDependence", obj);
        if (dependence != null) {
            for (PyObject item : dependence.asList()) {
                // A dependency that cannot be fetched must not abort init(): that used
                // to propagate to PyLoader, which degrades the whole site to an
                // all-empty SpiderNull, so a single unreachable .py made home,
                // category and search silently render nothing.  Log and continue; a
                // spider that really needs the module fails later with a clear
                // ImportError instead.  Throwable rather than Exception so a JVM-level
                // Error (OutOfMemoryError, StackOverflowError) raised inside the download
                // call path cannot abort init() either; a Python exception arrives as
                // Chaquopy's PyException, which is itself a RuntimeException.
                try {
                    download(item + ".py");
                } catch (Throwable e) {
                    SpiderDebug.log(TAG, "depend download failed name=%s error=%s", item, e);
                    // SpiderDebug.log() is gated on DebugLogStore.acceptsTag(), which is
                    // false whenever 调试日志 is off (the default), so the structured line
                    // alone would leave a skipped dependency invisible in Logcat.  Keep the
                    // unconditional channel too, as PyLoader does for a failed init.
                    e.printStackTrace();
                } finally {
                    close(item);
                }
            }
            close(dependence);
        }
        obj.put("siteKey", siteKey);
        // New-style host injection: net (shared OkHttp/cookies/proxy),
        // local (per-site storage), js (QuickJS), dialog, streams.
        // Old-style spiders ignore these attributes entirely. After a
        // destroy() the closed tools are rebuilt here so re-init of
        // the same instance works; a net bound to another siteKey is
        // closed and replaced rather than reused with stale identity.
        ensureHostTools();
        if (streams.isClosed()) streams = new Streams();
        if (net != null && !net.siteKey().equals(siteKey == null ? "" : siteKey)) {
            net.close();
            net = null;
        }
        if (net == null) net = new Net(null, siteKey, userAgent::getUserAgent);
        local = new Local(siteKey);
        app.callAttr("bindNet", obj, net, userAgent, local, streams, js);
        app.callAttr("init", obj, extend);
    }

    @Override
    public String homeContent(boolean filter) {
        return toStr(app.callAttr("homeContent", obj, filter));
    }

    @Override
    public String homeVideoContent() {
        return toStr(app.callAttr("homeVideoContent", obj));
    }

    @Override
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) {
        return toStr(app.callAttr("categoryContent", obj, tid, pg, filter, gson.toJson(extend)));
    }

    @Override
    public String detailContent(List<String> ids) {
        return toStr(app.callAttr("detailContent", obj, gson.toJson(ids)));
    }

    @Override
    public String searchContent(String key, boolean quick) {
        return toStr(app.callAttr("searchContent", obj, key, quick));
    }

    @Override
    public String searchContent(String key, boolean quick, String pg) {
        return toStr(app.callAttr("searchContent", obj, key, quick, pg));
    }

    @Override
    public String playerContent(String flag, String id, List<String> vipFlags) {
        return toStr(app.callAttr("playerContent", obj, flag, id, gson.toJson(vipFlags)));
    }

    @Override
    public String liveContent(String url) {
        return toStr(app.callAttr("liveContent", obj, url));
    }

    @Override
    public boolean manualVideoCheck() {
        return toBool(app.callAttr("manualVideoCheck", obj));
    }

    @Override
    public boolean isVideoFormat(String url) {
        return toBool(app.callAttr("isVideoFormat", obj, url));
    }

    @Override
    public Object[] proxy(Map<String, String> params) throws Exception {
        PyObject container = app.callAttr("proxy", obj, gson.toJson(params));
        try {
            List<PyObject> list = container.asList();
            boolean base64 = list.size() > 4 && list.get(4).toInt() == 1;
            boolean header = list.size() > 3 && list.get(3) != null;
            Object[] result = new Object[4];
            result[0] = list.get(0).toInt();
            result[1] = list.get(1).toString();
            result[2] = getStream(list.get(2), base64);
            result[3] = header ? getHeader(list.get(3)) : null;
            for (PyObject item : list) close(item);
            return result;
        } finally {
            close(container);
        }
    }

    @Override
    public String action(String action) {
        return toStr(app.callAttr("action", obj, action));
    }

    public String subtitleInit(String config) {
        return toStr(app.callAttr("subtitle_init", obj, config == null ? "" : config));
    }

    public String subtitleSearch(String request) {
        return toStr(app.callAttr("subtitle_search", obj, request));
    }

    public String subtitleResolve(String request) {
        return toStr(app.callAttr("subtitle_resolve", obj, request));
    }

    @Override
    public AutoCloseable danmaku(String id, Consumer<JSONObject> emit) {
        Emitter emitter = new Emitter(emit);
        PyObject stop;
        try {
            stop = app.callAttr("danmaku", obj, id, emitter);
        } catch (RuntimeException | Error error) {
            emitter.close();
            throw error;
        }
        return () -> {
            if (emitter.close() && stop != null) stop.call();
        };
    }

    @Override
    public void destroy() {
        try {
            app.callAttr("destroy", obj);
        } catch (Exception ignored) {
        } finally {
            try {
                streams.close();
            } catch (RuntimeException | Error ignored) {
            }
            close();
        }
    }

    @Keep
    public static final class Emitter {

        private final AtomicReference<Consumer<JSONObject>> listener;

        private Emitter(Consumer<JSONObject> listener) {
            this.listener = new AtomicReference<>(listener);
        }

        @Keep
        public void emit(String json) throws Exception {
            Consumer<JSONObject> current = listener.get();
            if (current != null) current.accept(new JSONObject(json));
        }

        private boolean close() {
            return listener.getAndSet(null) != null;
        }
    }

    @Keep
    public static final class UserAgent {

        private final Supplier<String> supplier;

        private UserAgent(Supplier<String> supplier) {
            this.supplier = supplier;
        }

        @Keep
        public String getUserAgent() {
            if (supplier != null) {
                String value = supplier.get();
                if (value != null && !value.isEmpty()) return value;
            }
            String agent = System.getProperty("http.agent");
            return agent == null ? "" : agent;
        }
    }

    private Map<String, String> getHeader(PyObject obj) {
        try {
            Map<String, String> header = new HashMap<>();
            for (Map.Entry<PyObject, PyObject> entry : obj.asMap().entrySet()) header.put(entry.getKey().toString(), entry.getValue().toString());
            return header;
        } catch (Exception e) {
            return null;
        }
    }

    private InputStream getStream(PyObject o, boolean base64) {
        if (o == null) return null;
        Object raw = o.toJava(Object.class);
        if (raw instanceof InputStream stream) return stream;
        if (raw instanceof byte[] bytes) return new ByteArrayInputStream(bytes);
        if (o.type().toString().contains("bytes")) return new ByteArrayInputStream(o.toJava(byte[].class));
        String content = o.toString();
        if (base64 && content.contains("base64,")) content = content.split("base64,")[1];
        return new ByteArrayInputStream(base64 ? Util.decode(content) : content.getBytes(StandardCharsets.UTF_8));
    }

    private void download(String name) {
        String path = Path.py(name).getAbsolutePath();
        String url = UriUtil.resolve(api, name);
        app.callAttr("download", path, url);
    }

    private static String toStr(PyObject o) {
        if (o == null) return null;
        try {
            return o.toString();
        } finally {
            close(o);
        }
    }

    private static boolean toBool(PyObject o) {
        try {
            return o != null && o.toBoolean();
        } finally {
            close(o);
        }
    }

    private static void close(PyObject o) {
        if (o == null) return;
        try {
            o.close();
        } catch (Throwable ignored) {
        }
    }
}
