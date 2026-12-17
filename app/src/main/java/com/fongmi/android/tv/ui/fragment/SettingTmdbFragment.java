package com.fongmi.android.tv.ui.fragment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.FragmentSettingTmdbBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.core.setting.SettingValues;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.TmdbSourceDialog;

public class SettingTmdbFragment extends BaseFragment {

    private static final int[] DETAIL_OPEN_MODES = {SettingValues.DETAIL_OPEN_ORIGINAL_ENHANCED, SettingValues.DETAIL_OPEN_FUSION, SettingValues.DETAIL_OPEN_ENHANCED, SettingValues.DETAIL_OPEN_PLAYER, SettingValues.DETAIL_OPEN_DIRECT};
    private static final int[] DETAIL_THEME_MODES = {SettingValues.DETAIL_STYLE_NATIVE, SettingValues.DETAIL_STYLE_PROFILE, SettingValues.DETAIL_STYLE_CINEMA};

    private FragmentSettingTmdbBinding mBinding;
    private String[] tmdbMatchMode;

    public static SettingTmdbFragment newInstance() {
        return new SettingTmdbFragment();
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSettingTmdbBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        setText();
    }

    @Override
    protected void initEvent() {
        mBinding.tmdbSource.setOnClickListener(this::setTmdbSource);
        mBinding.detailInteractionMode.setOnClickListener(this::setDetailOpenMode);
        mBinding.detailThemeMode.setOnClickListener(this::setDetailThemeMode);
        mBinding.tmdbMatchMode.setOnClickListener(this::setTmdbMatchMode);
        mBinding.tmdbEpisodeFileSize.setOnClickListener(this::setTmdbEpisodeFileSize);
        mBinding.historyAggregation.setOnClickListener(this::setHistoryAggregation);
    }

    private void setText() {
        boolean ready = Setting.isTmdbReady();
        mBinding.tmdbSourceText.setText(getString(ready ? R.string.setting_configured : R.string.setting_unconfigured));
        // 未配置 TMDB 时只留配置行：其余行都依赖 TMDB 数据，摆出来只会让人点进去改了也没效果。
        mBinding.detailInteractionMode.setVisibility(ready ? View.VISIBLE : View.GONE);
        mBinding.tmdbMatchMode.setVisibility(ready ? View.VISIBLE : View.GONE);
        mBinding.tmdbEpisodeFileSize.setVisibility(ready ? View.VISIBLE : View.GONE);
        mBinding.detailInteractionModeText.setText(getDetailOpenModeText());
        mBinding.detailThemeMode.setVisibility(ready && Setting.isTmdbMode(Setting.getDetailOpenMode()) ? View.VISIBLE : View.GONE);
        mBinding.detailThemeModeText.setText(getDetailThemeModeText());
        mBinding.tmdbMatchModeText.setText((tmdbMatchMode = getResources().getStringArray(R.array.select_tmdb_match_mode))[Setting.getTmdbMatchMode()]);
        mBinding.tmdbEpisodeFileSizeText.setText(getSwitch(SettingSource.current().getBoolean("tmdb_episode_file_size", false)));
        mBinding.historyAggregation.setVisibility(ready ? View.VISIBLE : View.GONE);
        mBinding.historyAggregationText.setText(getSwitch(Setting.isHistoryAggregationByTmdb()));
    }

    private void setTmdbSource(View view) {
        TmdbSourceDialog.create(requireActivity()).onDismiss(this::setText).show();
    }

    private String getDetailOpenModeText() {
        String[] labels = getDetailOpenModes();
        int mode = Setting.getDetailOpenMode();
        for (int i = 0; i < DETAIL_OPEN_MODES.length; i++) if (DETAIL_OPEN_MODES[i] == mode) return labels[i];
        return labels[0];
    }

    private String[] getDetailOpenModes() {
        return new String[]{getString(R.string.setting_detail_open_original_enhanced), getString(R.string.setting_detail_open_fusion), getString(R.string.setting_detail_open_enhanced), getString(R.string.setting_detail_open_player), getString(R.string.setting_detail_open_direct)};
    }

    private String getDetailThemeModeText() {
        String[] labels = getDetailThemeModes();
        int mode = Setting.getTmdbDetailStyle();
        for (int i = 0; i < DETAIL_THEME_MODES.length; i++) if (DETAIL_THEME_MODES[i] == mode) return labels[i];
        return labels[0];
    }

    private String[] getDetailThemeModes() {
        return new String[]{getString(R.string.setting_detail_theme_native), getString(R.string.setting_detail_theme_profile), getString(R.string.setting_detail_theme_cinema)};
    }

    private void setDetailOpenMode(View view) {
        ChoiceDialog.showSingle(requireActivity(), R.string.setting_detail_open_mode, getDetailOpenModes(), getDetailOpenModeIndex(), which -> {
            Setting.putDetailOpenMode(DETAIL_OPEN_MODES[which]);
            setText();
        });
    }

    private int getDetailOpenModeIndex() {
        int mode = Setting.getDetailOpenMode();
        for (int i = 0; i < DETAIL_OPEN_MODES.length; i++) if (DETAIL_OPEN_MODES[i] == mode) return i;
        return 0;
    }

    private void setDetailThemeMode(View view) {
        if (!Setting.isTmdbMode(Setting.getDetailOpenMode())) return;
        ChoiceDialog.showSingle(requireActivity(), R.string.setting_detail_theme_mode, getDetailThemeModes(), getDetailThemeModeIndex(), which -> {
            Setting.putTmdbDetailStyle(DETAIL_THEME_MODES[which]);
            setText();
        });
    }

    private int getDetailThemeModeIndex() {
        int mode = Setting.getTmdbDetailStyle();
        for (int i = 0; i < DETAIL_THEME_MODES.length; i++) if (DETAIL_THEME_MODES[i] == mode) return i;
        return 0;
    }

    private void setTmdbMatchMode(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_tmdb_match_mode, tmdbMatchMode, Setting.getTmdbMatchMode(), which -> {
            Setting.putTmdbMatchMode(which);
            setText();
        });
    }

    private void setTmdbEpisodeFileSize(View view) {
        Setting.putTmdbEpisodeFileSize(!SettingSource.current().getBoolean("tmdb_episode_file_size", false));
        setText();
    }

    private void setHistoryAggregation(View view) {
        Setting.putHistoryAggregationByTmdb(!Setting.isHistoryAggregationByTmdb());
        RefreshEvent.history();
        setText();
    }

    @Override
    public void onResume() {
        super.onResume();
        setText();
    }
}
