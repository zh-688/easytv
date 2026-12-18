package com.fongmi.android.tv.lab;

import android.graphics.Color;
import android.os.Build;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;

import com.fongmi.android.tv.device.DeviceModePolicy;

/**
 * 实验室四个 Activity 不走 {@code BaseActivity}，因此拿不到它在 onCreate 里做的
 * edge-to-edge：状态栏停留在 Theme.App.Lab 写死的 #111318，壁纸从状态栏下方才开始，
 * 顶部出现一条与页面脱节的黑带（真机反馈「顶部颜色不对」）。
 *
 * <p>这里补上 edge-to-edge：触屏形态透明系统栏，内容靠各布局的
 * fitsSystemWindows 让出状态栏高度，壁纸/页面背景铺到栏下。
 * 实验室是固定深色身份（Theme.App.Lab 深底白字、标题白字），不随系统
 * 深浅模式走，所以图标恒为白色——用 SystemBarStyle.dark（深色背景配
 * 浅色图标）。此前误用 SystemBarStyle.light（浅色背景配黑图标），浅色
 * 模式下从设置进来状态栏图标变黑压在紫色壁纸上，看着像反色
 * （Aurora 2026-12-18 真机反馈）。电视形态不启用（沉浸全屏由别处处理）。
 */
final class LabEdgeToEdge {

    private LabEdgeToEdge() {
    }

    static void enable(ComponentActivity activity) {
        if (DeviceModePolicy.current().isTv()) return;
        EdgeToEdge.enable(activity, SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.getWindow().setStatusBarContrastEnforced(false);
            activity.getWindow().setNavigationBarContrastEnforced(false);
        }
    }
}
