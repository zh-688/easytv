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
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.databinding.ActivityHistoryPhoneBinding;
import com.fongmi.android.tv.databinding.ActivityHistoryTvBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.adapter.BaseDiffAdapter;
import com.fongmi.android.tv.ui.adapter.HistoryAdapterPhone;
import com.fongmi.android.tv.ui.adapter.HistoryAdapterTv;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.custom.FocusRestorer;
import com.fongmi.android.tv.ui.custom.ProgressLayout;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.dialog.SyncDialog;
import com.fongmi.android.tv.ui.dialog.ViewingReportRangeDialog;
import com.fongmi.android.tv.utils.MobileWindow;
import com.fongmi.android.tv.utils.Task;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

/**
 * 观影历史页。两侧差异集中在交互范式上：
 *
 * <ul>
 *   <li><b>TV</b>：内联的删除/报告按钮、{@link FocusRestorer} 在列表刷新后按条目身份恢复焦点、
 *       删除时携带 holder 下标。</li>
 *   <li><b>触屏</b>：Toolbar 菜单（删除/同步/报告）、跑马灯控制、列数按
 *       {@link MobileWindow#isWide} 在 3 与 {@code Product.getColumn(this)} 之间切换。</li>
 * </ul>
 *
 * <p>两者共用列表装载、空态、删除确认与事件订阅，这些逐字相同，只写一次。
 * Activity 是 Manifest 组件，单份 main 清单只声明一次 {@code .ui.activity.HistoryActivity}。
 */
public class HistoryActivity extends BaseActivity implements HistoryAdapterTv.OnClickListener, HistoryAdapterPhone.OnClickListener {

    private RecyclerView recycler;
    private ProgressLayout progressLayout;
    private Toolbar toolbarView;
    private BottomNavigationView navigation;
    /** initView 已建过底栏：紧接着的首次 onResume 不必重建（之后返回仍要同步显隐/排序）。 */
    private boolean navReady;
    private View deleteButton;
    private View reportButton;
    private final FocusRestorer mFocusRestorer = new FocusRestorer();

