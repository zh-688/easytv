package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.Setting;

/**
 * 分场景页面转场的统一出口：样式值见 {@link Setting} 的 PAGE_TRANSITION_*
 * （纯淡入/轻移淡入/整页滑入/无动画，缩放淡入只供设置一二级页的
 * Fragment 属性动画，这里映射到 setting_page_* 仅作兜底）。
 * 打开与关闭成对：同一场景进/返用同一档。
 *
 * <p>API 34+ 由目标页在 onCreate 阶段登记 OPEN/CLOSE
 * （{@link #applyOpen}/{@link #applyClose}）；API 34 以下由调用方在
 * startActivity/finish 后 overridePendingTransition 覆盖
 * （{@link #applyPendingOpen}/{@link #applyPendingClose}，该方法
 * API 34 起已弃用，故只在旧系统走）。无动画档资源取 0 并给 Intent 加
 * FLAG_ACTIVITY_NO_ANIMATION 瞬间切换。
 *
 * <p>纯淡入的退出侧保持完全不透明垫底（nav_fade_exit alpha 恒 1），
 * 中间帧不透出窗口底色、不闪，状态栏不翻色；其余档位沿用既有
 * activity_open/close（轻移淡入）与系统整页滑入资源。
 */
public final class PageTransition {

    private PageTransition() {
    }

    /** 以指定样式打开目标页（API 34 以下调用方侧覆盖打开转场）。 */
    public static void start(Activity activity, Intent intent, int style) {
        if (style == Setting.PAGE_TRANSITION_NONE) intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        activity.startActivity(intent);
        applyPendingOpen(activity, style);
    }

    /** 以指定样式关闭当前页：API 34+ 先登记 CLOSE 再 finish。 */
    public static void finish(Activity activity, int style) {
        applyClose(activity, style);
        activity.finish();
        applyPendingClose(activity, style);
    }

    /** 目标页登记打开转场（API 34+，onCreate/initView 阶段调用）。 */
    public static void applyOpen(Activity activity, int style) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,
                    openEnterAnim(style), openExitAnim(style));
    }

    /** 当前页登记关闭转场（API 34+，返回键退出同样走这一档）。 */
    public static void applyClose(Activity activity, int style) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,
                    closeEnterAnim(style), closeExitAnim(style));
    }

    /** API 34 以下在 startActivity 后覆盖打开转场。 */
    public static void applyPendingOpen(Activity activity, int style) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overridePendingTransition(openEnterAnim(style), openExitAnim(style));
    }

    /** API 34 以下在 finish 后覆盖关闭转场。 */
    public static void applyPendingClose(Activity activity, int style) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overridePendingTransition(closeEnterAnim(style), closeExitAnim(style));
    }

    /** 打开转场新页资源；无动画为 0。 */
    private static int openEnterAnim(int style) {
        return switch (style) {
            case Setting.PAGE_TRANSITION_SHIFT -> R.anim.activity_open_enter;
            case Setting.PAGE_TRANSITION_SLIDE -> android.R.anim.slide_in_right;
            case Setting.PAGE_TRANSITION_SCALE -> R.anim.setting_page_enter;
            case Setting.PAGE_TRANSITION_NONE -> 0;
            default -> R.anim.nav_fade_enter;
        };
    }

    /** 打开转场旧页资源，与 {@link #openEnterAnim} 成对。 */
    private static int openExitAnim(int style) {
        return switch (style) {
            case Setting.PAGE_TRANSITION_SHIFT -> R.anim.activity_open_exit;
            case Setting.PAGE_TRANSITION_SLIDE -> android.R.anim.slide_out_left;
            case Setting.PAGE_TRANSITION_SCALE -> R.anim.setting_page_exit;
            case Setting.PAGE_TRANSITION_NONE -> 0;
            default -> R.anim.nav_fade_exit;
        };
    }

    /** 关闭转场下层页资源；无动画为 0。 */
    private static int closeEnterAnim(int style) {
        return switch (style) {
            case Setting.PAGE_TRANSITION_SHIFT -> R.anim.activity_close_enter;
            case Setting.PAGE_TRANSITION_SLIDE -> android.R.anim.slide_in_left;
            case Setting.PAGE_TRANSITION_SCALE -> R.anim.setting_page_enter;
            case Setting.PAGE_TRANSITION_NONE -> 0;
            default -> R.anim.nav_fade_enter;
        };
    }

    /** 关闭转场当前页资源，与 {@link #closeEnterAnim} 成对。 */
    private static int closeExitAnim(int style) {
        return switch (style) {
            case Setting.PAGE_TRANSITION_SHIFT -> R.anim.activity_close_exit;
            case Setting.PAGE_TRANSITION_SLIDE -> android.R.anim.slide_out_right;
            case Setting.PAGE_TRANSITION_SCALE -> R.anim.setting_page_exit;
            case Setting.PAGE_TRANSITION_NONE -> 0;
            default -> R.anim.nav_fade_exit;
        };
    }
}
