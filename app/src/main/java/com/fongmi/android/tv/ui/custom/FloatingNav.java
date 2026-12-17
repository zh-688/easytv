package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.following.FollowingSettings;
import com.fongmi.android.tv.lab.LabActivity;
import com.fongmi.android.tv.lab.LabConfig;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.FollowingActivity;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.ui.activity.HomeActivityPhone;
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
 *
 * <p>tab 式跳转（首页↔最近观看/收藏、两页互跳、回影视/设置）对齐点播/设置
 * Fragment 切换体感：新页 220ms 淡入 + 轻微上浮、旧页保持不透明垫底
 * （{@code nav_fade_enter/exit}，无横向滑动、不透底不闪），不用全局滑入转场。普通入口
 * （工具栏、空态按钮等）不带 {@link #EXTRA_TAB}，保持原转场。
 */
public final class FloatingNav {

    /** tab 式跳转标记：目标页凭它在 onCreate 阶段登记短淡入淡出（API 34+）。 */
    public static final String EXTRA_TAB = "floating_nav_tab";

    private FloatingNav() {
    }

    /**
     * 以 tab 式短淡入淡出打开目标页。API 34+ 的转场由目标页自己登记
     * （见 {@link #applyTabOpenTransition}），这里只带标记；API 34 以下没有
     * overrideActivityTransition，退回调用方在 startActivity 后
     * overridePendingTransition（该方法 API 34 起已弃用，故只在旧系统走）。
     */
    public static void startTab(Activity activity, Intent intent) {
        intent.putExtra(EXTRA_TAB, true);
        activity.startActivity(intent);
        applyPendingTabTransition(activity);
    }

    /** tab 互跳时 finish 当前页；finish 后再登记一次待定转场，覆盖 finish 的关闭动画。 */
    public static void finishTab(Activity activity) {
        activity.finish();
        applyPendingTabTransition(activity);
    }

    private static void applyPendingTabTransition(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overridePendingTransition(R.anim.nav_fade_enter, R.anim.nav_fade_exit);
    }

    /**
     * 目标页在 onCreate 阶段调用（initView 亦在 onCreate 调用栈内）：API 34+ 登记
     * 打开转场为短淡入淡出。只登记 OPEN，返回（CLOSE）仍走全局关闭转场；
     * 普通入口不带 {@link #EXTRA_TAB} 时不调用，保持原转场。
     */
    public static void applyTabOpenTransition(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.nav_fade_enter, R.anim.nav_fade_exit);
    }

    /** 本页是否由底栏 tab 跳转打开（普通入口为 false）。 */
    public static boolean isTabEntry(Activity activity) {
        return activity.getIntent() != null && activity.getIntent().getBooleanExtra(EXTRA_TAB, false);
    }

    /**
     * 重建底栏菜单并高亮 {@code currentId}（{@code R.id.history} 或 {@code R.id.keep}）。
     * 可重复调用（如 onResume 时同步设置变更），监听器在重建期间摘掉防误触发。
     */
    public static void setup(Activity activity, BottomNavigationView navigation, int currentId) {
        if (navigation == null) return;
        ignoreSystemBarInsets(navigation);
        extendContentUnderNav(navigation);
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
        applyCapsuleMargins(navigation);
        if (menu.findItem(currentId) != null) navigation.setSelectedItemId(currentId);
        navigation.setOnItemSelectedListener(item -> onSelected(activity, item.getItemId(), currentId));
    }


    /**
     * 最近观看/收藏：内容全屏延伸到屏幕底边、胶囊悬浮其上（真悬浮，海报能透到
     * 胶囊两侧/底部/背后）。内层布局原本 fitsSystemWindows=true，底部手势条 inset
     * 会变成它的 paddingBottom，内容在胶囊下方被截断一截、只剩壁纸。这里改成只吃
     * 顶部状态栏 inset（工具栏不被状态栏压），底部不留白；列表靠自身
     * paddingBottom+clipToPadding=false 让最后一行能滚到胶囊上方。inset 原样返回
     * 不消费，胶囊自己的监听器照常收到。可重复调用（幂等）。
     */
    private static void extendContentUnderNav(BottomNavigationView navigation) {
        if (!(navigation.getParent() instanceof ViewGroup parent) || parent.getChildCount() < 2) return;
        View content = parent.getChildAt(0);
        if (content == navigation) return;
        content.setFitsSystemWindows(false);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            view.setPadding(view.getPaddingLeft(), top, view.getPaddingRight(), 0);
            return insets;
        });
        ViewCompat.requestApplyInsets(content);
    }

    /**
     * 悬浮胶囊不受系统栏（手势条）inset 影响：四页一致 60dp、纯图标垂直居中（不显示文字）。
     *
     * <p>Material 的 {@code BottomNavigationView} 构造时自带一个 inset 监听器，会把
     * navigationBar 的底部 inset 加成自己的 paddingBottom（左右同理）。胶囊本来就靠
     * layout_marginBottom=12dp 悬在手势条上方，再吃一遍 inset 就会被撑高、图标被顶到
     * 上方不居中。收藏/最近观看页没中招，是因为内层 fitsSystemWindows 布局先把 inset
     * 消费掉了；首页/直播没有这层，inset 直达胶囊，于是四页高度不一致。
     *
     * <p>这里用自己的监听器顶掉 Material 那个（同一 View 上后装的覆盖先装的），padding
     * 恒清零；inset 原样返回不消费，不影响其他 View。fitsSystemWindows=false 挡不住
     * Material 自带监听器，所以必须在代码里覆盖。可重复调用（幂等）。
     *
     * <p>另外两道保险：内部 menuView 的 padding 一并清零（图标居中不被内部留白顶偏），
     * layoutParams 高度强制回布局的 60dp——首页曾有别处（WebHomeChromeController）把
     * safeBottom 撑进胶囊高度，只清 padding 救不回高度。装完监听器再
     * requestApplyInsets，保证已分发过的 inset 也会按新监听器重走一遍。
     */
    public static void ignoreSystemBarInsets(BottomNavigationView navigation) {
        if (navigation == null) return;
        navigation.setPadding(0, 0, 0, 0);
        View menuView = navigation.getChildCount() > 0 ? navigation.getChildAt(0) : null;
        if (menuView != null) menuView.setPadding(0, 0, 0, 0);
        ViewGroup.LayoutParams params = navigation.getLayoutParams();
        int height = Math.round(60 * navigation.getResources().getDisplayMetrics().density);
        if (params != null && params.height != height) {
            params.height = height;
            navigation.setLayoutParams(params);
        }
        ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> {
            view.setPadding(0, 0, 0, 0);
            if (menuView != null) menuView.setPadding(0, 0, 0, 0);
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp != null && lp.height != height) {
                lp.height = height;
                view.setLayoutParams(lp);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(navigation);
    }

    /**
     * 胶囊左右边距按项数自适应：纯图标无标签挤压，边距比带文字时放宽，
     * 项少时留白大、胶囊约占屏宽七成半（参考图比例）；5 项时仍有足够点击宽。
     * 菜单重建后调用（首页/直播/最近观看/收藏四页一致），底边距保持布局的 14dp。
     */
    public static void applyCapsuleMargins(BottomNavigationView navigation) {
        if (navigation == null) return;
        int count = navigation.getMenu().size();
        int marginDp = count <= 3 ? 52 : count == 4 ? 40 : 28;
        int margin = Math.round(marginDp * navigation.getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams params = navigation.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams marginParams
                && (marginParams.leftMargin != margin || marginParams.rightMargin != margin)) {
            marginParams.leftMargin = margin;
            marginParams.rightMargin = margin;
            navigation.setLayoutParams(marginParams);
        }
        normalizeItemHeight(navigation);
    }

    /**
     * 把每个单项的高度钉回胶囊的 60dp。Material 单项实测约 92dp 高、居中
     * 溢出 60dp 胶囊（真机截图量得：椭圆高约 83dp+上下内缩），itemBackground
     * 的 bounds 随单项走，选中椭圆于是上下探出胶囊、弧线与外层胶囊交叉，
     * 靠加大内缩救不回来。钉住单项高度后椭圆四边内缩 5dp 即高 50dp、
     * 圆角 25dp 标准胶囊形，与外层 30dp 圆角同心。菜单重建后经
     * {@link #applyCapsuleMargins} 调用；post 一次兜住单项尚未建好的时机。
     */
    private static void normalizeItemHeight(BottomNavigationView navigation) {
        navigation.setClipChildren(true);
        Runnable apply = () -> {
            if (!(navigation.getChildAt(0) instanceof ViewGroup menuView)) return;
            menuView.setClipChildren(true);
            int height = Math.round(60 * navigation.getResources().getDisplayMetrics().density);
            for (int i = 0; i < menuView.getChildCount(); i++) {
                View item = menuView.getChildAt(i);
                ViewGroup.LayoutParams lp = item.getLayoutParams();
                if (lp != null && lp.height != height) {
                    lp.height = height;
                    item.setLayoutParams(lp);
                }
            }
        };
        apply.run();
        navigation.post(apply);
    }

    private static boolean onSelected(Activity activity, int itemId, int currentId) {
        if (itemId == currentId) return true;
        if (itemId == R.id.history) {
            HistoryActivity.startTab(activity);
            finishTab(activity);
            return true;
        }
        if (itemId == R.id.keep) {
            KeepActivity.startTab(activity);
            finishTab(activity);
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
        // 直达手机实现而非转发壳 HomeActivity：壳不在栈里，CLEAR_TOP 清不掉本页、
        // 还会新建一个首页实例（整页重建正是回 tab 卡顿的一部分）；直达时 CLEAR_TOP
        // 复用栈里已有首页、只切 Fragment，本页随之出栈。底栏只在手机端出现，不涉及 TV。
        startTab(activity, new Intent(activity, HomeActivityPhone.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(HomeActivityPhone.EXTRA_NAV_POSITION, position));
        return true;
    }
}
