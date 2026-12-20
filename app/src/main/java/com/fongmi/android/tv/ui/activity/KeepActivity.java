package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.databinding.ActivityKeepPhoneBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.adapter.BaseDiffAdapter;
import com.fongmi.android.tv.ui.adapter.KeepAdapterPhone;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.custom.ProgressLayout;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.helper.ActivityLauncher;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Task;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

/**
 * 收藏页。TV 与触屏的差异有三处：布局（TV 无 Toolbar）、适配器
 * （{@link KeepAdapterTv} 固定列宽 + 长按进入删除模式；{@link KeepAdapterPhone}
 * 用 {@code Product.getSpec} 尺寸 + 跑马灯）与删除入口（TV 靠长按、触屏靠菜单）。
 *
 * <p>三种差异都以运行期 {@link #isTv()} 表达——Activity 是 Manifest 组件，单份 main 清单
 * 只声明一次 {@code .ui.activity.KeepActivity}，类名必须唯一。列表公共部分
 * （{@code setOnCountChanged} 驱动状态机）两侧逐字相同，只写一次。
 *
 * <p>列表项点击后若没有配置，两侧跳的目标页不同（TV 是 {@code CollectActivity}、
 * 触屏是 {@code SearchActivity}），所以走 {@link ActivityLauncher#startWithKeyword}
 * 按类名启动，避免这里绑死一侧。
 */
public class KeepActivity extends BaseActivity implements KeepAdapterPhone.OnClickListener {

    private RecyclerView recycler;
    private ProgressLayout progressLayout;
    private Toolbar toolbarView;
    private BottomNavigationView navigation;
    /** initView 已建过底栏：紧接着的首次 onResume 不必重建（之后返回仍要同步显隐/排序）。 */
    private boolean navReady;
    /** 两侧适配器的公共父类型。 */
    private BaseDiffAdapter<Keep, ?> mAdapter;
    private KeepAdapterPhone mPhoneAdapter;
    /** 异步查库代次：只接受最新一次结果，旧结果不覆盖删除/刷新后的列表。 */
    private final AtomicInteger loadGeneration = new AtomicInteger();

    /**
     * 普通入口（首页三点菜单等）：走二级页动画（默认纯淡入，旧页不透明
     * 垫底不透底不闪，Aurora 2026-12-18 报告的闪烁即全局转场两页半透明所致）。
     */
    public static void start(Activity activity) {
        FloatingNav.startPage(activity, new Intent(activity, KeepActivity.class));
    }

