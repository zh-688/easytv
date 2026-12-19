package com.fongmi.android.tv.ui.adapter.tv;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.databinding.AdapterEpisodeBinding;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.utils.EpisodeTitleCompact;
import com.fongmi.android.tv.utils.EpisodeTitleFormatter;
import com.fongmi.android.tv.utils.ResUtil;

import java.util.ArrayList;
import java.util.List;

public class EpisodeAdapterTv extends RecyclerView.Adapter<EpisodeAdapterTv.ViewHolder> {

    private static final int TEXT_BUTTON_MAX_WIDTH_DP = 120;
    public static final int GRID_CARD_HEIGHT_DP = 190;
    public static final int GRID_CARD_BOTTOM_MARGIN_DP = 16;

    private final OnClickListener mListener;
    private final OnLongClickListener mLongClickListener;
    private final List<Episode> mItems;
    private final int maxWidth;
    private final int spacing;
    private View.OnKeyListener keyListener;
    private int nextFocusDown;
    private int nextFocusUp;
    private int column;
    private boolean gridMode = false;
    private boolean verticalGridMode = false;

    public EpisodeAdapterTv(OnClickListener listener) {
        this(listener, null, ResUtil.getScreenWidth() - ResUtil.dp2px(48));
    }

    public EpisodeAdapterTv(OnClickListener listener, OnLongClickListener longClickListener) {
        this(listener, longClickListener, ResUtil.getScreenWidth() - ResUtil.dp2px(48));
    }

    public EpisodeAdapterTv(OnClickListener listener, int maxWidth) {
        this(listener, null, maxWidth);
    }

    public EpisodeAdapterTv(OnClickListener listener, OnLongClickListener longClickListener, int maxWidth) {
        mListener = listener;
        mLongClickListener = longClickListener;
        mItems = new ArrayList<>();
        this.maxWidth = Math.max(ResUtil.dp2px(240), maxWidth);
        spacing = ResUtil.dp2px(8);
        column = 1;
    }

    public void addAll(List<Episode> items) {
        EpisodeTitleCompact.apply(items, SettingSource.current().getBoolean("compact_episode_title", false));
        mItems.clear();
        mItems.addAll(items);
        notifyDataSetChanged();
    }

    public void setGridMode(boolean gridMode) {
        if (this.gridMode == gridMode) return;
        this.gridMode = gridMode;
        notifyDataSetChanged();
    }

    public void setVerticalGridMode(boolean verticalGridMode) {
        if (this.verticalGridMode == verticalGridMode) return;
        this.verticalGridMode = verticalGridMode;
        notifyDataSetChanged();
    }

    public void clear() {
        mItems.clear();
        notifyDataSetChanged();
    }

    public int getPosition() {
        for (int i = 0; i < mItems.size(); i++) if (mItems.get(i).isSelected()) return i;
        return 0;
    }

    public List<Episode> getItems() {
        return mItems;
    }

    public int getSelectedPosition() {
        for (int i = 0; i < mItems.size(); i++) if (mItems.get(i).isSelected()) return i;
        return RecyclerView.NO_POSITION;
    }

    public int indexOf(Episode item) {
        return mItems.indexOf(item);
    }

    public void notifySelectionChanged(int oldPosition, int newPosition) {
        if (oldPosition != RecyclerView.NO_POSITION) notifyItemChanged(oldPosition);
        if (newPosition != RecyclerView.NO_POSITION && newPosition != oldPosition) notifyItemChanged(newPosition);
    }

    public Episode getActivated() {
        return mItems.isEmpty() ? new Episode() : mItems.get(getPosition());
    }

    public Episode getNext() {
        int current = getPosition();
        int max = getItemCount() - 1;
        current = ++current > max ? max : current;
        return mItems.get(current);
    }

    public Episode getPrev() {
        int current = getPosition();
        current = --current < 0 ? 0 : current;
        return mItems.get(current);
    }

    public void setNextFocusDown(int nextFocusDown) {
        if (this.nextFocusDown == nextFocusDown) return;
        this.nextFocusDown = nextFocusDown;
        notifyDataSetChanged();
    }

    public void setNextFocusUp(int nextFocusUp) {
        if (this.nextFocusUp == nextFocusUp) return;
        this.nextFocusUp = nextFocusUp;
        notifyDataSetChanged();
    }

    public void setOnKeyListener(View.OnKeyListener keyListener) {
        this.keyListener = keyListener;
        notifyDataSetChanged();
    }

    public void setColumn(int column) {
        column = Math.max(1, column);
        if (this.column == column) return;
        this.column = column;
        notifyDataSetChanged();
    }

    public int getColumn() {
        return column;
    }

    public static int getColumn(List<Episode> items) {
        return getColumn(items, ResUtil.getScreenWidth() - ResUtil.dp2px(48));
    }

    public static int getColumn(List<Episode> items, int maxWidth) {
        int maxTextWidth = 0;
        maxWidth = Math.max(ResUtil.dp2px(240), maxWidth);
        int spacing = ResUtil.dp2px(8);
        int padding = ResUtil.dp2px(40);
        EpisodeTitleCompact.apply(items, SettingSource.current().getBoolean("compact_episode_title", false));
        for (Episode item : items) maxTextWidth = Math.max(maxTextWidth, ResUtil.getTextWidth(getTitle(item), 16) + padding);
        for (int candidate : new int[]{8, 6, 5, 4, 3, 2}) {
            int width = (maxWidth - spacing * (candidate - 1)) / candidate;
            if (maxTextWidth <= width) return candidate;
        }
        return 2;
    }

