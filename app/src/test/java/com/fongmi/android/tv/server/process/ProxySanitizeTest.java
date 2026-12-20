package com.fongmi.android.tv.server.process;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

public class ProxySanitizeTest {

    @Test
    public void chunkedResponseStripsFramingHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/vnd.apple.mpegurl");
        headers.put("Content-Length", "1234");
        headers.put("transfer-encoding", "identity");
        headers.put("X-Custom", "keep");
        Map<String, String> sanitized = Proxy.sanitizedHeaders(headers);
        assertEquals("application/vnd.apple.mpegurl", sanitized.get("Content-Type"));
        assertEquals("keep", sanitized.get("X-Custom"));
        assertFalse(sanitized.containsKey("Content-Length"));
        assertFalse(sanitized.containsKey("transfer-encoding"));
    }

    @Test
    public void streamLabelIsHostOnly() {
        Map<String, String> params = Map.of("url", "https://cdn.example.com/live/index.m3u8?token=secret");
        assertEquals("cdn.example.com", Proxy.streamLabel(params));
        assertEquals("-", Proxy.streamLabel(Map.of("url", "not a url?token=secret")));
    }
}
