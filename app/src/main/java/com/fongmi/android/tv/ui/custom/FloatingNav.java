package com.fongmi.android.tv.ui.custom;

import android.app.Activity;
import android.content.Intent;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.ui.activity.HomeActivityPhone;
import com.fongmi.android.tv.ui.activity.KeepActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * 首页之外页面（最近观看/收藏）的悬浮底栏：菜单构建与首页 {@code HomeActivityPhone}
 * 完全一致（顺序、显隐勾选、最多 5 项），当前页恒显示并高亮，
 * 即使它在底栏显示设置里被取消勾选——从工具栏进来也得知道自己在哪一页。
 *
 * <p>跳转语义：影视/设置回首页对应 tab（CLEAR_TOP，本页随之出栈）；最近观看与收藏
 * 互跳时 finish 当前页，避免两页来回叠栈；直播直接打开并 finish 本页，
 * 返回时回首页而不是回到已经离开的列表页。
 *
 * <p>动画分两个场景（个性设置独立选档，进/返成对，映射见 {@link PageTransition}）：
 * 底栏胶囊互跳走「底栏切换动画」（默认纯淡入：新页 120ms 淡入、旧页保持不透明
 * 垫底，胶囊位置全程静止，不透底不闪）；搜索/站点脚本/最近观看/收藏/直播的
 * 普通入口（顶部快捷入口、三点菜单等）走「二级页动画」（默认纯淡入，原
 * 页面切换动画键/迁移保留）。目标页凭 Intent 标记区分进入方式，返回与进入
 * 同档；从普通入口进来的页再点胶囊离开，离开那一下按底栏档。
 */
public final class FloatingNav {

    /** 经本类打开的标记：目标页凭它在 onCreate 阶段登记打开转场（API 34+）。 */
    public static final String EXTRA_TAB = "floating_nav_tab";

    /** 底栏胶囊互跳标记：有它走底栏切换动画，没有走二级页动画。 */
    public static final String EXTRA_TAB_SWITCH = "floating_nav_tab_switch";

    private FloatingNav() {
    }

    /** 普通入口打开二级页（搜索/站点脚本/最近观看/收藏/直播）：二级页动画。 */
    public static void startPage(Activity activity, Intent intent) {
        intent.putExtra(EXTRA_TAB, true);
        PageTransition.start(activity, intent, Setting.getPageTransitionStyle());
    }

    /** 底栏胶囊互跳打开目标页：底栏切换动画。 */
    public static void startTab(Activity activity, Intent intent) {
        intent.putExtra(EXTRA_TAB, true);
        intent.putExtra(EXTRA_TAB_SWITCH, true);
        PageTransition.start(activity, intent, Setting.getTabTransitionStyle());
    }

    /** 胶囊互跳时 finish 当前页，关闭转场按底栏档与打开成对。 */
    public static void finishTab(Activity activity) {
        PageTransition.finish(activity, Setting.getTabTransitionStyle());
    }

    /** 本页的进入场景样式：胶囊互跳为底栏档，其余（含无标记的外部入口）为二级页档。 */
    private static int entryStyle(Activity activity) {
        return isTabSwitch(activity) ? Setting.getTabTransitionStyle() : Setting.getPageTransitionStyle();
    }

    /**
     * 二级页/直播在 initView 登记打开转场（API 34+），按进入场景选档；
     * 无标记的外部入口（桌面快捷方式经转发壳等）按二级页档。
     */
    public static void applyEntryOpenTransition(Activity activity) {
        PageTransition.applyOpen(activity, entryStyle(activity));
    }

    /** 二级页/直播登记关闭转场（API 34+）：返回键退出与进入同档成对。 */
    public static void applyEntryCloseTransition(Activity activity) {
        PageTransition.applyClose(activity, entryStyle(activity));
    }

    /** API 34 以下各二级页 finish() 后覆盖关闭转场，与进入同档成对。 */
    public static void applyEntryPendingCloseTransition(Activity activity) {
        PageTransition.applyPendingClose(activity, entryStyle(activity));
    }

