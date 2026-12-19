package com.github.catvod.net;

import androidx.annotation.NonNull;

import com.github.catvod.bean.Doh;
import com.github.catvod.utils.Util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.dnsoverhttps.DnsOverHttps;

public class OkDns implements Dns {

    private final ConcurrentHashMap<String, String> map;
    // DoH 传输 client 无磁盘缓存，DnsOverHttps 每次 lookup 都发 HTTPS 查询；
    // 分片 CDN host 每次起播都是新 host 时，这次查询串行挡在首分片 TTFB 前。
    // 本地缓存 5 分钟，重复 host 直接命中。
    private final ConcurrentHashMap<String, CachedLookup> lookupCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> lookupLocks = new ConcurrentHashMap<>();
    private volatile Supplier<Doh> supplier;
    private volatile DnsOverHttps doh;

    private record CachedLookup(List<InetAddress> addresses, long atMs) {
    }

    public OkDns() {
        this.map = new ConcurrentHashMap<>();
    }

    public synchronized void setDoh(Doh item) {
        HttpUrl url = HttpUrl.parse(item.getUrl());
        this.doh = url == null ? null : new DnsOverHttps.Builder().client(new OkHttpClient()).url(url).bootstrapDnsHosts(item.getHosts()).build();
        this.supplier = null;
    }

    public synchronized void setDoh(Supplier<Doh> supplier) {
        this.supplier = supplier;
    }

    public void clear() {
        map.clear();
        lookupCache.clear();
    }

    public void addAll(List<String> hosts) {
        map.putAll(hosts.stream().filter(Objects::nonNull).map(host -> host.split("=", 2)).filter(splits -> splits.length == 2).collect(Collectors.toMap(s -> s[0].trim(), s -> s[1].trim(), (oldHost, newHost) -> newHost)));
    }

    private String get(String hostname) {
        String target = map.get(hostname);
        if (target != null) return target;
        for (Map.Entry<String, String> entry : map.entrySet()) if (Util.containOrMatch(hostname, entry.getKey())) return entry.getValue();
        return hostname;
    }

    @NonNull
    @Override
    public List<InetAddress> lookup(@NonNull String hostname) throws UnknownHostException {
        Supplier<Doh> supplier = this.supplier;
        if (supplier != null) initDoh(supplier);
        String target = get(hostname);
        long now = System.currentTimeMillis();
        CachedLookup cached = lookupCache.get(target);
        if (cached != null && now - cached.atMs() <= 300_000) return cached.addresses();
        // single-flight：HEAD 预热/清单/分片对同一新 host 并发 lookup 时只发一次
        // 解析（DoH 时每次都是 HTTPS 查询），其余等缓存，避免重复查询串行挡 TTFB。
        synchronized (lookupLocks.computeIfAbsent(target, k -> new Object())) {
            CachedLookup again = lookupCache.get(target);
            if (again != null && System.currentTimeMillis() - again.atMs() <= 300_000) {
                return again.addresses();
            }
            List<InetAddress> addresses = ipv4First((doh != null ? doh : Dns.SYSTEM).lookup(target));
            if (!addresses.isEmpty()) {
                lookupCache.put(target, new CachedLookup(addresses, System.currentTimeMillis()));
            }
            return addresses;
        }
    }

    /**
     * IPv4 地址排前：DoH 返回的 AAAA 在部分网络 v6 路由黑洞时，OkHttp 先试 v6
     * 要等 SYN 重传（恒定数秒）才回落 v4，表现为首分片 TTFB 恒定多等约 3.5 秒；
     * 系统 DNS 在 Android 上通常已偏好 v4，DoH 结果没有这个偏好。v6-only
     * host 不受影响（无 v4 时顺序不变）。
     */
    static List<InetAddress> ipv4First(List<InetAddress> addresses) {
        if (addresses == null || addresses.size() < 2) return addresses;
        boolean hasV4 = false;
        boolean hasV6 = false;
        for (InetAddress address : addresses) {
            if (address instanceof Inet4Address) hasV4 = true;
            else hasV6 = true;
        }
        if (!hasV4 || !hasV6) return addresses;
        List<InetAddress> sorted = new ArrayList<>(addresses.size());
        for (InetAddress address : addresses) if (address instanceof Inet4Address) sorted.add(address);
        for (InetAddress address : addresses) if (!(address instanceof Inet4Address)) sorted.add(address);
        return sorted;
    }

    private synchronized void initDoh(Supplier<Doh> supplier) {
        if (supplier != this.supplier) return;
        setDoh(supplier.get());
    }
}
