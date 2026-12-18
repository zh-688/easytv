package com.fongmi.android.tv.ui.adapter;


import com.fongmi.android.tv.ui.adapter.EpisodeTitles;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InlineEpisodeAdapter extends RecyclerView.Adapter<InlineEpisodeAdapter.ViewHolder> {

    // 紫映深梅紫色板（与 LightDialog 行色一致）：深色行 #352E47 / 选中 #4A3D66 /
    // 描边 #C9B4FF；浅色行 #EFE8FA / 选中 #C9B4E8 / 字 #2E1B57；聚焦两模式
    // 都是强调紫 #6D4FC2 + 白字。原蓝/绿整套已退役。
    private static final int COLOR_NORMAL = 0x99352E47;
    private static final int COLOR_ACTIVE = 0xFF4A3D66;
    private static final int COLOR_FOCUS = 0xFF6D4FC2;
    private static final int COLOR_TEXT = 0xFFEFE8FA;
    private static final int COLOR_ACTIVE_STROKE = 0xFFC9B4FF;

    public interface Listener {
        void onItemClick(Episode item);

        boolean onItemLongClick(MaterialButton button, Episode item);
    }

    private final Listener listener;
    private final List<Episode> items = new ArrayList<>();
    private final Map<Episode, String> titles = new HashMap<>();
    private Episode selected;
    private boolean light;

    public InlineEpisodeAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Episode> values, Episode selected) {
        setItems(values, selected, Map.of());
    }

    public void setItems(List<Episode> values, Episode selected, Map<Episode, String> titles) {
        items.clear();
        if (values != null) items.addAll(values);
        this.titles.clear();
        if (titles != null) this.titles.putAll(titles);
        this.selected = selected;
        notifyDataSetChanged();
    }

    public void setLight(boolean light) {
        if (this.light == light) return;
        this.light = light;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        MaterialButton button = new MaterialButton(parent.getContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        button.setMarqueeRepeatLimit(-1);
        button.setAllCaps(false);
        button.setCornerRadius(ResUtil.dp2px(14));
        button.setTextSize(16f);
        button.setPadding(ResUtil.dp2px(10), 0, ResUtil.dp2px(10), 0);
        RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(42));
        params.setMargins(ResUtil.dp2px(8), ResUtil.dp2px(5), ResUtil.dp2px(8), ResUtil.dp2px(5));
        button.setLayoutParams(params);
        return new ViewHolder(button);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Episode item = items.get(position);
        boolean active = item.equals(selected);
        holder.button.setText(getTitle(item));
        holder.button.setOnFocusChangeListener(null);
        applyState(holder.button, active, holder.button.hasFocus());
        holder.button.setOnFocusChangeListener((view, focused) -> applyState(holder.button, active, focused));
        holder.button.setOnClickListener(view -> listener.onItemClick(item));
        holder.button.setOnLongClickListener(view -> listener.onItemLongClick(holder.button, item));
    }

    private void applyState(MaterialButton button, boolean active, boolean focused) {
        button.setSelected(active || focused);
        int normalText = light ? 0xFF2E1B57 : COLOR_TEXT;
        int activeText = light ? 0xFF2E1B57 : 0xFFFFFFFF;
        int normalBg = light ? 0xFFEFE8FA : COLOR_NORMAL;
        int activeBg = light ? 0xFFC9B4E8 : COLOR_ACTIVE;
        int normalStroke = light ? 0x66A98FD1 : 0x665A4A7D;
        int activeStroke = light ? COLOR_FOCUS : COLOR_ACTIVE_STROKE;
        // 聚焦优先于当前集：强调紫底 + 白字（两模式可读）；当前集且聚焦时
        // 描边换白，与单纯聚焦的淡紫/深梅描边区分，当前态不被焦点吞掉。
        button.setTextColor(focused ? 0xFFFFFFFF : active ? activeText : normalText);
        button.setBackgroundTintList(ColorStateList.valueOf(focused ? COLOR_FOCUS : active ? activeBg : normalBg));
        button.setStrokeColor(ColorStateList.valueOf(focused
                ? active ? 0xFFFFFFFF : light ? 0xFF2E1B57 : COLOR_ACTIVE_STROKE
                : active ? activeStroke : normalStroke));
        // 焦点/当前态环宽必须走唯一 token（此前写死 2dp）。
        button.setStrokeWidth(active || focused
                ? button.getContext().getResources().getDimensionPixelSize(com.fongmi.android.tv.R.dimen.webhtv_focus_ring_width)
                : ResUtil.dp2px(1));
    }

    private String getTitle(Episode item) {
        String title = titles.get(item);
        return TextUtils.isEmpty(title) ? EpisodeTitles.getTitle(item) : title;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {

        private final MaterialButton button;

        ViewHolder(@NonNull MaterialButton button) {
            super(button);
            this.button = button;
        }
    }
}
