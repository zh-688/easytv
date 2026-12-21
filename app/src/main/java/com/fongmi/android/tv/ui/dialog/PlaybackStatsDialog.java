package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogPlaybackStatsBinding;
import com.fongmi.android.tv.databinding.ItemPlaybackStatsToggleBinding;
import com.fongmi.android.tv.setting.PlaybackStatsSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.theme.PlayerSettingsRowTheme;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;

import java.util.EnumMap;
import java.util.Map;

/**
 * 播放参数覆盖层定制：逐行开关 + 字体大小。开关即时落盘，字号滑杆松手落盘，
 * 覆盖层下一次刷新（每秒）即按新设置渲染，无需重启播放。
 */
public class PlaybackStatsDialog extends BaseAlertDialog {

    private DialogPlaybackStatsBinding binding;
    private final Map<PlaybackStatsSetting.Group, ItemPlaybackStatsToggleBinding> rows = new EnumMap<>(PlaybackStatsSetting.Group.class);
    private Runnable callback;

    public static void show(Fragment fragment, Runnable callback) {
        PlaybackStatsDialog dialog = new PlaybackStatsDialog();
        dialog.callback = callback;
        dialog.show(fragment.getChildFragmentManager(), null);
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        PlaybackStatsDialog dialog = new PlaybackStatsDialog();
        dialog.callback = callback;
        dialog.show(activity.getSupportFragmentManager(), null);
    }

    /** 设置行摘要：总开关开/关 + 全部显示 / 显示 x/y 项，后接字号（自动或固定值）。 */
    public static String summary(android.content.Context context) {
        String master = context.getString(PlayerSetting.isOsdDiagnostics() ? R.string.setting_on : R.string.setting_off);
        int shown = PlaybackStatsSetting.getShownCount();
        int total = PlaybackStatsSetting.getTotalCount();
        String items = shown == total
                ? context.getString(R.string.player_stats_summary_all)
                : context.getString(R.string.player_stats_summary, shown, total);
        String font = PlaybackStatsSetting.isFontAuto()
                ? context.getString(R.string.player_stats_font_auto)
                : context.getString(R.string.player_stats_font_value, PlaybackStatsSetting.getFontSp());
        return master + " · " + items + " · " + font;
    }

