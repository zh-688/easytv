package com.fongmi.android.tv.setting;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.utils.ImgUtil;

/** Fixed app branding: display name fallback and home logo. */
public final class AppBranding {

    private static final int LOGO_RENDER_SIZE = 192;

    private static Drawable cachedLogo;

    private AppBranding() {
    }

    @NonNull
    public static String getName(@NonNull Context context) {
        return context.getString(R.string.app_name);
    }

    /**
     * 首页标题优先展示站点/配置自己的名字，只有两者都空时才回落到应用名。
     */
    @NonNull
    public static String getDisplayName(@NonNull Context context, @Nullable String homeName, @Nullable String configName) {
        if (homeName != null && !homeName.trim().isEmpty()) return homeName;
        if (configName != null && !configName.trim().isEmpty()) return configName;
        return getName(context);
    }

    /**
     * 首帧先落品牌图标，避免闪白；随后若线路配置带 logo 就异步覆盖上去。
     */
    public static void applyLogo(@NonNull ImageView view) {
        view.setImageDrawable(logoDrawable(view.getContext()));
        Config config = VodConfig.get().getConfig();
        String logo = config == null ? null : config.getLogo();
        if (logo != null && !logo.trim().isEmpty()) ImgUtil.logo(view, logo);
    }

    @Nullable
    public static Drawable logoDrawable(@NonNull Context context) {
        if (cachedLogo != null) return cachedLogo;
        Drawable source = ContextCompat.getDrawable(context, R.mipmap.ic_launcher);
        if (source == null) return null;
        cachedLogo = toCircle(context.getResources(), source);
        return cachedLogo;
    }

    @NonNull
    private static Drawable toCircle(@NonNull Resources resources, @NonNull Drawable source) {
        Bitmap bitmap = Bitmap.createBitmap(LOGO_RENDER_SIZE, LOGO_RENDER_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        source.setBounds(0, 0, LOGO_RENDER_SIZE, LOGO_RENDER_SIZE);
        source.draw(canvas);
        RoundedBitmapDrawable drawable = RoundedBitmapDrawableFactory.create(resources, bitmap);
        drawable.setCircular(true);
        drawable.setAntiAlias(true);
        return drawable;
    }
}
