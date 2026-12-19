package com.fongmi.android.tv.ui.adapter;

import androidx.appcompat.widget.AppCompatImageView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.bean.Live;
import com.google.android.material.textview.MaterialTextView;
import com.fongmi.android.tv.databinding.AdapterLivePhoneBinding;

import java.util.List;

public class LiveAdapter extends RecyclerView.Adapter<LiveAdapter.ViewHolder> {

    private final OnClickListener listener;
    private final List<Live> mItems;
    private boolean action;

    public LiveAdapter(OnClickListener listener) {
        this.listener = listener;
        this.mItems = LiveConfig.get().getLives();
    }

    public interface OnClickListener {

        void onItemClick(Live item);

        void onBootClick(int position, Live item);

        void onPassClick(int position, Live item);

        boolean onBootLongClick(Live item);

        boolean onPassLongClick(Live item);
    }

    public void setAction(boolean action) {
        this.action = action;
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
        Live item = mItems.get(position);
        holder.text.setText(item.getDisplayName());
        holder.text.setSelected(item.isSelected());
        holder.boot.setImageResource(item.getBootIcon());
        holder.pass.setImageResource(item.getPassIcon());
        holder.boot.setVisibility(action ? View.VISIBLE : View.GONE);
        holder.pass.setVisibility(action ? View.VISIBLE : View.GONE);
        holder.text.setOnClickListener(v -> listener.onItemClick(item));
        holder.boot.setOnClickListener(v -> listener.onBootClick(position, item));
        holder.pass.setOnClickListener(v -> listener.onPassClick(position, item));
        holder.boot.setOnLongClickListener(v -> listener.onBootLongClick(item));
        holder.pass.setOnLongClickListener(v -> listener.onPassLongClick(item));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AppCompatImageView boot;
        private final AppCompatImageView pass;
        private final MaterialTextView text;

        ViewHolder(@NonNull android.view.View root, AppCompatImageView boot, AppCompatImageView pass, MaterialTextView text) {
            super(root);
            this.boot = boot;
            this.pass = pass;
            this.text = text;
        }
    }
    private ViewHolder inflate(@NonNull ViewGroup parent) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        
        AdapterLivePhoneBinding b = AdapterLivePhoneBinding.inflate(inflater, parent, false);
        return new ViewHolder(b.getRoot(), b.boot, b.pass, b.text);
    }
}
