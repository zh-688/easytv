package com.fongmi.android.tv.utils;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.module.AppGlideModule;
import com.fongmi.android.tv.cache.CachePolicyStore;
import com.github.catvod.net.OkHttp;

import java.io.InputStream;

@GlideModule
public class OkGlideModule extends AppGlideModule {

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        builder.setLogLevel(Log.ERROR);
        long limit = CachePolicyStore.getLimit(com.fongmi.android.tv.cache.CacheModuleId.GLIDE);
        builder.setDiskCache(new InternalCacheDiskCacheFactory(context, "image_manager_disk_cache",
                limit > 0 ? limit : 256L * 1024L * 1024L));
    }

    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide, Registry registry) {
        // 图片只留 Glide 自己的磁盘缓存：网络层走 uncachedClient（cache=null），
        // 不再进 OkHttp 50MB 接口响应缓存，避免同一张封面双份落盘、互相挤占。
        // uncachedClient 由普通 client 派生，拦截器/代理/DNS/宽松 TLS 保持一致。
        registry.replace(GlideUrl.class, InputStream.class, new OkHttpUrlLoader.Factory(OkHttp.uncachedClient()));
    }
}
