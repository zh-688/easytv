package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.databinding.AdapterFilterPhoneBinding;
import com.fongmi.android.tv.impl.FilterListener;
import com.fongmi.android.tv.bean.Value;

import com.google.android.flexbox.FlexDirection;
import com.google.android.flexbox.FlexWrap;
import com.google.android.flexbox.FlexboxLayoutManager;
import com.google.android.flexbox.JustifyContent;

import java.util.List;

public class FilterAdapter extends RecyclerView.Adapter<FilterAdapter.ViewHolder> {

    private final FilterListener<Value> listener;
    private final List<Filter> mItems;

    public FilterAdapter(FilterListener<Value> listener, List<Filter> items) {
        this.listener = listener;
        this.mItems = items;
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(AdapterFilterPhoneBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Filter item = mItems.get(position);
        // 筛选组内芯片换行排布，外层上下滚动（不再左右滑）。
        FlexboxLayoutManager manager = new FlexboxLayoutManager(holder.binding.recycler.getContext(), FlexDirection.ROW);
        manager.setFlexWrap(FlexWrap.WRAP);
        // 与分类弹窗一致：行居中，左右余量均分。
        manager.setJustifyContent(JustifyContent.CENTER);
        holder.binding.recycler.setLayoutManager(manager);
        holder.binding.recycler.setNestedScrollingEnabled(false);
        holder.binding.recycler.setHasFixedSize(false);
        holder.binding.recycler.setItemAnimator(null);
        holder.binding.recycler.setAdapter(new ValueAdapter(listener, item));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterFilterPhoneBinding binding;

        ViewHolder(@NonNull AdapterFilterPhoneBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}