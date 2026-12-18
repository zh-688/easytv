package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.utils.Util;

import java.lang.ref.WeakReference;

/**
 * 播放器弹窗的系统栏快照/恢复。
 *
 * <p>弹窗窗口一上屏，宿主窗口的 insets 就会报系统栏不可见（系统栏跟随最上层
 * 窗口），所以打开后、关闭时再问「宿主是否全屏」必然误判：竖屏详情也会被当成
 * 全屏，关闭时把宿主状态栏永久隐藏（黑条）。正确做法是打开前先记录宿主系统栏
 * 状态，弹窗期间按记录显示/隐藏，关闭后精确恢复到打开前。
 *
 * <p>判定只看状态栏本身，不看 {@code systemBars()} 合集：竖屏详情可能只隐藏
 * 导航栏（手势条），合集判定会把这种状态误判成全屏，连状态栏一起藏掉。
 *
 * <p>弹窗窗口自己的状态栏底色默认是黑的，宿主浅色模式的深色图标压上去就
 * 看不见了，表现为「状态栏消失」。所以显示时把弹窗窗口的系统栏底色设为
 * 透明，并把图标明暗照抄宿主打开前的样子，宿主壁纸透出来、图标照常可见。
 *
 * <p>恢复时宿主窗口自己的 {@code FLAG_FULLSCREEN} 优先：弹窗隐藏系统栏只作用于
 * 弹窗窗口，不会给宿主加这个标志；它只在宿主真进全屏（横屏播放/直播/短剧，
 * 含弹窗开着时旋转进入）时存在，此时保持隐藏；标志不在就恢复显示。
 *
 * <p>图标明暗必须双来源读、双通道写：宿主的黑图标是 BaseActivity 用
 * androidx EdgeToEdge 的 SystemBarStyle.light 设的，落点是 decorView 的
 * {@code SYSTEM_UI_FLAG_LIGHT_STATUS_BAR} 旧标志；而
 * {@code WindowInsetsControllerCompat.isAppearanceLightStatusBars()} 在
 * API30+ 读的是 WindowInsetsController 的 appearance，两边并不互通——
 * 只读 controller 会把浅色宿主误判成白图标，再明确把弹窗设白，中央接入
 * 了也照样翻色（真机已验证）。所以 capture 两个来源取或，apply 也同时
 * 写 controller appearance 与旧标志，并补齐 draws-system-bar-backgrounds
 * 等窗口标志，否则部分机型对没声明画系统栏底色的弹窗窗口直接忽略
 * appearance 设置。
 *
 * <p>证据链（荣耀真机三轮未生效后换路子）：中央接入、双来源读/双通道写、
 * 主题兜底 + 压暗 0.58→0.20，压暗确实变轻（新包已装上）但图标仍白——
 * 说明只写弹窗窗口的 appearance 系统不认或被盖。弹窗是宿主的 panel
 * 子窗口，系统栏外观可能跟随宿主窗口而非弹窗窗口；且宿主 EdgeToEdge 的
 * insets 监听在弹窗打开、宿主 insets 变化时可能把宿主 appearance 改掉。
 * 所以 apply 时把同一套明暗也重申到宿主窗口；居中弹窗再加
 * FLAG_LAYOUT_IN_SCREEN 让窗口 frame 包含状态栏区域，appearance 才
 * 可能被采纳（开关由 LightDialog 路径开启，底部/侧栏/player 面板不加，
 * 免得贴底面板的顶部 inset/高度被带偏）。压暗另在 LightDialog 降到 0，
 * 顶部背景与宿主完全一致，系统按后方亮度自动反色也没有理由翻白。
 */
public final class DialogSystemBars {

    private Boolean hostBarsVisible;
    private boolean hostLightStatusBars;
    private boolean hostLightNavigationBars;
    // 宿主弱引用：apply 时把明暗重申到宿主窗口（见类注释证据链）。
    private WeakReference<Activity> hostRef;
    // 居中弹窗才开：窗口 frame 包含状态栏区域。底部/侧栏/player 面板
    // 自有实例默认关，避免贴底面板的顶部 inset/高度计算被带偏。
    private boolean layoutInScreen;

