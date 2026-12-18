package com.fongmi.android.tv.ui.fragment.tv;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentTransaction;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Cache;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.databinding.FragmentFolderBinding;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.fragment.CategoryFilterExtends;

import java.util.HashMap;
import java.util.List;
import java.util.Optional;

public class FolderFragmentTv extends BaseFragment {

    public interface FilterHost {

        void closeFilter();
    }

    /**
     * 宿主（VodActivity 的 PageAdapter / HomeActivityTv）持有已选筛选 extend：
     * 本页被 ViewPager 销毁后滑回时 initView 向宿主索取，而不是只按 init 重建
     * ——否则列表未筛选、筛选芯片却还高亮旧选项。宿主未实现时退回 init 默认。
     */
    public interface ExtendHost {

        /** 已存 extend（校验后副本）；从未选过返回 null，调用方用 init 默认。 */
        HashMap<String, String> getCategoryExtend(String siteKey, Class type);

        void onCategoryExtendChanged(String siteKey, Class type, HashMap<String, String> extend);
    }

    public interface ScrollHeaderHost {

        int[] getScrollHeaderIds();

        void onScrollHeaderVisibilityChanged(boolean visible);
    }

    public interface CategoryEdgeHost {

        void onCategoryContentHorizontalEdge(Class item, int contentRow, boolean towardEnd);
    }

    private FragmentFolderBinding mBinding;
    private Boolean pendingFilterVisible;
    private Integer pendingContentRow;
    private boolean pendingScrollToTop;
    private int focusGeneration;
    private int scrollGeneration;
    private Class mType;

    public static FolderFragmentTv newInstance(String key, Class type) {
        return newInstance(key, type, -1, null, -1);
    }

