package com.fongmi.android.tv.ui.base;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Vod;

public abstract class BaseVodHolderPhone extends RecyclerView.ViewHolder {

    public BaseVodHolderPhone(@NonNull View itemView) {
        super(itemView);
    }


    public abstract void initView(Vod item);

    public abstract void unbind();
}