    public static String getTitle(Episode item) {
        return getNativeTitle(item);
    }

    public static String getNativeTitle(Episode item) {
        if (item == null) return "";
        String title = item.getDisplayName();
        if (TextUtils.isEmpty(item.getDesc()) || title.startsWith(item.getDesc())) return title;
        return item.getDesc().concat(title);
    }

    public static String getNativeDisplayTitle(Episode item) {
        return getNativeDisplayTitle(item, SettingSource.current().getBoolean("episode_file_size", false));
    }

    static String getNativeDisplayTitle(Episode item, boolean separateFileSize) {
        String title = getNativeTitle(item);
        if (!separateFileSize) return title;
        return EpisodeTitleFormatter.removeFileSizes(title);
    }

    public static String getNativeFileSize(Episode item) {
        return getNativeFileSize(item, SettingSource.current().getBoolean("episode_file_size", false));
    }

    static String getNativeFileSize(Episode item, boolean includeFileSize) {
        if (item == null || !includeFileSize) return "";
        return EpisodeTitleFormatter.extractFileSize(item.getRawDisplayName());
    }

    private int getWidth() {
        int width = (maxWidth - spacing * (column - 1)) / column;
        return verticalGridMode ? width : Math.min(width, ResUtil.dp2px(TEXT_BUTTON_MAX_WIDTH_DP));
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        AdapterEpisodeBinding binding = AdapterEpisodeBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        bindTextView(holder, mItems.get(position), position);
    }

    private void bindTextView(@NonNull ViewHolder holder, Episode item, int position) {
        TextView textView = holder.textView;
        if (textView == null) return;

        String fileSize = getNativeFileSize(item);
        boolean showFileSize = !TextUtils.isEmpty(fileSize) && holder.nativeFileSizeView != null;
        if (holder.nativeFileSizeView != null) {
            holder.nativeFileSizeView.setText(fileSize);
            holder.nativeFileSizeView.setVisibility(showFileSize ? View.VISIBLE : View.GONE);
            holder.nativeFileSizeView.setSelected(item.isSelected() || textView.hasFocus());
        }
        ViewGroup.LayoutParams params = textView.getLayoutParams();
        int width = getWidth();
        if (showFileSize && !verticalGridMode) width += ResUtil.dp2px(104);
        int horizontalPadding = ResUtil.dp2px(12);
        int titleStartPadding = showFileSize ? ResUtil.dp2px(104) : horizontalPadding;
        textView.setPaddingRelative(titleStartPadding, textView.getPaddingTop(), horizontalPadding, textView.getPaddingBottom());
        if (params.width != width) {
            params.width = width;
            textView.setLayoutParams(params);
        }
        textView.setSingleLine(true);
        textView.setMaxLines(1);
        textView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        textView.setNextFocusUpId(isTopEdge(position) && nextFocusUp != 0 ? nextFocusUp : View.NO_ID);
        textView.setNextFocusDownId(isBottomEdge(position) && nextFocusDown != 0 ? nextFocusDown : View.NO_ID);
        applyTextActive(holder, item, textView.hasFocus());
        textView.setText(getNativeDisplayTitle(item));
        textView.setOnFocusChangeListener((view, hasFocus) -> applyTextActive(holder, item, hasFocus));
        textView.setOnKeyListener(keyListener);
        textView.setOnClickListener(v -> mListener.onItemClick(item));
        if (mLongClickListener != null) {
            textView.setOnLongClickListener(v -> {
                mLongClickListener.onItemLongClick(item);
                return true;
            });
        }
    }

    /**
     * 文本芯片的双状态：selected 只负责跑马灯（见 selector_video_item 顶部说明），
     * 「当前正在播放」的描边走 state_activated。此前这里只设 selected，影视原生
     * (DIRECT) 的选集因此完全没有当前集标记——用户报告播到第 12 集时看不出在播哪一集。
     */
    private void applyTextActive(@NonNull ViewHolder holder, Episode item, boolean hasFocus) {
        boolean active = item.isSelected();
        holder.textView.setSelected(active || hasFocus);
        holder.textView.setActivated(active);
        if (holder.nativeFileSizeView != null) holder.nativeFileSizeView.setSelected(active || hasFocus);
    }

    private boolean isTopEdge(int position) {
        if (column <= 1) return !verticalGridMode || position == 0;
        if (verticalGridMode) return position < column;
        return position % column == 0;
    }

    private boolean isBottomEdge(int position) {
        if (column <= 1) return !verticalGridMode || position == getItemCount() - 1;
        if (verticalGridMode) {
            int lastRowCount = (getItemCount() - 1) % column + 1;
            return position >= getItemCount() - lastRowCount;
        }
        return position % column == column - 1 || position == getItemCount() - 1;
    }

    public interface OnClickListener {
        void onItemClick(Episode item);
    }

    public interface OnLongClickListener {
        void onItemLongClick(Episode item);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        private TextView textView;
        private TextView nativeFileSizeView;

        ViewHolder(@NonNull AdapterEpisodeBinding binding) {
            super(binding.getRoot());
            this.textView = binding.text;
            this.nativeFileSizeView = binding.nativeFileSize;
        }

    }
}
