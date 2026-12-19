package com.fongmi.android.tv.ui.fragment;

import com.fongmi.android.tv.ui.fragment.phone.FolderFragmentPhone;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.core.view.MenuItemCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.viewbinding.ViewBinding;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.databinding.FragmentVodBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.StateEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.impl.ConfigListener;
import com.fongmi.android.tv.impl.FilterListener;
import com.fongmi.android.tv.impl.SiteListener;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.AppBranding;
import com.fongmi.android.tv.ui.activity.HomeActivityPhone;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.ui.activity.KeepActivity;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.activity.PushActivity;
import com.fongmi.android.tv.ui.activity.SearchActivity;
import com.fongmi.android.tv.ui.adapter.phone.TypeAdapterPhone;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.ToolbarPillMenu;
import com.fongmi.android.tv.ui.dialog.CustomCspDialog;
import com.fongmi.android.tv.ui.dialog.FilterDialog;
import com.fongmi.android.tv.ui.dialog.phone.HistoryDialog;
import com.fongmi.android.tv.ui.dialog.LinkDialog;
import com.fongmi.android.tv.ui.dialog.phone.SiteDialogPhone;
import com.fongmi.android.tv.ui.dialog.TypeDialog;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.web.HomeWebController;
import com.fongmi.android.tv.web.WebHomeChrome;
import com.fongmi.android.tv.web.WebHomeChromeStartup;
import com.fongmi.android.tv.web.WebHomeViewport;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;


public class VodFragment extends BaseFragment implements ConfigListener<Config>, SiteListener<Site>, FilterListener<Value>, TypeAdapterPhone.OnClickListener, HomeWebController.Listener, FolderFragmentPhone.ExtendHost {


    private FragmentVodBinding mBinding;
    private SiteViewModel mViewModel;
    private HomeWebController mWeb;
    private TypeAdapterPhone mAdapter;
    private Result mResult;
    private String mChromeMode = WebHomeChrome.NORMAL;
    private int mHomeWebTopMargin;
    // 分类展开猫图标防闪：换站/刷新加载中保持图标上一状态，不先隐藏再重现；
    // 数据回来（setAdapter）或进空/错误态时才清掉，重新按新分类判定。
    private boolean mTypeMoreLoading;
    // 未布局量不到宽度/滚动范围时的重测次数上限，防 post 无限循环；
    // 量到确定值或分类数据变化时归零，布局尺寸变化也会重新触发判定。
    private int mTypeMoreMeasureRetries;
    private final Runnable mTypeMoreUpdate = this::updateTypeMoreVisible;

    public static VodFragment newInstance() {
        return new VodFragment();
    }

    private FolderFragmentPhone getFragment() {
        return (FolderFragmentPhone) mBinding.pager.getAdapter().instantiateItem(mBinding.pager, mBinding.pager.getCurrentItem());
    }

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    private Config getConfig() {
        return VodConfig.get().getConfig();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentVodBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        EventBus.getDefault().register(this);
        mBinding.title.setSelected(true);
        mHomeWebTopMargin = ((ViewGroup.MarginLayoutParams) mBinding.homeWeb.getLayoutParams()).topMargin;
        setRecyclerView();
        setWebView();
        setViewModel();
        showProgress();
        setTitle();
        setLogo();
        updateToolbarMenu();
    }

