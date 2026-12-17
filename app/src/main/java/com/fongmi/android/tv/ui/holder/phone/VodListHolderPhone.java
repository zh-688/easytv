package com.fongmi.android.tv.ui.holder.phone;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodListPhoneBinding;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseVodHolderPhone;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.ResUtil;

public class VodListHolderPhone extends BaseVodHolderPhone {

    private final VodAdapter.OnClickListener listener;
    private final AdapterVodListPhoneBinding binding;

    public VodListHolderPhone(@NonNull AdapterVodListPhoneBinding binding, VodAdapter.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.remark.setText(item.getRemarks());
        binding.name.setVisibility(item.getNameVisible());
        binding.remark.setVisibility(item.getRemarkVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
        marqueeIfOverflow(binding.name);
        binding.remark.setSelected(false);
        int side = ResUtil.dp2px(40);
        ImgUtil.load(item.getName(), item.getPic(), binding.image, side, side);
    }

    @Override
    public void unbind() {
        Glide.with(binding.image).clear(binding.image);
    }
}