    /** 两侧适配器的公共父类型。 */
    private BaseDiffAdapter<History, ?> mAdapter;
    private HistoryAdapterTv mTvAdapter;
    private HistoryAdapterPhone mPhoneAdapter;
    /** 异步查库代次：只接受最新一次结果，旧结果不覆盖删除/刷新后的列表。 */
    private final AtomicInteger loadGeneration = new AtomicInteger();

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, HistoryActivity.class));
    }

    /** 底栏 tab 式进入：无动画转场（普通入口走 start，保持原转场）。 */
    public static void startTab(Activity activity) {
        FloatingNav.startTab(activity, new Intent(activity, HistoryActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        ViewBinding binding;
        if (isTv()) {
            ActivityHistoryTvBinding tv = ActivityHistoryTvBinding.inflate(getLayoutInflater());
            recycler = tv.recycler;
            progressLayout = tv.progressLayout;
            deleteButton = tv.deleteButton;
            reportButton = tv.reportButton;
            binding = tv;
        } else {
            ActivityHistoryPhoneBinding phone = ActivityHistoryPhoneBinding.inflate(getLayoutInflater());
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
        if (isTv()) {
            deleteButton.setOnClickListener(v -> onDelete());
            reportButton.setOnClickListener(v -> onReport());
        } else {
            setSupportActionBar(toolbarView);
            if (FloatingNav.isTabEntry(this)) FloatingNav.applyTabOpenTransition(this);
            FloatingNav.setup(this, navigation, R.id.history);
            navReady = true;
        }
        setEmptyContent();
        setRecyclerView();
        getHistory();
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
        if (!isTv()) FloatingNav.setup(this, navigation, R.id.history);
    }

    /**
     * 空态内容：设计文档 §9.9 要求「标题 + 解释 + 一个主动作」。
     *
     * <p>历史页与收藏页一样，新用户第一次进来时必为空。改动前只有一句
     * {@code error_empty}（「这里什麽都没有」），既不解释为什么空，也不给出下一步。
     */
    private void setEmptyContent() {
        progressLayout.setEmptyContent(
                R.string.history_empty_title,
                R.string.history_empty_description,
                R.string.history_empty_action,
                view -> goHome());
    }

    /** 空态主按钮：回点播首页去挑一部。与收藏页/播放页的回首页写法一致。 */
    private void goHome() {
        startActivity(new Intent(this, HomeActivity.class).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void onReport() {
        ViewingReportRangeDialog.create(this)
                .callback(range -> ViewingReportActivity.start(this, range))
                .show();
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
        recycler.setAdapter(mTvAdapter = new HistoryAdapterTv(this));
        mAdapter = mTvAdapter;
        recycler.setLayoutManager(new GridLayoutManager(this, Product.getColumn()));
        recycler.addItemDecoration(new SpaceItemDecoration(Product.getColumn(), 16));
    }

    private void setPhoneRecyclerView() {
        int column = MobileWindow.isWide(this) ? Product.getColumn(this) : 3;
        recycler.setLayoutManager(new GridLayoutManager(this, column));
        recycler.setAdapter(mPhoneAdapter = new HistoryAdapterPhone(this));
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
        mPhoneAdapter.setSize(Product.getSpec(this, column));
    }

    private void getHistory() {
        // 全表查库移后台线程：切页首帧不再被同步 IO 堵住。旧列表先留着显示，
        // 结果回来再 diff 替换，不闪空列表；代次守卫防旧结果覆盖新状态。
        int generation = loadGeneration.incrementAndGet();
        int position = isTv() ? focusedPosition() : RecyclerView.NO_POSITION;
        History focused = position < 0 || position >= mAdapter.getItemCount() ? null : mAdapter.getItem(position);
        Task.submit(() -> {
            List<History> items = History.getForDisplay();
            runOnUiThread(() -> {
                if (generation != loadGeneration.get() || isFinishing() || isDestroyed()) return;
                if (isTv()) {
                    mAdapter.setItems(items, () -> {
                        if (mAdapter.getItemCount() == 0) setDeleteMode(false);
                        else if (focused != null) restoreFocus(reposition(focused, position));
                    });
                } else {
                    mPhoneAdapter.setItems(items, (hasChange) -> {
                        if (hasChange) recycler.scrollToPosition(0);
                        recycler.post(this::updateMarquee);
                    });
                }
            });
        });
    }

    // 刷新会按 createTime 重排，优先按条目身份重新定位；条目已不在新列表里（被别处删掉）
    // 就退回原位置，让焦点留在附近而不是掉给右上角的删除按钮
    private int reposition(History focused, int position) {
        int found = mAdapter.getItems().indexOf(focused);
        if (found >= 0) return found;
        return FocusRestorer.nextPosition(position, mAdapter.getItemCount(), Product.getColumn());
    }

    private int focusedPosition() {
        if (isFinishing() || isDestroyed() || !recycler.hasFocus()) return RecyclerView.NO_POSITION;
        View focus = recycler.getFocusedChild();
        return focus == null ? RecyclerView.NO_POSITION : recycler.getChildAdapterPosition(focus);
    }

    // 只在列表原本持有焦点时恢复：条目被移除时 RecyclerView 已 clearFocus，
    // 焦点被窗口兜底给了右上角的删除按钮，需要主动交回列表
    private void restoreFocus(int position) {
        if (isFinishing() || isDestroyed()) return;
        mFocusRestorer.restore(recycler, position);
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
        SyncDialog.create().history().show(this);
    }

    private void onDelete() {
        if (hasDeleteMode()) {
            new WebHtvAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_delete_record)
                    .setMessage(Setting.isGlobalHistoryEnabled() ? R.string.dialog_delete_global_history : R.string.dialog_delete_history)
                    .setNegativeButton(R.string.dialog_negative, null)
                    .setPositiveButton(R.string.dialog_positive, (dialog, which) -> mAdapter.clear())
                    .show();
        } else if (mAdapter.getItemCount() > 0) {
            setDeleteMode(true);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        if (event.isVod() && mAdapter != null) mAdapter.notifyDataSetChanged();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (event.getType() == RefreshEvent.Type.HISTORY) getHistory();
    }

    private boolean hasDeleteMode() {
        return mTvAdapter != null ? mTvAdapter.isDelete() : mPhoneAdapter.isDelete();
    }

    private void setDeleteMode(boolean delete) {
        if (mTvAdapter != null) mTvAdapter.setDelete(delete);
        else mPhoneAdapter.setDelete(delete);
    }

    @Override
    public void onItemClick(History item) {
        HistoryResumeCoordinator.open(this, item);
    }

    /** TV 侧：diff 挂起时 holder 的绑定下标会失效，退回当前聚焦位置。 */
    @Override
    public void onItemDelete(History item, int position) {
        int target = position >= 0 ? position : focusedPosition();
        mAdapter.remove(item.deleteDisplayItem(), () -> {
            if (mAdapter.getItemCount() == 0) setDeleteMode(false);
            else restoreFocus(FocusRestorer.nextPosition(target, mAdapter.getItemCount(), Product.getColumn()));
        });
    }

    /** 触屏侧：删除后重算跑马灯可见区间。 */
    @Override
    public void onItemDelete(History item) {
        mAdapter.remove(item.deleteDisplayItem(), () -> {
            if (mAdapter.getItemCount() == 0) setDeleteMode(false);
            recycler.post(this::updateMarquee);
        });
    }

    @Override
    public boolean onLongClick() {
        mFocusRestorer.cancel();
        setDeleteMode(!hasDeleteMode());
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (isTv()) return super.onCreateOptionsMenu(menu);
        getMenuInflater().inflate(R.menu.menu_history, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        else if (item.getItemId() == R.id.delete) onDelete();
        else if (item.getItemId() == R.id.sync) onSync();
        else if (item.getItemId() == R.id.report) onReport();
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onStop() {
        mFocusRestorer.cancel();
        super.onStop();
    }

    @Override
    protected void onBackInvoked() {
        mFocusRestorer.cancel();
        if (mAdapter != null && hasDeleteMode()) setDeleteMode(false);
        else super.onBackInvoked();
    }
}
