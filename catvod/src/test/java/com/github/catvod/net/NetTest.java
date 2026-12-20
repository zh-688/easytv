package com.github.catvod.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;

/**
 * New-style host invariants: session cookie isolation, buffer/charset
 * decoding, json status handling, cache bounds, refresh single-flight,
 * bounded map and close cascading. None of these need the app
 * OkHttp stack, so they run as plain unit tests.
 */
public class NetTest {

    @Test
    public void sessionCookiesAreIsolatedAndRotateByName() {
        Net net = new Net(null, "site-a");
        Net session = net.session();
        session.setCookie("https://example.com/", "sid=one");
        session.setCookie("https://example.com/", "sid=two; theme=dark");
        assertEquals("sid=two; theme=dark", session.getCookie("https://example.com/"));
        assertEquals("", net.getCookie("https://example.com/"));
        assertEquals("", net.session().getCookie("https://example.com/"));
        net.close();
    }

    @Test
    public void saveCookiesWritesToTheGivenStoreOnly() {
        List<String> saved = new ArrayList<>();
        Net.Cookies store = new Net.Cookies() {
            @Override
            public String getCookie(String url) {
                return "";
            }

            @Override
            public boolean setCookie(String url, String value) {
                saved.add(url + " " + value);
                return true;
            }
        };
        Response response = new Response.Builder()
                .request(new Request.Builder().url("https://example.com/path").build())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .addHeader("Set-Cookie", "sid=abc; Path=/; HttpOnly")
                .addHeader("Set-Cookie", "theme=dark; Expires=Wed, 21 Oct 2099 07:28:00 GMT")
                .build();
        Net.saveCookies(store, response);
        assertEquals(List.of("https://example.com/path sid=abc", "https://example.com/path theme=dark"), saved);
    }

    @Test
    public void bufferTwoIsBase64AndTextUsesResponseCharset() {
        byte[] body = "中文".getBytes(Charset.forName("GBK"));
        Net.Result result = new Net.Result(200, new LinkedHashMap<>(), body, null, "text/html; charset=GBK");
        assertEquals("中文", result.text());
        Object[] parts = result.parts(NetOptions.from("{\"buffer\":2}"));
        assertEquals(Base64.getEncoder().encodeToString(body), parts[1]);
    }

    @Test
    public void jsonRejectsNonSuccessStatus() {
        Net.Result ok = new Net.Result(200, new LinkedHashMap<>(), new byte[0], null, "application/json");
        assertEquals(ok, Net.requireSuccess(ok));
        try {
            Net.requireSuccess(new Net.Result(404, new LinkedHashMap<>(), new byte[0], null, "application/json"));
            fail("404 must throw");
        } catch (IllegalStateException e) {
            assertEquals("HTTP 404", e.getMessage());
        }
    }

    @Test
    public void memoryCacheIsBoundedLru() throws Exception {
        Net net = new Net(null, "site-lru-" + System.nanoTime());
        for (int i = 0; i < 300; i++) {
            int index = i;
            net.cached("k" + i, "{\"ttl\":60000}", () -> "v" + index);
        }
        assertNull(net.peek("k0"));
        assertEquals("v299", net.peek("k299"));
        net.clearCache(null);
        assertNull(net.peek("k299"));
        net.close();
    }

    @Test
    public void refreshIsSingleFlightPerKey() throws Exception {
        Net net = new Net(null, "site-refresh-" + System.nanoTime());
        AtomicInteger loads = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        java.util.concurrent.Callable<String> loader = () -> {
            loads.incrementAndGet();
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            return "fresh";
        };
        net.refresh("key", "{\"ttl\":60000}", loader);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        net.refresh("key", "{\"ttl\":60000}", loader);
        release.countDown();
        long deadline = System.currentTimeMillis() + 5000;
        while (net.peek("key") == null && System.currentTimeMillis() < deadline) Thread.sleep(10);
        assertEquals("fresh", net.peek("key"));
        assertEquals(1, loads.get());
        net.close();
    }

    @Test
    public void mapIsBoundedAndInterruptCancelsWork() throws Exception {
        Net net = new Net(null, "site-map");
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        List<Integer> items = List.of(0, 1, 2, 3, 4, 5);
        List<Integer> results = net.map(items, (item, index) -> {
            int now = active.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            Thread.sleep(30);
            active.decrementAndGet();
            return item * 2;
        }, 2);
        assertEquals(List.of(0, 2, 4, 6, 8, 10), results);
        assertTrue("peak=" + peak.get(), peak.get() <= 2);

        CountDownLatch running = new CountDownLatch(1);
        AtomicInteger interrupted = new AtomicInteger();
        Thread caller = new Thread(() -> {
            try {
                net.map(items, (item, index) -> {
                    running.countDown();
                    try {
                        Thread.sleep(10000);
                    } catch (InterruptedException e) {
                        interrupted.incrementAndGet();
                        throw e;
                    }
                    return item;
                }, 2);
                fail("interrupt must propagate");
            } catch (InterruptedException expected) {
            } catch (Exception e) {
                fail("unexpected " + e);
            }
        });
        caller.start();
        assertTrue(running.await(5, TimeUnit.SECONDS));
        caller.interrupt();
        caller.join(5000);
        assertFalse(caller.isAlive());
        long deadline = System.currentTimeMillis() + 5000;
        while (interrupted.get() == 0 && System.currentTimeMillis() < deadline) Thread.sleep(10);
        assertTrue(interrupted.get() > 0);
        net.close();
    }

    @Test
    public void closeCascadesToSessionsAndRejectsNewWork() throws Exception {
        Net net = new Net(null, "site-close");
        Net session = net.session();
        net.close();
        assertTrue(net.isClosed());
        assertTrue(session.isClosed());
        try {
            session.session();
            fail("closed session must reject session()");
        } catch (IllegalStateException expected) {
        }
        AtomicInteger loads = new AtomicInteger();
        net.refresh("key", "{\"ttl\":60000}", () -> {
            loads.incrementAndGet();
            return "x";
        });
        Thread.sleep(100);
        assertEquals(0, loads.get());
        try {
            net.map(List.of(1), (item, index) -> item, 1);
            fail("closed net must reject map()");
        } catch (IllegalStateException expected) {
        }
    }

    @Test
    public void persistKeyIsSha256() {
        String key = Net.persistKey("site\nkey");
        assertTrue(key.startsWith("spider_net_cache_"));
        assertEquals("spider_net_cache_".length() + 64, key.length());
        assertFalse(key.equals(Net.persistKey("site\nother")));
    }
}
