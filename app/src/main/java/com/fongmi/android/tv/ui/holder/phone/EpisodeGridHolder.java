package com.fongmi.android.tv.ui.holder.phone;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.databinding.AdapterEpisodeGridBinding;
import com.fongmi.android.tv.ui.adapter.phone.EpisodeAdapterPhone;
import com.fongmi.android.tv.ui.base.BaseEpisodeHolder;
import com.fongmi.android.tv.utils.ResUtil;


public class EpisodeGridHolder extends BaseEpisodeHolder {

    private final EpisodeAdapterPhone.OnClickListener listener;
    private final AdapterEpisodeGridBinding binding;
    private boolean nativeGridExpanded;
    private boolean nativeMultiLine;
    private Episode boundItem;
    private final int maxSingleWidth;
    private final int horizontalPadding;
    private final int sideFileSizeMinWidth;
    private final int itemSpacing;
    private final ViewGroup recycler;

    public EpisodeGridHolder(@NonNull AdapterEpisodeGridBinding binding, EpisodeAdapterPhone.OnClickListener listener) {
        this(binding, listener, null);
    }

    public EpisodeGridHolder(@NonNull AdapterEpisodeGridBinding binding, EpisodeAdapterPhone.OnClickListener listener, ViewGroup recycler) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
        this.recycler = recycler;
        this.maxSingleWidth = ResUtil.getScreenWidth();
        this.horizontalPadding = ResUtil.dp2px(12);
        // 徽标 96dp + 右内边距 + 至少 4 个字的标题空间，低于此宽度就改用纵向堆叠
        this.sideFileSizeMinWidth = ResUtil.dp2px(96 + 12 + 64);
        this.itemSpacing = ResUtil.dp2px(8);
    }

    @Override
    public void setNativeGridExpanded(boolean nativeGridExpanded) {
        this.nativeGridExpanded = nativeGridExpanded;
    }

    @Override
    public void initView(Episode item) {
        updateLayout();
        bindText(item);
    }

    private void bindText(Episode item) {
        binding.text.setVisibility(View.VISIBLE);
        binding.text.setActivated(item.isSelected());
        boundItem = item;
        applyNativeLayout(EpisodeAdapterPhone.getNativeFileSize(item));
        binding.text.setText(EpisodeAdapterPhone.getNativeDisplayTitle(item));
        // 首帧宽度为 0、或列数刚变过时估算可能失准，等布局落定后按真实宽度再纠正一次。
        // 复用后 boundItem 已经指向新 item，这里必须重新取值，不能捕获旧的 fileSize。
        binding.text.post(() -> {
            if (boundItem == null) return;
            applyNativeLayout(EpisodeAdapterPhone.getNativeFileSize(boundItem));
            // applyNativeLayout 会重置 ellipsize，之后必须补回聚焦/选中态的跑马灯
            setNativeActive(binding.text.hasFocus() || binding.text.isActivated());
        });
        setNativeActive(binding.text.hasFocus() || item.isSelected());
        binding.text.setOnFocusChangeListener((view, hasFocus) -> setNativeActive(hasFocus || binding.text.isActivated()));
        binding.text.setOnClickListener(v -> listener.onItemClick(item));
        EpisodeAdapterPhone.bindNativeTitlePopup(binding.getRoot(), item);
        EpisodeAdapterPhone.bindNativeTitlePopup(binding.text, item);
    }

    private void applyNativeLayout(String fileSize) {
        boolean stacked = !TextUtils.isEmpty(fileSize) && !hasRoomForSideFileSize();
        configureNativeText(stacked);
        bindNativeFileSize(fileSize, stacked);
    }

    private void bindNativeFileSize(String fileSize, boolean stacked) {
        boolean visible = !TextUtils.isEmpty(fileSize);
        binding.nativeFileSize.setText(fileSize);
        binding.nativeFileSize.setVisibility(visible ? View.VISIBLE : View.GONE);
        binding.nativeFileSize.setSelected(binding.text.isActivated() || binding.text.hasFocus());
        applyNativeFileSize(visible, stacked);
    }

    /**
     * 徽标横向占位需要 96dp，窄按钮（多列网格）放不下会把标题挤成 0 宽，
     * 这时改为徽标置顶、标题上方避让，保证集数和文件大小都能看到。
     */
    private void applyNativeFileSize(boolean visible, boolean stacked) {
        ViewGroup.LayoutParams params = binding.nativeFileSize.getLayoutParams();
        if (params instanceof FrameLayout.LayoutParams frameParams) {
            int gravity = Gravity.START | (stacked ? Gravity.TOP : Gravity.CENTER_VERTICAL);
            int topMargin = stacked ? ResUtil.dp2px(6) : 0;
            if (frameParams.gravity != gravity || frameParams.topMargin != topMargin) {
                frameParams.gravity = gravity;
                frameParams.topMargin = topMargin;
                binding.nativeFileSize.setLayoutParams(frameParams);
            }
        }
        if (stacked) binding.text.setPadding(horizontalPadding, ResUtil.dp2px(28), horizontalPadding, 0);
        else binding.text.setPadding(visible ? ResUtil.dp2px(96) : horizontalPadding, 0, horizontalPadding, 0);
        binding.text.setMinHeight(stacked ? ResUtil.dp2px(76) : nativeGridExpanded ? ResUtil.dp2px(64) : 0);
    }

    /**
     * 首帧 bind 时 item 还没被 addView，getWidth() 是 0（复用时还可能是上一种列数的旧宽度），
     * 所以以 onCreateViewHolder 传进来的 RecyclerView + 当前列数估算为准，
     * 只有估不出来时才退回自身实测宽度。否则第一屏标题会被徽标挤没。
     */
    private boolean hasRoomForSideFileSize() {
        int width = estimateItemWidth();
        if (width <= 0) width = binding.getRoot().getWidth();
        // 宽度未知时按“放不下”处理：多一帧的按钮高度可以接受，标题空白不行。
        // 真实宽度出来后 binding.text.post 的复检会把宽按钮恢复成横向排布。
        return width > 0 && width >= sideFileSizeMinWidth;
    }

    private int estimateItemWidth() {
        if (!(recycler instanceof RecyclerView view)) return 0;
        int available = view.getWidth() - view.getPaddingLeft() - view.getPaddingRight();
        if (available <= 0) return 0;
        RecyclerView.LayoutManager manager = view.getLayoutManager();
        int span = manager instanceof GridLayoutManager gridManager ? gridManager.getSpanCount() : 1;
        if (span <= 1) return available;
        // SpaceItemDecoration 每行横向吃掉 spacing*(span-1)，不减会高估单项宽度
        return Math.max(0, available - itemSpacing * (span - 1)) / span;
    }

    private void updateLayout() {
        ViewGroup.LayoutParams rootParams = binding.getRoot().getLayoutParams();
        if (rootParams instanceof ViewGroup.MarginLayoutParams marginParams) {
            int margin = 0;
            if (marginParams.leftMargin != margin || marginParams.topMargin != margin
                    || marginParams.rightMargin != margin || marginParams.bottomMargin != margin) {
                marginParams.setMargins(margin, margin, margin, margin);
                binding.getRoot().setLayoutParams(marginParams);
            }
        }

        boolean single = getBindingAdapter() != null && getBindingAdapter().getItemCount() == 1;
        ViewGroup.LayoutParams params = binding.text.getLayoutParams();
        int width = single ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        if (params.width != width) {
            params.width = width;
            binding.text.setLayoutParams(params);
        }
        binding.text.setMaxWidth(single ? maxSingleWidth : Integer.MAX_VALUE);
        // 内边距随后由 bindNativeFileSize 按徽标占位方式决定，这里不设，避免两处打架
    }

    private void configureNativeText(boolean stacked) {
        boolean multiLine = nativeGridExpanded || stacked;
        this.nativeMultiLine = multiLine;
        ViewGroup.LayoutParams params = binding.text.getLayoutParams();
        int height = multiLine ? ViewGroup.LayoutParams.WRAP_CONTENT : ResUtil.dp2px(40);
        if (params.height != height) {
            params.height = height;
            binding.text.setLayoutParams(params);
        }
        binding.text.setHorizontallyScrolling(!multiLine);
        if (multiLine) {
            binding.text.setSingleLine(false);
            binding.text.setMaxLines(2);
            binding.text.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            binding.text.setSingleLine(true);
            binding.text.setMaxLines(1);
            // 自行收尾，不依赖调用方随后一定会执行 setNativeActive
            binding.text.setEllipsize(TextUtils.TruncateAt.START);
        }
    }

    private void clearNativeActive() {
        binding.text.setSelected(false);
        binding.nativeFileSize.setSelected(false);
    }
    private void setNativeActive(boolean focused) {
        // 两行模式靠 END 省略号收尾，跑马灯/START 截断会把它顶掉
        if (!nativeMultiLine) {
            binding.text.setEllipsize(focused ? TextUtils.TruncateAt.MARQUEE : TextUtils.TruncateAt.START);
        }
        binding.text.setSelected(focused);
        binding.nativeFileSize.setSelected(focused);
    }
}
