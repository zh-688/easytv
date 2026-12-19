package com.fongmi.android.tv.ui.holder.phone;

import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.databinding.AdapterEpisodeHoriBinding;
import com.fongmi.android.tv.ui.adapter.phone.EpisodeAdapterPhone;
import com.fongmi.android.tv.ui.base.BaseEpisodeHolder;
import com.fongmi.android.tv.utils.ResUtil;

public class EpisodeHoriHolder extends BaseEpisodeHolder {

    private final EpisodeAdapterPhone.OnClickListener listener;
    private final AdapterEpisodeHoriBinding binding;
    private final int maxWidth;

    public EpisodeHoriHolder(@NonNull AdapterEpisodeHoriBinding binding, EpisodeAdapterPhone.OnClickListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
        this.maxWidth = ResUtil.getScreenWidth() - ResUtil.dp2px(32);
    }

    @Override
    public void initView(Episode item) {
        bindText(item);
    }

    private void bindText(Episode item) {
        binding.text.setVisibility(View.VISIBLE);

        binding.text.setMaxWidth(maxWidth);
        binding.text.setActivated(item.isSelected());
        setTextMarquee(binding.text.isActivated() || binding.text.hasFocus());
        binding.text.setText(EpisodeAdapterPhone.getNativeDisplayTitle(item));
        bindNativeFileSize(EpisodeAdapterPhone.getNativeFileSize(item));
        binding.text.setOnFocusChangeListener((view, hasFocus) -> setTextMarquee(binding.text.isActivated() || hasFocus));
        binding.text.setOnClickListener(v -> listener.onItemClick(item));
        binding.text.post(() -> setTextMarquee(binding.text.isActivated() || binding.text.hasFocus()));
        EpisodeAdapterPhone.bindNativeTitlePopup(binding.getRoot(), item);
        EpisodeAdapterPhone.bindNativeTitlePopup(binding.text, item);
    }

    private void setTextMarquee(boolean active) {
        binding.text.setHorizontallyScrolling(true);
        binding.text.setSelected(active);
        binding.nativeFileSize.setSelected(active);
    }

    private void bindNativeFileSize(String fileSize) {
        boolean visible = !TextUtils.isEmpty(fileSize);
        binding.nativeFileSize.setText(fileSize);
        binding.nativeFileSize.setVisibility(visible ? View.VISIBLE : View.GONE);
        binding.nativeFileSize.setSelected(binding.text.isActivated() || binding.text.hasFocus());
        // 左右必须成对给：只改左边会让 shape_video_item 的 12dp 右内边距落单，
        // 按钮里的文本就偏向一侧而不是居中。徽标占位时左边额外让出 92dp。
        int horizontal = ResUtil.dp2px(12);
        binding.text.setPadding(visible ? ResUtil.dp2px(92) : horizontal, binding.text.getPaddingTop(), horizontal, binding.text.getPaddingBottom());
    }
}
