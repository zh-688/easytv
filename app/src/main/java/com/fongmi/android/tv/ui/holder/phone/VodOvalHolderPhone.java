package com.fongmi.android.tv.ui.holder.phone;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodOvalPhoneBinding;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseVodHolderPhone;
import com.fongmi.android.tv.utils.ImgUtil;

public class VodOvalHolderPhone extends BaseVodHolderPhone {

    private final VodAdapter.OnClickListener listener;
    private int[] size;
    private final AdapterVodOvalPhoneBinding binding;

    public VodOvalHolderPhone(@NonNull AdapterVodOvalPhoneBinding binding, VodAdapter.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    public VodOvalHolderPhone size(int[] size) {
        this.size = size;
        binding.image.getLayoutParams().width = size[0];
        binding.image.getLayoutParams().height = size[1];
        return this;
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.name.setVisibility(item.getNameVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
        marqueeIfOverflow(binding.name);
        if (size != null) ImgUtil.load(item.getName(), item.getPic(), binding.image, size[0], size[1]);
        else ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    @Override
    public void unbind() {
        Glide.with(binding.image).clear(binding.image);
    }
}
