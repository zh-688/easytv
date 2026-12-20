package com.github.catvod.net;

import android.annotation.SuppressLint;

import androidx.collection.ArrayMap;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.github.catvod.net.interceptor.AuthInterceptor;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.net.interceptor.HostExceptionInterceptor;
import com.github.catvod.net.interceptor.RequestInterceptor;
import com.github.catvod.net.interceptor.ResponseInterceptor;
import com.github.catvod.utils.Path;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.Cache;
import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.Connection;
import okhttp3.EventListener;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Protocol;
import okhttp3.RequestBody;
import okhttp3.Response;

public class OkHttp {

    private static final long TIMEOUT = TimeUnit.SECONDS.toMillis(30);

    /** 接口响应磁盘缓存目录名（应用 cache 目录下）；cache 模块的统计/清理按此名认领。 */
    public static final String HTTP_CACHE_DIRECTORY = "http-response-cache";
    private static final long HTTP_CACHE_MAX_BYTES = 50L * 1024 * 1024;

    /**
     * 接口响应缓存开关（默认开）。由 app 在启动与设置页切换时写入；拦截器逐请求读，
     * 关掉后即使是早已派生出去的 client 也立即不再读/写磁盘缓存，无需重建单例。
     */
    private static volatile boolean httpCacheEnabled = true;

    private ResponseInterceptor responseInterceptor;
    private RequestInterceptor requestInterceptor;
    private AuthInterceptor authInterceptor;
    private OkAuthenticator authenticator;
    private OkProxySelector selector;
    private OkHttpClient client;
    private OkHttpClient player;
    private OkHttpClient strictClient;
    private OkHttpClient uncachedClient;
    private Cache httpCache;
    private boolean httpCacheResolved;
    private OkDns dns;

    public static void setHttpCacheEnabled(boolean enabled) {
        httpCacheEnabled = enabled;
    }

    public static boolean isHttpCacheEnabled() {
        return httpCacheEnabled;
    }

    public static OkHttp get() {
        return Loader.INSTANCE;
    }

    public static OkDns dns() {
        if (get().dns != null) return get().dns;
        return get().dns = new OkDns();
    }

    public static ResponseInterceptor responseInterceptor() {
        if (get().responseInterceptor != null) return get().responseInterceptor;
        return get().responseInterceptor = new ResponseInterceptor();
    }

    public static RequestInterceptor requestInterceptor() {
        if (get().requestInterceptor != null) return get().requestInterceptor;
        return get().requestInterceptor = new RequestInterceptor();
    }

    public static AuthInterceptor authInterceptor() {
        if (get().authInterceptor != null) return get().authInterceptor;
        return get().authInterceptor = new AuthInterceptor();
    }

    public static OkAuthenticator authenticator() {
        if (get().authenticator != null) return get().authenticator;
        return get().authenticator = new OkAuthenticator(selector());
    }

    public static OkProxySelector selector() {
        if (get().selector != null) return get().selector;
        return get().selector = new OkProxySelector();
    }

    public static void closeIdleConnections() {
        new Thread(OkHttp::evictIdleConnections, "okhttp-evict-idle").start();
    }

    private static synchronized void evictIdleConnections() {
        try {
            if (get().client != null) get().client.connectionPool().evictAll();
            if (get().player != null) get().player.connectionPool().evictAll();
            if (get().strictClient != null) get().strictClient.connectionPool().evictAll();
            SpiderDebug.log("proxy", "connection pool evicted");
        } catch (Throwable e) {
            SpiderDebug.log("proxy", "connection pool evict failed error=%s", e.getMessage());
        }
    }

    public static synchronized OkHttpClient client() {
        if (get().client != null) return get().client;
        return get().client = getBuilder(false, true, false).build();
    }

    public static synchronized OkHttpClient player() {
        if (get().player != null) return get().player;
        // 与普通 client 共用连接池：同一 CDN 的 TLS 连接起播时直接复用，不再各维护一份。
        // 播放流量不挂磁盘缓存：媒体分片走播放器自己的缓存，接口缓存只会留过期直链。
        return get().player = getBuilder(false, false, true).connectionPool(client().connectionPool())
                .addInterceptor(new KuaishouMediaFallbackInterceptor())
                .eventListenerFactory(call -> SpiderDebug.isEnabled() ? new DebugEventListener() : EventListener.NONE)
                .build();
    }

