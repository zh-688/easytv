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
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.databinding.ActivityHistoryPhoneBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.adapter.BaseDiffAdapter;
import com.fongmi.android.tv.ui.adapter.HistoryAdapterPhone;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.custom.FocusRestorer;
import com.fongmi.android.tv.ui.custom.ProgressLayout;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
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
 *   <li><b>TV</b>：内联的删除按钮、{@link FocusRestorer} 在列表刷新后按条目身份恢复焦点、
 *       删除时携带 holder 下标。</li>
 *   <li><b>触屏</b>：Toolbar 菜单（删除）、跑马灯控制、列数统一走
 *       {@code Product.getColumn(this)}（与收藏页一致，大屏竖屏不再写死 3 列）。</li>
 * </ul>
 *
 * <p>两者共用列表装载、空态、删除确认与事件订阅，这些逐字相同，只写一次。
 * Activity 是 Manifest 组件，单份 main 清单只声明一次 {@code .ui.activity.HistoryActivity}。
 */
public class HistoryActivity extends BaseActivity implements HistoryAdapterPhone.OnClickListener {

    private RecyclerView recycler;
    private ProgressLayout progressLayout;
    private Toolbar toolbarView;
    private BottomNavigationView navigation;
    /** initView 已建过底栏：紧接着的首次 onResume 不必重建（之后返回仍要同步显隐/排序）。 */
    private boolean navReady;
    private View deleteButton;
    private final FocusRestorer mFocusRestorer = new FocusRestorer();

    /** 两侧适配器的公共父类型。 */
    private BaseDiffAdapter<History, ?> mAdapter;
    private HistoryAdapterPhone mPhoneAdapter;
    /** 异步查库代次：只接受最新一次结果，旧结果不覆盖删除/刷新后的列表。 */
    private final AtomicInteger loadGeneration = new AtomicInteger();

    /**
     * 普通入口（顶部快捷入口的最近观看等）：走二级页动画（默认纯淡入，
     * 旧页不透明垫底不透底不闪，Aurora 2026-12-18 报告的闪烁即全局转场
     * 两页半透明所致）。
     */
    public static void start(Activity activity) {
        FloatingNav.startPage(activity, new Intent(activity, HistoryActivity.class));
    }

    /** 底栏胶囊互跳进入：底栏切换动画（见 {@link FloatingNav#startTab}）。 */
    public static void startTab(Activity activity) {
        FloatingNav.startTab(activity, new Intent(activity, HistoryActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        ActivityHistoryPhoneBinding phone = ActivityHistoryPhoneBinding.inflate(getLayoutInflater());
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
            FloatingNav.setup(this, navigation, R.id.history);
            navReady = true;
        }
        setEmptyContent();
        setRecyclerView();
        getHistory();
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
        FloatingNav.setup(this, navigation, R.id.history);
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

    private void setRecyclerView() {
        recycler.setHasFixedSize(true);
        setPhoneRecyclerView();
        // 列表数量变化后统一驱动状态机（BaseDiffAdapter 的钩子）：注册一次，之后无论从哪条
        // 路径改动列表（单条删除、删除全部、刷新）状态都会跟着列表走，宿主不可能再忘。
        mAdapter.setOnCountChanged(count -> progressLayout.showContent(true, count));
    }

    private void setPhoneRecyclerView() {
        int column = Product.getColumn(this);
        recycler.setLayoutManager(new GridLayoutManager(this, column));
        recycler.setAdapter(mPhoneAdapter = new HistoryAdapterPhone(this));
        mAdapter = mPhoneAdapter;
        mPhoneAdapter.setSize(Product.getSpec(this, column));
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

    private void getHistory() {
        // 全表查库移后台线程：切页首帧不再被同步 IO 堵住。旧列表先留着显示，
        // 结果回来再 diff 替换，不闪空列表；代次守卫防旧结果覆盖新状态。
        int generation = loadGeneration.incrementAndGet();
        int position = RecyclerView.NO_POSITION;
        History focused = position < 0 || position >= mAdapter.getItemCount() ? null : mAdapter.getItem(position);
        Task.submit(() -> {
            List<History> items = History.getForDisplay();
            runOnUiThread(() -> {
                if (generation != loadGeneration.get() || isFinishing() || isDestroyed()) return;
                mPhoneAdapter.setItems(items, (hasChange) -> {
                    if (hasChange) recycler.scrollToPosition(0);
                });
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



    private void onDelete() {
        if (hasDeleteMode()) {
            new WebHtvAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_delete_record)
                    .setMessage(Setting.isGlobalHistoryEnabled() ? R.string.dialog_delete_global_history : R.string.dialog_delete_history)
                    .setNegativeButton(R.string.dialog_negative, null)
                    .setDestructivePositiveButton(R.string.setting_delete, (dialog, which) -> mAdapter.clear())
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
        return mPhoneAdapter.isDelete();
    }

    private void setDeleteMode(boolean delete) {
        mPhoneAdapter.setDelete(delete);
    }

    @Override
    public void onItemClick(History item) {
        HistoryResumeCoordinator.open(this, item);
    }

    /** 触屏侧删除。 */
    @Override
    public void onItemDelete(History item) {
        mAdapter.remove(item.deleteDisplayItem(), () -> {
            if (mAdapter.getItemCount() == 0) setDeleteMode(false);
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
        getMenuInflater().inflate(R.menu.menu_history, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        else if (item.getItemId() == R.id.delete) onDelete();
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
