package com.fongmi.android.tv.ui.activity;

import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.RelativeLayout;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.ActivityHomePhoneBinding;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.web.WebHomeChrome;
import com.fongmi.android.tv.web.WebHomeChromeOptions;
import com.fongmi.android.tv.web.WebHomeViewport;
import com.google.gson.JsonObject;

final class WebHomeChromeController {

    private static final String STATE_MODE = "webHomeChromeMode";
    private static final String STATE_PREVIOUS_MODE = "webHomeChromePreviousMode";

    interface Host {

        boolean isWebHomeChromeActive();

        void onWebHomeChromeChanged(String mode);

        void onWebHomeViewportChanged(WebHomeViewport viewport);
    }

    private final HomeActivityPhone activity;
    private final ActivityHomePhoneBinding binding;
    private final Host host;
    private final int navigationBaseHeight;
    private WindowInsetsCompat insets;
    private WebHomeChromeOptions options;
    private WebHomeViewport viewport;
    private String mode;
    private String previousMode;
    private int safeBottomMax;

    WebHomeChromeController(HomeActivityPhone activity, ActivityHomePhoneBinding binding, Host host, Bundle savedInstanceState, JsonObject startupChrome) {
        this.activity = activity;
        this.binding = binding;
        this.host = host;
        this.navigationBaseHeight = binding.navigation.getLayoutParams().height;
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            this.mode = WebHomeChrome.NORMAL;
            this.previousMode = WebHomeChrome.NORMAL;
            this.options = WebHomeChromeOptions.normal();
        } else if (savedInstanceState == null && startupChrome != null) {
            this.options = WebHomeChromeOptions.from(startupChrome, WebHomeChrome.EDGE);
            this.mode = WebHomeChrome.normalize(options.mode, WebHomeChrome.EDGE);
            this.previousMode = WebHomeChrome.IMMERSIVE.equals(mode) ? WebHomeChrome.NORMAL : mode;
        } else {
            this.mode = savedInstanceState == null ? WebHomeChrome.NORMAL : WebHomeChrome.normalize(savedInstanceState.getString(STATE_MODE), WebHomeChrome.NORMAL);
            this.previousMode = savedInstanceState == null ? WebHomeChrome.NORMAL : WebHomeChrome.normalize(savedInstanceState.getString(STATE_PREVIOUS_MODE), WebHomeChrome.NORMAL);
            this.options = WebHomeChromeOptions.from(null, mode);
        }
        this.viewport = WebHomeViewport.EMPTY.withChrome(mode, isImmersive());
        init();
    }

    private void init() {
        binding.getRoot().setFitsSystemWindows(false);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, windowInsets) -> {
            insets = windowInsets;
            applyLayout();
            dispatchViewport();
            return windowInsets;
        });
        apply(options);
        ViewCompat.requestApplyInsets(binding.getRoot());
    }

    void save(Bundle outState) {
        outState.putString(STATE_MODE, mode);
        outState.putString(STATE_PREVIOUS_MODE, previousMode);
    }

    void applyDefault(Site site) {
        apply(WebHomeChromeOptions.fromSite(site));
    }

    void applyDefault(JsonObject chrome) {
        apply(WebHomeChromeOptions.from(chrome, WebHomeChrome.EDGE));
    }

    void setChrome(JsonObject payload) {
        apply(WebHomeChromeOptions.from(payload, mode));
    }

    void setLegacyToolbar(boolean visible) {
        apply(visible ? WebHomeChromeOptions.normal() : WebHomeChromeOptions.legacyImmersive());
    }

    void restore() {
        apply(WebHomeChromeOptions.from(null, previousMode));
    }

    void refreshLayout() {
        applySystemBars();
        applyCutoutMode();
        applyLayout();
        dispatchViewport();
    }

    boolean consumeBack() {
        if (!isActive() || !isImmersive()) return false;
        if (WebHomeChromeOptions.RESTORE_NONE.equals(options.restoreAffordance)) return false;
        restore();
        return true;
    }

    void onWindowFocusChanged(boolean hasFocus) {
        if (hasFocus && isActive() && isImmersive()) Util.hideSystemUI(activity);
    }

    void onConfigurationChanged() {
        safeBottomMax = 0;
        ViewCompat.requestApplyInsets(binding.getRoot());
        dispatchViewport();
    }

    void destroy() {
        if (isImmersive()) Util.showSystemUI(activity);
    }

    String getMode() {
        return mode;
    }

    WebHomeViewport getViewport() {
        return viewport;
    }

    private void apply(WebHomeChromeOptions next) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) next = WebHomeChromeOptions.normal();
        String nextMode = WebHomeChrome.normalize(next.mode, WebHomeChrome.NORMAL);
        if (WebHomeChrome.IMMERSIVE.equals(nextMode) && !WebHomeChrome.IMMERSIVE.equals(mode)) previousMode = mode;
        if (!WebHomeChrome.IMMERSIVE.equals(nextMode)) previousMode = nextMode;
        mode = nextMode;
        options = next;
        refreshLayout();
        host.onWebHomeChromeChanged(mode);
    }

    private void applySystemBars() {
        String effectiveMode = effectiveMode();
        WebHomeChromeOptions effectiveOptions = isActive() ? options : WebHomeChromeOptions.normal();
        Window window = activity.getWindow();
        window.setStatusBarColor(effectiveOptions.topScrim);
        window.setNavigationBarColor(effectiveOptions.bottomScrim);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(useDarkIcons(effectiveOptions.statusBarStyle));
        controller.setAppearanceLightNavigationBars(useDarkIcons(effectiveOptions.navigationBarStyle));
        if (WebHomeChrome.IMMERSIVE.equals(effectiveMode)) Util.hideSystemUI(activity);
        else Util.showSystemUI(activity);
    }

    private void applyCutoutMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        WindowManager.LayoutParams params = activity.getWindow().getAttributes();
        params.layoutInDisplayCutoutMode = WebHomeChrome.hidesNativeChrome(effectiveMode()) ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        activity.getWindow().setAttributes(params);
    }

    private void applyLayout() {
        boolean active = isActive();
        boolean normal = !active || WebHomeChrome.NORMAL.equals(mode);
        binding.navigation.setVisibility(normal ? View.VISIBLE : View.GONE);
        WebHomeViewport current = buildViewport();
        int top = normal ? current.getSafeTop() : 0;
        binding.container.setPadding(0, top, 0, 0);
        // 悬浮胶囊不受小白条影响：高度恒为布局的 60dp、padding 恒清零，靠
        // layout_marginBottom 悬在手势条上方。此前这里把 safeBottom（系统栏底部
        // inset）加进胶囊 padding 并撑高 layoutParams，每次 root insets 分发都
        // 重加一遍，FloatingNav.ignoreSystemBarInsets 清掉的 padding 和高度又被
        // 顶回去——首页胶囊因此比最近观看/收藏高一截、图标不居中。safeBottom
        // 仍照常进 viewport 上报给 WebHome，只是不再作用到胶囊本身。
        binding.navigation.setPadding(0, 0, 0, 0);
        ViewGroup.LayoutParams params = binding.navigation.getLayoutParams();
        int height = navigationBaseHeight;
        if (params.height != height) {
            params.height = height;
            binding.navigation.setLayoutParams(params);
        }
        // 内容容器恒全屏延伸到屏幕底边，胶囊悬浮其上（真悬浮）：此前这里给容器加
        // RelativeLayout.ABOVE 规则，内容被截断在胶囊上方，胶囊左右/底部只剩壁纸、
        // 海报画不到胶囊背后。列表靠自身 paddingBottom+clipToPadding=false 让最后一行
        // 能滚到胶囊上方；WebHome 的 safeBottom 仍经 viewport 上报，网页自己留白。
        RelativeLayout.LayoutParams container = (RelativeLayout.LayoutParams) binding.container.getLayoutParams();
        // applyLayout 每次 root inset 分发都跑（回首页窗口重新可见就会分发一次）：
        // 规则本来就没有时别 setLayoutParams，无谓 requestLayout 会让整页重排、
        // tab 切回来时画面抽一下。
        if (container.getRules()[RelativeLayout.ABOVE] != 0) {
            container.removeRule(RelativeLayout.ABOVE);
            binding.container.setLayoutParams(container);
        }
    }

    private void dispatchViewport() {
        viewport = buildViewport();
        host.onWebHomeViewportChanged(viewport);
    }

    private WebHomeViewport buildViewport() {
        String mode = effectiveMode();
        WebHomeViewport current = WebHomeViewport.from(insets, mode, safeBottomMax);
        safeBottomMax = Math.max(safeBottomMax, current.getSafeBottom());
        return WebHomeViewport.from(insets, mode, safeBottomMax);
    }

    private boolean isActive() {
        return host.isWebHomeChromeActive();
    }

    private String effectiveMode() {
        return isActive() ? mode : WebHomeChrome.NORMAL;
    }

    private boolean isImmersive() {
        return WebHomeChrome.IMMERSIVE.equals(mode);
    }

    private boolean useDarkIcons(String style) {
        if (WebHomeChromeOptions.STYLE_DARK.equals(style)) return true;
        if (WebHomeChromeOptions.STYLE_LIGHT.equals(style)) return false;
        return !ThemeController.isNight(activity);
    }
}
