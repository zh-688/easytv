package com.fongmi.android.tv.ui.holder.phone;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodRectPhoneBinding;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseVodHolderPhone;
import com.fongmi.android.tv.utils.ImgUtil;

public class VodRectHolderPhone extends BaseVodHolderPhone {

    private final VodAdapter.OnClickListener listener;
    private int[] size;
    private final AdapterVodRectPhoneBinding binding;

    public VodRectHolderPhone(@NonNull AdapterVodRectPhoneBinding binding, VodAdapter.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    public VodRectHolderPhone size(int[] size) {
        this.size = size;
        binding.image.getLayoutParams().height = size[1];
        binding.getRoot().getLayoutParams().width = size[0];
        return this;
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.year.setText(item.getYear());
        binding.site.setText(item.getSiteName());
        binding.remark.setText(item.getRemarks());
        binding.site.setVisibility(item.getSiteVisible());
        binding.name.setVisibility(item.getNameVisible());
        binding.year.setVisibility(item.getYearVisible());
        binding.remark.setVisibility(item.getRemarkVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
        marqueeIfOverflow(binding.name);
        binding.remark.setSelected(false);
        if (size != null) ImgUtil.load(item.getName(), item.getPic(), binding.image, size[0], size[1]);
        else ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    @Override
    public void unbind() {
        Glide.with(binding.image).clear(binding.image);
    }
}