    /** 底栏胶囊互跳进入：底栏切换动画（见 {@link FloatingNav#startTab}）。 */
    public static void startTab(Activity activity) {
        FloatingNav.startTab(activity, new Intent(activity, KeepActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        ActivityKeepPhoneBinding phone = ActivityKeepPhoneBinding.inflate(getLayoutInflater());
        recycler = phone.recycler;
        progressLayout = phone.progressLayout;
        toolbarView = phone.toolbar;
        navigation = phone.navigation;
        return phone;
    }

    @Override
    public void setSupportActionBar(@Nullable Toolbar bar) {
        super.setSupportActionBar(bar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(false);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        {
            setSupportActionBar(toolbarView);
            // 按进入场景登记打开/关闭转场：胶囊进来走底栏档、普通入口走
            // 二级页档，返回键退出与进入同档成对。
            FloatingNav.applyEntryOpenTransition(this);
            FloatingNav.applyEntryCloseTransition(this);
            FloatingNav.setup(this, navigation, R.id.keep);
            navReady = true;
        }
        setEmptyContent();
        setRecyclerView();
        getKeep();
    }

    @Override
    public void finish() {
        super.finish();
        // API 34 以下没有预登记关闭转场，finish 后按进入场景覆盖（返回键同路）
        FloatingNav.applyEntryPendingCloseTransition(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 首次 onResume 紧跟 initView，底栏刚建好，跳过重复重建；之后从其他页返回时
        // 显隐/排序可能在设置里改过，仍要同步，当前项恒高亮。
        if (navReady) {
            navReady = false;
            return;
        }
        FloatingNav.setup(this, navigation, R.id.keep);
    }

    /**
     * 空态内容：设计文档 §9.9 要求「标题 + 解释 + 一个主动作」。
     *
     * <p>收藏页是最典型的空态——用户第一次进来时列表必为空，改动前只有一句
     * {@code error_empty}（「这里什麽都没有」），既不解释为什么空，也不给出下一步。
     */
    private void setEmptyContent() {
        progressLayout.setEmptyContent(
                R.string.keep_empty_title,
                R.string.keep_empty_description,
                R.string.keep_empty_action,
                view -> goHome());
    }

    /** 空态主按钮：回点播首页去挑一部。与 VideoActivity 的回首页写法一致。 */
    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void setRecyclerView() {
        recycler.setHasFixedSize(true);
        setPhoneRecyclerView();
        // 列表数量变化后统一驱动状态机（BaseDiffAdapter 的钩子）：注册一次，之后无论从哪条
        // 路径改动列表（单条删除、删除全部、刷新）状态都会跟着列表走，宿主不可能再忘。
        mAdapter.setOnCountChanged(count -> progressLayout.showContent(true, count));
    }

    private void setPhoneRecyclerView() {
        recycler.setLayoutManager(new GridLayoutManager(this, Product.getColumn(this)));
        recycler.setAdapter(mPhoneAdapter = new KeepAdapterPhone(this));
        mAdapter = mPhoneAdapter;
        mPhoneAdapter.setSize(Product.getSpec(this));
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 旋转/分屏只更新列数与卡片尺寸，不重建列表保滚动位置；holder 尺寸在
        // onCreateViewHolder 写死，清回收池+notify 才会按新尺寸重建 holder。
        if (recycler == null || mPhoneAdapter == null) return;
        int column = Product.getColumn(this);
        if (recycler.getLayoutManager() instanceof GridLayoutManager grid) grid.setSpanCount(column);
        mPhoneAdapter.setSize(Product.getSpec(this, column));
        recycler.getRecycledViewPool().clear();
        mPhoneAdapter.notifyDataSetChanged();
    }

    private void getKeep() {
        // 全表查库移后台线程：切页首帧不再被同步 IO 堵住。旧列表先留着显示，
        // 结果回来再 diff 替换，不闪空列表；代次守卫防旧结果覆盖新状态。
        int generation = loadGeneration.incrementAndGet();
        Task.submit(() -> {
            List<Keep> items = Keep.getVod();
            runOnUiThread(() -> {
                if (generation != loadGeneration.get() || isFinishing() || isDestroyed()) return;
                mPhoneAdapter.setItems(items);
            });
        });
    }



    private void onDelete() {
        if (hasDeleteMode()) {
            new WebHtvAlertDialogBuilder(this).setTitle(R.string.dialog_delete_record).setMessage(R.string.dialog_delete_keep).setNegativeButton(R.string.dialog_negative, null).setDestructivePositiveButton(R.string.setting_delete, (dialog, which) -> mAdapter.clear()).show();
        } else if (mAdapter.getItemCount() > 0) {
            setDeleteMode(true);
        }
    }

    private void loadConfig(Config config, Keep item) {
        VodConfig.load(config, new Callback() {
            @Override
            public void success() {
                ActivityLauncher.startVod(getActivity(), "com.fongmi.android.tv.ui.activity.VideoActivity", item);
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
                // 设计文档 §9.9：错误态要给出「错误色 + 原因 + 重试动作」。
                // 改动前这里只弹一个会消失的吐司，页面没有任何变化。重试复用同一条加载路径，
                // 所以重试成功与首次成功的行为完全一致。
                progressLayout.showError(
                        R.string.error_config_load,
                        msg,
                        R.string.error_retry,
                        view -> {
                            progressLayout.showProgress();
                            loadConfig(config, item);
                        });
            }
        });
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (event.getType() == RefreshEvent.Type.KEEP) getKeep();
    }

    private boolean hasDeleteMode() {
        return mPhoneAdapter.isDelete();
    }

    private void setDeleteMode(boolean delete) {
        mPhoneAdapter.setDelete(delete);
    }

    @Override
    public void onItemClick(Keep item) {
        Config config = Config.find(item.getCid());
        if (config == null) {
            // TV 侧原本跳收藏搜索页，触屏侧原本跳首页搜索页——同一入口的两种范式。
            ActivityLauncher.startWithKeyword(this, "com.fongmi.android.tv.ui.activity.SearchActivity", item.getVodName());
        } else if (item.getCid() != VodConfig.getCid()) {
            loadConfig(config, item);
        } else {
            ActivityLauncher.startVod(this, "com.fongmi.android.tv.ui.activity.VideoActivity", item);
        }
    }

    @Override
    public void onItemDelete(Keep item) {
        mAdapter.remove(item.delete(), () -> {
            // 状态由 BaseDiffAdapter 的 setOnCountChanged 钩子统一驱动，这里不再手写——
            // 「手写」正是此前漏掉删除全部那条路径的原因。
            if (mAdapter.getItemCount() == 0) setDeleteMode(false);
        });
    }

    @Override
    public boolean onLongClick() {
        setDeleteMode(!hasDeleteMode());
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_keep, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        else if (item.getItemId() == R.id.delete) onDelete();
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onBackInvoked() {
        if (mAdapter != null && hasDeleteMode()) setDeleteMode(false);
        else super.onBackInvoked();
    }
}