    @Override
    protected ViewBinding getBinding() {
        return binding = DialogPlaybackStatsBinding.inflate(getLayoutInflater());
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return new WebHtvAlertDialogBuilder(requireActivity(), R.style.ThemeOverlay_WebHTV_Dialog).setView(getBinding().getRoot());
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        int screenWidth = DialogSafeArea.width(requireActivity(), window);
        int screenHeight = DialogSafeArea.height(requireActivity(), window);
        boolean land = ResUtil.isLand(requireContext());
        WindowManager.LayoutParams params = window.getAttributes();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        params.width = Math.min((int) (screenWidth * (land ? 0.56f : 0.92f)), ResUtil.dp2px(720));
        params.height = (int) (screenHeight * (land ? 0.92f : 0.82f));
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    @Override
    protected void initView() {
        buildRows();
        int font = PlaybackStatsSetting.isFontAuto() ? PlaybackStatsSetting.FONT_DEFAULT_SP : PlaybackStatsSetting.getFontSp();
        binding.fontSlider.setValue(font);
        refresh();
    }

    @Override
    protected void initEvent() {
        binding.master.setOnClickListener(view -> {
            PlayerSetting.putOsdDiagnostics(!PlayerSetting.isOsdDiagnostics());
            refresh();
            notifyChanged();
        });
        // 触摸拖动只更新字号数值/预览，松手才落盘并通知覆盖层；键盘/遥控改值不走
        // touch 回调，非拖动中的 fromUser 变化直接落盘。
        boolean[] fontTracking = {false};
        Runnable commitFont = () -> {
            int font = Math.round(binding.fontSlider.getValue());
            if (!PlaybackStatsSetting.isFontAuto() && font == PlaybackStatsSetting.getFontSp()) return;
            PlaybackStatsSetting.putFontSp(font);
            refresh();
            notifyChanged();
        };
        binding.fontSlider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider slider) {
                fontTracking[0] = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider slider) {
                fontTracking[0] = false;
                commitFont.run();
            }
        });
        binding.fontSlider.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            if (fontTracking[0]) refreshFontPreview(Math.round(value));
            else commitFont.run();
        });
        binding.reset.setOnClickListener(view -> {
            PlaybackStatsSetting.reset();
            binding.fontSlider.setValue(PlaybackStatsSetting.FONT_DEFAULT_SP);
            for (Map.Entry<PlaybackStatsSetting.Group, ItemPlaybackStatsToggleBinding> entry : rows.entrySet()) {
                bindRow(entry.getKey(), entry.getValue());
            }
            refresh();
            notifyChanged();
        });
        binding.close.setOnClickListener(view -> dismiss());
    }

    private void buildRows() {
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        // 弹窗按分区排布（覆盖层渲染顺序不变）：播放信息 -> 性能 -> 设备信息。
        PlaybackStatsSetting.Group[] groups = {
                PlaybackStatsSetting.Group.ERROR, PlaybackStatsSetting.Group.VIDEO,
                PlaybackStatsSetting.Group.AUDIO, PlaybackStatsSetting.Group.NETWORK,
                PlaybackStatsSetting.Group.NETWORK_PROTECTION, PlaybackStatsSetting.Group.MPV_RENDER,
                PlaybackStatsSetting.Group.MPV_RUNTIME, PlaybackStatsSetting.Group.PLAYBACK,
                PlaybackStatsSetting.Group.CONFIG, PlaybackStatsSetting.Group.STARTUP,
                PlaybackStatsSetting.Group.CONCLUSION,
                PlaybackStatsSetting.Group.GPU, PlaybackStatsSetting.Group.CPU,
                PlaybackStatsSetting.Group.MEMORY, PlaybackStatsSetting.Group.FRAME_TIMING,
                PlaybackStatsSetting.Group.DEVICE, PlaybackStatsSetting.Group.SYSTEM,
                PlaybackStatsSetting.Group.CHIP, PlaybackStatsSetting.Group.SCREEN,
                PlaybackStatsSetting.Group.WEBVIEW, PlaybackStatsSetting.Group.NETWORK_ENV};
        for (int i = 0; i < groups.length; i++) {
            int section = sectionOf(groups[i]);
            if (i == 0 || section != sectionOf(groups[i - 1])) {
                binding.groups.addView(sectionHeader(inflater, section));
            }
            ItemPlaybackStatsToggleBinding row = ItemPlaybackStatsToggleBinding.inflate(inflater, binding.groups, false);
            PlaybackStatsSetting.Group group = groups[i];
            row.name.setText(labelRes(group));
            row.root.setOnClickListener(view -> {
                PlaybackStatsSetting.putShown(group, !PlaybackStatsSetting.isShown(group));
                bindRow(group, row);
                refresh();
                notifyChanged();
            });
            bindRow(group, row);
            rows.put(group, row);
            binding.groups.addView(row.getRoot());
        }
    }

    private View sectionHeader(LayoutInflater inflater, int titleRes) {
        TextView header = (TextView) inflater.inflate(R.layout.item_playback_stats_section, binding.groups, false);
        header.setText(titleRes);
        return header;
    }

    private void bindRow(PlaybackStatsSetting.Group group, ItemPlaybackStatsToggleBinding row) {
        boolean shown = PlaybackStatsSetting.isShown(group);
        row.toggle.setChecked(shown);
        PlayerSettingsRowTheme.apply(row.root, row.name, null, shown);
    }

    private void refresh() {
        boolean master = PlayerSetting.isOsdDiagnostics();
        binding.masterToggle.setChecked(master);
        PlayerSettingsRowTheme.apply(binding.master, binding.masterName, null, master);
        binding.summary.setText(summary(requireContext()));
        boolean auto = PlaybackStatsSetting.isFontAuto();
        int font = auto ? PlaybackStatsSetting.FONT_DEFAULT_SP : PlaybackStatsSetting.getFontSp();
        binding.fontValue.setText(auto
                ? getString(R.string.player_stats_font_auto)
                : getString(R.string.player_stats_font_value, font));
        binding.fontPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, font);
    }

    /** 拖动中未落盘的预览：只动字号数值与预览行，摘要仍按已落盘值。 */
    private void refreshFontPreview(int font) {
        binding.fontValue.setText(getString(R.string.player_stats_font_value, font));
        binding.fontPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, font);
    }

    private void notifyChanged() {
        if (callback != null) callback.run();
    }

    private static int sectionOf(PlaybackStatsSetting.Group group) {
        return switch (group) {
            case ERROR, VIDEO, AUDIO, NETWORK, NETWORK_PROTECTION, MPV_RENDER, MPV_RUNTIME,
                    PLAYBACK, CONFIG, STARTUP, CONCLUSION -> R.string.player_stats_section_playback;
            case GPU, CPU, MEMORY, FRAME_TIMING -> R.string.player_stats_section_performance;
            case DEVICE, SYSTEM, CHIP, SCREEN, WEBVIEW, NETWORK_ENV -> R.string.player_stats_section_device;
        };
    }

    private static int labelRes(PlaybackStatsSetting.Group group) {
        return switch (group) {
            case ERROR -> R.string.player_stats_error;
            case VIDEO -> R.string.player_stats_video;
            case AUDIO -> R.string.player_stats_audio;
            case NETWORK -> R.string.player_stats_network;
            case NETWORK_PROTECTION -> R.string.player_stats_network_protection;
            case MPV_RENDER -> R.string.player_stats_mpv_render;
            case MPV_RUNTIME -> R.string.player_stats_mpv_runtime;
            case GPU -> R.string.player_stats_gpu;
            case CPU -> R.string.player_stats_cpu;
            case MEMORY -> R.string.player_stats_memory;
            case FRAME_TIMING -> R.string.player_stats_frame_timing;
            case PLAYBACK -> R.string.player_stats_playback;
            case CONFIG -> R.string.player_stats_config;
            case STARTUP -> R.string.player_stats_startup;
            case CONCLUSION -> R.string.player_stats_conclusion;
            case DEVICE -> R.string.player_stats_device;
            case SYSTEM -> R.string.player_stats_system;
            case CHIP -> R.string.player_stats_chip;
            case SCREEN -> R.string.player_stats_screen;
            case WEBVIEW -> R.string.player_stats_webview;
            case NETWORK_ENV -> R.string.player_stats_network_env;
        };
    }
}
