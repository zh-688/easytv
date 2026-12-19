package com.fongmi.android.tv.ui.activity;

import android.app.PendingIntent;
import android.app.SearchManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.ActivityHomePhoneBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.event.StateEvent;
import com.fongmi.android.tv.following.FollowingPlaybackBridge;
import com.fongmi.android.tv.following.FollowingSettings;
import com.fongmi.android.tv.following.FollowingScheduler;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.lab.LabActivity;
import com.fongmi.android.tv.lab.LabConfig;
import com.fongmi.android.tv.api.source.Source;
import com.fongmi.android.tv.receiver.ShortcutReceiver;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.AutoBackupPolicy;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.custom.FragmentStateManager;
import com.fongmi.android.tv.ui.fragment.SettingEnhanceFragment;
import com.fongmi.android.tv.ui.fragment.SettingAdFragment;
import com.fongmi.android.tv.ui.fragment.SettingTmdbFragment;
import com.fongmi.android.tv.ui.fragment.SettingDanmakuFragment;
import com.fongmi.android.tv.ui.fragment.SettingFragment;
import com.fongmi.android.tv.ui.fragment.SettingPersonalFragment;
import com.fongmi.android.tv.ui.fragment.SettingPlayerFragment;
import com.fongmi.android.tv.ui.fragment.SettingSubtitleFragment;
import com.fongmi.android.tv.ui.fragment.VodFragment;
import com.fongmi.android.tv.utils.CrashRestartMode;
import com.fongmi.android.tv.utils.PreviousProcessCrashRecovery;
import com.fongmi.android.tv.ui.helper.FileChooser;
import com.fongmi.android.tv.utils.MobileWindow;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.web.WebHomeChromeStartup;
import com.fongmi.android.tv.web.WebHomeViewport;
import com.github.catvod.net.OkHttp;
import com.google.android.material.navigation.NavigationBarView;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class HomeActivityPhone extends BaseActivity implements NavigationBarView.OnItemSelectedListener, WebHomeChromeController.Host {

    public static final String EXTRA_NAV_POSITION = "nav_position";
    private static final String STATE_RETURN_VOD_FROM_ENHANCE = "returnVodFromEnhance";
    private static final String STATE_CURRENT_POSITION = "currentPosition";

    private FragmentStateManager mManager;
    private ActivityHomePhoneBinding mBinding;
    private WebHomeChromeController mChrome;
    private Config mStartupConfig;
    private boolean wideWindow;
    private int currentPosition;
    /** tab 跳回首页时抑制 Fragment 上浮动画，只留 Activity 转场一层（防抽动）。 */
    // 非底栏路径（返回键/打开设置）经 selectNavigation 借道底栏监听时，
    // 用它把 animate 透传过去；底栏直接点按恒为 false（无动画，与
    // 最近观看/收藏 tab 跳转一致）。
    private boolean pendingNavAnimate;
    private boolean returnVodFromEnhance;

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityHomePhoneBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        // 开关可能在设置里刚改过，刷新 OPEN 登记与当前值一致
        FloatingNav.applyTabOpenTransition(this);
        super.onNewIntent(intent);
        setIntent(intent);
        checkAction(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_App);
        // 首页是底栏 tab 根：打开一律无动画。预先登记是因为从最近观看/收藏
        // CLEAR_TOP 回来时复用已有实例（只走 onNewIntent），那时再登记可能赶不上转场；
        // 冷启动是跨任务转场，系统会忽略此登记，不受影响。
        FloatingNav.applyTabOpenTransition(this);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        wideWindow = MobileWindow.isWide(this);
        returnVodFromEnhance = savedInstanceState != null && savedInstanceState.getBoolean(STATE_RETURN_VOD_FROM_ENHANCE);
        currentPosition = savedInstanceState == null ? 0 : savedInstanceState.getInt(STATE_CURRENT_POSITION, 0);
        mStartupConfig = Config.vod();
        mChrome = new WebHomeChromeController(this, mBinding, this, savedInstanceState, WebHomeChromeStartup.restore(mStartupConfig));
        mBinding.getRoot().addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> checkWindowShape(right - left, bottom - top));
        FloatingNav.ignoreSystemBarInsets(mBinding.navigation);
        mBinding.navigation.setOnItemSelectedListener(this);
        setNavigation();
        PermissionUtil.requestFile(this, allGranted -> PermissionUtil.requestNotify(this));
        // 追更调度延后到首帧之后：WorkManager 初始化不抢冷启动主线程。
        // 追更关着且已清理过时 FollowingScheduler 直接跳过，连库都不开。
        mBinding.getRoot().postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            FollowingScheduler.ensurePeriodic(this);
            FollowingScheduler.enqueueDueNow(this);
            if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                com.fongmi.android.tv.service.PlaybackService.prewarm(this);
            }
        }, 2500);
        initFragment(savedInstanceState);
        if (savedInstanceState == null && getIntent().hasExtra(EXTRA_NAV_POSITION)) checkAction(getIntent());
        initConfig();
    }

    @Override
    protected void onResume() {
        super.onResume();
        setNavigation();
        updateFollowingBadge();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_RETURN_VOD_FROM_ENHANCE, returnVodFromEnhance);
        outState.putInt(STATE_CURRENT_POSITION, currentPosition);
        if (mChrome != null) mChrome.save(outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void initEvent() {
        View live = mBinding.navigation.findViewById(R.id.live);
        if (live != null) {
            live.setOnLongClickListener(this::addShortcut);
            live.setContentDescription(getString(R.string.hint_long_press_live_shortcut));
        }
    }

    private void checkAction(Intent intent) {
        // 底栏 tab 跳回只切 Fragment、不加载配置，不必等崩溃恢复门控：门控未决时
        // 它会把切页停车到异步查询回来，首页先露旧页一帧再跳到目标页，正是
        // 「最近观看/收藏跳回点播/设置抽动、反过来没有」的来源之一。同步切完，
        // 窗口可见前目标页就已就位。
        if (intent.hasExtra(EXTRA_NAV_POSITION)) {
            handleAction(intent);
            return;
        }
        PreviousProcessCrashRecovery.checkBeforeConfig(this, () -> handleAction(intent));
    }

    private void handleAction(Intent intent) {
        if (intent.hasExtra(EXTRA_NAV_POSITION)) {
            // 从最近观看/收藏 tab 跳回：tab 跳转全无动画，Fragment 也不播
            // animateIn，瞬间切换。
            change(intent.getIntExtra(EXTRA_NAV_POSITION, 0),
                    !intent.getBooleanExtra(FloatingNav.EXTRA_TAB, false));
            intent.removeExtra(EXTRA_NAV_POSITION);
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            VideoActivity.push(this, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            PermissionUtil.requestFile(this, allGranted -> checkType(intent));
        } else if (Intent.ACTION_SEARCH.equals(intent.getAction())) {
            String keyword = intent.getStringExtra(SearchManager.QUERY);
            if (!TextUtils.isEmpty(keyword)) SearchActivity.start(this, keyword);
        }
    }

    private void checkType(Intent intent) {
        if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
            loadLive("file:/" + FileChooser.getPathFromUri(intent.getData()));
        } else {
            VideoActivity.push(this, intent.getData().toString());
        }
    }

    private void initFragment(Bundle savedInstanceState) {
        mManager = new FragmentStateManager(mBinding.container, getSupportFragmentManager(), position -> switch (position) {
            case 0 -> VodFragment.newInstance();
            case 1 -> SettingFragment.newInstance();
            case 2 -> SettingPlayerFragment.newInstance();
            case 3 -> SettingEnhanceFragment.newInstance();
            case 4 -> SettingDanmakuFragment.newInstance();
            case 5 -> SettingPersonalFragment.newInstance();
            case 6 -> SettingSubtitleFragment.newInstance();
            case 7 -> SettingTmdbFragment.newInstance();
            case 8 -> SettingAdFragment.newInstance();
            default -> null;
        });
        if (savedInstanceState == null) change(0, false);
        else restorePosition(currentPosition);
    }

    private void restorePosition(int position) {
        setNavigation();
        syncNavigationSelection();
        changeFragment(position <= 0 ? 0 : position, false);
    }

    private void initConfig() {
        PreviousProcessCrashRecovery.checkBeforeConfig(this, this::loadConfig);
    }

    private void loadConfig() {
        if (CrashRestartMode.consume()) {
            checkAction(getIntent());
            StateEvent.empty();
            return;
        }
        VodConfig.get().config(mStartupConfig == null ? Config.vod() : mStartupConfig).load(getCallback());
        LiveConfig.get().init().load();
        WallConfig.get().init();
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success() {
                checkAction(getIntent());
            }

            /**
             * 还没有配置任何内容源（重置应用、重装或恢复出厂后的首次启动）。
             *
             * <p>这不是失败：没有地址可请求、没有失败原因、重试也永远不会成功。改动前
             * {@code BaseConfig} 把它当 {@code error("")} 抛出来，首页便显示「内容源加载失败 /
             * 重试」——一个不存在的故障加一个点了没用的按钮。这里改发「未配置」状态：
             * 不接管首页，由 {@code VodFragment} 收起状态浮层、保留底部导航；添加接口仍走
             * 既有的「设置 → 点播」管理面板（{@code HistoryDialog} 的「添加」）。
             */
            @Override
            public void noConfig() {
                resetVodChrome();
                checkAction(getIntent());
                StateEvent.noConfig();
            }

            @Override
            public void error(String msg) {
                resetVodChrome();
                checkAction(getIntent());
                // 失败发 ERROR（带原因），不发 EMPTY（EMPTY 现在渲染全屏空态）：消费方收到
                // ERROR 只收起浮层与转圈、回到原生首页，顶栏与切换内容源照常可用，失败由吐司提示。
                StateEvent.error(msg);
                Notify.show(msg);
            }
        };
    }

    private void loadLive(String url) {
        LiveConfig.load(Config.find(url, 1), new Callback() {
            @Override
            public void success() {
                openLive();
            }
        });
    }

    private void setNavigation() {
        // 底栏最多 5 项，动态重建：影视/设置保底，其余按设置勾选与各自开关，
        // 超出时优先保留最近观看/收藏/直播，追更/实验室靠后。
        List<Integer> ids = new ArrayList<>();
        for (String key : Setting.getNavOrder()) {
            switch (key) {
                case "vod" -> ids.add(R.id.vod);
                case "history" -> { if (Setting.isNavHistory()) ids.add(R.id.history); }
                case "keep" -> { if (Setting.isNavKeep()) ids.add(R.id.keep); }
                case "live" -> { if (Setting.isNavLive() && LiveConfig.hasUrl()) ids.add(R.id.live); }
                case "setting" -> ids.add(R.id.setting);
            }
        }
        if (FollowingSettings.isEnabled() && ids.size() < 5) ids.add(R.id.following);
        if (LabConfig.get().getNavEntry() && ids.size() < 5) ids.add(R.id.lab);
        android.view.Menu menu = mBinding.navigation.getMenu();
        // 菜单没变就不重建：onResume 每次 menu.clear()+重加会让单项视图与
        // 选中 indicator 全部重建再重新定位选中项，从最近观看/收藏跳回首页时
        // 胶囊肉眼可见地抽动一下（反方向新页只建一次，所以没事）。
        boolean same = menu.size() == ids.size();
        for (int i = 0; same && i < ids.size(); i++) same = menu.getItem(i).getItemId() == ids.get(i);
        if (!same) {
            mBinding.navigation.setOnItemSelectedListener(null);
            menu.clear();
            int order = 0;
            for (int id : ids) {
                if (id == R.id.vod) menu.add(0, id, order++, R.string.nav_vod).setIcon(R.drawable.ic_nav_vod);
                else if (id == R.id.history) menu.add(0, id, order++, R.string.nav_history).setIcon(R.drawable.ic_nav_history);
                else if (id == R.id.keep) menu.add(0, id, order++, R.string.home_keep).setIcon(R.drawable.ic_nav_keep);
                else if (id == R.id.live) menu.add(0, id, order++, R.string.nav_live).setIcon(R.drawable.ic_nav_live);
                else if (id == R.id.setting) menu.add(0, id, order++, R.string.nav_setting).setIcon(R.drawable.ic_nav_setting);
                else if (id == R.id.following) menu.add(0, id, order++, R.string.nav_following).setIcon(R.drawable.ic_nav_following);
                else if (id == R.id.lab) menu.add(0, id, order++, R.string.app_lab).setIcon(R.drawable.ic_nav_lab);
            }
            mBinding.navigation.setOnItemSelectedListener(this);
        }
        FloatingNav.applyCapsuleMargins(mBinding.navigation);
        View live = mBinding.navigation.findViewById(R.id.live);
        if (live != null) {
            live.setOnLongClickListener(this::addShortcut);
            live.setContentDescription(getString(R.string.hint_long_press_live_shortcut));
        }
        updateFollowingBadge();
        syncNavigationSelection();
    }

    private boolean openLive() {
        LiveActivityPhone.startTab(this);
        return false;
    }

    private boolean addShortcut(View view) {
        // 桌面快捷方式由启动器（外部应用）拉起，目标必须是 exported=true 的组件：
        // LiveActivityPhone 是 exported=false，指过去点了没反应/被系统拒绝。
        // 改指转发壳 LiveActivity（exported=true），由它按设备形态转发到 Phone/Tv 实现。
        ShortcutInfoCompat info = new ShortcutInfoCompat.Builder(this, getString(R.string.nav_live)).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher)).setIntent(new Intent(Intent.ACTION_VIEW, null, this, LiveActivity.class)).setShortLabel(getString(R.string.nav_live)).build();
        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0, new Intent(this, ShortcutReceiver.class).setAction(ShortcutReceiver.ACTION), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ShortcutManagerCompat.requestPinShortcut(this, info, pendingIntent.getIntentSender());
        return true;
    }

    public void change(int position) {
        change(position, true);
    }

    /** @param animate 底栏切换（点播↔设置、tab 跳回）传 false 瞬间切换，
     *                  与最近观看/收藏一致；设置子页、返回键等非底栏路径保持动画。 */
    public void change(int position, boolean animate) {
        if (position != 3) returnVodFromEnhance = false;
        setNavigationVisible(true);
        if (position < 2) selectNavigation(position, animate);
        else changeFragment(position, animate);
    }

    public void setNavigationVisible(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) mBinding.container.getLayoutParams();
        boolean above = params.getRules()[RelativeLayout.ABOVE] != 0;
        // 没变化就别 setLayoutParams/requestApplyInsets：回首页切 tab 时无谓的
        // 重新布局 + inset 重分发会让胶囊位置抽动。容器恒全屏、胶囊悬浮其上，
        // 不再 ABOVE 截断内容（见 WebHomeChromeController）。
        if (mBinding.navigation.getVisibility() == visibility && !above) return;
        params.removeRule(RelativeLayout.ABOVE);
        mBinding.navigation.setVisibility(visibility);
        mBinding.container.setLayoutParams(params);
        mBinding.getRoot().requestApplyInsets();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        switch (event.type()) {
            case VOD:
                RefreshEvent.home();
                break;
            case COMMON:
                setNavigation();
                break;
            case BOOT:
                LiveActivityPhone.start(this);
                break;
        }
    }


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        if (event.type() == ServerEvent.Type.PUSH) VideoActivity.push(this, event.text());
        if (event.type() == ServerEvent.Type.SEARCH) SearchActivity.start(this, event.text());
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        returnVodFromEnhance = false;
        setNavigationVisible(true);
        if (item.getItemId() == R.id.setting) return changeFragment(1, consumePendingNavAnimate());
        if (item.getItemId() == R.id.lab) {
            LabActivity.startTab(this);
            return false;
        }
        if (item.getItemId() == R.id.vod) return changeFragment(0, consumePendingNavAnimate());
        if (item.getItemId() == R.id.live) return openLive();
        if (item.getItemId() == R.id.history) {
            HistoryActivity.startTab(this);
            return false;
        }
        if (item.getItemId() == R.id.keep) {
            KeepActivity.startTab(this);
            return false;
        }
        if (item.getItemId() == R.id.following) {
            FollowingActivity.startTab(this);
            return false;
        }
        return false;
    }

    private void updateFollowingBadge() {
        if (mBinding == null || mBinding.navigation.getMenu().findItem(R.id.following) == null) return;
        if (!FollowingSettings.isEnabled()) {
            mBinding.navigation.removeBadge(R.id.following);
            return;
        }
        applyFollowingBadge(FollowingPlaybackBridge.cachedUnreadCount());
        FollowingPlaybackBridge.refreshUnreadCountAsync(unread -> {
            if (!isFinishing() && !isDestroyed()) applyFollowingBadge(unread);
        });
    }

    private void applyFollowingBadge(int unread) {
        if (mBinding == null || mBinding.navigation.getMenu().findItem(R.id.following) == null) return;
        if (!FollowingSettings.isEnabled()) {
            mBinding.navigation.removeBadge(R.id.following);
            return;
        }
        // 数字没变就不动 badge：onResume 与 setNavigation 各调一次，
        // 反复建/删 badge 会让底栏重排，tab 切回来时胶囊抽动。
        com.google.android.material.badge.BadgeDrawable badge = mBinding.navigation.getBadge(R.id.following);
        if (unread > 0) {
            if (badge == null || badge.getNumber() != unread)
                mBinding.navigation.getOrCreateBadge(R.id.following).setNumber(unread);
        } else if (badge != null) {
            mBinding.navigation.removeBadge(R.id.following);
        }
    }

    private void selectNavigation(int position, boolean animate) {
        int itemId = position == 0 ? R.id.vod : R.id.setting;
        if (mBinding.navigation.getSelectedItemId() == itemId) {
            changeFragment(position, animate);
        } else {
            // setSelectedItemId 会回调 onNavigationItemSelected，animate 经
            // pendingNavAnimate 透传；底栏直接点按不走这里，恒无动画。
            pendingNavAnimate = animate;
            mBinding.navigation.setSelectedItemId(itemId);
            // 回调是同步的；若某次没回调（如项不可见），别让残留漏到下一次点按。
            pendingNavAnimate = false;
        }
    }

    private boolean consumePendingNavAnimate() {
        boolean animate = pendingNavAnimate;
        pendingNavAnimate = false;
        return animate;
    }

    private void syncNavigationSelection() {
        int itemId = currentPosition == 0 ? R.id.vod : R.id.setting;
        if (mBinding.navigation.getSelectedItemId() == itemId) return;
        mBinding.navigation.setOnItemSelectedListener(null);
        mBinding.navigation.setSelectedItemId(itemId);
        mBinding.navigation.setOnItemSelectedListener(this);
    }

    private boolean changeFragment(int position) {
        return changeFragment(position, true);
    }

    private boolean changeFragment(int position, boolean animate) {
        boolean changed = mManager.change(position, animate);
        if (changed) currentPosition = position;
        refreshWebHomeChromeLayout();
        return changed;
    }

    private boolean isSettingSubPageVisible() {
        return mManager.isVisible(2) || mManager.isVisible(3) || mManager.isVisible(4) || mManager.isVisible(5) || mManager.isVisible(6) || mManager.isVisible(7) || mManager.isVisible(8);
    }

    private void refreshWebHomeChromeLayout() {
        if (mChrome != null) mChrome.refreshLayout();
    }

    private void resetVodChrome() {
        if (mChrome != null) mChrome.setLegacyToolbar(true);
    }

    public void applyWebHomeDefaultChrome(Site site) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.applyDefault(WebHomeChromeStartup.resolve(VodConfig.get().getConfig(), site));
    }

    public void setWebHomeChrome(JsonObject payload) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (isStartupChrome(payload)) WebHomeChromeStartup.remember(VodConfig.get().getConfig(), VodConfig.get().getHome(), payload);
        if (mChrome != null) mChrome.setChrome(payload);
    }

    private boolean isStartupChrome(JsonObject payload) {
        try {
            return payload != null && payload.has("startup") && payload.get("startup").getAsBoolean();
        } catch (Throwable e) {
            return false;
        }
    }

    public void restoreWebHomeChrome() {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.restore();
    }

    public void setWebHomeLegacyToolbar(boolean visible) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            if (mChrome != null) mChrome.setChrome(normalWebHomeChrome());
            return;
        }
        if (mChrome != null) mChrome.setLegacyToolbar(visible);
    }

    public void refreshWebHomeChromeState() {
        onWebHomeChromeChanged(getWebHomeChromeMode());
    }

    private JsonObject normalWebHomeChrome() {
        JsonObject object = new JsonObject();
        object.addProperty("mode", "normal");
        return object;
    }

    public void openVod() {
        resetVodChrome();
        setNavigationVisible(true);
        mBinding.navigation.setSelectedItemId(R.id.vod);
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.openVodHome();
    }

    public void openEnhanceFromVod() {
        returnVodFromEnhance = true;
        setNavigationVisible(true);
        changeFragment(3);
    }

    public String getWebHomeChromeMode() {
        return mChrome == null ? "normal" : mChrome.getMode();
    }

    public WebHomeViewport getWebHomeViewport() {
        return mChrome == null ? WebHomeViewport.EMPTY : mChrome.getViewport();
    }

    @Override
    public boolean isWebHomeChromeActive() {
        return mManager != null && mManager.isVisible(0);
    }

    @Override
    public void onWebHomeChromeChanged(String mode) {
        if (mManager == null) return;
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.applyWebHomeChrome(mode);
    }

    @Override
    public void onWebHomeViewportChanged(WebHomeViewport viewport) {
        if (mManager == null) return;
        VodFragment fragment = (VodFragment) mManager.getFragment(0);
        if (fragment != null) fragment.applyWebHomeViewport(viewport);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mChrome != null) mChrome.onConfigurationChanged();
        App.post(this::checkWindowShape, 100);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (mChrome != null) mChrome.onWindowFocusChanged(hasFocus);
    }

    private void checkWindowShape() {
        checkWindowShape(MobileWindow.getWidth(this), MobileWindow.getHeight(this));
    }

    private void checkWindowShape(int width, int height) {
        if (width <= 0 || height <= 0) return;
        boolean wide = width > height;
        if (wideWindow != wide) {
            wideWindow = wide;
            RefreshEvent.home();
        }
    }

    @Override
    protected void onBackInvoked() {
        if (mChrome != null && mChrome.consumeBack()) {
            return;
        } else if (!mBinding.navigation.getMenu().findItem(R.id.vod).isVisible()) {
            setNavigation();
        } else if (returnVodFromEnhance && mManager.isVisible(3)) {
            returnVodFromEnhance = false;
            change(0);
        } else if (isSettingSubPageVisible()) {
            change(1);
        } else if (mManager.isVisible(1)) {
            change(0);
        } else if (mManager.canBack(0)) {
            if (PlaybackService.isRunning()) Util.moveToBackground(this);
            else super.onBackInvoked();
        }
    }

    @Override
    protected void onDestroy() {
        PreviousProcessCrashRecovery.release(this);
        if (mChrome != null) mChrome.destroy();
        LiveConfig.get().clear();
        VodConfig.get().clear("mobile-home-destroy");
        if (AutoBackupPolicy.shouldRun(
                Setting.isAutoBackup(),
                Setting.hasFileAccess(),
                isFinishing(),
                isChangingConfigurations())) {
            AppDatabase.autoBackup();
        }
        OkHttp.get().clear();
        Source.get().exit();
        Server.get().stop();
        super.onDestroy();
    }
}