    /**
     * 严格证书校验 client：系统默认信任链 + 默认主机名校验，不挂磁盘缓存。
     * 只给关键流量——接口配置拉取、配置指定的 spider 代码（jar/JS）、带 token 的
     * 登录/同步请求。站点内容、媒体流、spider 自身请求继续走宽松的 {@link #client()}，
     * 免得自签/过期证书的站点把播放一起挡掉。代价是配置源本身若是自签证书会被拒，
     * 这是预期的安全行为，调用方应把证书类异常翻成可判断的提示。
     * 与普通 client 不共用连接池：宽松 client 已建立的连接不能被严格流量复用，
     * 否则等于绕过校验。
     */
    public static synchronized OkHttpClient strictClient() {
        if (get().strictClient != null) return get().strictClient;
        return get().strictClient = getBuilder(true, false, false).build();
    }

    public static OkHttpClient strictClient(long timeout) {
        return strictClient().newBuilder().connectTimeout(timeout, TimeUnit.MILLISECONDS).readTimeout(timeout, TimeUnit.MILLISECONDS).writeTimeout(timeout, TimeUnit.MILLISECONDS).build();
    }

    /**
     * 宽松校验但不读/写接口磁盘缓存的 client（cache=null），给解析类请求
     * （响应是时效性直链）与 Glide 图片加载（图片只留 Glide 磁盘缓存，不进
     * 50MB 接口响应缓存）。由普通 client 派生，拦截器/代理/DNS/TLS 不变。
     */
    public static synchronized OkHttpClient uncachedClient() {
        if (get().uncachedClient != null) return get().uncachedClient;
        return get().uncachedClient = client().newBuilder().cache(null).build();
    }

    public static OkHttpClient client(long timeout) {
        return client().newBuilder().connectTimeout(timeout, TimeUnit.MILLISECONDS).readTimeout(timeout, TimeUnit.MILLISECONDS).writeTimeout(timeout, TimeUnit.MILLISECONDS).build();
    }

    public static OkHttpClient noRedirect() {
        return noRedirect(TIMEOUT);
    }

    public static OkHttpClient noRedirect(long timeout) {
        return client().newBuilder().connectTimeout(timeout, TimeUnit.MILLISECONDS).readTimeout(timeout, TimeUnit.MILLISECONDS).writeTimeout(timeout, TimeUnit.MILLISECONDS).followRedirects(false).followSslRedirects(false).build();
    }

    public static OkHttpClient client(boolean redirect, long timeout) {
        return redirect ? client(timeout) : noRedirect(timeout);
    }

