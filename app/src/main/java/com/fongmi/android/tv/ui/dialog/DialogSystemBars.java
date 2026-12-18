package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.graphics.Color;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.utils.Util;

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
 */
public final class DialogSystemBars {

    private Boolean hostBarsVisible;
    private boolean hostLightStatusBars;
    private boolean hostLightNavigationBars;

    /** 打开弹窗前记录宿主系统栏是否可见。只记录第一次，后续调用不覆盖。 */
    public void capture(Activity activity) {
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
        hostLightStatusBars = controller.isAppearanceLightStatusBars();
        hostLightNavigationBars = controller.isAppearanceLightNavigationBars();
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
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
            controller.setAppearanceLightStatusBars(hostLightStatusBars);
            controller.setAppearanceLightNavigationBars(hostLightNavigationBars);
        } else {
            Util.hideSystemUI(window);
        }
    }

    /** {@link #apply} 后下一帧再补一次，防窗口刚 attach 时 insets 请求被系统吞掉。 */
    public void applyPosted(Window window) {
        apply(window);
        if (window != null) window.getDecorView().post(() -> apply(window));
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