    /**
     * 首页登记打开转场（API 34+）：首页是底栏 tab 根，胶囊回首页按底栏档；
     * onCreate 预登记（CLEAR_TOP 复用实例时 onNewIntent 再登记可能赶不上
     * 转场），底栏档变更后由个性设置同步刷新。冷启动是跨任务转场，
     * 系统会忽略此登记，不受影响。
     */
    public static void applyTabOpenTransition(Activity activity) {
        PageTransition.applyOpen(activity, Setting.getTabTransitionStyle());
    }

    /**
     * 胶囊回首页前预登记本页关闭转场为底栏档（API 34+）：本页被 CLEAR_TOP
     * 由系统出栈、不走 {@link #finishTab}，打开侧由首页的 OPEN 登记决定。
     */
    public static void applyTabCloseTransition(Activity activity) {
        PageTransition.applyClose(activity, Setting.getTabTransitionStyle());
    }

    /** 本页是否经本类打开（普通入口与胶囊互跳都为 true）。 */
    public static boolean isTabEntry(Activity activity) {
        return activity.getIntent() != null && activity.getIntent().getBooleanExtra(EXTRA_TAB, false);
    }

    /** 本页是否由底栏胶囊互跳打开（普通入口为 false）。 */
    public static boolean isTabSwitch(Activity activity) {
        return activity.getIntent() != null && activity.getIntent().getBooleanExtra(EXTRA_TAB_SWITCH, false);
    }

