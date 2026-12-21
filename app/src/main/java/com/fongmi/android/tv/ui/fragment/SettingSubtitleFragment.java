package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.content.Intent;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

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

    private static final float[] PRESET_SIZES = {0f, 0.04f, 0.0533f, 0.065f, 0.08f};
    private static final float[] PRESET_POSITIONS = {0f, 0.02f, 0.08f, 0.15f};

    private int nearest(float value, float[] options) {
        int best = 0;
        for (int i = 1; i < options.length; i++) if (Math.abs(options[i] - value) < Math.abs(options[best] - value)) best = i;
        return best;
    }

    private void setPresetText() {
        mBinding.subtitlePresetSizeText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_size)[nearest(PlayerSetting.getSubtitleTextSize(), PRESET_SIZES)]);
        mBinding.subtitlePresetPositionText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_position)[nearest(PlayerSetting.getSubtitlePosition(), PRESET_POSITIONS)]);
        mBinding.subtitlePresetColorText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_color)[PlayerSetting.getSubtitlePresetColor()]);
        mBinding.subtitlePresetContrastText.setText(ResUtil.getStringArray(R.array.select_subtitle_preset_contrast)[PlayerSetting.getSubtitlePresetContrast()]);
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
        mBinding.subtitlePresetSize.setOnClickListener(view -> ChoiceDialog.showSingle(requireActivity(), R.string.subtitle_preset_size, ResUtil.getStringArray(R.array.select_subtitle_preset_size), nearest(PlayerSetting.getSubtitleTextSize(), PRESET_SIZES), which -> { PlayerSetting.putSubtitleTextSize(PRESET_SIZES[which]); setPresetText(); }));
        mBinding.subtitlePresetPosition.setOnClickListener(view -> ChoiceDialog.showSingle(requireActivity(), R.string.subtitle_preset_position, ResUtil.getStringArray(R.array.select_subtitle_preset_position), nearest(PlayerSetting.getSubtitlePosition(), PRESET_POSITIONS), which -> { PlayerSetting.putSubtitlePosition(PRESET_POSITIONS[which]); setPresetText(); }));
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
