package com.github.catvod.net;

import androidx.annotation.Keep;

import android.content.Context;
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
import java.util.concurrent.RejectedExecutionException;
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

    private static final class CacheEntry {
        final String value;
        final long expiresAt;
        final boolean persist;

        CacheEntry(String value, long expiresAt, boolean persist) {
            this.value = value == null ? "" : value;
            this.expiresAt = expiresAt;
            this.persist = persist;
        }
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

    private static String legacyPersistKey(String cacheKey) {
        return CACHE_PREFIX + Integer.toHexString(cacheKey.hashCode());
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

    private CacheEntry readCache(String key, boolean persist) {
        String cacheKey = cacheKey(key);
        CacheEntry entry = memoryGet(cacheKey);
        if (entry != null) return entry;
        if (!persist) return null;
        String stored = Prefers.getString(persistKey(cacheKey), "");
        if (stored.isEmpty()) return null;
        try {
            JsonObject object = JsonParser.parseString(stored).getAsJsonObject();
            // The stored record carries its original key: a hash
            // collision (or a tampered/foreign entry) must never be
            // served as this key's value.
            if (!object.has("key") || !cacheKey.equals(object.get("key").getAsString())) {
                removePersist(persistKey(cacheKey));
                return null;
            }
            CacheEntry loaded = new CacheEntry(object.get("value").getAsString(), object.get("expiresAt").getAsLong(), true);
            memoryPut(cacheKey, loaded);
            return loaded;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void writeCache(String key, String value, long ttl, boolean persist) {
        String cacheKey = cacheKey(key);
        long expiresAt = ttl > 0 ? System.currentTimeMillis() + ttl : Long.MAX_VALUE;
        CacheEntry entry = new CacheEntry(value, expiresAt, persist);
        memoryPut(cacheKey, entry);
        if (persist) {
            JsonObject object = new JsonObject();
            object.addProperty("key", cacheKey);
            object.addProperty("value", entry.value);
            object.addProperty("expiresAt", expiresAt);
            try {
                Prefers.put(persistKey(cacheKey), GSON.toJson(object));
            } catch (RuntimeException ignored) {
                // No app context yet: the memory entry still serves.
            }
        }
    }

    private static void removePersist(String persistKey) {
        try {
            Prefers.remove(persistKey);
        } catch (RuntimeException ignored) {
        }
    }

    @Keep
    public String cached(String key, String options, Callable<String> loader) throws Exception {
        JsonObject parsed = options == null || options.isEmpty() ? new JsonObject() : JsonParser.parseString(options).getAsJsonObject();
        long ttl = parsed.has("ttl") ? parsed.get("ttl").getAsLong() : 0;
        boolean stale = parsed.has("stale") && parsed.get("stale").getAsBoolean();
        boolean persist = parsed.has("persist") && parsed.get("persist").getAsBoolean();
        CacheEntry fresh = readCache(key, persist);
        if (fresh != null && fresh.expiresAt > System.currentTimeMillis()) return fresh.value;
        synchronized (stripe(cacheKey(key))) {
            CacheEntry entry = readCache(key, persist);
            if (entry != null && entry.expiresAt > System.currentTimeMillis()) return entry.value;
            try {
                String value = loader.call();
                writeCache(key, value, ttl, persist);
                return value;
            } catch (Exception e) {
                if (stale && entry != null) return entry.value;
                throw e;
            }
        }
    }

    @Keep
    public String peek(String key) {
        CacheEntry entry = readCache(key, true);
        if (entry == null || entry.expiresAt <= System.currentTimeMillis()) return null;
        return entry.value;
    }

    @Keep
    public void refresh(String key, String options, Callable<String> loader) {
        String cacheKey = cacheKey(key);
        // Single-flight per key: a second refresh while one is running
        // is dropped instead of queueing a duplicate load.
        CompletableFuture<Void> flight = new CompletableFuture<>();
        if (REFRESHING.putIfAbsent(cacheKey, flight) != null) return;
        ownRefreshKeys.add(cacheKey);
        try {
            executor().execute(() -> {
                try {
                    JsonObject parsed = options == null || options.isEmpty() ? new JsonObject() : JsonParser.parseString(options).getAsJsonObject();
                    long ttl = parsed.has("ttl") ? parsed.get("ttl").getAsLong() : 0;
                    boolean persist = parsed.has("persist") && parsed.get("persist").getAsBoolean();
                    synchronized (stripe(cacheKey)) {
                        String value = loader.call();
                        if (!isClosed()) writeCache(key, value, ttl, persist);
                    }
                } catch (Throwable ignored) {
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
        if (key != null) {
            String cacheKey = cacheKey(key);
            memoryRemove(cacheKey);
            removePersist(persistKey(cacheKey));
            removePersist(legacyPersistKey(cacheKey));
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
            removePersist(legacyPersistKey(cacheKey));
        }
        // Persisted entries that were never loaded into memory this
        // process: find them by the original key stored in the record.
        try {
            for (String storedKey : Prefers.keys()) {
                if (!storedKey.startsWith(CACHE_PREFIX)) continue;
                String stored = Prefers.getString(storedKey, "");
                if (stored.isEmpty()) continue;
                try {
                    JsonObject object = JsonParser.parseString(stored).getAsJsonObject();
                    if (object.has("key") && object.get("key").getAsString().startsWith(prefix)) removePersist(storedKey);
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