    /** 居中弹窗路径开启（LightDialog.applySystemBars），其余面板不调。 */
    public void setLayoutInScreen(boolean layoutInScreen) {
        this.layoutInScreen = layoutInScreen;
    }

    /** 打开弹窗前记录宿主系统栏是否可见。只记录第一次，后续调用不覆盖。 */
    public void capture(Activity activity) {
        if (activity != null) hostRef = new WeakReference<>(activity);
        if (hostBarsVisible != null || activity == null || activity.getWindow() == null) return;
        if (DeviceModePolicy.current().isTv()) {
            hostBarsVisible = false;
            return;
        }
        Window host = activity.getWindow();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(host.getDecorView());
        boolean fullscreenFlag = (host.getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0;
        // 嵌套弹窗时宿主 insets 报状态栏不可见（系统栏跟随上层弹窗窗口），但宿主
        // 并未全屏：全仓隐藏系统栏都走 Util.hideSystemUI 并带 FLAG_FULLSCREEN，
        // 标志不在就说明宿主本是可见的，不能误判成全屏把新弹窗的系统栏藏掉。
        hostBarsVisible = insets != null
                ? insets.isVisible(WindowInsetsCompat.Type.statusBars()) || !fullscreenFlag
                : !fullscreenFlag;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(host, host.getDecorView());
        // 双来源取或（见类注释）：EdgeToEdge 写的旧标志与 controller 的
        // appearance 读数可能不一致，任一说黑图标就按黑图标。宿主真白图标
        // （深色模式/视频页）两边都为假，仍判白；全屏隐藏路径不走这里。
        int hostVisibility = host.getDecorView().getSystemUiVisibility();
        hostLightStatusBars = controller.isAppearanceLightStatusBars()
                || (hostVisibility & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0;
        hostLightNavigationBars = controller.isAppearanceLightNavigationBars()
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && (hostVisibility & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0);
        // 主题模式兜底：宿主黑图标还可能只来自 Material3 DayNight 浅色主题的
        // windowLightStatusBar 属性，PhoneWindow 建窗时应用，既不落在 decor
        // 旧标志上、controller appearance 读数在部分机型（荣耀/Android 17
        // 真机）也不反映，双来源都读不到就会把浅色宿主误判白图标、弹窗翻白
        // （前两批中央接入+双通道都没生效就是栽在这里）。浅色模式下普通宿主
        // 本来就是黑图标（BaseActivity.enableEdgeToEdge 同一判定），直接兜底
        // 为黑；深色兜底为假不影响原判定。
        // 例外：明确覆盖成白图标的宿主不能兜底——直播内嵌模式与 TMDB 内嵌
        // 播放时宿主是白图标，它们都显式写了 controller appearance，上面
        // 双来源读数可信，按类名排除即可（避免 import 循环）。全屏隐藏
        // 路径在 apply 里单独走，不受兜底影响。
        if (isLightTheme() && !hasWhiteIconOverride(activity)) {
            hostLightStatusBars = true;
            hostLightNavigationBars = true;
        }
    }

    /** 与 BaseActivity.enableEdgeToEdge 同一判定：0 浅色 / 1 深色 / 其余跟随系统。 */
    private static boolean isLightTheme() {
        int themeMode = Setting.getThemeMode();
        boolean night = themeMode == 1 || (themeMode != 0
                && (Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES);
        return !night;
    }

    /** 宿主自己明确把图标覆盖成白色（直播内嵌 / TMDB 内嵌播放），主题兜底不适用。 */
    private static boolean hasWhiteIconOverride(Activity activity) {
        String name = activity.getClass().getSimpleName();
        return "LiveActivityPhone".equals(name) || "TmdbDetailActivity".equals(name);
    }

    /** 宿主打开弹窗前是否全屏（系统栏隐藏）。未记录时先补记。 */
    public boolean hostFullscreen(Activity activity) {
        capture(activity);
        return hostBarsVisible != null && !hostBarsVisible;
    }

    /** 按打开前记录设置弹窗窗口的系统栏：宿主可见就显示，宿主全屏才隐藏。 */
    public void apply(Window window) {
        if (window == null) return;
        if (hostBarsVisible == null || hostBarsVisible) {
            Util.showSystemUI(window);
            // 弹窗主题可能带 translucent 系统栏标志且没声明画系统栏底色，
            // 这种窗口上 statusBarColor 与图标 appearance 会被系统忽略；
            // 与宿主 BaseActivity 对齐：补 draws 标志、清 translucent、
            // 底色透明、关自动对比底（防系统给透明栏垫一层底色）。
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                    | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setStatusBarContrastEnforced(false);
                window.setNavigationBarContrastEnforced(false);
            }
            // 居中弹窗窗口 frame 包含状态栏区域，appearance 才可能被系统
            // 采纳（见类注释）；位置可能上移约半个状态栏高，可接受。
            // 不加 FLAG_LAYOUT_NO_LIMITS，免得窗口探出屏幕边界。
            if (layoutInScreen) window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            writeAppearance(window);
            reaffirmHostAppearance();
        } else {
            // 全屏分支只藏弹窗自己的系统栏，不动宿主可见性、也不重申
            // 明暗（宿主栏隐藏中，瞬时滑出时应保持全屏的白图标）。
            Util.hideSystemUI(window);
        }
    }

    /** 双通道写明暗（见类注释）：controller appearance 与旧标志一起按记录增删。 */
    private void writeAppearance(Window window) {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(hostLightStatusBars);
        controller.setAppearanceLightNavigationBars(hostLightNavigationBars);
        View decor = window.getDecorView();
        int visibility = decor.getSystemUiVisibility();
        visibility = hostLightStatusBars
                ? visibility | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                : visibility & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            visibility = hostLightNavigationBars
                    ? visibility | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                    : visibility & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(visibility);
    }

    /**
     * 把同一套明暗重申到宿主窗口：弹窗是 panel 子窗口，系统栏外观可能
     * 跟随宿主；宿主 EdgeToEdge 的 insets 监听也可能在弹窗打开时改掉
     * 宿主 appearance。只重申明暗标志，不对宿主 show/hide 系统栏、
     * 不动宿主底色与窗口标志；宿主已 finishing/destroyed 时跳过。
     */
    private void reaffirmHostAppearance() {
        Activity host = hostRef == null ? null : hostRef.get();
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        if (host.getWindow() == null) return;
        writeAppearance(host.getWindow());
    }

    /**
     * {@link #apply} 后下一帧再补一次，防窗口刚 attach 时 insets 请求被系统吞掉；
     * 窗口尚未 attach 时再挂一次性 attach 监听，attach 后补写（主题/Material
     * 在 show 时可能重置窗口标志，show 前写的不算数）。不用 Dialog 的
     * OnShowListener——Material 自己占着它做背景 inset，覆盖会破坏弹窗底板。
     * apply 幂等，重复调用（builder.create 与 applyWindowAnimation 各一次）
     * 只是多挂一个自注销监听，无副作用。
     */
    public void applyPosted(Window window) {
        if (window == null) return;
        apply(window);
        View decor = window.getDecorView();
        decor.post(() -> apply(window));
        if (!decor.isAttachedToWindow()) {
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    view.removeOnAttachStateChangeListener(this);
                    apply(window);
                    view.post(() -> apply(window));
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                }
            });
        }
    }

    /** 关闭后把宿主系统栏恢复到打开前状态；宿主期间真进全屏则保持隐藏。 */
    public void restore(Activity activity) {
        if (activity == null || activity.getWindow() == null) return;
        boolean hostFullscreen = (activity.getWindow().getAttributes().flags
                & WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0;
        if (DeviceModePolicy.current().isTv() || hostFullscreen) Util.hideSystemUI(activity);
        else Util.showSystemUI(activity);
    }
}
