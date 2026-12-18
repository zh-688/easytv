package com.fongmi.android.tv.ui.fragment.phone;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentTransaction;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.databinding.FragmentFolderBinding;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.fragment.CategoryFilterExtends;

import java.util.HashMap;
import java.util.Optional;

public class FolderFragmentPhone extends BaseFragment {

    /**
     * 宿主（VodFragment 的 PageAdapter）持有已选筛选 extend：本页被 ViewPager
     * 销毁后滑回时 initView 向宿主索取，而不是只按 init 重建——否则列表未筛选、
     * 筛选弹窗却还高亮旧选项。宿主未实现时退回 init 默认（单页 FolderActivity）。
     */
    public interface ExtendHost {

        /** 已存 extend（校验后副本）；从未选过返回 null，调用方用 init 默认。 */
        HashMap<String, String> getCategoryExtend(String siteKey, Class type);

        void onCategoryExtendChanged(String siteKey, Class type, HashMap<String, String> extend);
    }

    private Class mType;

    public static FolderFragmentPhone newInstance(String key, Class type, int y) {
        return newInstance(key, type, y, -1, null, -1);
    }

    public static FolderFragmentPhone newInstance(String key, Class type, int y, int historyResumeCid, String historyResumeKey, int historyResumeTargetCid) {
        Bundle args = new Bundle();
        args.putInt("y", y);
        args.putString("key", key);
        args.putParcelable("type", type);
        args.putInt("historyResumeCid", historyResumeCid);
        args.putString("historyResumeKey", historyResumeKey);
        args.putInt("historyResumeTargetCid", historyResumeTargetCid);
        FolderFragmentPhone fragment = new FolderFragmentPhone();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    public Class getType() {
        return getArguments().getParcelable("type");
    }

    private int getY() {
        return getArguments().getInt("y");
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

    private androidx.fragment.app.Fragment getParent() {
        return getParentFragment();
    }

    private TypeFragmentPhone getChild() {
        return (TypeFragmentPhone) getChildFragmentManager().findFragmentById(R.id.container);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return FragmentFolderBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mType = getType();
        // 分类页被 ViewPager 销毁后滑回时，savedState 会恢复子 fragment 和
        // 打开文件夹的 backstack，但这里每次都重置回根分类；先清掉恢复的
        // backstack，否则 canBack() 为真、按返回会 pop 出已被 replace 掉的旧页。
        getChildFragmentManager().popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE);
        getChildFragmentManager().beginTransaction().replace(R.id.container, TypeFragmentPhone.newInstance(getKey(), mType.getTypeId(), mType.getStyle(), getExtend(), mType.isFolder(), getY(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid())).commit();
    }

    private ExtendHost getExtendHost() {
        if (getParentFragment() instanceof ExtendHost host) return host;
        return getActivity() instanceof ExtendHost host ? host : null;
    }

    private HashMap<String, String> getExtend() {
        ExtendHost host = getExtendHost();
        HashMap<String, String> extend = host == null ? null : host.getCategoryExtend(getKey(), mType);
        if (extend == null) extend = CategoryFilterExtends.initial(mType.getFilters());
        // 高亮与实际 extend 对齐：清掉旧选中（旧代码只 setSelected(init) 不清，
        // 滑回后弹窗会同时高亮旧选项和 init）。
        CategoryFilterExtends.syncSelected(mType.getFilters(), extend);
        return extend;
    }

    /** 子页筛选变化后回写宿主，销毁重建时按已选筛选恢复。 */
    public void onExtendChanged(HashMap<String, String> extend) {
        ExtendHost host = getExtendHost();
        if (host != null && mType != null) host.onCategoryExtendChanged(getKey(), mType, extend);
    }

    public void openFolder(String typeId, HashMap<String, String> extend) {
        TypeFragmentPhone next = TypeFragmentPhone.newInstance(getKey(), typeId, mType.getStyle(), extend, mType.isFolder(), getY(), getHistoryResumeCid(), getHistoryResumeKey(), getHistoryResumeTargetCid());
        FragmentTransaction ft = getChildFragmentManager().beginTransaction();
        Optional.ofNullable(getChild()).ifPresent(ft::hide);
        ft.add(R.id.container, next);
        ft.addToBackStack(null);
        ft.commit();
    }

    /** 父 VodFragment 仍在 app/src/mobile 源集，用反射取结果，避免 main 依赖 flavour 类。 */
    public Result getResult() {
        try {
            Object parent = getParentFragment();
            if (parent == null) return new Result();
            Object r = parent.getClass().getMethod("getResult").invoke(parent);
            return r instanceof Result result ? result : new Result();
        } catch (Throwable ignored) {
            return new Result();
        }
    }

    public void onRefresh() {
        Optional.ofNullable(getChild()).ifPresent(TypeFragmentPhone::onRefresh);
    }

    public void scrollToTop() {
        Optional.ofNullable(getChild()).ifPresent(TypeFragmentPhone::scrollToTop);
    }

    public void setFilter(String key, Value value) {
        Optional.ofNullable(getChild()).ifPresent(f -> f.setFilter(key, value));
    }

    public boolean canBack() {
        return getChildFragmentManager().getBackStackEntryCount() > 0;
    }

    public void goBack() {
        getChildFragmentManager().popBackStack();
    }
}