    @Override
    protected void initEvent() {
        mBinding.top.setOnClickListener(this::onTop);
        mBinding.logo.setOnClickListener(this::onLogo);
        mBinding.logo.setOnLongClickListener(this::reloadConfig);
        mBinding.logo.setContentDescription(getString(R.string.hint_long_press_reload_config));
        mBinding.link.setOnClickListener(this::onLink);
        mBinding.typeMore.setOnClickListener(this::onTypeMore);
        mBinding.title.setOnClickListener(this::onSite);
        mBinding.title.setOnLongClickListener(this::reloadConfig);
        mBinding.title.setContentDescription(getString(R.string.hint_long_press_reload_config));
        mBinding.typeMore.setOnTouchListener(this::onTypeMoreTouch);
        // 分类数据/窗口尺寸变化后重新判定展开图标显隐（只靠 setAdapter 时
        // post 一次会量到布局前的数据，图标偶尔消失不回来）。
        mBinding.type.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) updateTypeMoreVisible();
        });
        mBinding.typeMore.setOnClickListener(this::onTypeMore);
        mBinding.filter.setOnClickListener(this::onFilter);
        mBinding.filter.setOnLongClickListener(this::onLink);
        mBinding.filter.setContentDescription(getString(R.string.hint_long_press_link));
        mBinding.toolbar.setOnMenuItemClickListener(this::onMenuItemClick);
        mBinding.toolbar.post(this::setSearchLongClick);
        mBinding.appBar.addOnOffsetChangedListener((appBarLayout, verticalOffset) -> {
            int range = appBarLayout.getTotalScrollRange();
            if (range <= 0) return;
            float factor = Math.abs(verticalOffset * 1f / range);
            int padding = (int) (ResUtil.dp2px(12) * factor);
            if (mBinding.type.getPaddingTop() == padding) return;
            mBinding.type.setPadding(mBinding.type.getPaddingStart(), padding, mBinding.type.getPaddingEnd(), mBinding.type.getPaddingBottom());
        });
        mBinding.pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageSelected(int position) {
                mBinding.type.smoothScrollToPosition(position);
                mAdapter.setSelected(position);
                setFabVisible(position);
            }
        });
    }

    /** 合并重复的延后判定：同一 Runnable 先撤后投，队列里最多一份。 */
    private void postUpdateTypeMoreVisible() {
        if (mBinding == null) return;
        mBinding.type.removeCallbacks(mTypeMoreUpdate);
        mBinding.type.post(mTypeMoreUpdate);
    }

    private void updateTypeMoreVisible() {
        // 加载中保持图标原状态：分类已被清空，此时判定必然是「隐藏」，
        // 数据一回来又显示，加载快时就是肉眼看到的闪一下。
        if (mTypeMoreLoading) return;
        if (mBinding.type.getWidth() == 0 || mBinding.typeBar.getWidth() == 0) {
            // 还没布局量不到宽度，保持现状下一帧重测，别先隐藏。
            if (mTypeMoreMeasureRetries++ < 120) postUpdateTypeMoreVisible();
            return;
        }
        if (mAdapter.getItemCount() == 0) {
            mTypeMoreMeasureRetries = 0;
            if (mBinding.typeMore.getVisibility() != View.GONE)
                mBinding.typeMore.setVisibility(View.GONE);
            return;
        }
        int scrollRange = mBinding.type.computeHorizontalScrollRange();
        if (scrollRange == 0) {
            // 有分类但芯片还没布局，滚动范围量到 0 是未测量不是不溢出；
            // 保持现状重测，先隐藏再显示同样是闪。
            if (mTypeMoreMeasureRetries++ < 120) postUpdateTypeMoreVisible();
            return;
        }
        mTypeMoreMeasureRetries = 0;
        // 可用宽先扣掉展开图标自己的位置（44dp + 2dp 间距），显隐切换改变
        // type 宽度时判定结果不来回跳。旧判定拿整条宽度比，图标一隐藏 type
        // 变宽、scrollRange 又可能在新数据布局前量到旧值，图标就再也回不来。
        int available = mBinding.typeBar.getWidth() - mBinding.typeBar.getPaddingStart()
                - mBinding.typeBar.getPaddingEnd() - ResUtil.dp2px(46);
        boolean overflow = scrollRange > available
                || mBinding.type.canScrollHorizontally(1) || mBinding.type.canScrollHorizontally(-1);
        if (mBinding.typeMore.getVisibility() != (overflow ? View.VISIBLE : View.GONE))
            mBinding.typeMore.setVisibility(overflow ? View.VISIBLE : View.GONE);
    }

    private void setRecyclerView() {
        mBinding.type.setHasFixedSize(true);
        mBinding.type.setItemAnimator(null);
        mBinding.type.setAdapter(mAdapter = new TypeAdapterPhone(this));
        mAdapter.registerAdapterDataObserver(new androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                postUpdateTypeMoreVisible();
            }
        });
        mBinding.pager.setAdapter(new PageAdapter(getChildFragmentManager()));
    }

    private void setWebView() {
        mWeb = new HomeWebController(requireActivity(), mBinding.homeWeb, this);
        syncWebHomeChrome();
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observe(getViewLifecycleOwner(), this::setAdapter);
    }

    private void setAdapter(Result result) {
        if (mWeb != null && mWeb.isVisible()) {
            // WebHome 占屏时原生分类条整条隐藏，只清加载标志防它残留到
            // 切回原生时把判定一直挡住；图标显隐仍由整条隐藏说了算。
            mTypeMoreLoading = false;
            return;
        }
        // 分类数据刷新/换站：已存筛选 extend 按新分类修剪，失效项丢弃、别站条目清掉。
        PageAdapter pager = pageAdapter();
        if (pager != null && !result.getTypes().isEmpty()) pager.filterExtends.prune(getHome().getKey(), result.getTypes(), Class::getFilters);
        mAdapter.addAll(mResult = result);
        notifyPagerAdapter();
        // 数据已回来，结束加载保持；不先无条件隐藏图标（那正是消失-重现
        // 的闪），保留上一状态等布局后判定，溢出->溢出全程不消失，
        // 溢出->少量只消失一次，空分类由判定里 itemCount==0 隐藏。
        mTypeMoreLoading = false;
        mTypeMoreMeasureRetries = 0;
        postUpdateTypeMoreVisible();
        setFabVisible(0);
        updateToolbarMenu();
        hideProgress();
        showContent();
    }

    private void setFabVisible(int position) {
        if (isNativeChromeHidden()) {
            mBinding.top.setVisibility(View.GONE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.filter.setVisibility(View.GONE);
            return;
        }
        if (mAdapter.getItemCount() == 0) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.link.setVisibility(View.VISIBLE);
            mBinding.filter.setVisibility(View.GONE);
        } else if (!mAdapter.get(position).getFilters().isEmpty()) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.filter.show();
        } else if (position == 0 || mAdapter.get(position).getFilters().isEmpty()) {
            mBinding.top.setVisibility(View.INVISIBLE);
            mBinding.filter.setVisibility(View.GONE);
            mBinding.link.show();
        }
    }

    private void setTitle() {
        mBinding.title.setText(AppBranding.getDisplayName(requireContext(), getHome().getDisplayName(), getConfig().getName()));
    }

    private void onTop(View view) {
        getFragment().scrollToTop();
        mBinding.top.setVisibility(View.INVISIBLE);
        if (mBinding.filter.getVisibility() == View.INVISIBLE) mBinding.filter.show();
        else if (mBinding.link.getVisibility() == View.INVISIBLE) mBinding.link.show();
    }

    private boolean onLink(View view) {
        LinkDialog.show(this);
        return true;
    }

    private void onTypeMore(View view) {
        if (mAdapter.getItemCount() > 0) TypeDialog.create().items(mAdapter.getItems()).show(this);
    }

    private boolean onTypeMoreTouch(View view, MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            view.animate().cancel();
            view.animate().scaleX(1.06f).scaleY(1.06f).setDuration(90).start();
        } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            view.animate().cancel();
            view.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140).start();
        }
        return false;
    }

    private void onLogo(View view) {
        HistoryDialog.create().vod().readOnly().show(this);
    }

    private void onSite(View view) {
        SiteDialogPhone.create().change().show(this);
    }

    private boolean reloadConfig(View view) {
        VodConfig.get().clear("mobile-vod-reload").config(getConfig()).load(new Callback() {
            @Override
            public void start() {
                showProgress();
                hideContent();
            }

            @Override
            public void success() {
                hideProgress();
                showContent();
            }

            @Override
            public void error(String msg) {
                Notify.dismiss();
                Notify.show(msg);
                hideProgress();
                showContent();
            }
        });
        return true;
    }

    private void onFilter(View view) {
        if (mAdapter.getItemCount() == 0) return;
        Class type = mAdapter.get(mBinding.pager.getCurrentItem());
        // 弹窗高亮以宿主存的 extend 为准（无存档用 init），不信任 Class 上可能过期的选中标记。
        HashMap<String, String> extend = getCategoryExtend(getHome().getKey(), type);
        CategoryFilterExtends.syncSelected(type.getFilters(), extend == null ? CategoryFilterExtends.initial(type.getFilters()) : extend);
        FilterDialog.create().filter(type.getFilters()).show(this);
    }

    private PageAdapter pageAdapter() {
        return mBinding != null && mBinding.pager.getAdapter() instanceof PageAdapter pager ? pager : null;
    }

    @Override
    public HashMap<String, String> getCategoryExtend(String siteKey, Class type) {
        PageAdapter pager = pageAdapter();
        return pager == null ? null : pager.filterExtends.get(siteKey, type.getTypeId(), type.getFilters());
    }

    @Override
    public void onCategoryExtendChanged(String siteKey, Class type, HashMap<String, String> extend) {
        PageAdapter pager = pageAdapter();
        if (pager != null) pager.filterExtends.put(siteKey, type.getTypeId(), extend);
    }

    private boolean onMenuItemClick(MenuItem item) {
        if (item.getItemId() == R.id.more_actions) {
            // 三点菜单由同一份功能池派生：池中未勾选为顶部图标的全部进菜单，
            // 按功能池顺序；7 项不重复不遗漏（旧版写死刷新/收藏/增强，弹幕等会被丢掉）。
            List<String> selected = Setting.getToolbarItems();
            List<ToolbarPillMenu.Item> menuItems = new ArrayList<>();
            for (String key : Setting.getToolbarOrder())
                if (!selected.contains(key)) menuItems.add(toolbarMenuItem(key));
            ToolbarPillMenu.show(mBinding.toolbar, menuItems, id -> onMenuAction(id));
        } else return onMenuAction(item.getItemId());
        return true;
    }

    private boolean onMenuAction(int id) {
        if (id == R.id.refresh) {
            if (mWeb != null && mWeb.isVisible()) mWeb.reload();
            else homeContent();
        } else if (id == R.id.keep) KeepActivity.start(requireActivity());
        else if (id == R.id.search) SearchActivity.start(requireActivity());
        else if (id == R.id.history) HistoryActivity.start(requireActivity());
        else if (id == R.id.enhance && homeActivity() != null) homeActivity().openEnhanceFromVod();
        else if (id == R.id.toolbar_custom_csp) openCustomCsp();
        else if (id == R.id.toolbar_danmaku) PushActivity.start(requireActivity(), 3);
        else if (id == R.id.web_home_fullscreen) onWebHomeFullscreen();
        else return false;
        return true;
    }





    private void onWebHomeFullscreen() {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) return;
        if (mWeb == null || !mWeb.isVisible()) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("mode", WebHomeChrome.EDGE);
        setChrome(payload);
    }

    /**
     * 顶部图标按个性设置「顶部快捷入口」勾选/排序渲染（最多 3 个，默认搜索+最近观看，
     * 与旧版一致）；WebHome 全屏钮（条件显示）与三点菜单恒在最后，三点不计入上限，
     * 未勾选的功能全部收进三点菜单。菜单没变就不重建（同底栏），防图标闪动与
     * 搜索长按监听丢失；重建后重新挂搜索长按（长按只搜当前站）。
     */
    private void updateToolbarMenu() {
        if (mBinding == null) return;
        boolean fullscreen = SettingSource.current().getBoolean("web_home_fullscreen", true) && mWeb != null && mWeb.isVisible();
        List<String> items = Setting.getToolbarItems();
        List<Integer> ids = new ArrayList<>();
        for (String key : items) ids.add(toolbarItemId(key));
        if (fullscreen) ids.add(R.id.web_home_fullscreen);
        ids.add(R.id.more_actions);
        Menu menu = mBinding.toolbar.getMenu();
        boolean same = menu.size() == ids.size();
        for (int i = 0; same && i < ids.size(); i++) same = menu.getItem(i).getItemId() == ids.get(i);
        if (same) return;
        menu.clear();
        int order = 0;
        for (String key : items) addToolbarItem(menu, order++, key);
        if (fullscreen) addToolbarItem(menu, order++, R.id.web_home_fullscreen, R.drawable.ic_control_fullscreen, R.string.play_fullscreen);
        addToolbarItem(menu, order, R.id.more_actions, R.drawable.ic_action_more_vert, R.string.control_other);
        mBinding.toolbar.post(this::setSearchLongClick);
    }

    private int toolbarItemId(String key) {
        return switch (key) {
            case "history" -> R.id.history;
            case "keep" -> R.id.keep;
            case "custom_csp" -> R.id.toolbar_custom_csp;
            case "danmaku" -> R.id.toolbar_danmaku;
            case "refresh" -> R.id.refresh;
            case "enhance" -> R.id.enhance;
            default -> R.id.search;
        };
    }

    /** 功能池 key → 动作 id/图标/文案的唯一映射，顶部图标与三点菜单共用，保证两边一致。 */
    private ToolbarPillMenu.Item toolbarMenuItem(String key) {
        return switch (key) {
            case "history" -> new ToolbarPillMenu.Item(R.id.history, R.drawable.ic_popup_history, R.string.app_history);
            case "keep" -> new ToolbarPillMenu.Item(R.id.keep, R.drawable.ic_popup_keep, R.string.app_keep);
            case "custom_csp" -> new ToolbarPillMenu.Item(R.id.toolbar_custom_csp, R.drawable.ic_action_terminal, R.string.setting_custom_csp);
            case "danmaku" -> new ToolbarPillMenu.Item(R.id.toolbar_danmaku, R.drawable.ic_control_danmaku_on, R.string.home_cast);
            case "refresh" -> new ToolbarPillMenu.Item(R.id.refresh, R.drawable.ic_popup_refresh, R.string.live_refresh);
            case "enhance" -> new ToolbarPillMenu.Item(R.id.enhance, R.drawable.ic_popup_enhance, R.string.setting_enhance);
            default -> new ToolbarPillMenu.Item(R.id.search, R.drawable.ic_action_search, R.string.menu_search);
        };
    }

    private void addToolbarItem(Menu menu, int order, String key) {
        ToolbarPillMenu.Item item = toolbarMenuItem(key);
        addToolbarItem(menu, order, item.id(), item.iconRes(), item.titleRes());
    }

    private void addToolbarItem(Menu menu, int order, int id, int icon, int title) {
        MenuItem item = menu.add(0, id, order, title);
        item.setIcon(icon);
        MenuItemCompat.setShowAsAction(item, MenuItem.SHOW_AS_ACTION_ALWAYS);
        MenuItemCompat.setIconTintList(item, ColorStateList.valueOf(Color.WHITE));
    }

    /** 自定义站点脚本：与增强设置里同一入口（先要文件权限，再开原弹窗）。 */
    private void openCustomCsp() {
        PermissionUtil.requestFile(this, granted -> {
            if (!isAdded() || getActivity() == null) return;
            if (granted) CustomCspDialog.show(this, this::updateToolbarMenu);
            else Notify.show(R.string.setting_custom_csp_permission_required);
        });
    }

    private void setSearchLongClick() {
        View search = mBinding.toolbar.findViewById(R.id.search);
        if (search == null) return;
        search.setContentDescription(getString(R.string.hint_long_press_search_current_site));
        search.setOnLongClickListener(view -> {
            SearchActivity.start(requireActivity(), "", getHome().getKey());
            return true;
        });
    }

    private void showProgress() {
        // 转圈下带站点名，慢站等待时知道在加载谁；拿不到站点名只显示「正在加载…」。
        Site home = getHome();
        String name = home == null ? "" : home.getName();
        mBinding.progress.loadingText.setText(name == null || name.isEmpty()
                ? getString(R.string.loading_plain) : getString(R.string.loading_site, name));
        mBinding.progress.loadingText.setVisibility(View.VISIBLE);
        mBinding.progress.getRoot().setVisibility(View.VISIBLE);
    }

    private void hideProgress() {
        mBinding.progress.getRoot().setVisibility(View.GONE);
    }

    private void hideContent() {
        mBinding.type.setVisibility(View.INVISIBLE);
        mBinding.typeMore.setVisibility(View.INVISIBLE);
        mBinding.pager.setVisibility(View.INVISIBLE);
    }

    private void showContent() {
        mBinding.type.setVisibility(View.VISIBLE);
        updateTypeMoreVisible();
        mBinding.pager.setVisibility(View.VISIBLE);
    }

    private void homeContent() {
        requestNormalChrome();
        showProgress();
        if (mWeb != null) mWeb.hide();
        updateToolbarMenu();
        clearPagerTypes();
        mBinding.pager.setAdapter(new PageAdapter(getChildFragmentManager()));
        setFabVisible(0);
        mViewModel.homeContent();
    }

    private void loadHome() {
        Site home = getHome();
        WebHomeChromeStartup.remember(getConfig(), home);
        setTitle();
        if (mWeb != null && mWeb.load(home)) {
            clearPagerTypes();
            hideProgress();
            hideNativeContent();
        } else {
            showNativeContent();
            homeContent();
        }
    }

    private void clearPagerTypes() {
        // 换站/刷新加载中：图标保持上一状态不闪（加载中点它有 itemCount
        // 守卫、无动作）；WebHome 分支随后 hideNativeContent 整条隐藏，
        // 不受这个保持影响。
        mTypeMoreLoading = true;
        mTypeMoreMeasureRetries = 0;
        mAdapter.clear();
        notifyPagerAdapter();
    }

    private void notifyPagerAdapter() {
        PagerAdapter adapter = mBinding.pager.getAdapter();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    public Result getResult() {
        return mResult == null ? new Result() : mResult;
    }

    private void setLogo() {
        AppBranding.applyLogo(mBinding.logo);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        if (event.type() == ConfigEvent.Type.VOD) setLogo();
    }

    /**
     * 状态浮层只能被「又一次启动 / 点重试」收掉，而配置可能在别的路径上变得可用：
     * 恢复备份、远程指令切换接口、设置页切换接口、接收推送接口。这些路径发的是
     * {@link RefreshEvent#home()} 而不是 StateEvent，于是用户在这些页面上操作完回到首页，
     * 首页仍顶着那张状态卡，**必须杀进程冷启动才恢复**（用户反馈的"杀进程后重进才行"）。
     *
     * <p>这里把「配置真的可用了」当成收卡的唯一判据：HOME 刷新意味着本 Fragment 马上会
     * 重新加载首页内容，此时若还处在空态/错误态就直接收起，不依赖任何调用方记得收。
     */
    private void dismissStateIfConfigured() {
        if (mBinding.state.getVisibility() != View.VISIBLE) return;
        if (VodConfig.get().getSites().isEmpty()) return;
        hideState();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        switch (event.getType()) {
            case HOME:
                dismissStateIfConfigured();
                if (mWeb != null && mWeb.isVisible()) {
                    Site home = getHome();
                    WebHomeChromeStartup.remember(getConfig(), home);
                    requestNormalChrome();
                    setTitle();
                    if (!mWeb.load(home, true)) {
                        showNativeContent();
                        homeContent();
                    }
                } else {
                    loadHome();
                }
                break;
            case SIZE:
                if (mWeb != null && mWeb.isVisible()) return;
                homeContent();
                break;
            case CATEGORY:
                if (mWeb != null && mWeb.isVisible()) return;
                getFragment().onRefresh();
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onStateEvent(StateEvent event) {
        switch (event.type()) {
            case EMPTY:
                // 空态：确实没有内容（与"加载失败"是两件事）。
                // 改动前这里只 hideProgress()，于是首页同样是一片空白。
                hideProgress();
                showEmpty();
                break;
            case PROGRESS:
                hideState();
                showProgress();
                break;
            case CONTENT:
                hideState();
                break;
            case ERROR:
                // 错误态：标题 + 失败原因 + 重试按钮（ProgressLayout.showError）。
                // 状态浮层铺满整屏，但把顶栏提到最前，内容源切换/搜索/菜单仍可点，
                // 不会像全屏接管那样把恢复入口一起盖掉。
                hideProgress();
                showNativeContent();
                showErrorState(event.message());
                break;
            case NO_CONFIG:
                // 还没配接口：不是失败，所以不给"重试"（它永远不会成功），也不接管首页——
                // 收起状态浮层回到原生内容态，底部导航照常可用；添加接口走既有的
                // 「设置 → 点播」管理面板。
                hideProgress();
                showNoConfig();
                break;
        }
    }

    /**
     * 加载没等到 setAdapter 就进了空/错误/无配置态：清掉加载保持，
     * 空分类时隐藏图标，别让它在错误页上长期残留；分类还在就交回正常判定。
     */
    private void endTypeMoreLoadingForState() {
        mTypeMoreLoading = false;
        if (mAdapter.getItemCount() == 0) mBinding.typeMore.setVisibility(View.GONE);
        else postUpdateTypeMoreVisible();
    }

    /**
     * 显示空态：设计文档 §9.9 要求「标题 + 解释 + 一个主动作」。
     *
     * <p>它表达的是"确实没有内容"：标题不用错误色，也没有失败原因。主动作复用
     * {@link #homeContent()}。
     */
    private void showEmpty() {
        endTypeMoreLoadingForState();
        mBinding.state.setVisibility(View.VISIBLE);
        mBinding.state.setEmptyContent(
                R.string.home_empty_title,
                R.string.home_empty_description,
                R.string.home_empty_action,
                view -> homeContent());
        mBinding.state.showEmpty();
    }

    /**
     * 还没配接口：这不是失败，也不该由本 Fragment 独占整屏。
     *
     * <p>配置为空时首页仍然是"正常首页"：底部导航（点播/设置）照常可用，只是没有内容。
     * 状态浮层只留给"确实没有内容"（EMPTY），不用来接管配置加载失败。
     */
    private void showNoConfig() {
        hideState();
        endTypeMoreLoadingForState();
        showNativeContent();
    }

    /** 显示错误态：错误色标题 + 原因 + 重试；顶栏保持在浮层之上可操作。 */
    private void showErrorState(String message) {
        endTypeMoreLoadingForState();
        mBinding.state.setVisibility(View.VISIBLE);
        mBinding.state.showError(
                R.string.home_error_title,
                message == null || message.isEmpty() ? getString(R.string.home_error_description) : message,
                R.string.home_empty_action,
                view -> {
                    hideState();
                    homeContent();
                });
        mBinding.appBar.bringToFront();
    }

    /** 收起状态浮层，回到正常内容。 */
    private void hideState() {
        mBinding.state.setVisibility(View.GONE);
    }


    @Override
    public void setConfig(Config config) {
        VodConfig.load(config, new Callback() {
            @Override
            public void start() {
                showProgress();
                hideContent();
                setTitle();
                setLogo();
            }

            @Override
            public void error(String msg) {
                Notify.dismiss();
                Notify.show(msg);
                showContent();
            }
        });
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
    }

    @Override
    public void onItemClick(int position, Class item) {
        mBinding.pager.setCurrentItem(position);
        mAdapter.setSelected(position);
    }

    @Override
    public void setFilter(String key, Value value) {
        // 先落宿主存档再委托子页（子页也会回写同一份）；子页已被销毁时存档不丢。
        if (mAdapter.getItemCount() > 0) {
            Class type = mAdapter.get(mBinding.pager.getCurrentItem());
            HashMap<String, String> extend = getCategoryExtend(getHome().getKey(), type);
            if (extend == null) extend = CategoryFilterExtends.initial(type.getFilters());
            if (value.isSelected()) extend.put(key, value.getV());
            else extend.remove(key);
            onCategoryExtendChanged(getHome().getKey(), type, extend);
        }
        getFragment().setFilter(key, value);
    }

    @Override
    public boolean canBack() {
        if (mWeb != null && mWeb.handleBack()) return false;
        if (isNativeChromeHidden()) {
            requestNormalChrome();
            return false;
        }
        if (mBinding.pager.getAdapter() == null || mBinding.pager.getAdapter().getCount() == 0) return true;
        if (!getFragment().canBack()) return true;
        getFragment().goBack();
        return false;
    }

    @Override
    public void onDestroyView() {
        requestNormalChrome();
        if (mWeb != null) mWeb.destroy();
        EventBus.getDefault().unregister(this);
        super.onDestroyView();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mWeb != null) mWeb.onResume();
        updateToolbarMenu();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // 从设置（个性设置改右上角图标）切回首页时同步工具栏
        if (!hidden) updateToolbarMenu();
    }

    @Override
    public void onPause() {
        if (mWeb != null) mWeb.onPause();
        super.onPause();
    }

    @Override
    public void onWebLoading() {
        showProgress();
    }

    @Override
    public void onWebReady() {
        hideProgress();
    }

    @Override
    public void onWebError() {
        requestNormalChrome();
        showNativeContent();
        homeContent();
    }

    @Override
    public void setToolbar(boolean visible) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.setWebHomeLegacyToolbar(visible);
        else applyWebHomeChrome(visible ? WebHomeChrome.NORMAL : WebHomeChrome.IMMERSIVE);
    }

    @Override
    public void applyDefaultChrome(Site site) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.applyWebHomeDefaultChrome(site);
    }

    @Override
    public void setChrome(JsonObject payload) {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.setWebHomeChrome(payload);
    }

    @Override
    public void restoreChrome() {
        if (!SettingSource.current().getBoolean("web_home_fullscreen", true)) {
            applyWebHomeChrome(WebHomeChrome.NORMAL);
            return;
        }
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.restoreWebHomeChrome();
    }

    @Override
    public WebHomeViewport getViewport() {
        HomeActivityPhone activity = homeActivity();
        return activity == null ? WebHomeViewport.EMPTY : activity.getWebHomeViewport();
    }

    @Override
    public void openVod() {
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.openVod();
    }

    @Override
    public void openSite() {
        SiteDialogPhone.create().change().show(this);
    }

    @Override
    public void openSetting() {
        if (getActivity() instanceof HomeActivityPhone) ((HomeActivityPhone) getActivity()).change(1);
    }

    private void hideNativeContent() {
        mBinding.appBar.setExpanded(true, false);
        boolean hidden = isNativeChromeHidden();
        mBinding.appBar.setVisibility(hidden ? View.GONE : View.VISIBLE);
        setHomeWebTopMargin(hidden ? 0 : mHomeWebTopMargin);
        mBinding.type.setVisibility(View.GONE);
        mBinding.typeMore.setVisibility(View.GONE);
        mBinding.pager.setVisibility(View.GONE);
        mBinding.filter.setVisibility(View.GONE);
        mBinding.link.setVisibility(View.GONE);
        mBinding.top.setVisibility(View.GONE);
        updateToolbarMenu();
    }

    private void showNativeContent() {
        requestNormalChrome();
        mBinding.type.setVisibility(View.VISIBLE);
        updateTypeMoreVisible();
        mBinding.pager.setVisibility(View.VISIBLE);
        if (mWeb != null) mWeb.hide();
        updateToolbarMenu();
    }

    public void applyWebHomeChrome(String mode) {
        mChromeMode = WebHomeChrome.normalize(mode, WebHomeChrome.NORMAL);
        boolean hidden = isNativeChromeHidden();
        mBinding.appBar.setExpanded(true, false);
        mBinding.appBar.setVisibility(hidden ? View.GONE : View.VISIBLE);
        setHomeWebTopMargin(hidden ? 0 : mHomeWebTopMargin);
        updateToolbarMenu();
        if (hidden) {
            mBinding.type.setVisibility(View.GONE);
            mBinding.typeMore.setVisibility(View.GONE);
            mBinding.pager.setVisibility(View.GONE);
            mBinding.filter.setVisibility(View.GONE);
            mBinding.link.setVisibility(View.GONE);
            mBinding.top.setVisibility(View.GONE);
        }
    }

    public void applyWebHomeViewport(WebHomeViewport viewport) {
        if (mWeb != null) mWeb.setViewport(viewport);
    }

    public void openVodHome() {
        homeContent();
    }

    private void setHomeWebTopMargin(int margin) {
        if (mWeb != null) mWeb.setTopMargin(margin);
    }

    private void requestNormalChrome() {
        HomeActivityPhone activity = homeActivity();
        if (activity != null) activity.setWebHomeLegacyToolbar(true);
        else applyWebHomeChrome(WebHomeChrome.NORMAL);
    }

    private boolean isNativeChromeHidden() {
        return WebHomeChrome.hidesNativeChrome(mChromeMode);
    }

    private void syncWebHomeChrome() {
        HomeActivityPhone activity = homeActivity();
        if (activity == null) return;
        applyWebHomeChrome(activity.getWebHomeChromeMode());
        applyWebHomeViewport(activity.getWebHomeViewport());
    }

    private HomeActivityPhone homeActivity() {
        return getActivity() instanceof HomeActivityPhone ? (HomeActivityPhone) getActivity() : null;
    }


    class PageAdapter extends FragmentStatePagerAdapter {

        /** 已选筛选 extend 存宿主 adapter：分类页销毁后滑回按已选恢复（方案 B）。换站 homeContent 换新 adapter，存档随之清零。 */
        final CategoryFilterExtends filterExtends = new CategoryFilterExtends();

        public PageAdapter(@NonNull FragmentManager fm) {
            super(fm);
        }

        @NonNull
        @Override
        public Fragment getItem(int position) {
            Class type = mAdapter.get(position);
            return FolderFragmentPhone.newInstance(getHome().getKey(), type, 4);
        }

        @Override
        public int getCount() {
            return mAdapter.getItemCount();
        }

        @Override
        public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
            // 恢复父类销毁：保存 fragment 状态后 remove，滑过的分类页不再全部驻留
            // （ViewPager 默认只保留当前页 ±1）。代价是滑回远处分类要重新加载、
            // 滚动位置丢失，这是已知的取舍，别再改回空实现。切换站点时
            // homeContent() 换新 adapter，旧 adapter 的 fragment 也靠这里被清掉，
            // 否则旧站点的 FolderFragment 会一直挂在 childFragmentManager 里。
            super.destroyItem(container, position, object);
        }
    }
}
