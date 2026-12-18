package com.fongmi.android.tv.ui.fragment.tv;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.FocusHighlight;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Cache;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentTypeTvBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.activity.HistoryResumeCoordinator;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomRowPresenter;
import com.fongmi.android.tv.ui.custom.CustomScrollerTv;
import com.fongmi.android.tv.ui.custom.CustomSelector;
import com.fongmi.android.tv.ui.fragment.CategoryFilterExtends;
import com.fongmi.android.tv.ui.presenter.FilterPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.common.collect.Lists;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class TypeFragmentTv extends BaseFragment implements CustomScrollerTv.Callback, VodPresenter.OnClickListener, SwipeRefreshLayout.OnRefreshListener {

    private HashMap<String, String> mExtends;
    private FragmentTypeTvBinding mBinding;
    private ArrayObjectAdapter mAdapter;
    private ArrayObjectAdapter mLast;
    private CustomScrollerTv mScroller;
    private SiteViewModel mViewModel;
    private List<Filter> mFilters;
    private Integer pendingContentRow;
    private int contentFocusGeneration;
    private int scrollGeneration;
    private boolean headerVisible;
    private boolean filterVisible;

    public static TypeFragmentTv newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder) {
        return newInstance(key, typeId, style, extend, folder, -1, null, -1);
    }

    public static TypeFragmentTv newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder, int historyResumeCid, String historyResumeKey, int historyResumeTargetCid) {
        Bundle args = new Bundle();
        args.putString("key", key);
        args.putString("typeId", typeId);
        args.putBoolean("folder", folder);
        args.putParcelable("style", style);
        args.putSerializable("extend", extend);
        args.putInt("historyResumeCid", historyResumeCid);
        args.putString("historyResumeKey", historyResumeKey);
        args.putInt("historyResumeTargetCid", historyResumeTargetCid);
        TypeFragmentTv fragment = new TypeFragmentTv();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    private String getTypeId() {
        return getArguments().getString("typeId");
    }

    private boolean isFolder() {
        return getArguments().getBoolean("folder");
    }

    private int getHistoryResumeCid() {
        return getArguments().getInt("historyResumeCid", -1);
    }

    private String getHistoryResumeKey() {
        return getArguments().getString("historyResumeKey");
    }

    private int getHistoryResumeTargetCid() {
        return getArguments().getInt("historyResumeTargetCid", -1);
    }

    private boolean isHistoryResume() {
        return getHistoryResumeCid() >= 0 && getHistoryResumeTargetCid() >= 0 && getHistoryResumeKey() != null && !getHistoryResumeKey().isEmpty();
    }

    private Style getStyle() {
        return isFolder() ? Style.list() : getSite().getStyle(getArguments().getParcelable("style"));
    }

    private HashMap<String, String> getExtend() {
        return (HashMap<String, String>) getArguments().getSerializable("extend");
    }

    private List<Filter> getFilter() {
        return Cache.copy(getTypeId());
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private FolderFragmentTv getParent() {
        return ((FolderFragmentTv) getParentFragment());
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentTypeTvBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mScroller = new CustomScrollerTv(this);
        mExtends = getExtend();
        mFilters = getFilter();
        setRecyclerView();
        setViewModel();
        setFilters();
        getVideo();
    }

    @Override
    protected void initEvent() {
        mBinding.swipeLayout.setOnRefreshListener(this);
        mBinding.recycler.addOnScrollListener(mScroller);
    }

    @SuppressLint("RestrictedApi")
    private void setRecyclerView() {
        CustomSelector selector = new CustomSelector();
        selector.addPresenter(Vod.class, new VodPresenter(this, Style.list()));
        selector.addPresenter(ListRow.class, new CustomRowPresenter(ResUtil.dpOf(R.dimen.webhtv_size_tv_card_gap), this::onContentHorizontalEdge), VodPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(8, FocusHighlight.ZOOM_FACTOR_NONE, HorizontalGridView.FOCUS_SCROLL_ALIGNED, true), FilterPresenter.class);
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mBinding.recycler.setHeader(getActivity(), getParent().getScrollHeaderIds());
        mBinding.recycler.setHeaderVisibilityListener(getParent()::onScrollHeaderVisibilityChanged);
        mBinding.recycler.setVerticalSpacing(ResUtil.dp2px(16));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observe(getViewLifecycleOwner(), this::setAdapter);
        mViewModel.getAction().observe(getViewLifecycleOwner(), result -> Notify.show(result.getMsg()));
    }

    private void setFilters() {
        // 排他同步：copy 带过来的旧高亮必须清掉，只亮 extend 当前值，
        // 否则滑回重建后芯片高亮与列表实际筛选不一致。
        CategoryFilterExtends.syncSelected(mFilters, mExtends);
    }

    private void setClick(ArrayObjectAdapter adapter, String key, Value item) {
        for (int i = 0; i < adapter.size(); i++) ((Value) adapter.get(i)).setSelected(item);
        adapter.notifyArrayItemRangeChanged(0, adapter.size());
        if (item.isSelected()) mExtends.put(key, item.getV());
        else mExtends.remove(key);
        notifyExtendChanged();
        onRefresh();
    }

    /** 回写宿主 adapter 存的 extend：本页被 ViewPager 销毁后滑回按已选筛选恢复。 */
    private void notifyExtendChanged() {
        FolderFragmentTv parent = getParent();
        if (parent != null) parent.onExtendChanged(mExtends);
    }

    private void getVideo() {
        mLast = null;
        checkFilter();
        mScroller.reset();
        getVideo(getTypeId(), "1");
    }

    private void getVideo(String typeId, String page) {
        mViewModel.categoryContent(getKey(), typeId, page, true, mExtends);
    }

    private void setAdapter(Result result) {
        boolean first = mScroller.first();
        boolean flag = mExtends.isEmpty();
        int size = result.getList().size();
        mBinding.progressLayout.showContent(first & flag, size);
        mBinding.swipeLayout.setRefreshing(false);
        mScroller.endLoading(result);
        if (size > 0) {
            addVideo(result);
            applyPendingContentFocus();
        }
    }

    private void addVideo(Result result) {
        Style style = result.getStyle(getStyle());
        if (style.isList()) mAdapter.addAll(mAdapter.size(), result.getList());
        else addGrid(result.getList(), style);
        checkMore();
    }

    private void checkMore() {
        if (mScroller.isDisable() || mAdapter.size() >= 5) return;
        mScroller.checkMore();
    }

    private boolean checkLastSize(List<Vod> items, Style style) {
        if (mLast == null || items.isEmpty()) return false;
        int size = Product.getColumn(style) - mLast.size();
        if (size == 0) return false;
        size = Math.min(size, items.size());
        mLast.addAll(mLast.size(), items.subList(0, size));
        addGrid(items.subList(size, items.size()), style);
        return true;
    }

    private void addGrid(List<Vod> items, Style style) {
        if (checkLastSize(items, style)) return;
        List<ListRow> rows = new ArrayList<>();
        VodPresenter presenter = new VodPresenter(this, style);
        for (List<Vod> part : Lists.partition(items, Product.getColumn(style))) {
            mLast = new ArrayObjectAdapter(presenter);
            mLast.addAll(0, part);
            rows.add(new ListRow(mLast));
        }
        mAdapter.addAll(mAdapter.size(), rows);
    }

    private ListRow getRow(Filter filter) {
        FilterPresenter presenter = new FilterPresenter(filter.getKey());
        ArrayObjectAdapter adapter = new ArrayObjectAdapter(presenter);
        presenter.setOnClickListener((key, item) -> setClick(adapter, key, item));
        adapter.setItems(filter.getValue(), null);
        return new ListRow(adapter);
    }

    private void showFilter() {
        List<ListRow> rows = new ArrayList<>();
        for (Filter filter : mFilters) rows.add(getRow(filter));
        mBinding.recycler.postDelayed(() -> mBinding.recycler.scrollToPosition(0), 48);
        mAdapter.addAll(0, rows);
    }

    private void hideFilter() {
        mAdapter.removeItems(0, mFilters.size());
    }

    public void toggleFilter(boolean visible) {
        if (mFilters.isEmpty()) return;
        this.filterVisible = visible;
        if (visible) showFilter();
        else hideFilter();
    }

    private void checkFilter() {
        int adapterSize = mAdapter.size();
        int filterSize = filterVisible ? mFilters.size() : 0;
        if (adapterSize > filterSize) mAdapter.removeItems(filterSize, mAdapter.size() - filterSize);
        if (adapterSize == 0) mBinding.progressLayout.showProgress();
        else mBinding.swipeLayout.setRefreshing(true);
    }

    public boolean resetFilter() {
        if (mFilters.isEmpty()) return false;
        boolean changed = !mExtends.isEmpty();
        for (Filter filter : mFilters) {
            for (Value value : filter.getValue()) {
                if (value.isSelected()) changed = true;
                value.setSelected(false);
            }
        }
        mExtends.clear();
        // 重置结果（空 extend）也要回写宿主，否则滑回重建又叠加 init 默认。
        if (changed) notifyExtendChanged();
        if (changed) {
            // Rebuilding the rows is what makes the chips render as unselected; skip it when
            // nothing was selected so a no-op long press does not scroll the panel back to row 0.
            if (filterVisible) {
                hideFilter();
                showFilter();
            }
            onRefresh();
            Notify.show(R.string.filter_reset);
        }
        return changed;
    }

    public void onRefresh() {
        getVideo();
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            com.fongmi.android.tv.content.ActionCardHelper.handleAction(requireActivity(), getKey(), item.getAction());
        } else if (item.isFolder()) {
            getParent().openFolder(item.getId(), mExtends);
            headerVisible = mBinding.recycler.isHeaderVisible();
        } else {
            if (getSite().isIndex()) {
                if (isHistoryResume()) HistoryResumeCoordinator.openSearch(requireActivity(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid(), item.getName());
                else com.fongmi.android.tv.ui.helper.ActivityLauncher.startWithKeyword(requireActivity(), "com.fongmi.android.tv.ui.activity.CollectActivity", item.getName());
            } else if (isHistoryResume()) {
                item.setSite(getSite());
                HistoryResumeCoordinator.openSelected(requireActivity(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid(), item);
            } else {
                com.fongmi.android.tv.ui.helper.ActivityLauncher.startEpisode(requireActivity(), "com.fongmi.android.tv.ui.activity.VideoActivity", getKey(), item.getId(), item.getName(), item.getPic(), isFolder() ? item.getName() : null);
            }
        }
    }

    @Override
    public boolean onLongClick(Vod item) {
        if (item.isAction() || item.isFolder()) return false;
        com.fongmi.android.tv.ui.helper.ActivityLauncher.startWithKeyword(requireActivity(), "com.fongmi.android.tv.ui.activity.CollectActivity", item.getName());
        return true;
    }

    @Override
    public boolean onLoadMore(String page) {
        getVideo(getTypeId(), page);
        return true;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            scrollGeneration++;
            contentFocusGeneration++;
            pendingContentRow = null;
            mBinding.recycler.showHeader();
        } else {
            if (headerVisible) mBinding.recycler.showHeader();
            else mBinding.recycler.hideHeader();
            mBinding.recycler.requestFocus();
            applyPendingContentFocus();
        }
    }

    private void onContentHorizontalEdge(boolean towardEnd) {
        int contentRow = getContentRow();
        if (contentRow >= 0) getParent().onContentHorizontalEdge(contentRow, towardEnd);
    }

    private int getContentRow() {
        return mBinding.recycler.getSelectedPosition() - (filterVisible ? mFilters.size() : 0);
    }

    public boolean requestContentFocus() {
        if (mBinding == null || !mBinding.progressLayout.isContent() || mAdapter == null || mAdapter.size() == 0) return false;
        View child = mBinding.recycler.getFocusedChild();
        if (child == null && mBinding.recycler.getChildCount() > 0) child = mBinding.recycler.getChildAt(0);
        if (child != null) return child.requestFocus();
        return mBinding.recycler.requestFocus();
    }

    public void scrollContentToTop() {
        scrollContentToTop(++scrollGeneration);
    }

    public void scrollContentToTop(int generation) {
        if (mBinding == null || mAdapter == null) return;
        int target = filterVisible ? mFilters.size() : 0;
        scrollGeneration = generation;
        mBinding.recycler.post(() -> {
            if (generation != scrollGeneration || mBinding == null || mAdapter == null || mAdapter.size() <= target || !isVisible() || getParentFragment() == null || !getParentFragment().isVisible()) return;
            mBinding.recycler.showHeader();
            mBinding.recycler.scrollToPosition(target);
        });
    }

    public void requestContentFocus(int contentRow) {
        requestContentFocus(contentRow, contentFocusGeneration + 1);
    }

    public void requestContentFocus(int contentRow, int generation) {
        pendingContentRow = Math.max(0, contentRow);
        contentFocusGeneration = generation;
        applyPendingContentFocus();
    }

    public void clearContentFocusRequest() {
        pendingContentRow = null;
        contentFocusGeneration++;
        scrollGeneration++;
    }

    private void applyPendingContentFocus() {
        if (pendingContentRow == null || mBinding == null || mAdapter == null || !mBinding.progressLayout.isContent()) return;
        if (!isVisible() || getParentFragment() == null || !getParentFragment().isVisible()) return;
        int filterOffset = filterVisible ? mFilters.size() : 0;
        int contentCount = mAdapter.size() - filterOffset;
        if (contentCount <= 0) return;
        int target = filterOffset + Math.min(pendingContentRow, contentCount - 1);
        int generation = contentFocusGeneration;
        pendingContentRow = null;
        mBinding.recycler.showHeader();
        mBinding.recycler.setSelectedPosition(target, holder -> focusFirstCard(holder, generation));
    }

    private void focusFirstCard(RecyclerView.ViewHolder holder, int generation) {
        if (generation != contentFocusGeneration || !isVisible() || getParentFragment() == null || !getParentFragment().isVisible()) return;
        if (holder instanceof ItemBridgeAdapter.ViewHolder bridge && bridge.getViewHolder() instanceof ListRowPresenter.ViewHolder row) {
            HorizontalGridView grid = row.getGridView();
            if (grid.getAdapter() != null && grid.getAdapter().getItemCount() > 0) {
                grid.setSelectedPosition(0, item -> {
                    if (generation == contentFocusGeneration && isVisible() && getParentFragment() != null && getParentFragment().isVisible()) item.itemView.requestFocus();
                });
                return;
            }
        }
        holder.itemView.requestFocus();
    }

    @Override
    public void onDestroyView() {
        pendingContentRow = null;
        contentFocusGeneration++;
        scrollGeneration++;
        super.onDestroyView();
    }

}
