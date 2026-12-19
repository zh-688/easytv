package com.fongmi.android.tv.ui.adapter;

import android.view.View;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.databinding.AdapterQualityPhoneBinding;

public class QualityAdapter extends RecyclerView.Adapter<QualityAdapter.ViewHolder> {

    private final OnClickListener listener;
    private Result result;
    private int position;

    public QualityAdapter(OnClickListener listener) {
        this.listener = listener;
        this.result = Result.empty();
    }

    public interface OnClickListener {

        void onItemClick(Result result);
    }

    public void addAll(Result result) {
        this.result = result;
        notifyDataSetChanged();
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = Math.max(position, 0);
        if (getItemCount() == 0) return;
        result.getUrl().set(this.position);
        this.position = Math.max(result.getUrl().getPosition(), 0);
        notifyItemRangeChanged(0, getItemCount());
    }

    @Override
    public int getItemCount() {
        return result.getUrl().getValues().size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        
        AdapterQualityPhoneBinding phone = AdapterQualityPhoneBinding.inflate(inflater, parent, false);
        return new ViewHolder(phone.getRoot(), phone.text);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.text.setText(result.getUrl().n(position));
        holder.text.setOnClickListener(v -> onItemClick(position));
        holder.text.setSelected(result.getUrl().getPosition() == position);
    }

    private void onItemClick(int position) {
        setPosition(position);
        listener.onItemClick(result);
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final TextView text;

        ViewHolder(@NonNull android.view.View itemView, @NonNull TextView text) {
            super(itemView);
            this.text = text;
        }
    }
}
