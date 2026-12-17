package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodListPhoneBinding;
import com.fongmi.android.tv.databinding.AdapterVodOvalPhoneBinding;
import com.fongmi.android.tv.databinding.AdapterVodRectPhoneBinding;
import com.fongmi.android.tv.ui.base.BaseVodHolderPhone;
import com.fongmi.android.tv.bean.ViewType;
import com.fongmi.android.tv.ui.holder.phone.VodListHolderPhone;
import com.fongmi.android.tv.ui.holder.phone.VodOvalHolderPhone;
import com.fongmi.android.tv.ui.holder.phone.VodRectHolderPhone;

public class VodAdapter extends BaseDiffAdapter<Vod, BaseVodHolderPhone> {

    private final OnClickListener listener;
    private final Style style;
    private final int[] size;

    public VodAdapter(OnClickListener listener, Style style, int[] size) {
        this.listener = listener;
        this.style = style;
        this.size = size;
        setItemMotionEnabled(true);
    }

    public interface OnClickListener {

        void onItemClick(Vod item);

        boolean onLongClick(Vod item);
    }

    public Style getStyle() {
        return style;
    }

    @Override
    public int getItemViewType(int position) {
        return style.getViewType();
    }

    @Override
    public void onBindViewHolder(@NonNull BaseVodHolderPhone holder, int position) {
        holder.initView(getItem(position));
    }

    @Override
    public void onViewRecycled(@NonNull BaseVodHolderPhone holder) {
        super.onViewRecycled(holder);
        holder.unbind();
    }

    @NonNull
    @Override
    public BaseVodHolderPhone onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return switch (viewType) {
            case ViewType.LIST -> new VodListHolderPhone(AdapterVodListPhoneBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener);
            case ViewType.OVAL -> new VodOvalHolderPhone(AdapterVodOvalPhoneBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
            default -> new VodRectHolderPhone(AdapterVodRectPhoneBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
        };
    }
}
