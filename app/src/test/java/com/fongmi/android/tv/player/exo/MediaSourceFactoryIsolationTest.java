package com.fongmi.android.tv.player.exo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

import okhttp3.Call;

public class MediaSourceFactoryIsolationTest {

    @Test
    public void itemFactories_keepHeadersAndUserAgentSnapshotsWithoutReplacingClient() throws Exception {
        Call.Factory client = request -> { throw new AssertionError("No network expected"); };
        Map<String, String> firstHeaders = new LinkedHashMap<>();
        firstHeaders.put("Cookie", "sid=first");
        firstHeaders.put("Referer", "https://example.test/first");
        firstHeaders.put("Authorization", "Bearer first");
        firstHeaders.put("user-agent", " First UA ");
        OkHttpDataSource.Factory first = MediaSourceFactory.createHttpDataSourceFactory(client, firstHeaders);
        OkHttpDataSource.Factory second = MediaSourceFactory.createHttpDataSourceFactory(client,
                Map.of("Cookie", "sid=second", "Referer", "https://example.test/second",
                        "Authorization", "Bearer second", "User-Agent", "Second UA"));
        firstHeaders.put("Cookie", "sid=mutated");

        assertEquals("sid=first", headers(first).get("Cookie"));
        assertEquals("https://example.test/first", headers(first).get("Referer"));
        assertEquals("Bearer first", headers(first).get("Authorization"));
        assertEquals("First UA", field(first, "userAgent"));
        assertFalse(headers(first).containsKey("user-agent"));
        assertEquals("sid=second", headers(second).get("Cookie"));
        assertEquals("Second UA", field(second, "userAgent"));
        // Do not substitute a NO_COOKIES client, drop the proxy or alter redirect handling.
        assertSame(client, field(first, "callFactory"));
        assertSame(client, field(second, "callFactory"));
        assertEquals(" First UA ", firstHeaders.get("user-agent"));
    }

    @Test
    public void absentOrBlankUserAgent_preservesUnderlyingClientDefault() throws Exception {
        Call.Factory client = request -> { throw new AssertionError("No network expected"); };
        OkHttpDataSource.Factory factory = MediaSourceFactory.createHttpDataSourceFactory(
                client, Map.of("USER-AGENT", " "));

        assertNull(field(factory, "userAgent"));
        assertEquals(Map.of(), headers(factory));
    }

    @Test
    public void cacheKey_keepsCredentialScopesDistinct() {
        String url = "https://example.test/segment.ts";
        Map<String, String> headers = new LinkedHashMap<>(Map.of("Authorization", "Bearer <redacted>"));
        String expected = MediaSourceFactory.cacheKey(headers, url);
        headers.put("Authorization", "Bearer <redacted>");

        assertEquals(expected, MediaSourceFactory.cacheKey(
                Map.of("Authorization", "Bearer <redacted>"), url));
        assertNotEquals(expected, MediaSourceFactory.cacheKey(headers, url));
        assertNotEquals(url, expected);
    }

    @Test
    public void cacheKeyWithoutHeaders_keepsLegacyCacheKeys() {
        String url = "https://example.test/video.mp4";
        assertEquals(url, MediaSourceFactory.cacheKey(Map.of(), url));
    }

    private static Map<String, String> headers(OkHttpDataSource.Factory factory) throws Exception {
        return ((HttpDataSource.RequestProperties) field(factory, "defaultRequestProperties")).getSnapshot();
    }

    private static Object field(OkHttpDataSource.Factory factory, String name) throws Exception {
        Field field = OkHttpDataSource.Factory.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(factory);
    }
}