    /**
     * 重建底栏菜单并高亮 {@code currentId}（{@code R.id.history} 或 {@code R.id.keep}）。
     * 可重复调用（如 onResume 时同步设置变更），监听器在重建期间摘掉防误触发。
     */
    public static void setup(Activity activity, BottomNavigationView navigation, int currentId) {
        if (navigation == null) return;
        ignoreSystemBarInsets(navigation);
        extendContentUnderNav(navigation);
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (String key : Setting.getNavOrder()) {
            switch (key) {
                case "vod" -> ids.add(R.id.vod);
                case "history" -> { if (Setting.isNavHistory() || currentId == R.id.history) ids.add(R.id.history); }
                case "keep" -> { if (Setting.isNavKeep() || currentId == R.id.keep) ids.add(R.id.keep); }
                case "setting" -> ids.add(R.id.setting);
            }
        }
        Menu menu = navigation.getMenu();
        // 菜单没变就不重建（同 HomeActivityPhone.setNavigation）：重建会让单项与
        // 选中 indicator 全部重建再重新定位，胶囊抽动。
        boolean same = menu.size() == ids.size();
        for (int i = 0; same && i < ids.size(); i++) same = menu.getItem(i).getItemId() == ids.get(i);
        if (!same) {
            navigation.setOnItemSelectedListener(null);
            menu.clear();
            int order = 0;
            for (int id : ids) {
                if (id == R.id.vod) menu.add(0, id, order++, R.string.nav_vod).setIcon(R.drawable.ic_nav_vod);
                else if (id == R.id.history) menu.add(0, id, order++, R.string.nav_history).setIcon(R.drawable.ic_nav_history);
                else if (id == R.id.keep) menu.add(0, id, order++, R.string.home_keep).setIcon(R.drawable.ic_nav_keep);
                else if (id == R.id.setting) menu.add(0, id, order++, R.string.nav_setting).setIcon(R.drawable.ic_nav_setting);
            }
        }
        applyCapsuleMargins(navigation);
        if (menu.findItem(currentId) != null && navigation.getSelectedItemId() != currentId) {
            navigation.setOnItemSelectedListener(null);
            navigation.setSelectedItemId(currentId);
        }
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
    /** 已装过 inset 监听器的 View，避免每次 setup/onResume 重装 + 重分发 inset。 */
    private static final java.util.Set<View> INSET_WIRED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private static void extendContentUnderNav(BottomNavigationView navigation) {
        if (!(navigation.getParent() instanceof ViewGroup parent) || parent.getChildCount() < 2) return;
        View content = parent.getChildAt(0);
        if (content == navigation || INSET_WIRED.contains(content)) return;
        INSET_WIRED.add(content);
        content.setFitsSystemWindows(false);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            if (view.getPaddingTop() != top || view.getPaddingBottom() != 0)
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
     * layoutParams 高度强制回布局的 60dp——曾有别处把 safeBottom 撑进胶囊
     * 高度，只清 padding 救不回高度。装完监听器再
     * requestApplyInsets，保证已分发过的 inset 也会按新监听器重走一遍。
     */
    public static void ignoreSystemBarInsets(BottomNavigationView navigation) {
        if (navigation == null) return;
        // 选中胶囊不用 Material active indicator：纯图标（unlabeled）模式下
        // NavigationBarItemView 把 indicator 高度强制等于宽度，56dp 宽就变成
        // 56dp 高的圆、探出 60dp 外层胶囊，setItemActiveIndicatorHeight(48)
        // 也被覆盖（实测截图选中胶囊 141x142px≈56x56dp）；跨窗口回来选中项
        // 变更时 indicator 的 scale 动画还会留下残留（图2 高度只剩约 49dp、
        // 图1 整体下移）。改走 itemBackground 的固定 56x48dp 居中 layer
        // （selector_nav_item_bg），与单项 bounds/动画状态无关。四页都经这里
        // （首页/直播直接调，最近观看/收藏经 setup），先把 indicator 关掉，
        // 再清掉单项上可能残留的 scale/位移/透明度。
        if (navigation.isItemActiveIndicatorEnabled())
            navigation.setItemActiveIndicatorEnabled(false);
        if (navigation.getChildCount() > 0
                && navigation.getChildAt(0) instanceof ViewGroup menuGroup) {
            for (int i = 0; i < menuGroup.getChildCount(); i++) {
                View item = menuGroup.getChildAt(i);
                item.animate().cancel();
                if (item.getScaleX() != 1f) item.setScaleX(1f);
                if (item.getScaleY() != 1f) item.setScaleY(1f);
                if (item.getTranslationX() != 0f) item.setTranslationX(0f);
                if (item.getTranslationY() != 0f) item.setTranslationY(0f);
                if (item.getAlpha() != 1f) item.setAlpha(1f);
            }
        }
        if (navigation.getPaddingLeft() != 0 || navigation.getPaddingTop() != 0
                || navigation.getPaddingRight() != 0 || navigation.getPaddingBottom() != 0)
            navigation.setPadding(0, 0, 0, 0);
        View menuView = navigation.getChildCount() > 0 ? navigation.getChildAt(0) : null;
        if (menuView != null && (menuView.getPaddingLeft() != 0 || menuView.getPaddingTop() != 0
                || menuView.getPaddingRight() != 0 || menuView.getPaddingBottom() != 0))
            menuView.setPadding(0, 0, 0, 0);
        ViewGroup.LayoutParams params = navigation.getLayoutParams();
        int height = Math.round(60 * navigation.getResources().getDisplayMetrics().density);
        if (params != null && params.height != height) {
            params.height = height;
            navigation.setLayoutParams(params);
        }
        // 监听器只装一次、inset 只在首次重分发：setup 在每次 onResume 都会走到
        // 这里，无条件重装 + requestApplyInsets 会让整窗 inset 重走一遍、各处
        // padding/布局跟着重算，tab 切换回来时胶囊肉眼抽动。
        if (!INSET_WIRED.contains(navigation)) {
            INSET_WIRED.add(navigation);
            ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> {
                if (view.getPaddingLeft() != 0 || view.getPaddingTop() != 0
                        || view.getPaddingRight() != 0 || view.getPaddingBottom() != 0)
                    view.setPadding(0, 0, 0, 0);
                if (menuView != null && (menuView.getPaddingLeft() != 0 || menuView.getPaddingTop() != 0
                        || menuView.getPaddingRight() != 0 || menuView.getPaddingBottom() != 0))
                    menuView.setPadding(0, 0, 0, 0);
                ViewGroup.LayoutParams lp = view.getLayoutParams();
                if (lp != null && lp.height != height) {
                    lp.height = height;
                    view.setLayoutParams(lp);
                }
                return insets;
            });
            ViewCompat.requestApplyInsets(navigation);
        }
    }

    /** 已装过宽度监听的胶囊，避免每次 applyCapsuleMargins 重复装。 */
    private static final java.util.Set<View> CAPSULE_WIRED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * 胶囊左右边距按项数自适应：纯图标无标签挤压，边距比带文字时放宽，
     * 项少时留白大、胶囊约占屏宽七成半（参考图比例）；5 项时仍有足够点击宽。
     * 菜单重建后调用（首页/最近观看/收藏一致），底边距保持布局的 14dp。
     *
     * <p>大屏（平板/横屏）限宽居中：边距固定时胶囊会被拉满整屏、图标散得老远，
     * 故胶囊宽度封顶（3 项 340dp / 4 项 400dp / 5 项 440dp，约手机竖屏的
     * 胶囊宽），多出来的宽度均分到左右边距——match_parent + 对称边距在
     * RelativeLayout/FrameLayout 下都自然居中，不用改各页布局。手机竖屏
     * 屏宽减封顶为负，边距仍是原来的固定值，观感不变。旋转时页面不重建
     * （configChanges），靠宽度监听重算边距；重算以父容器宽为准，边距改完
     * 触发的二次布局算出同一边距，不再改参数，不会循环。
     */
    public static void applyCapsuleMargins(BottomNavigationView navigation) {
        if (navigation == null) return;
        if (!CAPSULE_WIRED.contains(navigation)) {
            CAPSULE_WIRED.add(navigation);
            navigation.addOnLayoutChangeListener((view, left, top, right, bottom,
                    oldLeft, oldTop, oldRight, oldBottom) -> {
                if (right - left != oldRight - oldLeft)
                    applyCapsuleMargins((BottomNavigationView) view);
            });
        }
        int count = navigation.getMenu().size();
        int marginDp = count <= 3 ? 52 : count == 4 ? 40 : 28;
        int maxWidthDp = count <= 3 ? 340 : count == 4 ? 400 : 440;
        float density = navigation.getResources().getDisplayMetrics().density;
        int availableDp = navigation.getParent() instanceof View parent && parent.getWidth() > 0
                ? Math.round(parent.getWidth() / density)
                : navigation.getResources().getConfiguration().screenWidthDp;
        marginDp = Math.max(marginDp, (availableDp - maxWidthDp) / 2);
        int margin = Math.round(marginDp * density);
        ViewGroup.LayoutParams params = navigation.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams marginParams
                && (marginParams.leftMargin != margin || marginParams.rightMargin != margin)) {
            marginParams.leftMargin = margin;
            marginParams.rightMargin = margin;
            navigation.setLayoutParams(marginParams);
        }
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
        int position = itemId == R.id.setting ? 1 : 0;
        // 直达手机实现而非转发壳 HomeActivity：壳不在栈里，CLEAR_TOP 清不掉本页、
        // 还会新建一个首页实例（整页重建正是回 tab 卡顿的一部分）；直达时 CLEAR_TOP
        // 复用栈里已有首页、只切 Fragment，本页随之出栈。底栏只在手机端出现，不涉及 TV。
        // 本页是被 CLEAR_TOP 由系统出栈、不走 finishTab，关闭转场要在这里按
        // 底栏档预登记；打开侧由首页 OPEN 登记决定（onCreate/onNewIntent 刷新）。
        applyTabCloseTransition(activity);
        startTab(activity, new Intent(activity, HomeActivityPhone.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(HomeActivityPhone.EXTRA_NAV_POSITION, position));
        return true;
    }
}