    public static FolderFragmentTv newInstance(String key, Class type, int historyResumeCid, String historyResumeKey, int historyResumeTargetCid) {
        Bundle args = new Bundle();
        args.putString("key", key);
        args.putParcelable("type", type);
        args.putInt("historyResumeCid", historyResumeCid);
        args.putString("historyResumeKey", historyResumeKey);
        args.putInt("historyResumeTargetCid", historyResumeTargetCid);
        FolderFragmentTv fragment = new FolderFragmentTv();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    public Class getType() {
        return getArguments().getParcelable("type");
    }

    public int getHistoryResumeCid() {
        return getArguments().getInt("historyResumeCid", -1);
    }

    public String getHistoryResumeKey() {
        return getArguments().getString("historyResumeKey");
    }

    public int getHistoryResumeTargetCid() {
        return getArguments().getInt("historyResumeTargetCid", -1);
    }

    private TypeFragmentTv getChild() {
        return (TypeFragmentTv) getChildFragmentManager().findFragmentById(R.id.container);
    }

    private FilterHost getParent() {
        return getActivity() instanceof FilterHost host ? host : null;
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentFolderBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mType = getType();
        // 分类页被 ViewPager 销毁后滑回时，savedState 会恢复子 fragment 和
        // 打开文件夹的 backstack，但这里每次都重置回根分类；先清掉恢复的
        // backstack，否则 canBack() 为真、按返回会 pop 出已被 replace 掉的旧页。
        getChildFragmentManager().popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE);
        FragmentTransaction transaction = getChildFragmentManager().beginTransaction().replace(R.id.container, TypeFragmentTv.newInstance(getKey(), mType.getTypeId(), mType.getStyle(), getExtend(), mType.isFolder(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid()));
        transaction.runOnCommit(this::applyPendingFilter);
        transaction.runOnCommit(this::applyPendingContentFocus);
        transaction.runOnCommit(this::applyPendingScrollToTop);
        transaction.commit();
    }

    /** 筛选定义数据源与筛选 UI 一致：Cache 有就用 Cache，没有退回 Class 自带。 */
    public static List<Filter> filtersOf(Class type) {
        List<Filter> filters = Cache.get(type);
        return filters.isEmpty() ? type.getFilters() : filters;
    }

    private ExtendHost getExtendHost() {
        return getActivity() instanceof ExtendHost host ? host : null;
    }

    private HashMap<String, String> getExtend() {
        ExtendHost host = getExtendHost();
        HashMap<String, String> extend = host == null ? null : host.getCategoryExtend(getKey(), mType);
        if (extend == null) extend = CategoryFilterExtends.initial(Cache.get(mType));
        // 高亮与实际 extend 对齐：Cache 里的旧选中不清，子页 copy 出去会假高亮。
        CategoryFilterExtends.syncSelected(filtersOf(mType), extend);
        return extend;
    }

    /** 子页筛选变化后回写宿主，销毁重建时按已选筛选恢复。 */
    public void onExtendChanged(HashMap<String, String> extend) {
        ExtendHost host = getExtendHost();
        if (host != null && mType != null) host.onCategoryExtendChanged(getKey(), mType, extend);
    }

    public void openFolder(String typeId, HashMap<String, String> extend) {
        TypeFragmentTv next = TypeFragmentTv.newInstance(getKey(), typeId, mType.getStyle(), extend, mType.isFolder(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid());
        FragmentTransaction ft = getChildFragmentManager().beginTransaction();
        Optional.ofNullable(getParent()).ifPresent(FilterHost::closeFilter);
        Optional.ofNullable(getChild()).ifPresent(ft::hide);
        ft.add(R.id.container, next);
        ft.addToBackStack(null);
        ft.commit();
    }

    public void toggleFilter(boolean visible) {
        pendingFilterVisible = visible;
        applyPendingFilter();
    }

    private void applyPendingFilter() {
        if (pendingFilterVisible == null) return;
        TypeFragmentTv child = getChild();
        if (child == null) return;
        child.toggleFilter(pendingFilterVisible);
        pendingFilterVisible = null;
    }

    public int[] getScrollHeaderIds() {
        return getActivity() instanceof ScrollHeaderHost host ? host.getScrollHeaderIds() : new int[]{R.id.recycler};
    }

    public void onScrollHeaderVisibilityChanged(boolean visible) {
        if (getActivity() instanceof ScrollHeaderHost host) host.onScrollHeaderVisibilityChanged(visible);
    }

    public void onContentHorizontalEdge(int contentRow, boolean towardEnd) {
        if (getChildFragmentManager().getBackStackEntryCount() > 0) return;
        if (getActivity() instanceof CategoryEdgeHost host) host.onCategoryContentHorizontalEdge(mType, contentRow, towardEnd);
    }

    public boolean requestContentFocus() {
        TypeFragmentTv child = getChild();
        return child != null && child.requestContentFocus();
    }

    public void requestContentFocus(int contentRow) {
        requestContentFocus(contentRow, ++focusGeneration);
    }

    public void requestContentFocus(int contentRow, int generation) {
        pendingContentRow = Math.max(0, contentRow);
        focusGeneration = generation;
        applyPendingContentFocus();
    }

    private void applyPendingContentFocus() {
        if (pendingContentRow == null) return;
        TypeFragmentTv child = getChild();
        if (child == null) return;
        child.requestContentFocus(pendingContentRow, focusGeneration);
        pendingContentRow = null;
    }

    public void scrollContentToTop() {
        scrollContentToTop(++scrollGeneration);
    }

    public void scrollContentToTop(int generation) {
        pendingScrollToTop = true;
        scrollGeneration = generation;
        applyPendingScrollToTop();
    }

    private void applyPendingScrollToTop() {
        if (!pendingScrollToTop) return;
        TypeFragmentTv child = getChild();
        if (child == null) return;
        child.scrollContentToTop(scrollGeneration);
        pendingScrollToTop = false;
    }

    public void clearContentFocusRequest() {
        pendingContentRow = null;
        pendingScrollToTop = false;
        focusGeneration++;
        scrollGeneration++;
        TypeFragmentTv child = getChild();
        if (child != null) child.clearContentFocusRequest();
    }

    public void onRefresh() {
        Optional.ofNullable(getChild()).ifPresent(TypeFragmentTv::onRefresh);
    }

    public boolean resetFilter() {
        TypeFragmentTv child = getChild();
        return child != null && child.resetFilter();
    }

    public boolean canBack() {
        return getChildFragmentManager().getBackStackEntryCount() > 0;
    }

    public void goBack() {
        getChildFragmentManager().popBackStack();
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);
        if (mBinding != null && !isVisibleToUser) {
            clearContentFocusRequest();
            Optional.ofNullable(getChild()).ifPresent(f -> f.setUserVisibleHint(false));
        }
    }

    @Override
    public void onDestroyView() {
        clearContentFocusRequest();
        super.onDestroyView();
    }
}
