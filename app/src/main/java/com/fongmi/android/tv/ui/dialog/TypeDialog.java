package com.fongmi.android.tv.ui.dialog;

import androidx.fragment.app.Fragment;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.databinding.DialogTypeBinding;
import com.fongmi.android.tv.ui.adapter.TypeDialogAdapter;
import com.fongmi.android.tv.ui.adapter.phone.TypeAdapterPhone;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.flexbox.FlexDirection;
import com.google.android.flexbox.FlexWrap;
import com.google.android.flexbox.FlexboxLayoutManager;
import com.google.android.flexbox.JustifyContent;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/** 分类展开：居中浅色卡片（与站点选择器同风格），不再是底部面板。 */
public class TypeDialog extends BaseAlertDialog implements TypeAdapterPhone.OnClickListener {

    private DialogTypeBinding binding;
    private TypeAdapterPhone.OnClickListener listener;
    private List<Class> items;

    public static TypeDialog create() {
        return new TypeDialog();
    }

    public TypeDialog items(List<Class> items) {
        this.items = items;
        return this;
    }

    public void show(Fragment fragment) {
        for (Fragment child : fragment.getChildFragmentManager().getFragments()) if (child instanceof TypeDialog) return;
        this.listener = (TypeAdapterPhone.OnClickListener) fragment;
        show(fragment.getChildFragmentManager(), null);
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogTypeBinding.inflate(getLayoutInflater());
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
        int ratio = ResUtil.isLand(requireContext()) ? 78 : 72;
        binding.recycler.setMaxHeight(ResUtil.getScreenHeight(requireContext()) * ratio / 100);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.setItemAnimator(null);
        FlexboxLayoutManager manager = new FlexboxLayoutManager(requireContext(), FlexDirection.ROW);
        manager.setFlexWrap(FlexWrap.WRAP);
        // 面板定宽而每行芯片总宽不定，行居中使左右余量均分，否则余量全堆右侧偏左。
        manager.setJustifyContent(JustifyContent.CENTER);
        binding.recycler.setLayoutManager(manager);
        binding.recycler.setAdapter(new TypeDialogAdapter(this, items));
    }

    @Override
    public void onItemClick(int position, Class item) {
        dismiss();
        listener.onItemClick(position, item);
    }
}
