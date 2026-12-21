package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.content.Intent;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.FragmentSettingSubtitleBinding;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.subtitle.provider.SubtitleProviderRegistry;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.ContentWidth;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.SubtitleSettingsDialog;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.google.android.material.slider.Slider;

public class SettingSubtitleFragment extends BaseFragment {

    private FragmentSettingSubtitleBinding mBinding;
    private String[] subtitleLanguageLabels;
    private String[] subtitleLanguageValues;
    private String[] caption;

    public static SettingSubtitleFragment newInstance() {
        return new SettingSubtitleFragment();
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSettingSubtitleBinding.inflate(inflater, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // 大屏内容限宽 720dp 居中：根布局第 2 个子 View 是内容滚动区，
        // Toolbar 保持全宽，内层 92dp 底部留白不动（见 ContentWidth）。
        if (view instanceof ViewGroup root && root.getChildCount() > 1) ContentWidth.applyMaxWidth(root.getChildAt(1), 720);
    }

    @Override
    protected void initView() {
        subtitleLanguageLabels = ResUtil.getStringArray(R.array.select_subtitle_language);
        subtitleLanguageValues = ResUtil.getStringArray(R.array.select_subtitle_language_value);
        mBinding.subtitleAutoMatchText.setText(getSwitch(Setting.isSubtitleAutoMatchEnabled()));
        mBinding.subtitleLanguageText.setText(getSubtitleLanguageText());
        mBinding.subtitleStyle.setVisibility(PlayerSetting.hasCaption() ? View.VISIBLE : View.GONE);
        mBinding.subtitleStyleText.setText((caption = ResUtil.getStringArray(R.array.select_caption))[PlayerSetting.isCaption() ? 1 : 0]);
        setSubtitleSourceText();
        setPresetText();
    }

    // 字号以 sp 呈现（与弹幕滑杆同理）：fraction = sp / 400，
    // 默认 0.0533 约 21sp。位置滑杆显示的是距底部的总百分比，但
    // subtitle_position 存的是 Media3 默认底距（8%）之上的额外偏移：
    // 存 0 = 距底部 8%（默认），滑杆 0% 存 -0.08 抵消默认底距贴底。
    // 两者都与播放界面字幕浮条共用 subtitle_text_size / subtitle_position。
    private static final float DEFAULT_SIZE_SP = 21f;
    private static final float DEFAULT_BOTTOM_PERCENT = 8f;

    private float sizeSp() {
        float value = PlayerSetting.getSubtitleTextSize();
        return value <= 0 ? DEFAULT_SIZE_SP : Math.max(12f, Math.min(36f, value * 400f));
    }

    private float positionPercent() {
        return Math.max(0f, Math.min(38f, PlayerSetting.getSubtitlePosition() * 100f + DEFAULT_BOTTOM_PERCENT));
    }

    private void setPresetText() {
        mBinding.subtitlePresetSizeSlider.setValue(Math.round(sizeSp()));
        mBinding.subtitlePresetPositionSlider.setValue(Math.round(positionPercent()));
        mBinding.subtitlePresetTransparencySlider.setValue(Math.round(PlayerSetting.getSubtitlePresetTransparency() * 100f / 5f) * 5f);
        mBinding.subtitlePresetColorText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_color)[PlayerSetting.getSubtitlePresetColor()]);
        mBinding.subtitlePresetContrastText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_contrast)[PlayerSetting.getSubtitlePresetContrast()]);
        updatePresetLabelsAndPreview();
    }

    private void updatePresetLabelsAndPreview() {
        int size = Math.round(mBinding.subtitlePresetSizeSlider.getValue());
        int position = Math.round(mBinding.subtitlePresetPositionSlider.getValue());
        int transparency = Math.round(mBinding.subtitlePresetTransparencySlider.getValue());
        mBinding.subtitlePresetSizeText.setText(size + "sp");
        mBinding.subtitlePresetPositionText.setText(getString(R.string.subtitle_position_value, position));
        mBinding.subtitlePresetTransparencyText.setText(transparency + "%");
        // 预览：字号按 sp 直接呈现，位置按预览框高度的百分比抬升，
        // 颜色/透明度/字体效果与播放时同一套取值。
        mBinding.subtitlePreviewText.setTextSize(size);
        int alpha = Math.round((100 - transparency) * 255f / 100f);
        int color = PlayerSetting.subtitlePresetColorValue();
        mBinding.subtitlePreviewText.setTextColor(android.graphics.Color.argb(alpha, android.graphics.Color.red(color), android.graphics.Color.green(color), android.graphics.Color.blue(color)));
        int effect = PlayerSetting.getSubtitlePresetContrast();
        mBinding.subtitlePreviewText.setBackgroundColor(effect == 1 ? android.graphics.Color.BLACK : android.graphics.Color.TRANSPARENT);
        if (effect == 0) mBinding.subtitlePreviewText.setShadowLayer(4f, 0f, 0f, android.graphics.Color.argb(alpha, 0, 0, 0));
        else mBinding.subtitlePreviewText.setShadowLayer(0f, 0f, 0f, android.graphics.Color.TRANSPARENT);
        if (mBinding.subtitlePreviewText.getLayoutParams() instanceof FrameLayout.LayoutParams params) {
            int previewHeight = mBinding.subtitlePreview.getHeight() > 0 ? mBinding.subtitlePreview.getHeight() : ResUtil.dp2px(150);
            params.bottomMargin = Math.round(previewHeight * position / 100f);
            mBinding.subtitlePreviewText.setLayoutParams(params);
        }
    }

    private void bindPresetSlider(Slider slider, Runnable onStop) {
        slider.clearOnChangeListeners();
        slider.clearOnSliderTouchListeners();
        slider.addOnChangeListener((s, value, fromUser) -> { if (fromUser) updatePresetLabelsAndPreview(); });
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override public void onStartTrackingTouch(@NonNull Slider s) {}
            @Override public void onStopTrackingTouch(@NonNull Slider s) { onStop.run(); }
        });
    }

    /** Registry first construction starts CPython; only a click may start it. */
    private void setSubtitleSourceText() {
        if (SubtitleProviderRegistry.isInitialized()) {
            mBinding.subtitleAssrtTokenText.setText(getSubtitleSourceText());
            return;
        }
        mBinding.subtitleAssrtTokenText.setText(R.string.subtitle_source_tap_to_load);
    }

    @Override
    protected void initEvent() {
        mBinding.subtitleAutoMatch.setOnClickListener(this::setSubtitleAutoMatch);
        mBinding.subtitleLanguage.setOnClickListener(this::onSubtitleLanguage);
        mBinding.subtitleAssrtToken.setOnClickListener(this::onSubtitleSource);
        mBinding.subtitleStyle.setOnClickListener(this::setCaption);
        mBinding.subtitleStyle.setOnLongClickListener(this::onCaption);
        bindPresetSlider(mBinding.subtitlePresetSizeSlider, () -> PlayerSetting.putSubtitleTextSize(mBinding.subtitlePresetSizeSlider.getValue() / 400f));
        bindPresetSlider(mBinding.subtitlePresetPositionSlider, () -> PlayerSetting.putSubtitlePosition((mBinding.subtitlePresetPositionSlider.getValue() - DEFAULT_BOTTOM_PERCENT) / 100f));
        bindPresetSlider(mBinding.subtitlePresetTransparencySlider, () -> PlayerSetting.putSubtitlePresetTransparency(mBinding.subtitlePresetTransparencySlider.getValue() / 100f));
        mBinding.subtitlePresetColor.setOnClickListener(view -> ChoiceDialog.showSingle(requireActivity(), R.string.subtitle_preset_color, ResUtil.getStringArray(R.array.select_subtitle_preset_color), PlayerSetting.getSubtitlePresetColor(), which -> { PlayerSetting.putSubtitlePresetColor(which); setPresetText(); }));
        mBinding.subtitlePresetContrast.setOnClickListener(view -> ChoiceDialog.showSingle(requireActivity(), R.string.subtitle_preset_contrast, ResUtil.getStringArray(R.array.select_subtitle_preset_contrast), PlayerSetting.getSubtitlePresetContrast(), which -> { PlayerSetting.putSubtitlePresetContrast(which); setPresetText(); }));
    }

    private void setSubtitleAutoMatch(View view) {
        Setting.putSubtitleAutoMatchEnabled(!Setting.isSubtitleAutoMatchEnabled());
        mBinding.subtitleAutoMatchText.setText(getSwitch(Setting.isSubtitleAutoMatchEnabled()));
    }

    private void onSubtitleLanguage(View view) {
        SubtitleSettingsDialog.showPreferredLanguage(requireActivity(), subtitleLanguageLabels, subtitleLanguageValues, Setting.getSubtitlePreferredLanguage(), value -> {
            Setting.putSubtitlePreferredLanguage(value);
            mBinding.subtitleLanguageText.setText(getSubtitleLanguageText());
        });
    }

    private void onSubtitleSource(View view) {
        if (SubtitleProviderRegistry.isInitialized()) {
            SubtitleSettingsDialog.showSourceSummary(requireActivity(), SubtitleProviderRegistry.get().providers(), () -> mBinding.subtitleAssrtTokenText.setText(getSubtitleSourceText()));
            return;
        }
        Task.executor().execute(() -> {
            java.util.List<com.fongmi.android.tv.subtitle.provider.SubtitleProvider> providers = SubtitleProviderRegistry.get().providers();
            if (mBinding != null) mBinding.getRoot().post(() -> {
                if (isAdded()) SubtitleSettingsDialog.showSourceSummary(requireActivity(), providers, () -> mBinding.subtitleAssrtTokenText.setText(getSubtitleSourceText()));
            });
        });
    }

    private void setCaption(View view) {
        PlayerSetting.putCaption(!PlayerSetting.isCaption());
        mBinding.subtitleStyleText.setText(caption[PlayerSetting.isCaption() ? 1 : 0]);
    }

    private boolean onCaption(View view) {
        if (PlayerSetting.isCaption()) startActivity(new Intent(Settings.ACTION_CAPTIONING_SETTINGS));
        return PlayerSetting.isCaption();
    }

    private String getSubtitleLanguageText() {
        int index = getSubtitleLanguageIndex();
        return subtitleLanguageLabels != null && index >= 0 && index < subtitleLanguageLabels.length ? subtitleLanguageLabels[index] : Setting.getSubtitlePreferredLanguage();
    }

    private int getSubtitleLanguageIndex() {
        if (subtitleLanguageValues == null) return 0;
        for (int i = 0; i < subtitleLanguageValues.length; i++) if (TextUtils.equals(subtitleLanguageValues[i], Setting.getSubtitlePreferredLanguage())) return i;
        return 0;
    }

    private String getSubtitleSourceText() {
        return getString(R.string.player_subtitle_source_count, SubtitleProviderRegistry.get().providerNames().size());
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (!hidden) initView();
    }
}
