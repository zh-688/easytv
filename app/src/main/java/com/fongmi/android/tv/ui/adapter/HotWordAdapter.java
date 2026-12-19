package com.fongmi.android.tv.ui.adapter;

import android.view.View;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Word;
import com.google.android.material.textview.MaterialTextView;
import com.fongmi.android.tv.databinding.AdapterSearchHotWordPhoneBinding;

public class HotWordAdapter extends BaseDiffAdapter<Word.Data, HotWordAdapter.ViewHolder> {

    private final WordAdapter.OnClickListener listener;

    public HotWordAdapter(WordAdapter.OnClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return inflate(parent);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Word.Data item = getItem(position);
        holder.text.setText(item.getTitle());
        holder.text.setOnClickListener(v -> listener.onItemClick(item.getTitle()));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final MaterialTextView text;

        public ViewHolder(@NonNull android.view.View root, MaterialTextView text) {
            super(root);
            this.text = text;
        }
    }
    private ViewHolder inflate(@NonNull ViewGroup parent) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        
        AdapterSearchHotWordPhoneBinding b = AdapterSearchHotWordPhoneBinding.inflate(inflater, parent, false);
        return new ViewHolder(b.getRoot(), b.text);
    }
}