    public static String string(String url) {
        if (!url.startsWith("http")) return "";
        try (Response res = newCall(url).execute()) {
            return res.body().string();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    public static String string(String url, long timeout) {
        if (!url.startsWith("http")) return "";
        try (Response res = newCall(client(timeout), url).execute()) {
            return res.body().string();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    public static String string(String url, Map<String, String> headers) {
        if (!url.startsWith("http")) return "";
        try (Response res = newCall(url, headers).execute()) {
            return res.body().string();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    public static String string(String url, Map<String, String> headers, long timeout) {
        if (!url.startsWith("http")) return "";
        try (Response res = newCall(client(timeout), url, headers).execute()) {
            return res.body().string();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    /** 同 {@link #string(String)}，但走严格校验 client；失败返回空串（与宽松版一致）。 */
    public static String stringStrict(String url) {
        if (!url.startsWith("http")) return "";
        try (Response res = newCall(strictClient(), url).execute()) {
            return res.body().string();
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    /**
     * 异常链里是否含证书校验失败（信任链/主机名不匹配/证书过期等）。
     * 严格 client 的调用方用它把失败翻成「证书问题」文案，与普通网络失败区分。
     */
    public static boolean isCertificateError(Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof SSLHandshakeException) return true;
            if (e instanceof SSLPeerUnverifiedException) return true;
            if (e instanceof CertificateException) return true;
        }
        return false;
    }

    public static Call newCall(String url) {
        return client().newCall(new Request.Builder().url(url).build());
    }

    public static Call newCall(String url, String tag) {
        return client().newCall(new Request.Builder().url(url).tag(tag).build());
    }

    public static Call newCall(OkHttpClient client, String url) {
        return client.newCall(new Request.Builder().url(url).build());
    }

    public static Call newCall(OkHttpClient client, String url, String tag) {
        return client.newCall(new Request.Builder().url(url).tag(tag).build());
    }

    public static Call newCall(String url, Map<String, String> headers) {
        return client().newCall(new Request.Builder().url(url).headers(Headers.of(headers)).build());
    }

    public static Call newCall(OkHttpClient client, String url, Map<String, String> headers) {
        return client.newCall(new Request.Builder().url(url).headers(Headers.of(headers)).build());
    }

    public static Call newCall(String url, Map<String, String> headers, ArrayMap<String, String> params) {
        return client().newCall(new Request.Builder().url(buildUrl(url, params)).headers(Headers.of(headers)).build());
    }

    public static Call newCall(String url, Map<String, String> headers, RequestBody body) {
        return client().newCall(new Request.Builder().url(url).headers(Headers.of(headers)).post(body).build());
    }

    public static Call newCall(String url, RequestBody body, String tag) {
        return client().newCall(new Request.Builder().url(url).post(body).tag(tag).build());
    }

    public static Call newCall(OkHttpClient client, String url, RequestBody body) {
        return client.newCall(new Request.Builder().url(url).post(body).build());
    }

    public static void cancel(String tag) {
        cancel(client(), tag);
        // 配置加载走严格 client，它的 tag 取消也要生效；未建过就不为取消而建。
        OkHttpClient strict = get().strictClient;
        if (strict != null) cancel(strict, tag);
    }

    public static void cancel(OkHttpClient client, String tag) {
        for (Call call : client.dispatcher().queuedCalls()) if (tag.equals(call.request().tag())) call.cancel();
        for (Call call : client.dispatcher().runningCalls()) if (tag.equals(call.request().tag())) call.cancel();
    }

    public static void cancelAll() {
        cancelAll(client());
        OkHttpClient strict = get().strictClient;
        if (strict != null) cancelAll(strict);
    }

    public static void cancelAll(OkHttpClient client) {
        client.dispatcher().cancelAll();
    }

    public static FormBody toBody(ArrayMap<String, String> params) {
        FormBody.Builder body = new FormBody.Builder();
        for (Map.Entry<String, String> entry : params.entrySet()) body.add(entry.getKey(), entry.getValue());
        return body.build();
    }

    private static HttpUrl buildUrl(String url, ArrayMap<String, String> params) {
        HttpUrl.Builder builder = Objects.requireNonNull(HttpUrl.parse(url)).newBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) builder.addQueryParameter(entry.getKey(), entry.getValue());
        return builder.build();
    }

    /**
     * @param strict    true=系统默认信任链+主机名校验（不设 trust-all）；false=现有宽松校验
     * @param cacheable true=挂接口响应磁盘缓存（仅普通 client）；播放/严格 client 不挂
     * @param countTraffic true=挂网速计数（仅播放 client）；抓取/配置流量不计数，
     *                     网速显示在播放外靠 TrafficStats 兜底
     */
    private static OkHttpClient.Builder getBuilder(boolean strict, boolean cacheable, boolean countTraffic) {
        // 默认每 host 并发 5 会卡住同 CDN 的封面批量加载；放宽到 12，总量仍封顶。
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(64);
        dispatcher.setMaxRequestsPerHost(12);
        OkHttpClient.Builder builder = new OkHttpClient.Builder().dispatcher(dispatcher).connectionPool(new ConnectionPool(10, 5, TimeUnit.MINUTES)).addInterceptor(new HostExceptionInterceptor()).addInterceptor(requestInterceptor()).addInterceptor(authInterceptor()).addNetworkInterceptor(responseInterceptor()).connectTimeout(TIMEOUT, TimeUnit.MILLISECONDS).readTimeout(TIMEOUT, TimeUnit.MILLISECONDS).writeTimeout(TIMEOUT, TimeUnit.MILLISECONDS).dns(dns());
        // OkTrafficCounter must stay the last network interceptor: the innermost one sits
        // closest to the socket and so counts compressed wire bytes. Moving it outside
        // responseInterceptor() would count inflated bytes and silently overstate speed.
        if (countTraffic) builder.addNetworkInterceptor(OkTrafficCounter.interceptor());
        if (!strict) builder.hostnameVerifier((hostname, session) -> true).sslSocketFactory(getSSLContext().getSocketFactory(), trustAllCertificates());
        if (cacheable) {
            Cache cache = httpCache();
            if (cache != null) builder.cache(cache);
            // 开关门控放最后一个应用拦截器：关掉时给请求打 no-store，OkHttp Cache
            // 便既不读也不写。只改请求头、不改写响应头——缓存与否仍完全由服务端
            // Cache-Control 决定，不强行缓存没声明可缓存的响应。
            builder.addInterceptor(chain -> {
                if (httpCacheEnabled) return chain.proceed(chain.request());
                return chain.proceed(chain.request().newBuilder().header("Cache-Control", "no-store").build());
            });
        }
        builder.proxyAuthenticator(authenticator());
        builder.proxySelector(selector());
        return builder;
    }

    /**
     * 接口响应磁盘缓存（约 50MB，OkHttp Cache 自带 LRU）；只挂普通 client，
     * 且只缓存服务端显式声明 Cache-Control 可缓存的响应（不改写响应头）。
     * 图片（Glide 走 uncachedClient）、播放、严格配置流量都不进这里；
     * 保留给站点接口/EPG/直播清单等非图片显式可缓存响应。
     * 拿不到 cache 目录时返回 null 降级无缓存。
     */
    private static synchronized Cache httpCache() {
        if (get().httpCacheResolved) return get().httpCache;
        try {
            File dir = new File(Path.cache(), HTTP_CACHE_DIRECTORY);
            if (!dir.exists()) dir.mkdirs();
            get().httpCacheResolved = true;
            return get().httpCache = new Cache(dir, HTTP_CACHE_MAX_BYTES);
        } catch (Throwable e) {
            SpiderDebug.log("okhttp-cache", "disk cache unavailable error=%s", e.getMessage());
            return get().httpCache = null;
        }
    }

    /**
     * 清空接口响应磁盘缓存（缓存管理调用）。Cache 实例活着时走 evictAll 让 journal
     * 保持一致；本进程还没建过 client 时目录里是上次运行的残留，直接删文件即可。
     */
    public static synchronized boolean evictHttpCache() {
        try {
            Cache cache = get().httpCache;
            if (cache != null) {
                cache.evictAll();
                return true;
            }
            File dir = new File(Path.cache(), HTTP_CACHE_DIRECTORY);
            File[] files = dir.listFiles();
            if (files == null) return true;
            boolean ok = true;
            for (File file : files) ok &= file.delete();
            return ok;
        } catch (Throwable e) {
            SpiderDebug.log("okhttp-cache", "evict failed error=%s", e.getMessage());
            return false;
        }
    }

    private static SSLContext getSSLContext() {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trustAllCertificates()}, new SecureRandom());
            return context;
        } catch (Throwable e) {
            return null;
        }
    }

    @SuppressLint({"TrustAllX509TrustManager", "CustomX509TrustManager"})
    private static X509TrustManager trustAllCertificates() {
        return new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
    }

    private static class DebugEventListener extends EventListener {

        private final long startNs;

        private DebugEventListener() {
            this.startNs = System.nanoTime();
        }

        @Override
        public void callStart(@NonNull Call call) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "start", "method=" + call.request().method() + OkHttpLogPolicy.requestMetadata(call.request().headers()));
        }

        @Override
        public void connectStart(@NonNull Call call, @NonNull InetSocketAddress inetSocketAddress, @NonNull java.net.Proxy proxy) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "connectStart", "host=" + OkHttpLogPolicy.redactHost(inetSocketAddress.getHostString()) + ", proxyType=" + proxy.type());
        }

        @Override
        public void connectEnd(@NonNull Call call, @NonNull InetSocketAddress inetSocketAddress, @NonNull java.net.Proxy proxy, @Nullable Protocol protocol) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "connectEnd", "host=" + OkHttpLogPolicy.redactHost(inetSocketAddress.getHostString()) + ", proxyType=" + proxy.type() + ", protocol=" + protocol);
        }

        @Override
        public void connectFailed(@NonNull Call call, @NonNull InetSocketAddress inetSocketAddress, @NonNull java.net.Proxy proxy, @Nullable Protocol protocol, @NonNull IOException ioe) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "connectFailed", "host=" + OkHttpLogPolicy.redactHost(inetSocketAddress.getHostString()) + ", proxyType=" + proxy.type() + ", protocol=" + protocol + ", error=" + error(ioe));
        }

        @Override
        public void connectionAcquired(@NonNull Call call, @NonNull Connection connection) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "connectionAcquired", "protocol=" + connection.protocol() + ", proxyType=" + connection.route().proxy().type());
        }

        @Override
        public void responseHeadersEnd(@NonNull Call call, @NonNull Response response) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "response", "code=" + response.code() + ", message=" + response.message() + ", contentLength=" + response.header("Content-Length") + ", contentType=" + response.header("Content-Type") + ", contentRange=" + response.header("Content-Range"));
        }

        @Override
        public void callEnd(@NonNull Call call) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "end", "elapsedMs=" + elapsedMs());
        }

        @Override
        public void callFailed(@NonNull Call call, @NonNull IOException ioe) {
            if (!SpiderDebug.isEnabled()) return;
            log(call, "failed", "elapsedMs=" + elapsedMs() + ", error=" + error(ioe));
        }

        private void log(Call call, String event, String message) {
            SpiderDebug.log("okhttp-player", "%s url=%s %s", event, OkHttpLogPolicy.redactUrl(call.request().url()), message);
        }

        private long elapsedMs() {
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        }

        private String error(Throwable error) {
            return OkHttpLogPolicy.errorChain(error);
        }
    }

    public void clear() {
        cancelAll();
        dns().clear();
        selector().clear();
        authInterceptor().clear();
        requestInterceptor().clear();
        responseInterceptor().clear();
    }

    private static class Loader {
        static volatile OkHttp INSTANCE = new OkHttp();
    }
}
