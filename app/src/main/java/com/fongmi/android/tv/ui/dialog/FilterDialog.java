package com.fongmi.android.tv.ui.dialog;

import androidx.fragment.app.Fragment;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.databinding.DialogFilterBinding;
import com.fongmi.android.tv.impl.FilterListener;
import com.fongmi.android.tv.ui.adapter.FilterAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.fongmi.android.tv.utils.ResUtil;

import java.util.List;

/** 筛选：居中浅色卡片（与站点选择器同风格），不再是底部面板。 */
public class FilterDialog extends BaseAlertDialog {

    private DialogFilterBinding binding;
    private FilterListener<Value> listener;
    private List<Filter> filter;

    public static FilterDialog create() {
        return new FilterDialog();
    }

    public FilterDialog filter(List<Filter> filter) {
        this.filter = filter;
        return this;
    }

    public void show(Fragment fragment) {
        for (Fragment f : fragment.getChildFragmentManager().getFragments()) if (f instanceof FilterDialog) return;
        this.listener = (FilterListener) fragment;
        show(fragment.getChildFragmentManager(), null);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogFilterBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return builder().setView(getBinding().getRoot());
    }

    @Override
    public void onStart() {
        super.onStart();
        setContentWidth();
    }

    @Override
    protected void initView() {
        // 上下滚动，尽量多显示：最高占屏高 78%。
        binding.recycler.setMaxHeight(ResUtil.getScreenHeight(requireContext()) * 78 / 100);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.setAdapter(new FilterAdapter(listener, filter));
    }
}
