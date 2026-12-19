package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.App;
import com.google.android.material.textview.MaterialTextView;
import com.fongmi.android.tv.databinding.AdapterSearchRecordPhoneBinding;
import com.github.catvod.utils.Prefers;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;

public class RecordAdapter extends RecyclerView.Adapter<RecordAdapter.ViewHolder> {

    /**
     * 搜索历史键名。
     *
     * <p>直接用 {@code Prefers} 而不经设置门面：门面的 get/putKeyword 本身就是对
     * {@code Prefers} 的一行转发，adapter 只为读写一个字符串就把整条 UI → 门面 → Prefers
     * 链路拉了进来。键名与设置的实现保持一致，这里是同一个字面量。
     */
    private static final String KEY = "keyword";

    private final OnClickListener listener;
    private final List<String> mItems;

    public RecordAdapter(OnClickListener listener) {
        this.listener = listener;
        this.mItems = getItems();
        this.listener.onDataChanged(mItems.size());
    }

    public interface OnClickListener {

        void onItemClick(String text);

        void onDataChanged(int size);
    }

    private List<String> getItems() {
        if (Prefers.getString(KEY).isEmpty()) return new ArrayList<>();
        return App.gson().fromJson(Prefers.getString(KEY), TypeToken.getParameterized(List.class, String.class).getType());
    }

    private void checkToAdd(String item) {
        mItems.remove(item);
        mItems.add(0, item);
        if (mItems.size() > 10) mItems.remove(10);
    }

    public void add(String item) {
        checkToAdd(item);
        notifyDataSetChanged();
        listener.onDataChanged(getItemCount());
        Prefers.put(KEY, App.gson().toJson(mItems));
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return inflate(parent);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String text = mItems.get(position);
        holder.text.setText(text);
        holder.text.setOnClickListener(v -> listener.onItemClick(text));
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements View.OnLongClickListener {

        private final MaterialTextView text;

        ViewHolder(@NonNull android.view.View root, MaterialTextView text) {
            super(root);
            itemView.setOnLongClickListener(this);
            this.text = text;
        }

        @Override
        public boolean onLongClick(View v) {
            mItems.remove(getLayoutPosition());
            notifyItemRemoved(getLayoutPosition());
            listener.onDataChanged(getItemCount());
            Prefers.put(KEY, App.gson().toJson(mItems));
            return true;
        }
    }
    private ViewHolder inflate(@NonNull ViewGroup parent) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        
        AdapterSearchRecordPhoneBinding b = AdapterSearchRecordPhoneBinding.inflate(inflater, parent, false);
        return new ViewHolder(b.getRoot(), b.text);
    }
}
