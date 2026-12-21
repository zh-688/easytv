package com.github.catvod.net;

import androidx.annotation.Keep;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.WebSettings;

import com.github.catvod.Runtime;
import com.github.catvod.utils.Prefers;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import okhttp3.Call;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * New-style spider network host (FongMi upstream parity, own
 * implementation on top of this app's shared OkHttp stack).
 *
 * Requests go through {@link OkHttp#client()} derivatives, so they
 * share the app connection pool, DNS, proxy selector (shell-proxy
 * rules) and authenticator. Cookies default to the shared
 * {@link CookieStore}; {@link #session()} isolates cookies per spider
 * session. Every response path (request/download/stream/websocket
 * handshake) saves Set-Cookie through this instance's cookie store,
 * so a session never leaks into the shared store. Results are handed
 * to python as (metadataJson, content) parts: metadata carries
 * code/headers/contentType or error.
 *
 * {@link #close()} cascades: child sessions, in-flight calls,
 * websockets, open streams and worker pools are all cancelled.
 */
@Keep
public final class Net implements AutoCloseable {

    @Keep
    public interface Cookies {
        String getCookie(String url);

        boolean setCookie(String url, String value);
    }

    @Keep
    public interface Mapper<T, R> {
        R apply(T item, int index) throws Exception;
    }

    private static final Gson GSON = new Gson();
    private static final String CACHE_PREFIX = "spider_net_cache_";
    private static final int MAX_CACHE_ENTRIES = 256;
    private static final long MAX_CACHE_CHARS = 8L * 1024 * 1024;
    // Persisted cache lives in its own prefs file, not the default
    // one: entries are large and written often, and every apply()
    // rewrites the whole file. Caps mirror the memory cache; a
    // single oversized value is served from memory only.
    private static final String PERSIST_NAME = "spider_net_cache";
    private static final int MAX_PERSIST_ENTRIES = 256;
    private static final long MAX_PERSIST_CHARS = 8L * 1024 * 1024;
    private static final int MAX_PERSIST_VALUE_CHARS = 1024 * 1024;
    private static final long PERSIST_FLUSH_DELAY_MS = 2000;
    private static final Object PERSIST_LOCK = new Object();
    // persistKey -> stored record length, access-ordered for LRU
    // eviction; built once by ensurePersistMigrated(), guarded by
    // PERSIST_LOCK together with the pending-write buffer below.
    private static final LinkedHashMap<String, Long> PERSIST_INDEX = new LinkedHashMap<>(64, 0.75f, true);
    private static final Map<String, String> PENDING_PERSIST = new HashMap<>();
    private static long persistChars;
    private static boolean persistMigrated;
    private static ScheduledExecutorService persistFlusher;
    private static ScheduledFuture<?> pendingPersistFlush;
    private static final int MAX_PARALLEL = 32;
    private static final Object CACHE_LOCK = new Object();
    // Access-ordered LRU, guarded by CACHE_LOCK; cacheChars tracks the
    // summed value lengths so one huge entry cannot pin the whole map.
    private static final LinkedHashMap<String, CacheEntry> MEMORY_CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static long cacheChars;
    // Bounded lock striping for cached()/refresh(): a per-key lock map
    // would grow without bound over the process lifetime.
    private static final Object[] CACHE_STRIPES = new Object[128];
    private static final ConcurrentHashMap<String, CompletableFuture<Void>> REFRESHING = new ConcurrentHashMap<>();

    static {
        for (int i = 0; i < CACHE_STRIPES.length; i++) CACHE_STRIPES[i] = new Object();
    }

    private final Cookies cookies;
    private final String siteKey;
    private final Supplier<String> userAgent;
    private final Net parent;
    // closed and executor are only ever touched under lifecycleLock, so
    // close() can never race a fresh pool into existence behind it.
    private final Object lifecycleLock = new Object();
    private boolean closed;
    private ExecutorService executor;
    private final Set<Net> children = ConcurrentHashMap.newKeySet();
    private final Set<Call> calls = ConcurrentHashMap.newKeySet();
    private final Set<NetSocket> sockets = ConcurrentHashMap.newKeySet();
    private final Set<StreamResult> streams = ConcurrentHashMap.newKeySet();
    private final Set<ExecutorService> pools = ConcurrentHashMap.newKeySet();
    private final Set<Future<?>> activeFutures = ConcurrentHashMap.newKeySet();
    private final Set<String> ownRefreshKeys = ConcurrentHashMap.newKeySet();

    public Net() {
        this(null, null, null, null);
    }

    public Net(Cookies cookies) {
        this(cookies, null, null, null);
    }

    public Net(Cookies cookies, String siteKey) {
        this(cookies, siteKey, null, null);
    }

    public Net(Cookies cookies, String siteKey, Supplier<String> userAgent) {
        this(cookies, siteKey, userAgent, null);
    }

    private Net(Cookies cookies, String siteKey, Supplier<String> userAgent, Net parent) {
        this.cookies = cookies == null ? new SharedCookies() : cookies;
        this.siteKey = siteKey == null ? "" : siteKey;
        this.userAgent = userAgent == null ? Net::defaultUserAgent : userAgent;
        this.parent = parent;
    }

    @Keep
    public Net session() {
        synchronized (lifecycleLock) {
            if (closed) throw new IllegalStateException("Net owner closed");
            Net child = new Net(new SessionCookies(), siteKey, userAgent, this);
            children.add(child);
            return child;
        }
    }

    @Keep
    public boolean isClosed() {
        synchronized (lifecycleLock) {
            return closed;
        }
    }

    @Keep
    public String siteKey() {
        return siteKey;
    }

    @Keep
    public String getUserAgent() {
        if (userAgent == null) return "";
        try {
            String value = userAgent.get();
            return value == null ? "" : value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static volatile String cachedUserAgent;

    /**
     * The WebView default user agent, so net requests present the
     * same identity the sniffer WebView does. Cached after the first
     * successful read; falls back to the JVM http.agent until a
     * context is available.
     */
    public static String defaultUserAgent() {
        String cached = cachedUserAgent;
        if (cached != null) return cached;
        try {
            Context context = Runtime.context();
            if (context != null) {
                String agent = WebSettings.getDefaultUserAgent(context);
                if (agent != null && !agent.isEmpty()) {
                    cachedUserAgent = agent;
                    return agent;
                }
            }
        } catch (Throwable ignored) {
        }
        String agent = System.getProperty("http.agent");
        return agent == null ? "" : agent;
    }

    @Keep
    public String getCookie(String url) {
        String value = cookies.getCookie(url);
        return value == null ? "" : value;
    }

    @Keep
    public boolean setCookie(String url, String value) {
        return cookies.setCookie(url, value);
    }

    @Keep
    public void sleep(long milliseconds) throws InterruptedIOException {
        if (milliseconds <= 0) return;
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("sleep interrupted");
        }
    }

    // ---- request core -------------------------------------------------

    public static final class Result {
        public final int code;
        public final Map<String, Object> headers;
        public final byte[] body;
        public final String error;
        public final String contentType;
        private final Charset charset;

        Result(int code, Map<String, Object> headers, byte[] body, String error, String contentType) {
            this.code = code;
            this.headers = headers;
            this.body = body;
            this.error = error;
            this.contentType = contentType;
            this.charset = charsetOf(contentType);
        }

        static Result failure(Throwable error) {
            return new Result(0, new LinkedHashMap<>(), new byte[0],
                    error == null ? "request failed" : String.valueOf(error.getMessage()), "");
        }

        private static Charset charsetOf(String contentType) {
            if (contentType != null && !contentType.isEmpty()) {
                try {
                    MediaType type = MediaType.parse(contentType);
                    if (type != null) return type.charset(StandardCharsets.UTF_8);
                } catch (RuntimeException ignored) {
                }
            }
            return StandardCharsets.UTF_8;
        }

        public String text() {
            return new String(body, charset);
        }

        private Object content(NetOptions options) {
            return switch (options.getBuffer()) {
                case 3 -> body;
                case 2 -> Base64.getEncoder().encodeToString(body);
                case 1 -> {
                    List<Integer> list = new ArrayList<>(body.length);
                    for (byte b : body) list.add(b & 0xFF);
                    yield list;
                }
                default -> text();
            };
        }

        Object[] parts(NetOptions options) {
            JsonObject metadata = new JsonObject();
            if (error != null) {
                metadata.addProperty("error", error);
                return new Object[]{GSON.toJson(metadata), ""};
            }
            metadata.addProperty("code", code);
            metadata.add("headers", GSON.toJsonTree(headers));
            metadata.addProperty("contentType", contentType == null ? "" : contentType);
            return new Object[]{GSON.toJson(metadata), content(options)};
        }

        String json(NetOptions options) {
            JsonObject object = new JsonObject();
            if (error != null) {
                object.addProperty("error", error);
                object.addProperty("content", "");
                return GSON.toJson(object);
            }
            object.addProperty("code", code);
            object.add("headers", GSON.toJsonTree(headers));
            object.addProperty("contentType", contentType == null ? "" : contentType);
            Object content = content(options);
            if (content instanceof byte[] bytes) {
                List<Integer> list = new ArrayList<>(bytes.length);
                for (byte b : bytes) list.add(b & 0xFF);
                content = list;
            }
            object.add("content", GSON.toJsonTree(content));
            return GSON.toJson(object);
        }
    }

    private OkHttpClient clientFor(NetOptions options) {
        OkHttpClient base = OkHttp.client();
        OkHttpClient.Builder builder = base.newBuilder();
        int timeout = options.getTimeout();
        if (timeout > 0) {
            builder.connectTimeout(timeout, TimeUnit.MILLISECONDS)
                    .readTimeout(timeout, TimeUnit.MILLISECONDS)
                    .writeTimeout(timeout, TimeUnit.MILLISECONDS);
        }
        int callTimeout = options.getCallTimeout();
        if (callTimeout > 0) builder.callTimeout(callTimeout, TimeUnit.MILLISECONDS);
        if (!options.isRedirect()) builder.followRedirects(false).followSslRedirects(false);
        return builder.build();
    }

    private void applyUserAgent(Request.Builder builder, Map<String, String> headers) {
        for (String name : headers.keySet()) if (name.equalsIgnoreCase("User-Agent")) return;
        String agent = getUserAgent();
        if (!agent.isEmpty()) builder.header("User-Agent", agent);
    }

    private Request buildRequest(String url, NetOptions options) {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null) throw new IllegalArgumentException("Invalid url: " + url);
        HttpUrl.Builder urlBuilder = parsed.newBuilder();
        JsonElement params = options.getParams();
        if (params != null && params.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : params.getAsJsonObject().entrySet()) {
                urlBuilder.addQueryParameter(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : entry.getValue().toString());
            }
        }
        Request.Builder builder = new Request.Builder().url(urlBuilder.build());
        Map<String, String> headers = options.getHeader();
        boolean hasCookie = false;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            builder.header(entry.getKey(), entry.getValue());
            if (entry.getKey().equalsIgnoreCase("Cookie")) hasCookie = true;
        }
        applyUserAgent(builder, headers);
        if (options.isCookie() && !hasCookie) {
            String cookie = getCookie(url);
            if (!cookie.isEmpty()) builder.header("Cookie", cookie);
        }
        String method = options.getMethod().toUpperCase(Locale.ROOT);
        RequestBody body = buildBody(options, headers);
        switch (method) {
            case "GET" -> builder.get();
            case "HEAD" -> builder.head();
            case "DELETE" -> builder.delete(body);
            default -> builder.method(method, body == null ? RequestBody.create(new byte[0], null) : body);
        }
        return builder.build();
    }

    private RequestBody buildBody(NetOptions options, Map<String, String> headers) {
        JsonElement data = options.getData();
        String rawBody = options.getRawBody() == null ? null : options.getBody();
        if (data == null && rawBody == null) return null;
        String postType = options.getPostType().toLowerCase(Locale.ROOT);
        String contentType = headerValue(headers, "Content-Type");
        if ("form".equals(postType) && data != null && data.isJsonObject()) {
            FormBody.Builder form = new FormBody.Builder();
            for (Map.Entry<String, JsonElement> entry : data.getAsJsonObject().entrySet()) {
                form.add(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : entry.getValue().toString());
            }
            return form.build();
        }
        if ("multipart".equals(postType) && data != null && data.isJsonObject()) {
            MultipartBody.Builder multipart = new MultipartBody.Builder().setType(MultipartBody.FORM);
            for (Map.Entry<String, JsonElement> entry : data.getAsJsonObject().entrySet()) {
                multipart.addFormDataPart(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : entry.getValue().toString());
            }
            return multipart.build();
        }
        String text = rawBody != null ? rawBody : options.message();
        MediaType mediaType = contentType == null ? null : MediaType.parse(contentType);
        if (mediaType == null) mediaType = MediaType.parse("json".equals(postType) ? "application/json; charset=utf-8" : "text/plain; charset=utf-8");
        return RequestBody.create(text == null ? "" : text, mediaType);
    }

    private static String headerValue(Map<String, String> headers, String name) {
        for (Map.Entry<String, String> entry : headers.entrySet()) if (entry.getKey().equalsIgnoreCase(name)) return entry.getValue();
        return null;
    }

    /**
     * Save a response's Set-Cookie headers into this instance's cookie
     * store. The one path every response takes, so a session's cookies
     * stay in the session and never reach the shared store.
     */
    private void saveCookies(Response response) {
        saveCookies(cookies, response);
    }

    static void saveCookies(Cookies store, Response response) {
        if (response == null) return;
        String url = response.request().url().toString();
        for (String value : response.headers("Set-Cookie")) {
            if (value == null) continue;
            String item = value.split(";", 2)[0].trim();
            if (!item.isEmpty()) store.setCookie(url, item);
        }
    }

    /** Register a call so close() can cancel it; false if already closed. */
    private boolean track(Call call) {
        synchronized (lifecycleLock) {
            if (closed) return false;
            calls.add(call);
            return true;
        }
    }

    private Response execute(Call call) throws IOException {
        if (!track(call)) {
            call.cancel();
            throw new IOException("Net owner closed");
        }
        try {
            return call.execute();
        } finally {
            calls.remove(call);
        }
    }

    public Result request(String url, NetOptions options) {
        if (isClosed()) return Result.failure(new IllegalStateException("Net owner closed"));
        try {
            Request request = buildRequest(url, options);
            try (Response response = execute(clientFor(options).newCall(request))) {
                if (options.isCookie()) saveCookies(response);
                ResponseBody body = response.body();
                byte[] bytes = body == null ? new byte[0] : body.bytes();
                return new Result(response.code(), headerMap(response.headers()), bytes, null,
                        body == null || body.contentType() == null ? "" : body.contentType().toString());
            }
        } catch (Throwable e) {
            return Result.failure(e);
        }
    }

    private static Map<String, Object> headerMap(Headers headers) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (String name : headers.names()) {
            List<String> values = headers.values(name);
            map.put(name, values.size() == 1 ? values.get(0) : values);
        }
        return map;
    }

    @Keep
    public Object[] reqParts(String url, String json) {
        NetOptions options = NetOptions.from(json);
        return request(url, options).parts(options);
    }

    @Keep
    public String req(String url, String json) {
        NetOptions options = NetOptions.from(json);
        return request(url, options).json(options);
    }

    @Keep
    public String jsonText(String url, String json) {
        NetOptions options = NetOptions.from(json);
        Result result = request(url, options);
        return requireSuccess(result).text();
    }

    static Result requireSuccess(Result result) {
        if (result.error != null) throw new IllegalStateException(result.error);
        if (result.code < 200 || result.code >= 300) throw new IllegalStateException("HTTP " + result.code);
        return result;
    }

    @Keep
    public String get(String url) {
        return request(url, NetOptions.from(null)).text();
    }

    @Keep
    public String post(String url, String json) {
        NetOptions options = NetOptions.from(json);
        return request(url, options).text();
    }

    // ---- batch / map ----------------------------------------------------

    /** Background pool for refresh(); created and closed under lifecycleLock. */
    private ExecutorService executor() {
        synchronized (lifecycleLock) {
            if (closed) throw new IllegalStateException("Net owner closed");
            if (executor == null) {
                executor = new ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS,
                        new ArrayBlockingQueue<>(64), runnable -> {
                    Thread thread = new Thread(runnable, "spider-net");
                    thread.setDaemon(true);
                    return thread;
                });
            }
            return executor;
        }
    }

    /**
     * A dedicated bounded pool per batch/map call: at most
     * {@link #MAX_PARALLEL} threads however large the caller's limit,
     * a queue no larger than the input, and registered so close()
     * interrupts it. Interrupting the waiting caller cancels every
     * future instead of leaving the work running detached.
     */
    private ExecutorService boundedPool(int limit, int tasks) {
        int threads = Math.max(1, Math.min(Math.min(limit, MAX_PARALLEL), Math.max(1, tasks)));
        ThreadPoolExecutor pool = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, tasks)), runnable -> {
            Thread thread = new Thread(runnable, "spider-net-batch");
            thread.setDaemon(true);
            return thread;
        });
        synchronized (lifecycleLock) {
            if (closed) {
                pool.shutdownNow();
                throw new IllegalStateException("Net owner closed");
            }
            pools.add(pool);
        }
        return pool;
    }

    private void releasePool(ExecutorService pool) {
        pools.remove(pool);
        pool.shutdownNow();
    }

    private static void cancelAll(List<? extends Future<?>> futures) {
        for (Future<?> future : futures) future.cancel(true);
    }

    @Keep
    public Object[][] batchParts(String requests, int limit) throws IOException {
        JsonArray array = JsonParser.parseString(requests).getAsJsonArray();
        ExecutorService pool = boundedPool(limit, array.size());
        List<Future<Object[]>> futures = new ArrayList<>();
        try {
            for (JsonElement element : array) {
                JsonObject item = element.getAsJsonObject();
                String url = item.get("url").getAsString();
                String options = item.has("options") && !item.get("options").isJsonNull() ? item.get("options").toString() : null;
                Future<Object[]> future = pool.submit(() -> {
                    NetOptions parsed = NetOptions.from(options);
                    return request(url, parsed).parts(parsed);
                });
                futures.add(future);
                activeFutures.add(future);
            }
            Object[][] results = new Object[futures.size()][];
            for (int i = 0; i < futures.size(); i++) {
                try {
                    results[i] = futures.get(i).get();
                } catch (InterruptedException e) {
                    cancelAll(futures);
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                } catch (ExecutionException e) {
                    results[i] = Result.failure(e.getCause()).parts(NetOptions.from(null));
                } catch (CancellationException e) {
                    results[i] = Result.failure(new IllegalStateException("Net owner closed")).parts(NetOptions.from(null));
                }
            }
            return results;
        } finally {
            activeFutures.removeAll(futures);
            releasePool(pool);
        }
    }

    @Keep
    public <T, R> List<R> map(List<T> items, Mapper<T, R> mapper, int limit) throws Exception {
        ExecutorService pool = boundedPool(limit, items.size());
        List<Future<R>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < items.size(); i++) {
                int index = i;
                Future<R> future = pool.submit(() -> {
                    if (isClosed()) throw new IllegalStateException("Net owner closed");
                    return mapper.apply(items.get(index), index);
                });
                futures.add(future);
                activeFutures.add(future);
            }
            List<R> results = new ArrayList<>(items.size());
            for (Future<R> future : futures) {
                try {
                    results.add(future.get());
                } catch (InterruptedException e) {
                    cancelAll(futures);
                    Thread.currentThread().interrupt();
                    throw e;
                } catch (ExecutionException e) {
                    cancelAll(futures);
                    Throwable cause = e.getCause();
                    if (cause instanceof Exception exception) throw exception;
                    throw new IllegalStateException(cause);
                } catch (CancellationException e) {
                    cancelAll(futures);
                    throw e;
                }
            }
            return results;
        } finally {
            activeFutures.removeAll(futures);
            releasePool(pool);
        }
    }

    // ---- cache ----------------------------------------------------------

    // Cache contract aligned with FongMi upstream (CacheOptions +
    // NetCache): ttl is required integer milliseconds, stale defaults
    // to true, persist defaults to false, unknown options are
    // rejected. Freshness is judged per call against the caller's
    // ttl and the entry's loadedAt, not a writer-side expiry.
    // Deliberate deviations, kept for this app's spiders: values are
    // opaque strings (cachedText stores raw text, no JSON validation
    // of the loader result), the memory bound is a global LRU, and
    // persist works without a site key.
    private static final class CacheEntry {
        final String value;
        final long loadedAt;
        // Only for records persisted by older builds, which carried
        // an absolute expiry and no loadedAt: freshness is then also
        // capped by that expiry. 0 means no cap.
        final long legacyExpiresAt;
        final boolean persist;

        CacheEntry(String value, long loadedAt, long legacyExpiresAt, boolean persist) {
            this.value = value == null ? "" : value;
            this.loadedAt = loadedAt;
            this.legacyExpiresAt = legacyExpiresAt;
            this.persist = persist;
        }
    }

    private static final class CacheOptions {
        final long ttl;
        final boolean stale;
        final boolean persist;

        CacheOptions(long ttl, boolean stale, boolean persist) {
            this.ttl = ttl;
            this.stale = stale;
            this.persist = persist;
        }
    }

    private static CacheOptions cacheOptions(String options) {
        JsonObject parsed = options == null || options.isEmpty()
                ? new JsonObject() : JsonParser.parseString(options).getAsJsonObject();
        for (String name : parsed.keySet()) {
            if (!name.equals("ttl") && !name.equals("stale") && !name.equals("persist")) {
                throw new IllegalArgumentException("Invalid cache option: " + name);
            }
        }
        JsonElement ttl = parsed.get("ttl");
        if (ttl == null || !ttl.isJsonPrimitive() || !ttl.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Cache ttl requires integer milliseconds");
        }
        long value;
        try {
            value = ttl.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Cache ttl requires integer milliseconds");
        }
        if (value < 0) throw new IllegalArgumentException("Cache ttl must not be negative");
        return new CacheOptions(value, cacheFlag(parsed, "stale", true), cacheFlag(parsed, "persist", false));
    }

    private static boolean cacheFlag(JsonObject parsed, String name, boolean fallback) {
        if (!parsed.has(name)) return fallback;
        JsonElement value = parsed.get(name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Cache " + name + " requires a boolean");
        }
        return value.getAsBoolean();
    }

    private static boolean fresh(CacheEntry entry, long ttl) {
        if (entry == null || ttl <= 0) return false;
        long now = System.currentTimeMillis();
        if (entry.legacyExpiresAt > 0 && now >= entry.legacyExpiresAt) return false;
        // A loadedAt in the future (clock moved backwards, or a
        // persisted record from a skewed clock) is never fresh,
        // matching upstream's age handling.
        return entry.loadedAt <= now && now - entry.loadedAt < ttl;
    }

    private static void requireCacheKey(String key) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("Invalid cache key");
    }

    private String cacheKey(String key) {
        return siteKey + "\n" + key;
    }

    private static Object stripe(String cacheKey) {
        return CACHE_STRIPES[(cacheKey.hashCode() & Integer.MAX_VALUE) % CACHE_STRIPES.length];
    }

    static String persistKey(String cacheKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(CACHE_PREFIX);
            for (byte b : digest) builder.append(String.format("%02x", b));
            return builder.toString();
        } catch (Exception e) {
            return CACHE_PREFIX + Integer.toHexString(cacheKey.hashCode());
        }
    }

    private static void memoryPut(String cacheKey, CacheEntry entry) {
        synchronized (CACHE_LOCK) {
            CacheEntry previous = MEMORY_CACHE.put(cacheKey, entry);
            cacheChars += entry.value.length() - (previous == null ? 0 : previous.value.length());
            while (MEMORY_CACHE.size() > MAX_CACHE_ENTRIES || cacheChars > MAX_CACHE_CHARS) {
                Map.Entry<String, CacheEntry> eldest = MEMORY_CACHE.entrySet().iterator().next();
                if (eldest.getKey().equals(cacheKey) && MEMORY_CACHE.size() == 1) break;
                MEMORY_CACHE.remove(eldest.getKey());
                cacheChars -= eldest.getValue().value.length();
            }
        }
    }

    private static CacheEntry memoryGet(String cacheKey) {
        synchronized (CACHE_LOCK) {
            return MEMORY_CACHE.get(cacheKey);
        }
    }

    private static CacheEntry memoryRemove(String cacheKey) {
        synchronized (CACHE_LOCK) {
            CacheEntry removed = MEMORY_CACHE.remove(cacheKey);
            if (removed != null) cacheChars -= removed.value.length();
            return removed;
        }
    }

    private static SharedPreferences persistPrefs() {
        return Prefers.named(PERSIST_NAME);
    }

    /**
     * One-time migration + index build, on first persisted-cache use.
     * Older builds stored records in the default prefs under the same
     * prefix: current-format keys (prefix + SHA-256 hex) move to the
     * dedicated file, every prefixed key is then removed from the
     * default prefs (legacy hashCode keys included — nothing reads
     * them anymore). Also builds the size index used for caps, so
     * steady-state writes never scan the file.
     */
    private static void ensurePersistMigrated() {
        synchronized (PERSIST_LOCK) {
            if (persistMigrated) return;
            persistMigrated = true;
            try {
                SharedPreferences named = persistPrefs();
                SharedPreferences.Editor namedEditor = named.edit();
                boolean namedChanged = false;
                for (Map.Entry<String, ?> entry : named.getAll().entrySet()) {
                    if (entry.getValue() instanceof String value) indexPersist(entry.getKey(), value.length());
                }
                SharedPreferences.Editor defaultEditor = null;
                for (Map.Entry<String, ?> entry : Prefers.getPrefers().getAll().entrySet()) {
                    String key = entry.getKey();
                    if (!key.startsWith(CACHE_PREFIX)) continue;
                    if (defaultEditor == null) defaultEditor = Prefers.getPrefers().edit();
                    defaultEditor.remove(key);
                    if (isCurrentPersistKey(key) && entry.getValue() instanceof String value
                            && !PERSIST_INDEX.containsKey(key)) {
                        namedEditor.putString(key, value);
                        indexPersist(key, value.length());
                        namedChanged = true;
                    }
                }
                if (defaultEditor != null) defaultEditor.apply();
                if (evictPersistLocked(namedEditor)) namedChanged = true;
                if (namedChanged) namedEditor.apply();
            } catch (RuntimeException ignored) {
                // No app context yet: memory cache still serves; the
                // next process retries the migration.
                persistMigrated = false;
            }
        }
    }

    private static boolean isCurrentPersistKey(String key) {
        if (key.length() != CACHE_PREFIX.length() + 64) return false;
        for (int i = CACHE_PREFIX.length(); i < key.length(); i++) {
            char c = key.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    private static void indexPersist(String persistKey, long chars) {
        Long previous = PERSIST_INDEX.put(persistKey, chars);
        persistChars += chars - (previous == null ? 0 : previous);
    }

    private static void unindexPersist(String persistKey) {
        Long previous = PERSIST_INDEX.remove(persistKey);
        if (previous != null) persistChars -= previous;
    }

    /** Evict least-recently-used records beyond the caps. Caller holds PERSIST_LOCK. */
    private static boolean evictPersistLocked(SharedPreferences.Editor editor) {
        boolean changed = false;
        while (PERSIST_INDEX.size() > MAX_PERSIST_ENTRIES || persistChars > MAX_PERSIST_CHARS) {
            String eldest = PERSIST_INDEX.keySet().iterator().next();
            if (PENDING_PERSIST.containsKey(eldest) && PERSIST_INDEX.size() == 1) break;
            PENDING_PERSIST.remove(eldest);
            unindexPersist(eldest);
            editor.remove(eldest);
            changed = true;
        }
        return changed;
    }

    /**
     * Debounced batch write: records accumulate for
     * PERSIST_FLUSH_DELAY_MS, then one editor.apply() writes them
     * all (plus any cap evictions). This is a cache — losing the
     * last window to a process kill only costs a reload, and the
     * memory cache serves reads meanwhile.
     */
    private static void queuePersist(String persistKey, String record) {
        synchronized (PERSIST_LOCK) {
            PENDING_PERSIST.put(persistKey, record);
            indexPersist(persistKey, record.length());
            if (persistFlusher == null) {
                persistFlusher = Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "spider-net-cache-flush");
                    thread.setDaemon(true);
                    return thread;
                });
            }
            if (pendingPersistFlush != null) pendingPersistFlush.cancel(false);
            pendingPersistFlush = persistFlusher.schedule(Net::flushPersist, PERSIST_FLUSH_DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static void flushPersist() {
        synchronized (PERSIST_LOCK) {
            pendingPersistFlush = null;
            if (PENDING_PERSIST.isEmpty()) return;
            try {
                SharedPreferences.Editor editor = persistPrefs().edit();
                for (Map.Entry<String, String> entry : PENDING_PERSIST.entrySet()) {
                    editor.putString(entry.getKey(), entry.getValue());
                }
                PENDING_PERSIST.clear();
                evictPersistLocked(editor);
                editor.apply();
            } catch (RuntimeException ignored) {
                PENDING_PERSIST.clear();
            }
        }
    }

    private CacheEntry readCache(String key, boolean persist) {
        String cacheKey = cacheKey(key);
        CacheEntry entry = memoryGet(cacheKey);
        if (entry != null) return entry;
        if (!persist) return null;
        ensurePersistMigrated();
        String storedKey = persistKey(cacheKey);
        String stored;
        synchronized (PERSIST_LOCK) {
            stored = PENDING_PERSIST.get(storedKey);
            if (stored != null) PERSIST_INDEX.get(storedKey); // LRU touch
        }
        if (stored == null) {
            try {
                stored = persistPrefs().getString(storedKey, "");
            } catch (RuntimeException e) {
                return null;
            }
            if (!stored.isEmpty()) {
                synchronized (PERSIST_LOCK) {
                    if (!PERSIST_INDEX.containsKey(storedKey)) indexPersist(storedKey, stored.length());
                    else PERSIST_INDEX.get(storedKey); // LRU touch
                }
            }
        }
        if (stored.isEmpty()) return null;
        try {
            JsonObject object = JsonParser.parseString(stored).getAsJsonObject();
            // The stored record carries its original key: a hash
            // collision (or a tampered/foreign entry) must never be
            // served as this key's value.
            if (!object.has("key") || !cacheKey.equals(object.get("key").getAsString())) {
                removePersist(storedKey);
                return null;
            }
            long now = System.currentTimeMillis();
            CacheEntry loaded = object.has("loadedAt")
                    ? new CacheEntry(object.get("value").getAsString(), object.get("loadedAt").getAsLong(), 0, true)
                    : new CacheEntry(object.get("value").getAsString(), now, object.get("expiresAt").getAsLong(), true);
            memoryPut(cacheKey, loaded);
            return loaded;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void writeCache(String key, String value, long ttl, boolean persist) {
        String cacheKey = cacheKey(key);
        long now = System.currentTimeMillis();
        CacheEntry entry = new CacheEntry(value, now, 0, persist);
        memoryPut(cacheKey, entry);
        if (persist && value.length() <= MAX_PERSIST_VALUE_CHARS) {
            ensurePersistMigrated();
            JsonObject object = new JsonObject();
            object.addProperty("key", cacheKey);
            object.addProperty("value", entry.value);
            object.addProperty("loadedAt", now);
            try {
                queuePersist(persistKey(cacheKey), GSON.toJson(object));
            } catch (RuntimeException ignored) {
                // No app context yet: the memory entry still serves.
            }
        }
    }

    private static void removePersist(String persistKey) {
        ensurePersistMigrated();
        synchronized (PERSIST_LOCK) {
            PENDING_PERSIST.remove(persistKey);
            unindexPersist(persistKey);
        }
        try {
            persistPrefs().edit().remove(persistKey).apply();
        } catch (RuntimeException ignored) {
        }
    }

    @Keep
    public String cached(String key, String options, Callable<String> loader) throws Exception {
        requireCacheKey(key);
        if (loader == null) throw new IllegalArgumentException("Cache loader is required");
        CacheOptions config = cacheOptions(options);
        if (isClosed()) throw new IllegalStateException("Net owner closed");
        // ttl == 0 bypasses the cache entirely upstream: the loader
        // always runs and nothing is read, stored or overwritten.
        if (config.ttl == 0) return loader.call();
        CacheEntry entry = readCache(key, config.persist);
        if (fresh(entry, config.ttl)) return entry.value;
        if (entry != null && config.stale) {
            // Stale-while-revalidate (upstream default): serve the
            // expired value now, reload in the background; a failed
            // reload keeps the old value for the next call.
            scheduleRefresh(key, config, loader);
            return entry.value;
        }
        synchronized (stripe(cacheKey(key))) {
            entry = readCache(key, config.persist);
            if (fresh(entry, config.ttl)) return entry.value;
            // stale == false (or no entry): wait for the loader and
            // propagate its failure; the old entry, if any, is kept
            // untouched so peek()/a later stale call still sees it.
            String value = loader.call();
            writeCache(key, value, config.ttl, config.persist);
            return value;
        }
    }

    @Keep
    public String peek(String key) {
        requireCacheKey(key);
        if (isClosed()) throw new IllegalStateException("Net owner closed");
        // Upstream peek never loads and returns the value regardless
        // of freshness, restoring a persisted record if present.
        CacheEntry entry = readCache(key, true);
        return entry == null ? null : entry.value;
    }

    @Keep
    public void refresh(String key, String options, Callable<String> loader) {
        requireCacheKey(key);
        if (loader == null) throw new IllegalArgumentException("Cache loader is required");
        // Upstream refresh is cached(..., stale=false) in the
        // background with the result discarded: it is a no-op while
        // the entry is still fresh for the given ttl, loads only
        // when expired or missing, and never throws for load errors.
        CacheOptions config = cacheOptions(options);
        if (isClosed()) return;
        if (config.ttl > 0 && fresh(readCache(key, config.persist), config.ttl)) return;
        scheduleRefresh(key, config, loader);
    }

    private void scheduleRefresh(String key, CacheOptions config, Callable<String> loader) {
        String cacheKey = cacheKey(key);
        // Single-flight per key: a second background load while one
        // is running is dropped instead of queueing a duplicate.
        CompletableFuture<Void> flight = new CompletableFuture<>();
        if (REFRESHING.putIfAbsent(cacheKey, flight) != null) return;
        ownRefreshKeys.add(cacheKey);
        try {
            executor().execute(() -> {
                try {
                    synchronized (stripe(cacheKey)) {
                        // Another path may have refreshed while this
                        // task queued; do not load a second time.
                        if (config.ttl > 0 && fresh(readCache(key, config.persist), config.ttl)) return;
                        String value = loader.call();
                        // ttl == 0 loads and discards, upstream-style.
                        if (config.ttl > 0 && !isClosed()) writeCache(key, value, config.ttl, config.persist);
                    }
                } catch (Throwable ignored) {
                    // Background load failure keeps the old entry.
                } finally {
                    ownRefreshKeys.remove(cacheKey);
                    REFRESHING.remove(cacheKey, flight);
                    flight.complete(null);
                }
            });
        } catch (IllegalStateException | RejectedExecutionException e) {
            ownRefreshKeys.remove(cacheKey);
            REFRESHING.remove(cacheKey, flight);
            flight.complete(null);
        }
    }

    @Keep
    public void clearCache(String key) {
        if (key != null && key.isEmpty()) throw new IllegalArgumentException("Invalid cache key");
        if (key != null) {
            String cacheKey = cacheKey(key);
            memoryRemove(cacheKey);
            removePersist(persistKey(cacheKey));
            return;
        }
        String prefix = siteKey + "\n";
        List<String> mine = new ArrayList<>();
        synchronized (CACHE_LOCK) {
            for (String cacheKey : MEMORY_CACHE.keySet()) if (cacheKey.startsWith(prefix)) mine.add(cacheKey);
        }
        for (String cacheKey : mine) {
            memoryRemove(cacheKey);
            removePersist(persistKey(cacheKey));
        }
        // Persisted entries that were never loaded into memory this
        // process (including not-yet-flushed ones): find them by the
        // original key stored in the record.
        ensurePersistMigrated();
        try {
            Map<String, String> records = new HashMap<>();
            for (Map.Entry<String, ?> entry : persistPrefs().getAll().entrySet()) {
                if (entry.getValue() instanceof String value) records.put(entry.getKey(), value);
            }
            synchronized (PERSIST_LOCK) {
                records.putAll(PENDING_PERSIST);
            }
            for (Map.Entry<String, String> entry : records.entrySet()) {
                if (entry.getValue().isEmpty()) continue;
                try {
                    JsonObject object = JsonParser.parseString(entry.getValue()).getAsJsonObject();
                    if (object.has("key") && object.get("key").getAsString().startsWith(prefix)) removePersist(entry.getKey());
                } catch (RuntimeException ignored) {
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    // ---- download / websocket --------------------------------------------

    @Keep
    public void download(String url, String json, File file) throws IOException {
        NetOptions options = NetOptions.from(json);
        Request request = buildRequest(url, options);
        Call call = clientFor(options).newCall(request);
        if (!track(call)) {
            call.cancel();
            throw new IOException("Net owner closed");
        }
        try (Response response = call.execute()) {
            if (options.isCookie()) saveCookies(response);
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            ResponseBody body = response.body();
            if (body == null) throw new IOException("Empty body");
            long maxBytes = options.getMaxBytes();
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            long total = 0;
            try (InputStream in = body.byteStream(); OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[65536];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > maxBytes) throw new IOException("Download exceeds size limit");
                    out.write(buffer, 0, read);
                }
            }
        } finally {
            calls.remove(call);
        }
    }

    @Keep
    public Object[] wsParts(String url, String json) {
        // One-shot websocket: connect, collect messages until close/idle.
        NetOptions options = NetOptions.from(json);
        CompletableFuture<Result> future = new CompletableFuture<>();
        StringBuilder messages = new StringBuilder();
        NetSocket socket;
        try {
            socket = connectInternal(url, options, (s, event) -> {
                JsonObject metadata = JsonParser.parseString((String) event[0]).getAsJsonObject();
                String type = metadata.get("type").getAsString();
                if ("message".equals(type)) {
                    if (messages.length() > 0) messages.append('\n');
                    messages.append(event[1] instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(event[1]));
                } else if ("closed".equals(type)) {
                    future.complete(new Result(200, new LinkedHashMap<>(), messages.toString().getBytes(StandardCharsets.UTF_8), null, "text/plain"));
                } else if ("failure".equals(type)) {
                    future.complete(Result.failure(new IOException(String.valueOf(event[1]))));
                }
            });
        } catch (Throwable e) {
            return Result.failure(e).parts(options);
        }
        try {
            long idle = options.getIdle() > 0 ? options.getIdle() : 5000;
            Result result = future.get(idle, TimeUnit.MILLISECONDS);
            return result.parts(options);
        } catch (TimeoutException e) {
            return new Result(200, new LinkedHashMap<>(), messages.toString().getBytes(StandardCharsets.UTF_8), null, "text/plain").parts(options);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.failure(e).parts(options);
        } catch (Exception e) {
            return Result.failure(e).parts(options);
        } finally {
            socket.close();
        }
    }

    @Keep
    public NetSocket connect(String url, String json, NetSocket.Listener listener) throws IOException {
        return connectInternal(url, NetOptions.from(json), listener);
    }

    private NetSocket connectInternal(String url, NetOptions options, NetSocket.Listener listener) {
        String httpUrl = url.replaceFirst("^ws://", "http://").replaceFirst("^wss://", "https://");
        Request.Builder builder = new Request.Builder().url(httpUrl);
        Map<String, String> headers = options.getHeader();
        boolean hasCookie = false;
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            builder.header(entry.getKey(), entry.getValue());
            if (entry.getKey().equalsIgnoreCase("Cookie")) hasCookie = true;
        }
        applyUserAgent(builder, headers);
        if (options.isCookie() && !hasCookie) {
            String cookie = getCookie(httpUrl);
            if (!cookie.isEmpty()) builder.header("Cookie", cookie);
        }
        OkHttpClient.Builder client = OkHttp.client().newBuilder();
        if (options.getPing() > 0) client.pingInterval(options.getPing(), TimeUnit.MILLISECONDS);
        NetSocket socket = new NetSocket(listener);
        socket.setCloseHook(() -> sockets.remove(socket));
        if (options.isCookie()) socket.setHandshakeHook(this::saveCookies);
        synchronized (lifecycleLock) {
            if (closed) throw new IllegalStateException("Net owner closed");
            sockets.add(socket);
        }
        try {
            socket.attach(client.build().newWebSocket(builder.build(), socket.webSocketListener()));
        } catch (RuntimeException e) {
            sockets.remove(socket);
            throw e;
        }
        return socket;
    }

    // ---- stream ------------------------------------------------------------

    public final class StreamResult extends InputStream {
        public final int code;
        public final Map<String, Object> headers;
        public final String contentType;
        private final Response response;
        private final Call call;
        private final InputStream stream;
        private boolean streamClosed;

        StreamResult(Response response, Call call) {
            this.response = response;
            this.call = call;
            this.code = response.code();
            this.headers = headerMap(response.headers());
            ResponseBody body = response.body();
            this.contentType = body == null || body.contentType() == null ? "" : body.contentType().toString();
            this.stream = body == null ? InputStream.nullInputStream() : body.byteStream();
        }

        @Override
        public int read() throws IOException {
            return stream.read();
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            return stream.read(bytes, offset, length);
        }

        @Override
        public void close() throws IOException {
            synchronized (this) {
                if (streamClosed) return;
                streamClosed = true;
            }
            streams.remove(this);
            if (call != null) calls.remove(call);
            try {
                stream.close();
            } finally {
                response.close();
            }
        }
    }

    public StreamResult openStream(String url, NetOptions options) throws IOException {
        Request request = buildRequest(url, options);
        Call call = clientFor(options).newCall(request);
        if (!track(call)) {
            call.cancel();
            throw new IOException("Net owner closed");
        }
        Response response;
        try {
            response = call.execute();
        } catch (IOException | RuntimeException e) {
            calls.remove(call);
            throw e;
        }
        try {
            if (options.isCookie()) saveCookies(response);
            StreamResult result = new StreamResult(response, call);
            synchronized (lifecycleLock) {
                if (closed) {
                    result.close();
                    throw new IOException("Net owner closed");
                }
                streams.add(result);
            }
            return result;
        } catch (IOException | RuntimeException e) {
            calls.remove(call);
            response.close();
            throw e;
        }
    }

    // ---- lifecycle ---------------------------------------------------------

    @Override
    public void close() {
        ExecutorService current;
        List<Net> childList;
        List<Call> callList;
        List<NetSocket> socketList;
        List<StreamResult> streamList;
        List<ExecutorService> poolList;
        List<Future<?>> futureList;
        List<String> refreshKeys;
        synchronized (lifecycleLock) {
            if (closed) return;
            closed = true;
            current = executor;
            executor = null;
            childList = new ArrayList<>(children);
            callList = new ArrayList<>(calls);
            socketList = new ArrayList<>(sockets);
            streamList = new ArrayList<>(streams);
            poolList = new ArrayList<>(pools);
            futureList = new ArrayList<>(activeFutures);
            refreshKeys = new ArrayList<>(ownRefreshKeys);
            children.clear();
            calls.clear();
            sockets.clear();
            streams.clear();
            pools.clear();
            activeFutures.clear();
            ownRefreshKeys.clear();
        }
        if (parent != null) parent.children.remove(this);
        for (Net child : childList) {
            try {
                child.close();
            } catch (RuntimeException | Error ignored) {
            }
        }
        for (Call call : callList) call.cancel();
        for (NetSocket socket : socketList) socket.cancel();
        for (StreamResult stream : streamList) {
            try {
                stream.close();
            } catch (IOException | RuntimeException ignored) {
            }
        }
        // Cancel futures first: shutdownNow alone drops queued tasks
        // whose futures would then never complete for their waiter.
        cancelAll(futureList);
        for (ExecutorService pool : poolList) pool.shutdownNow();
        if (current != null) current.shutdownNow();
        for (String refreshKey : refreshKeys) {
            CompletableFuture<Void> flight = REFRESHING.remove(refreshKey);
            if (flight != null) flight.complete(null);
        }
    }

    private static final class SharedCookies implements Cookies {
        @Override
        public String getCookie(String url) {
            HttpUrl parsed = HttpUrl.parse(url);
            return parsed == null ? "" : CookieStore.get(parsed.host());
        }

        @Override
        public boolean setCookie(String url, String value) {
            HttpUrl parsed = HttpUrl.parse(url);
            if (parsed == null) return false;
            CookieStore.save(parsed, value);
            return true;
        }
    }

    private static final class SessionCookies implements Cookies {
        private final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();

        @Override
        public String getCookie(String url) {
            HttpUrl parsed = HttpUrl.parse(url);
            return parsed == null ? "" : store.getOrDefault(parsed.host().toLowerCase(Locale.ROOT), "");
        }

        @Override
        public boolean setCookie(String url, String value) {
            HttpUrl parsed = HttpUrl.parse(url);
            if (parsed == null || value == null) return false;
            store.merge(parsed.host().toLowerCase(Locale.ROOT), value, SessionCookies::merge);
            return true;
        }

        private static String merge(String old, String next) {
            Map<String, String> values = new LinkedHashMap<>();
            for (String cookie : new String[]{old, next}) {
                for (String part : cookie.split(";")) {
                    String item = part.trim();
                    if (item.isEmpty() || !item.contains("=")) continue;
                    String[] pair = item.split("=", 2);
                    values.put(pair[0].trim(), pair[1].trim());
                }
            }
            StringBuilder builder = new StringBuilder();
            for (Map.Entry<String, String> entry : values.entrySet()) {
                if (builder.length() > 0) builder.append("; ");
                builder.append(entry.getKey()).append('=').append(entry.getValue());
            }
            return builder.toString();
        }
    }
}
