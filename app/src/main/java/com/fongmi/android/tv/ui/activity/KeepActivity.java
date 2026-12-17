package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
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
import com.fongmi.android.tv.databinding.ActivityKeepTvBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.adapter.BaseDiffAdapter;
import com.fongmi.android.tv.ui.adapter.KeepAdapterPhone;
import com.fongmi.android.tv.ui.adapter.KeepAdapterTv;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.custom.ProgressLayout;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.dialog.SyncDialog;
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
public class KeepActivity extends BaseActivity implements KeepAdapterTv.OnClickListener, KeepAdapterPhone.OnClickListener {

    private RecyclerView recycler;
    private ProgressLayout progressLayout;
    private Toolbar toolbarView;
    private BottomNavigationView navigation;
    /** initView 已建过底栏：紧接着的首次 onResume 不必重建（之后返回仍要同步显隐/排序）。 */
    private boolean navReady;
    /** 两侧适配器的公共父类型。 */
    private BaseDiffAdapter<Keep, ?> mAdapter;
    private KeepAdapterTv mTvAdapter;
    private KeepAdapterPhone mPhoneAdapter;
    /** 异步查库代次：只接受最新一次结果，旧结果不覆盖删除/刷新后的列表。 */
    private final AtomicInteger loadGeneration = new AtomicInteger();

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, KeepActivity.class));
    }

    /** 底栏 tab 式进入：无动画转场（普通入口走 start，保持原转场）。 */
    public static void startTab(Activity activity) {
        FloatingNav.startTab(activity, new Intent(activity, KeepActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        ViewBinding binding;
        if (isTv()) {
            ActivityKeepTvBinding tv = ActivityKeepTvBinding.inflate(getLayoutInflater());
            recycler = tv.recycler;
            progressLayout = tv.progressLayout;
            binding = tv;
        } else {
            ActivityKeepPhoneBinding phone = ActivityKeepPhoneBinding.inflate(getLayoutInflater());
            recycler = phone.recycler;
            progressLayout = phone.progressLayout;
            toolbarView = phone.toolbar;
            navigation = phone.navigation;
            binding = phone;
        }
        return binding;
    }

    @Override
    public void setSupportActionBar(@Nullable Toolbar bar) {
        super.setSupportActionBar(bar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(false);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        if (!isTv()) {
            setSupportActionBar(toolbarView);
            if (FloatingNav.isTabEntry(this)) FloatingNav.applyTabOpenTransition(this);
            FloatingNav.setup(this, navigation, R.id.keep);
            navReady = true;
        }
        setEmptyContent();
        setRecyclerView();
        getKeep();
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
        if (!isTv()) FloatingNav.setup(this, navigation, R.id.keep);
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

    /** 空态主按钮：回点播首页去挑一部。与 LiveActivity/VideoActivity 的回首页写法一致。 */
    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void setRecyclerView() {
        recycler.setHasFixedSize(true);
        if (isTv()) setTvRecyclerView();
        else setPhoneRecyclerView();
        // 列表数量变化后统一驱动状态机（BaseDiffAdapter 的钩子）：注册一次，之后无论从哪条
        // 路径改动列表（单条删除、删除全部、刷新）状态都会跟着列表走，宿主不可能再忘。
        mAdapter.setOnCountChanged(count -> progressLayout.showContent(true, count));
    }

    private void setTvRecyclerView() {
        recycler.setItemAnimator(null);
        recycler.setAdapter(mTvAdapter = new KeepAdapterTv(this));
        mAdapter = mTvAdapter;
        recycler.setLayoutManager(new GridLayoutManager(this, Product.getColumn()));
        recycler.addItemDecoration(new SpaceItemDecoration(Product.getColumn(), 16));
    }

    private void setPhoneRecyclerView() {
        recycler.setLayoutManager(new GridLayoutManager(this, Product.getColumn(this)));
        recycler.setAdapter(mPhoneAdapter = new KeepAdapterPhone(this));
        mAdapter = mPhoneAdapter;
        recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                recyclerView.post(() -> {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) updateMarquee();
                    else mPhoneAdapter.setMarqueeRange(RecyclerView.NO_POSITION, RecyclerView.NO_POSITION);
                });
            }
        });
        mPhoneAdapter.setSize(Product.getSpec(this));
    }

    private void getKeep() {
        // 全表查库移后台线程：切页首帧不再被同步 IO 堵住。旧列表先留着显示，
        // 结果回来再 diff 替换，不闪空列表；代次守卫防旧结果覆盖新状态。
        int generation = loadGeneration.incrementAndGet();
        Task.submit(() -> {
            List<Keep> items = Keep.getVod();
            runOnUiThread(() -> {
                if (generation != loadGeneration.get() || isFinishing() || isDestroyed()) return;
                if (isTv()) mAdapter.setItems(items);
                else mPhoneAdapter.setItems(items, () -> recycler.post(this::updateMarquee));
            });
        });
    }

    private void updateMarquee() {
        if (mPhoneAdapter == null) return;
        if (recycler.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
            mPhoneAdapter.setMarqueeRange(RecyclerView.NO_POSITION, RecyclerView.NO_POSITION);
            return;
        }
        int[] range = findMarqueeRange(recycler);
        mPhoneAdapter.setMarqueeRange(range[0], range[1]);
    }

    private void onSync() {
        SyncDialog.create().keep().show(this);
    }

    private void onDelete() {
        if (hasDeleteMode()) {
            new WebHtvAlertDialogBuilder(this).setTitle(R.string.dialog_delete_record).setMessage(R.string.dialog_delete_keep).setNegativeButton(R.string.dialog_negative, null).setPositiveButton(R.string.dialog_positive, (dialog, which) -> mAdapter.clear()).show();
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
        return mTvAdapter != null ? mTvAdapter.isDelete() : mPhoneAdapter.isDelete();
    }

    private void setDeleteMode(boolean delete) {
        if (mTvAdapter != null) mTvAdapter.setDelete(delete);
        else mPhoneAdapter.setDelete(delete);
    }

    @Override
    public void onItemClick(Keep item) {
        Config config = Config.find(item.getCid());
        if (config == null) {
            // TV 侧原本跳收藏搜索页，触屏侧原本跳首页搜索页——同一入口的两种范式。
            ActivityLauncher.startWithKeyword(this, isTv()
                    ? "com.fongmi.android.tv.ui.activity.CollectActivity"
                    : "com.fongmi.android.tv.ui.activity.SearchActivity", item.getVodName());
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
            if (mPhoneAdapter != null) recycler.post(this::updateMarquee);
        });
    }

    @Override
    public boolean onLongClick() {
        // TV 长按 = 进入删除模式（单向）；触屏长按 = 切换删除模式。
        if (isTv()) setDeleteMode(true);
        else setDeleteMode(!hasDeleteMode());
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (isTv()) return super.onCreateOptionsMenu(menu);
        getMenuInflater().inflate(R.menu.menu_keep, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        else if (item.getItemId() == R.id.delete) onDelete();
        else if (item.getItemId() == R.id.sync) onSync();
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onBackInvoked() {
        if (mAdapter != null && hasDeleteMode()) setDeleteMode(false);
        else super.onBackInvoked();
    }
}
