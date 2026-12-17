package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.content.Intent;
import android.view.Menu;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.following.FollowingSettings;
import com.fongmi.android.tv.lab.LabActivity;
import com.fongmi.android.tv.lab.LabConfig;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.FollowingActivity;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.ui.activity.HomeActivity;
import com.fongmi.android.tv.ui.activity.KeepActivity;
import com.fongmi.android.tv.ui.activity.LiveActivityPhone;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * 首页之外页面（最近观看/收藏）的悬浮底栏：菜单构建与首页 {@code HomeActivityPhone}
 * 完全一致（顺序、显隐勾选、最多 5 项、追更/实验室靠后补位），当前页恒显示并高亮，
 * 即使它在底栏显示设置里被取消勾选——从工具栏进来也得知道自己在哪一页。
 *
 * <p>跳转语义：影视/设置回首页对应 tab（CLEAR_TOP，本页随之出栈）；最近观看与收藏
 * 互跳时 finish 当前页，避免两页来回叠栈；直播/追更/实验室直接打开并 finish 本页，
 * 返回时回首页而不是回到已经离开的列表页。
 */
public final class FloatingNav {

    private FloatingNav() {
    }

    /**
     * 重建底栏菜单并高亮 {@code currentId}（{@code R.id.history} 或 {@code R.id.keep}）。
     * 可重复调用（如 onResume 时同步设置变更），监听器在重建期间摘掉防误触发。
     */
    public static void setup(Activity activity, BottomNavigationView navigation, int currentId) {
        if (navigation == null) return;
        Menu menu = navigation.getMenu();
        navigation.setOnItemSelectedListener(null);
        menu.clear();
        int order = 0;
        for (String key : Setting.getNavOrder()) {
            switch (key) {
                case "vod" -> menu.add(0, R.id.vod, order++, R.string.nav_vod).setIcon(R.drawable.ic_nav_vod);
                case "history" -> {
                    if (Setting.isNavHistory() || currentId == R.id.history)
                        menu.add(0, R.id.history, order++, R.string.nav_history).setIcon(R.drawable.ic_nav_history);
                }
                case "keep" -> {
                    if (Setting.isNavKeep() || currentId == R.id.keep)
                        menu.add(0, R.id.keep, order++, R.string.home_keep).setIcon(R.drawable.ic_nav_keep);
                }
                case "live" -> {
                    if (Setting.isNavLive() && LiveConfig.hasUrl())
                        menu.add(0, R.id.live, order++, R.string.nav_live).setIcon(R.drawable.ic_nav_live);
                }
                case "setting" -> menu.add(0, R.id.setting, order++, R.string.nav_setting).setIcon(R.drawable.ic_nav_setting);
            }
        }
        if (FollowingSettings.isEnabled() && menu.size() < 5)
            menu.add(0, R.id.following, order++, R.string.nav_following).setIcon(R.drawable.ic_nav_following);
        if (LabConfig.get().getNavEntry() && menu.size() < 5)
            menu.add(0, R.id.lab, order, R.string.app_lab).setIcon(R.drawable.ic_nav_lab);
        if (menu.findItem(currentId) != null) navigation.setSelectedItemId(currentId);
        navigation.setOnItemSelectedListener(item -> onSelected(activity, item.getItemId(), currentId));
    }

    private static boolean onSelected(Activity activity, int itemId, int currentId) {
        if (itemId == currentId) return true;
        if (itemId == R.id.history) {
            HistoryActivity.start(activity);
            activity.finish();
            return true;
        }
        if (itemId == R.id.keep) {
            KeepActivity.start(activity);
            activity.finish();
            return true;
        }
        if (itemId == R.id.live) {
            LiveActivityPhone.start(activity);
            activity.finish();
            return true;
        }
        if (itemId == R.id.following) {
            FollowingActivity.start(activity, null);
            activity.finish();
            return true;
        }
        if (itemId == R.id.lab) {
            LabActivity.start(activity);
            activity.finish();
            return true;
        }
        int position = itemId == R.id.setting ? 1 : 0;
        activity.startActivity(new Intent(activity, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(HomeActivity.EXTRA_NAV_POSITION, position));
        return true;
    }
}
