package com.github.catvod.net;

import androidx.annotation.Keep;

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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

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
 * session. Results are handed to python as (metadataJson, content)
 * parts: metadata carries code/headers/contentType or error.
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
    private static final ConcurrentHashMap<String, CacheEntry> MEMORY_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Object> CACHE_LOCKS = new ConcurrentHashMap<>();

    private final Cookies cookies;
    private final String siteKey;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile ExecutorService executor;

    public Net() {
        this(null, null);
    }

    public Net(Cookies cookies) {
        this(cookies, null);
    }

    public Net(Cookies cookies, String siteKey) {
        this.cookies = cookies == null ? new SharedCookies() : cookies;
        this.siteKey = siteKey == null ? "" : siteKey;
    }

    @Keep
    public Net session() {
        return new Net(new SessionCookies(), siteKey);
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

        Result(int code, Map<String, Object> headers, byte[] body, String error, String contentType) {
            this.code = code;
            this.headers = headers;
            this.body = body;
            this.error = error;
            this.contentType = contentType;
        }

        static Result failure(Throwable error) {
            return new Result(0, new LinkedHashMap<>(), new byte[0],
                    error == null ? "request failed" : String.valueOf(error.getMessage()), "");
        }

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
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
            Object content;
            int buffer = options.getBuffer();
            if (buffer == 3) {
                content = body;
            } else if (buffer == 1 || buffer == 2) {
                List<Integer> list = new ArrayList<>(body.length);
                for (byte b : body) list.add(b & 0xFF);
                content = list;
            } else {
                content = text();
            }
            return new Object[]{GSON.toJson(metadata), content};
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
            object.addProperty("content", text());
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

    public Result request(String url, NetOptions options) {
        if (closed.get()) return Result.failure(new IllegalStateException("Net owner closed"));
        try {
            Request request = buildRequest(url, options);
            try (Response response = clientFor(options).newCall(request).execute()) {
                if (options.isCookie()) CookieStore.save(response);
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
        if (result.error != null) throw new IllegalStateException(result.error);
        return result.text();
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

    private ExecutorService executor() {
        ExecutorService current = executor;
        if (current == null) {
            synchronized (this) {
                if (executor == null) executor = Executors.newCachedThreadPool(runnable -> {
                    Thread thread = new Thread(runnable, "spider-net");
                    thread.setDaemon(true);
                    return thread;
                });
                current = executor;
            }
        }
        return current;
    }

    @Keep
    public Object[][] batchParts(String requests, int limit) throws IOException {
        JsonArray array = JsonParser.parseString(requests).getAsJsonArray();
        List<Future<Object[]>> futures = new ArrayList<>();
        java.util.concurrent.Semaphore gate = new java.util.concurrent.Semaphore(Math.max(1, limit));
        for (JsonElement element : array) {
            JsonObject item = element.getAsJsonObject();
            String url = item.get("url").getAsString();
            String options = item.has("options") && !item.get("options").isJsonNull() ? item.get("options").toString() : null;
            futures.add(executor().submit(() -> {
                gate.acquire();
                try {
                    NetOptions parsed = NetOptions.from(options);
                    return request(url, parsed).parts(parsed);
                } finally {
                    gate.release();
                }
            }));
        }
        Object[][] results = new Object[futures.size()][];
        for (int i = 0; i < futures.size(); i++) {
            try {
                results[i] = futures.get(i).get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            } catch (ExecutionException e) {
                results[i] = Result.failure(e.getCause()).parts(NetOptions.from(null));
            }
        }
        return results;
    }

    @Keep
    public <T, R> List<R> map(List<T> items, Mapper<T, R> mapper, int limit) throws Exception {
        java.util.concurrent.Semaphore gate = new java.util.concurrent.Semaphore(Math.max(1, limit));
        List<Future<R>> futures = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            int index = i;
            futures.add(executor().submit(() -> {
                gate.acquire();
                try {
                    return mapper.apply(items.get(index), index);
                } finally {
                    gate.release();
                }
            }));
        }
        List<R> results = new ArrayList<>(items.size());
        for (Future<R> future : futures) {
            try {
                results.add(future.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof Exception exception) throw exception;
                throw new IllegalStateException(cause);
            }
        }
        return results;
    }

    // ---- cache ----------------------------------------------------------

    private static final class CacheEntry {
        final String value;
        final long expiresAt;

        CacheEntry(String value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }

    private String cacheKey(String key) {
        return siteKey + "\n" + key;
    }

    private CacheEntry readCache(String key, boolean persist) {
        CacheEntry entry = MEMORY_CACHE.get(cacheKey(key));
        if (entry != null) return entry;
        if (!persist) return null;
        String stored = Prefers.getString(CACHE_PREFIX + Integer.toHexString(cacheKey(key).hashCode()), "");
        if (stored.isEmpty()) return null;
        try {
            JsonObject object = JsonParser.parseString(stored).getAsJsonObject();
            CacheEntry loaded = new CacheEntry(object.get("value").getAsString(), object.get("expiresAt").getAsLong());
            MEMORY_CACHE.put(cacheKey(key), loaded);
            return loaded;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void writeCache(String key, String value, long ttl, boolean persist) {
        long expiresAt = ttl > 0 ? System.currentTimeMillis() + ttl : Long.MAX_VALUE;
        MEMORY_CACHE.put(cacheKey(key), new CacheEntry(value, expiresAt));
        if (persist) {
            JsonObject object = new JsonObject();
            object.addProperty("value", value);
            object.addProperty("expiresAt", expiresAt);
            Prefers.put(CACHE_PREFIX + Integer.toHexString(cacheKey(key).hashCode()), GSON.toJson(object));
        }
    }

    @Keep
    public String cached(String key, String options, Callable<String> loader) throws Exception {
        JsonObject parsed = options == null || options.isEmpty() ? new JsonObject() : JsonParser.parseString(options).getAsJsonObject();
        long ttl = parsed.has("ttl") ? parsed.get("ttl").getAsLong() : 0;
        boolean stale = parsed.has("stale") && parsed.get("stale").getAsBoolean();
        boolean persist = parsed.has("persist") && parsed.get("persist").getAsBoolean();
        Object lock = CACHE_LOCKS.computeIfAbsent(cacheKey(key), k -> new Object());
        synchronized (lock) {
            CacheEntry entry = readCache(key, persist);
            long now = System.currentTimeMillis();
            if (entry != null && entry.expiresAt > now) return entry.value;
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
        executor().execute(() -> {
            try {
                JsonObject parsed = options == null || options.isEmpty() ? new JsonObject() : JsonParser.parseString(options).getAsJsonObject();
                long ttl = parsed.has("ttl") ? parsed.get("ttl").getAsLong() : 0;
                boolean persist = parsed.has("persist") && parsed.get("persist").getAsBoolean();
                writeCache(key, loader.call(), ttl, persist);
            } catch (Throwable ignored) {
            }
        });
    }

    @Keep
    public void clearCache(String key) {
        if (key == null) {
            MEMORY_CACHE.keySet().removeIf(k -> k.startsWith(siteKey + "\n"));
            return;
        }
        MEMORY_CACHE.remove(cacheKey(key));
        Prefers.remove(CACHE_PREFIX + Integer.toHexString(cacheKey(key).hashCode()));
    }

    // ---- download / websocket --------------------------------------------

    @Keep
    public void download(String url, String json, File file) throws IOException {
        NetOptions options = NetOptions.from(json);
        Request request = buildRequest(url, options);
        try (Response response = clientFor(options).newCall(request).execute()) {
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
        }
    }

    @Keep
    public Object[] wsParts(String url, String json) {
        // One-shot websocket: connect, collect messages until close/idle.
        NetOptions options = NetOptions.from(json);
        CompletableFuture<Result> future = new CompletableFuture<>();
        StringBuilder messages = new StringBuilder();
        NetSocket socket = connectInternal(url, options, (s, event) -> {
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
        try {
            long idle = options.getIdle() > 0 ? options.getIdle() : 5000;
            Result result = future.get(idle, TimeUnit.MILLISECONDS);
            return result.parts(options);
        } catch (TimeoutException e) {
            return new Result(200, new LinkedHashMap<>(), messages.toString().getBytes(StandardCharsets.UTF_8), null, "text/plain").parts(options);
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
        for (Map.Entry<String, String> entry : options.getHeader().entrySet()) builder.header(entry.getKey(), entry.getValue());
        if (options.isCookie()) {
            String cookie = getCookie(httpUrl);
            if (!cookie.isEmpty()) builder.header("Cookie", cookie);
        }
        OkHttpClient.Builder client = OkHttp.client().newBuilder();
        if (options.getPing() > 0) client.pingInterval(options.getPing(), TimeUnit.MILLISECONDS);
        NetSocket socket = new NetSocket(listener);
        socket.attach(client.build().newWebSocket(builder.build(), socket.webSocketListener()));
        return socket;
    }

    // ---- stream ------------------------------------------------------------

    public final class StreamResult extends InputStream {
        public final int code;
        public final Map<String, Object> headers;
        public final String contentType;
        private final Response response;
        private final InputStream stream;

        StreamResult(Response response) {
            this.response = response;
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
            try {
                stream.close();
            } finally {
                response.close();
            }
        }
    }

    public StreamResult openStream(String url, NetOptions options) throws IOException {
        Request request = buildRequest(url, options);
        Response response = clientFor(options).newCall(request).execute();
        if (options.isCookie()) CookieStore.save(response);
        return new StreamResult(response);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        ExecutorService current = executor;
        if (current != null) current.shutdownNow();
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
            store.merge(parsed.host().toLowerCase(Locale.ROOT), value, (old, next) -> old.isEmpty() ? next : old + "; " + next);
            return true;
        }
    }
}
