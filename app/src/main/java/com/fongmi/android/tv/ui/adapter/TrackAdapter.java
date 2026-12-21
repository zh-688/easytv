package com.fongmi.android.tv.ui.adapter;

import com.google.android.material.textview.MaterialTextView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.databinding.AdapterTrackPhoneBinding;

import java.util.ArrayList;
import java.util.List;

public class TrackAdapter extends RecyclerView.Adapter<TrackAdapter.ViewHolder> {

    private final OnClickListener listener;
    private final List<Track> mItems;

    public TrackAdapter(OnClickListener listener) {
        this.listener = listener;
        this.mItems = new ArrayList<>();
    }

    public interface OnClickListener {

        void onItemClick(Track item);

        default boolean onItemLongClick(Track item) {
            return false;
        }
    }

    public TrackAdapter addAll(List<Track> items) {
        mItems.addAll(items);
        notifyDataSetChanged();
        return this;
    }



    public void replaceAll(List<Track> items) {
        mItems.clear();
        mItems.addAll(items);
        notifyDataSetChanged();
    }

    public int getSelected() {
        for (int i = 0; i < mItems.size(); i++) if (mItems.get(i).isSelected()) return i;
        return 0;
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
        Track item = mItems.get(position);
        // Same selected marker as the subtitle source picker: pill + check.
        holder.text.setText(item.isSelected() ? item.getName() + "  \u2713" : item.getName());
        holder.text.setActivated(item.isSelected());
    }

    public class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {

        private final MaterialTextView text;

        ViewHolder(@NonNull android.view.View root, MaterialTextView text) {
            super(root);

            itemView.setOnClickListener(this);
            itemView.setOnLongClickListener(view -> {
                int position = getLayoutPosition();
                return position >= 0 && position < mItems.size() && listener.onItemLongClick(mItems.get(position));
            });
            this.text = text;
        }

        @Override
        public void onClick(View view) {
            listener.onItemClick(mItems.get(getLayoutPosition()).toggle());
        }
    }
    private ViewHolder inflate(@NonNull ViewGroup parent) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        
        AdapterTrackPhoneBinding b = AdapterTrackPhoneBinding.inflate(inflater, parent, false);
        return new ViewHolder(b.getRoot(), b.text);
    }
}
