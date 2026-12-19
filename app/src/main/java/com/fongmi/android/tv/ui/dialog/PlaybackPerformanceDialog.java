package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.theme.ThemeTokens;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.setting.PlaybackPerformanceCatalog;
import com.fongmi.android.tv.setting.PlaybackPerformanceOption;
import com.fongmi.android.tv.setting.PlaybackPerformanceSetting;
import com.fongmi.android.tv.setting.PlaybackPerformanceUiPolicy;
import com.fongmi.android.tv.setting.PlaybackProfileMergePolicy;
import com.fongmi.android.tv.setting.MpvPerformanceSetting;
import com.fongmi.android.tv.setting.IjkPerformanceSetting;
import com.fongmi.android.tv.setting.ExoPerformanceSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.PreloadSetting;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.core.AppContext;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textview.MaterialTextView;

import is.xyz.mpv.MPVLib;

public final class PlaybackPerformanceDialog extends DialogFragment {

    private Runnable callback;
    private Dialog helpDialog;
    private Dialog modalDialog;
    private LinearLayout list;
    private TabLayout profileTabs;
    private MaterialTextView profileHint;
    private boolean syncingProfileTabs;

    public static void show(Fragment fragment, Runnable callback) {
        PlaybackPerformanceDialog dialog = new PlaybackPerformanceDialog();
        dialog.callback = callback;
        dialog.show(fragment.getChildFragmentManager(), PlaybackPerformanceDialog.class.getSimpleName());
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        PlaybackPerformanceDialog dialog = new PlaybackPerformanceDialog();
        dialog.callback = callback;
        dialog.show(activity.getSupportFragmentManager(), PlaybackPerformanceDialog.class.getSimpleName());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        PlaybackPerformanceSetting.ensureInitialized();
        Dialog dialog = new Dialog(requireActivity(), R.style.Theme_WebHTV_Dialog);
        dialog.setContentView(createView(LayoutInflater.from(requireContext())));
        LightDialog.applySystemBars(dialog);
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = (int) (ResUtil.getScreenWidth(requireContext()) * (ResUtil.isLand(requireContext()) ? 0.58f : 0.92f));
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    private View createView(LayoutInflater inflater) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.shape_shell_proxy_dialog);
        root.setPadding(dp(22), dp(22), dp(22), dp(18));

        LinearLayout titleBar = new LinearLayout(requireContext());
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);

        MaterialTextView title = new MaterialTextView(requireContext());
        title.setText(getString(R.string.player_performance) + " · " + playerName());
        title.setTextColor(ThemeController.current().colorOnSurface());
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        MaterialButton reset = actionButton(R.string.dialog_reset, view -> reset());
        reset.setTextSize(13);
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        resetParams.leftMargin = dp(8);
        titleBar.addView(reset, resetParams);

        MaterialButton help = actionButton(R.string.player_performance_help, view -> showHelpDialog());
        help.setTextSize(13);
        help.setContentDescription(getString(R.string.player_performance_help_title));
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        helpParams.leftMargin = dp(8);
        titleBar.addView(help, helpParams);
        root.addView(titleBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        profileTabs = createProfileTabs();
        LinearLayout.LayoutParams tabLayout = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        tabLayout.topMargin = dp(12);
        root.addView(profileTabs, tabLayout);

        profileHint = new MaterialTextView(requireContext());
        profileHint.setTextColor(ThemeController.current().colorOnSurfaceVariant());
        profileHint.setTextSize(12);
        profileHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(6);
        root.addView(profileHint, hintParams);
        updateProfileHint();

        ScrollView scroll = new ScrollView(requireContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(requireContext());
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(dp(460), Math.max(dp(300), DialogSafeArea.height(requireContext()) * 2 / 3)));
        scrollParams.topMargin = dp(16);
        root.addView(scroll, scrollParams);
        refreshRows();
        return root;
    }

    private void showHelpDialog() {
        if (helpDialog != null && helpDialog.isShowing()) return;

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.shape_shell_proxy_dialog);
        root.setPadding(dp(22), dp(20), dp(22), dp(18));

        LinearLayout titleBar = new LinearLayout(requireContext());
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);

        MaterialTextView title = new MaterialTextView(requireContext());
        title.setText(getString(R.string.player_performance_help_title) + " · " + playerName());
        title.setTextColor(ThemeController.current().colorOnSurface());
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        MaterialButton close = closeButton(view -> {
            if (helpDialog != null) helpDialog.dismiss();
        });
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(42), dp(42));
        closeParams.leftMargin = dp(12);
        titleBar.addView(close, closeParams);
        root.addView(titleBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        ScrollView scroll = new ScrollView(requireContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(4), dp(12), dp(4), dp(8));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(dp(560), DialogSafeArea.height(requireContext()) * 3 / 5));
        scrollParams.topMargin = dp(10);
        root.addView(scroll, scrollParams);

        PlaybackPerformanceUiPolicy.Split split = optionSplit();
        addHelpIntro(content, getString(
                R.string.player_performance_help_intro, playerName()));
        if (split.profile() != null) {
            addHelpSection(content,
                    getString(R.string.player_performance_common_section));
            addHelpItem(content, split.profile().title(),
                    split.profile().description());
        }
        for (PlaybackPerformanceOption option : split.common()) {
            addHelpItem(content, option.title(), option.description());
        }
        String section = "";
        for (PlaybackPerformanceOption option : split.advanced()) {
            if (!section.equals(option.section())) {
                section = option.section();
                addHelpSection(content, section);
            }
            addHelpItem(content, option.title(), option.description());
        }

        Dialog dialog = new Dialog(requireContext(), R.style.Theme_WebHTV_Dialog);
        dialog.setContentView(root);
        dialog.setCanceledOnTouchOutside(true);
        // Prefit window size before show so opening does not bounce on resize.
        resizeHelpDialog(dialog);
        dialog.setOnDismissListener(ignored -> {
            if (helpDialog == dialog) helpDialog = null;
        });
        helpDialog = dialog;
        LightDialog.applySystemBars(dialog);
        dialog.show();
    }

    private void resizeHelpDialog(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = (int) (ResUtil.getScreenWidth(requireContext()) * (ResUtil.isLand(requireContext()) ? 0.66f : 0.94f));
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        params.dimAmount = 0f;
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    @Override
    public void onDestroyView() {
        if (helpDialog != null) helpDialog.dismiss();
        if (modalDialog != null) modalDialog.dismiss();
        helpDialog = null;
        modalDialog = null;
        super.onDestroyView();
    }

    private void addHelpIntro(LinearLayout content, String text) {
        MaterialTextView intro = new MaterialTextView(requireContext());
        intro.setText(text);
        intro.setTextColor(ThemeController.current().colorOnSurfaceVariant());
        intro.setTextSize(13);
        intro.setLineSpacing(dp(3), 1f);
        content.addView(intro, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addHelpSection(LinearLayout content, String text) {
        MaterialTextView section = new MaterialTextView(requireContext());
        section.setText(text);
        section.setTextColor(ThemeController.current().colorPrimary());
        section.setTextSize(15);
        section.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(18);
        params.bottomMargin = dp(6);
        content.addView(section, params);
    }

    private void addHelpItem(LinearLayout content, String title, String description) {
        MaterialTextView name = new MaterialTextView(requireContext());
        name.setText(title);
        name.setTextColor(ThemeController.current().colorOnSurface());
        name.setTextSize(14);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        content.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialTextView detail = new MaterialTextView(requireContext());
        detail.setText(description);
        detail.setTextColor(ThemeController.current().colorOnSurfaceVariant());
        detail.setTextSize(13);
        detail.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(2);
        params.bottomMargin = dp(10);
        content.addView(detail, params);
    }

    private MaterialButton actionButton(int text, View.OnClickListener listener) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setAllCaps(false);
        button.setText(text);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(14);
        button.setIncludeFontPadding(false);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                button, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(36));
        button.setMinimumHeight(dp(36));
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setInsetLeft(0);
        button.setInsetRight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        button.setCornerRadius(dp(18));
        button.setTextColor(ColorStateList.valueOf(ThemeController.current().colorPrimary()));
        button.setBackgroundTintList(ColorStateList.valueOf(ThemeController.current().colorSurfaceContainerLowest()));
        button.setStrokeColor(ColorStateList.valueOf(ThemeController.current().colorOutline()));
        button.setStrokeWidth(dp(1));
        button.setOnFocusChangeListener((view, hasFocus) -> styleAction(button, hasFocus));
        button.setOnClickListener(listener);
        return button;
    }

    private MaterialButton closeButton(View.OnClickListener listener) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setText("×");
        button.setTextSize(20);
        button.setContentDescription(getString(R.string.player_performance_help_close));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(32));
        button.setMinimumHeight(dp(32));
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setInsetLeft(0);
        button.setInsetRight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        button.setCornerRadius(dp(21));
        button.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(), R.color.dialog_outlined_button_bg));
        button.setTextColor(ThemeController.current().colorOnSurfaceVariant());
        button.setOnClickListener(listener);
        return button;
    }

    private void styleAction(MaterialButton button, boolean focused) {
        ThemeTokens tokens = ThemeController.current();
        button.setTextColor(ColorStateList.valueOf(focused ? tokens.colorOnPrimary() : tokens.colorPrimary()));
        button.setBackgroundTintList(ColorStateList.valueOf(focused ? tokens.colorPrimary() : tokens.colorSurfaceContainerLowest()));
        button.setStrokeColor(ColorStateList.valueOf(focused ? tokens.colorPrimary() : tokens.colorOutline()));
        button.setStrokeWidth(dp(1));
    }

    private void apply(int profile) {
        if (profile == PlaybackPerformanceSetting.PROFILE_LIGHTWEIGHT) {
            PlaybackPerformanceSetting.applyLightweight();
        } else {
            PlaybackPerformanceSetting.applyAuto();
        }
        refresh();
    }

    private void refresh() {
        refreshRows();
        syncProfileTabs();
        ConfigEvent.playerPerformance();
        if (callback != null) callback.run();
    }

    private void reset() {
        confirmApply(PlaybackPerformanceSetting.PROFILE_AUTO);
    }

    /** 点预设会恢复预设值并清掉手动改动；已改过先确认，取消则页签回到当前状态。 */
    private void confirmApply(int profile) {
        int overrideCount = PlaybackPerformanceSetting.getOverrideCount(
                PlayerSetting.getPlayer());
        if (overrideCount == 0) {
            apply(profile);
            return;
        }
        android.content.Context context = requireContext();
        MaterialTextView message = new MaterialTextView(context);
        message.setText(getString(R.string.player_performance_preset_confirm_message,
                profileName(profile), overrideCount));
        message.setTextColor(LightDialog.text(context));
        message.setTextSize(16);
        Dialog[] holder = new Dialog[1];
        holder[0] = LightDialog.create(context,
                getString(R.string.player_performance_preset_confirm_title), message,
                getString(R.string.dialog_positive), view -> {
                    holder[0].dismiss();
                    apply(profile);
                },
                getString(R.string.dialog_negative), view -> {
                    holder[0].dismiss();
                    syncProfileTabs();
                });
        holder[0].setOnCancelListener(dialog -> syncProfileTabs());
        holder[0].show();
    }

    private String profileName(int profile) {
        return getString(profile == PlaybackPerformanceSetting.PROFILE_LIGHTWEIGHT
                ? R.string.player_performance_lightweight
                : R.string.player_performance_auto);
    }

    private void updateProfileHint() {
        if (profileHint == null) return;
        int overrideCount = PlaybackPerformanceSetting.getOverrideCount(
                PlayerSetting.getPlayer());
        profileHint.setText(overrideCount == 0
                ? getString(R.string.player_performance_preset_hint,
                        profileName(PlaybackPerformanceSetting.getProfile()))
                : getString(R.string.player_performance_custom_hint,
                        profileName(PlaybackPerformanceSetting.getProfile()), overrideCount));
    }

    private TabLayout createProfileTabs() {
        TabLayout tabs = new TabLayout(requireContext());
        tabs.setBackgroundColor(Color.TRANSPARENT);
        tabs.setTabMode(TabLayout.MODE_FIXED);
        tabs.setTabGravity(TabLayout.GRAVITY_FILL);
        tabs.setSelectedTabIndicatorColor(ThemeController.current().colorPrimary());
        tabs.setTabTextColors(ThemeController.current().colorOnSurfaceVariant(), ThemeController.current().colorPrimary());
        tabs.setTabRippleColor(ColorStateList.valueOf(Color.TRANSPARENT));
        tabs.setUnboundedRipple(false);
        tabs.setFocusable(false);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (syncingProfileTabs) return;
                confirmApply(profileAt(tab.getPosition()));
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (syncingProfileTabs) return;
                confirmApply(profileAt(tab.getPosition()));
            }
        });
        syncProfileTabs(tabs);
        return tabs;
    }

    private void configureProfileTabFocus(TabLayout tabs) {
        if (!DeviceModePolicy.current().isTv() || tabs.getChildCount() == 0) return;
        View strip = tabs.getChildAt(0);
        if (!(strip instanceof ViewGroup tabStrip)) return;
        for (int i = 0; i < tabStrip.getChildCount(); i++) {
            View tab = tabStrip.getChildAt(i);
            tab.setFocusable(true);
            tab.setFocusableInTouchMode(true);
            tab.setBackgroundResource(R.drawable.selector_mpv_tab_focus);
        }
    }

    private void syncProfileTabs() {
        if (profileTabs != null) syncProfileTabs(profileTabs);
    }

    private void syncProfileTabs(TabLayout tabs) {
        syncingProfileTabs = true;
        int[] profiles = PlaybackProfileMergePolicy.selectableProfiles(
                PlaybackPerformanceSetting.isRecommendedMerged());
        boolean rebuilt = !profileTabsMatch(tabs, profiles);
        if (rebuilt) {
            tabs.removeAllTabs();
            for (int profile : profiles) {
                tabs.addTab(tabs.newTab()
                        .setText(profileLabel(profile))
                        .setTag(profile), false);
            }
        }
        for (int index = 0; index < profiles.length; index++) {
            TabLayout.Tab tab = tabs.getTabAt(index);
            if (tab != null) tab.setText(profileLabel(profiles[index]));
        }
        int position = profilePosition(PlaybackPerformanceSetting.getProfile());
        tabs.selectTab(position < 0 ? null : tabs.getTabAt(position));
        syncingProfileTabs = false;
        updateProfileHint();
        if (rebuilt) tabs.post(() -> configureProfileTabFocus(tabs));
    }

    private boolean profileTabsMatch(TabLayout tabs, int[] profiles) {
        if (tabs.getTabCount() != profiles.length) return false;
        for (int index = 0; index < profiles.length; index++) {
            TabLayout.Tab tab = tabs.getTabAt(index);
            if (tab == null
                    || !Integer.valueOf(profiles[index]).equals(tab.getTag())) {
                return false;
            }
        }
        return true;
    }

    private int profileAt(int position) {
        int[] profiles = PlaybackProfileMergePolicy.selectableProfiles(
                PlaybackPerformanceSetting.isRecommendedMerged());
        return position >= 0 && position < profiles.length
                ? profiles[position]
                : PlaybackPerformanceSetting.PROFILE_AUTO;
    }

    private int profilePosition(int profile) {
        return PlaybackProfileMergePolicy.positionOf(
                profile,
                PlaybackPerformanceSetting.isRecommendedMerged());
    }

    private CharSequence profileLabel(int profile) {
        return switch (profile) {
            case PlaybackPerformanceSetting.PROFILE_LIGHTWEIGHT ->
                    getString(R.string.player_performance_lightweight);
            default -> {
                int overrideCount = PlaybackPerformanceSetting.getOverrideCount(
                        PlayerSetting.getPlayer());
                yield overrideCount == 0
                        ? getString(R.string.player_performance_auto)
                        : getString(R.string.player_performance_custom)
                        + " · 已改" + overrideCount + "项";
            }
        };
    }

    private void refreshRows() {
        if (list == null) return;
        View focused = list.findFocus();
        Object focusedOption = focused == null ? null : focused.getTag();
        ScrollView scroll = (ScrollView) list.getParent();
        int scrollY = scroll.getScrollY();
        list.removeAllViews();
        PlaybackPerformanceUiPolicy.Split split = optionSplit();
        addHeader(getString(R.string.player_performance_common_section));
        for (PlaybackPerformanceOption option : split.common()) {
            addRow(option.id(), option.title(), optionValue(option.id()),
                    optionAction(option.id(), option.title()));
        }
        String section = "";
        for (PlaybackPerformanceOption option : split.advanced()) {
            if (!section.equals(option.section())) {
                section = option.section();
                addHeader(section);
            }
            addRow(option.id(), option.title(), optionValue(option.id()),
                    optionAction(option.id(), option.title()));
        }
        // Row indices can change when a setting reveals another option.
        if (focusedOption != null) {
            View row = list.findViewWithTag(focusedOption);
            if (row != null) row.requestFocus();
        }
        // Restore after layout so ScrollView's focus handling cannot move us.
        OneShotPreDrawListener.add(scroll, () -> scroll.scrollTo(0, scrollY));
    }

    private String playerName() {
        return switch (PlayerSetting.getPlayer()) {
            case PlayerSetting.IJK -> "IJK";
            case PlayerSetting.MPV -> "MPV";
            default -> "EXO";
        };
    }

    private PlaybackPerformanceUiPolicy.Split optionSplit() {
        return PlaybackPerformanceUiPolicy.splitForKernel(
                PlayerSetting.getPlayer());
    }

    private String optionValue(String id) {
        return switch (id) {
            case PlaybackPerformanceCatalog.PROFILE -> PlaybackPerformanceSetting.getProfileName();
            case PlaybackPerformanceCatalog.RENDER -> renderText();
            case PlaybackPerformanceCatalog.TRACK_LIMIT -> onOff(PlaybackPerformanceSetting.isTrackLimitEnabled());
            case PlaybackPerformanceCatalog.ADAPTIVE_DOWNGRADE -> onOff(PlaybackPerformanceSetting.isAdaptiveDowngradeEnabled());
            case PlaybackPerformanceCatalog.BANDWIDTH_METER -> onOff(PlaybackPerformanceSetting.isBandwidthMeterEnabled());
            case PlaybackPerformanceCatalog.TUNNEL -> onOff(PlayerSetting.isTunnel());
            case PlaybackPerformanceCatalog.BUFFER_TIME -> PlaybackPerformanceSetting.getForwardBufferText();
            case PlaybackPerformanceCatalog.BUFFER_BYTES -> PlaybackPerformanceSetting.getMemoryBufferText();
            case PlaybackPerformanceCatalog.BACK_BUFFER -> PlaybackPerformanceSetting.getPlayedDataRetentionText();
            case PlaybackPerformanceCatalog.PLAY_CACHE -> PlaybackPerformanceSetting.getPlaybackDiskCacheText();
            case PlaybackPerformanceCatalog.LOAD_SELECTED_TRACKS -> onOff(PlaybackPerformanceSetting.isLoadOnlySelectedTracksEnabled());
            case PlaybackPerformanceCatalog.PRELOAD -> PlaybackPerformanceSetting.isAuto(id) ? "自动 · 按资源" : onOff(PreloadSetting.isPreload());
            case PlaybackPerformanceCatalog.PRELOAD_THREADS -> PlaybackPerformanceSetting.isAuto(id) ? "自动 · 0～2 条" : PreloadSetting.getPreloadThreads() + " 条";
            case PlaybackPerformanceCatalog.PRELOAD_SIZE -> FileUtil.byteCountToDisplaySize(PreloadSetting.getPreloadSizeBytes());
            case PlaybackPerformanceCatalog.PRELOAD_TIME -> PlaybackPerformanceSetting.isAuto(id) ? "自动 · 单次10～30秒" : "单次" + PreloadSetting.getPreloadTimeSeconds() + "秒";
            case PlaybackPerformanceCatalog.PRELOAD_AHEAD -> preloadAheadText();
            case PlaybackPerformanceCatalog.PRELOAD_PAUSE -> pausePreloadText();
            case PlaybackPerformanceCatalog.CODEC_ASYNC -> ExoPerformanceSetting.getCodecQueueText();
            case PlaybackPerformanceCatalog.DYNAMIC_SCHEDULING -> onOff(PlaybackPerformanceSetting.isDynamicSchedulingEnabled());
            case PlaybackPerformanceCatalog.DURATION_PROGRESS -> ExoPerformanceSetting.getCodecQueueMode() == ExoPerformanceSetting.CODEC_QUEUE_SYNC ? "同步队列不可用" : onOff(PlaybackPerformanceSetting.isVideoDurationProgressEnabled());
            case PlaybackPerformanceCatalog.LATE_DROP -> onOff(PlaybackPerformanceSetting.isLateDropInputEnabled());
            case PlaybackPerformanceCatalog.SURFACE_FIXED_SIZE -> onOff(PlaybackPerformanceSetting.isSurfaceFixedSizeEnabled());
            case PlaybackPerformanceCatalog.DECODER_FALLBACK -> onOff(PlaybackPerformanceSetting.isDecoderFallbackEnabled());
            case PlaybackPerformanceCatalog.DV7_HDR10_FALLBACK ->
                    PlayerSetting.getPlayer() == PlayerSetting.MPV
                            ? PlaybackPerformanceSetting.getMpvDv7HandlingText()
                            : PlaybackPerformanceSetting.getDv7HandlingText();
            case PlaybackPerformanceCatalog.DEFERRED_CUES -> onOff(PlaybackPerformanceSetting.isDeferredCuesEnabled());
            case PlaybackPerformanceCatalog.SOFT_VIDEO_TUNE -> onOff(PlaybackPerformanceSetting.isSoftVideoTuneEnabled());
            case PlaybackPerformanceCatalog.AUDIO_PASSTHROUGH -> onOff(PlayerSetting.isAudioPassThrough());
            case PlaybackPerformanceCatalog.MPV_MULTICHANNEL_AUDIO -> MpvPerformanceSetting.getMultichannelAudioText();
            case PlaybackPerformanceCatalog.PREFER_AAC -> onOff(PlayerSetting.isPreferAAC());
            case PlaybackPerformanceCatalog.AUDIO_SOFT_PREFER -> onOff(PlayerSetting.isAudioPrefer());
            case PlaybackPerformanceCatalog.VIDEO_SOFT_PREFER -> onOff(PlayerSetting.isVideoPrefer());
            case PlaybackPerformanceCatalog.MPV_OUTPUT -> MpvPerformanceSetting.getOutputModeText();
            case PlaybackPerformanceCatalog.MPV_RENDER -> mpvRenderText();
            case PlaybackPerformanceCatalog.MPV_VULKAN_BACKEND -> MpvPerformanceSetting.getVulkanBackendText();
            case PlaybackPerformanceCatalog.MPV_HWDEC -> MpvPerformanceSetting.getHwdecText();
            case PlaybackPerformanceCatalog.MPV_FRAME_RATE -> MpvPerformanceSetting.getFrameRateText();
            case PlaybackPerformanceCatalog.MPV_HLS_BITRATE -> MpvPerformanceSetting.getHlsBitrateText();
            case PlaybackPerformanceCatalog.MPV_REBUFFER -> formatSeconds(MpvPerformanceSetting.getRebufferMs());
            case PlaybackPerformanceCatalog.MPV_OPTION_PRIORITY -> MpvPerformanceSetting.getOptionPriorityText();
            case PlaybackPerformanceCatalog.MPV_SYNC -> MpvPerformanceSetting.getSyncText();
            case PlaybackPerformanceCatalog.MPV_FRAME_DROP -> MpvPerformanceSetting.getFrameDropText();
            case PlaybackPerformanceCatalog.MPV_INTERPOLATION -> onOff(MpvPerformanceSetting.isInterpolation());
            case PlaybackPerformanceCatalog.MPV_SOFT_TUNE -> MpvPerformanceSetting.getSoftTuneText();
            case PlaybackPerformanceCatalog.IJK_SCENE -> IjkPerformanceSetting.getSceneText();
            case PlaybackPerformanceCatalog.IJK_BUFFER -> ijkBufferText();
            case PlaybackPerformanceCatalog.IJK_PACKET_BUFFERING -> onOff(IjkPerformanceSetting.isPacketBuffering());
            case PlaybackPerformanceCatalog.IJK_WATER -> PlaybackPerformanceSetting.isAuto(PlayerSetting.IJK, id)
                    ? "自动 · 0.1～5秒" : IjkPerformanceSetting.getWaterText();
            case PlaybackPerformanceCatalog.IJK_PICTURE_QUEUE -> PlaybackPerformanceSetting.isAuto(PlayerSetting.IJK, id)
                    ? "自动 · 3帧" : IjkPerformanceSetting.getPictureQueue() + "帧";
            case PlaybackPerformanceCatalog.IJK_FRAME_DROP -> IjkPerformanceSetting.getDropText();
            case PlaybackPerformanceCatalog.IJK_ACCURATE_SEEK -> onOff(IjkPerformanceSetting.isAccurateSeek());
            case PlaybackPerformanceCatalog.IJK_PROBE -> IjkPerformanceSetting.getProbeText();
            case PlaybackPerformanceCatalog.IJK_SOFT_TUNE -> PlaybackPerformanceSetting.isAuto(PlayerSetting.IJK, id)
                    ? "自动 · 关闭～积极" : IjkPerformanceSetting.getSoftTuneText();
            case PlaybackPerformanceCatalog.IJK_RTSP_TRANSPORT -> IjkPerformanceSetting.getRtspTransportText();
            case PlaybackPerformanceCatalog.IJK_RECONNECT -> onOff(IjkPerformanceSetting.isReconnect());
            case PlaybackPerformanceCatalog.EXO_FRAME_RATE -> ExoPerformanceSetting.getFrameRateText();
            case PlaybackPerformanceCatalog.EXO_START_BUFFER -> PlaybackPerformanceSetting.getExoStartBufferText();
            case PlaybackPerformanceCatalog.EXO_REBUFFER -> PlaybackPerformanceSetting.getExoRebufferText();
            case PlaybackPerformanceCatalog.EXO_LEARNING_RESET -> learningResetText();
            case PlaybackPerformanceCatalog.EXO_PRIORITIZE_TIME -> PlaybackPerformanceSetting.getExoPrioritizeTimeText();
            case PlaybackPerformanceCatalog.EXO_NETWORK_PROTECTION -> ExoPerformanceSetting.getNetworkProtectionText();
            default -> "";
        };
    }

    private Runnable optionAction(String id, String title) {
        return switch (id) {
            case PlaybackPerformanceCatalog.PROFILE -> null;
            case PlaybackPerformanceCatalog.RENDER -> this::toggleRender;
            case PlaybackPerformanceCatalog.TRACK_LIMIT -> () -> toggle(PlaybackPerformanceSetting::isTrackLimitEnabled, PlaybackPerformanceSetting::putTrackLimitEnabled);
            case PlaybackPerformanceCatalog.ADAPTIVE_DOWNGRADE -> () -> toggle(PlaybackPerformanceSetting::isAdaptiveDowngradeEnabled, PlaybackPerformanceSetting::putAdaptiveDowngradeEnabled);
            case PlaybackPerformanceCatalog.BANDWIDTH_METER -> () -> toggle(PlaybackPerformanceSetting::isBandwidthMeterEnabled, PlaybackPerformanceSetting::putBandwidthMeterEnabled);
            case PlaybackPerformanceCatalog.TUNNEL -> () -> {
                PlayerSetting.putTunnel(!PlayerSetting.isTunnel());
                PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.TUNNEL);
                refresh();
            };
            case PlaybackPerformanceCatalog.BUFFER_TIME -> () -> showBufferChoice(title);
            case PlaybackPerformanceCatalog.BUFFER_BYTES -> () -> showBufferBytesChoice(title);
            case PlaybackPerformanceCatalog.BACK_BUFFER -> () -> showBackBufferChoice(title);
            case PlaybackPerformanceCatalog.PLAY_CACHE -> () -> showPlayCacheChoice(title);
            case PlaybackPerformanceCatalog.LOAD_SELECTED_TRACKS -> () -> toggle(PlaybackPerformanceSetting::isLoadOnlySelectedTracksEnabled, PlaybackPerformanceSetting::putLoadOnlySelectedTracksEnabled);
            case PlaybackPerformanceCatalog.PRELOAD -> () -> {
                PreloadSetting.putPreload(!PreloadSetting.isPreload());
                PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD);
                refresh();
            };
            case PlaybackPerformanceCatalog.PRELOAD_THREADS -> () -> showChoice(title, new String[]{"1 条","2 条","3 条","4 条"}, PreloadSetting.getPreloadThreads()-PreloadSetting.MIN_THREADS, i -> { PreloadSetting.putPreloadThreads(PreloadSetting.MIN_THREADS+i); PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD_THREADS); });
            case PlaybackPerformanceCatalog.PRELOAD_SIZE -> () -> showPreloadSizeChoice(title);
            case PlaybackPerformanceCatalog.PRELOAD_TIME -> () -> showPreloadTimeChoice(title);
            case PlaybackPerformanceCatalog.PRELOAD_AHEAD -> () -> showPreloadAheadChoice(title);
            case PlaybackPerformanceCatalog.PRELOAD_PAUSE -> this::cyclePausePreload;
            case PlaybackPerformanceCatalog.CODEC_ASYNC -> () -> showChoice(title, new String[]{"自动","异步","同步"}, ExoPerformanceSetting.getCodecQueueMode(), ExoPerformanceSetting::putCodecQueueMode);
            case PlaybackPerformanceCatalog.DYNAMIC_SCHEDULING -> () -> toggle(PlaybackPerformanceSetting::isDynamicSchedulingEnabled, PlaybackPerformanceSetting::putDynamicSchedulingEnabled);
            case PlaybackPerformanceCatalog.DURATION_PROGRESS -> ExoPerformanceSetting.getCodecQueueMode() == ExoPerformanceSetting.CODEC_QUEUE_SYNC ? null : () -> toggle(PlaybackPerformanceSetting::isVideoDurationProgressEnabled, PlaybackPerformanceSetting::putVideoDurationProgressEnabled);
            case PlaybackPerformanceCatalog.LATE_DROP -> () -> toggle(PlaybackPerformanceSetting::isLateDropInputEnabled, PlaybackPerformanceSetting::putLateDropInputEnabled);
            case PlaybackPerformanceCatalog.SURFACE_FIXED_SIZE -> () -> toggle(PlaybackPerformanceSetting::isSurfaceFixedSizeEnabled, PlaybackPerformanceSetting::putSurfaceFixedSizeEnabled);
            case PlaybackPerformanceCatalog.DECODER_FALLBACK -> () -> toggle(PlaybackPerformanceSetting::isDecoderFallbackEnabled, PlaybackPerformanceSetting::putDecoderFallbackEnabled);
            case PlaybackPerformanceCatalog.DV7_HDR10_FALLBACK -> () -> {
                if (PlayerSetting.getPlayer() == PlayerSetting.MPV) {
                    int mode = PlaybackPerformanceSetting.getMpvDv7HandlingMode();
                    PlaybackPerformanceSetting.putMpvDv7HandlingMode(
                            PlaybackPerformanceSetting.nextMpvDv7HandlingMode(mode));
                    refresh();
                    return;
                }
                int mode = PlaybackPerformanceSetting.getDv7HandlingMode();
                PlaybackPerformanceSetting.putDv7HandlingMode(
                        mode == PlaybackPerformanceSetting.DV7_HANDLING_P81
                                ? PlaybackPerformanceSetting.DV7_HANDLING_HDR10
                                : PlaybackPerformanceSetting.DV7_HANDLING_P81);
                refresh();
            };
            case PlaybackPerformanceCatalog.DEFERRED_CUES -> () -> toggle(PlaybackPerformanceSetting::isDeferredCuesEnabled, PlaybackPerformanceSetting::putDeferredCuesEnabled);
            case PlaybackPerformanceCatalog.SOFT_VIDEO_TUNE -> () -> toggle(PlaybackPerformanceSetting::isSoftVideoTuneEnabled, PlaybackPerformanceSetting::putSoftVideoTuneEnabled);
            case PlaybackPerformanceCatalog.AUDIO_PASSTHROUGH -> () -> togglePlayer(id, PlayerSetting::isAudioPassThrough, PlayerSetting::putAudioPassThrough);
            case PlaybackPerformanceCatalog.MPV_MULTICHANNEL_AUDIO -> () -> {
                MpvPerformanceSetting.putMultichannelAudioMode(
                        MpvPerformanceSetting.isMultichannelPcm()
                                ? MpvPerformanceSetting.MULTICHANNEL_STEREO_COMPAT
                                : MpvPerformanceSetting.MULTICHANNEL_PCM);
                refresh();
            };
            case PlaybackPerformanceCatalog.PREFER_AAC -> () -> togglePlayer(id, PlayerSetting::isPreferAAC, PlayerSetting::putPreferAAC);
            case PlaybackPerformanceCatalog.AUDIO_SOFT_PREFER -> () -> togglePlayer(id, PlayerSetting::isAudioPrefer, PlayerSetting::putAudioPrefer);
            case PlaybackPerformanceCatalog.VIDEO_SOFT_PREFER -> () -> togglePlayer(id, PlayerSetting::isVideoPrefer, PlayerSetting::putVideoPrefer);
            case PlaybackPerformanceCatalog.MPV_OUTPUT -> () -> showChoice(title, new String[]{"自动","GPU渲染","电视直出"}, MpvPerformanceSetting.getOutputMode(), MpvPerformanceSetting::putOutputMode);
            case PlaybackPerformanceCatalog.MPV_RENDER -> !isMpvVulkanAvailable() && PlayerSetting.getMpvRender() == PlayerSetting.MPV_RENDER_OPENGL ? null : () -> {
                PlayerSetting.putMpvRender(PlayerSetting.getMpvRender() == PlayerSetting.MPV_RENDER_OPENGL ? PlayerSetting.MPV_RENDER_VULKAN : PlayerSetting.MPV_RENDER_OPENGL);
                PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.MPV_RENDER);
                refresh();
            };
            case PlaybackPerformanceCatalog.MPV_VULKAN_BACKEND -> () -> showChoice(title, new String[]{"direct","legacy","stable"}, MpvPerformanceSetting.getVulkanBackend()-1, i -> MpvPerformanceSetting.putVulkanBackend(i+1));
            case PlaybackPerformanceCatalog.MPV_HWDEC -> () -> showChoice(title, new String[]{"自动回退","零拷贝优先","兼容复制"}, MpvPerformanceSetting.getHwdecMode(), MpvPerformanceSetting::putHwdecMode);
            case PlaybackPerformanceCatalog.MPV_FRAME_RATE -> () -> {
                MpvPerformanceSetting.putFrameRateMode((MpvPerformanceSetting.getFrameRateMode() + 1) % 2);
                refresh();
            };
            case PlaybackPerformanceCatalog.MPV_HLS_BITRATE -> () -> showChoice(title, new String[]{"最高码率","不超过15Mbps","不超过8Mbps","最低码率"}, MpvPerformanceSetting.getHlsBitrateMode(), MpvPerformanceSetting::putHlsBitrateMode);
            case PlaybackPerformanceCatalog.MPV_REBUFFER -> () -> showSecondsChoice(title, new int[]{1000,2000,3000,5000,8000,10000,15000}, MpvPerformanceSetting.getRebufferMs(), MpvPerformanceSetting::putRebufferMs);
            case PlaybackPerformanceCatalog.MPV_OPTION_PRIORITY -> () -> {
                MpvPerformanceSetting.putOptionPriority(MpvPerformanceSetting.isPerformancePriority() ? MpvPerformanceSetting.PRIORITY_CONFIG : MpvPerformanceSetting.PRIORITY_PERFORMANCE);
                refresh();
            };
            case PlaybackPerformanceCatalog.MPV_SYNC -> () -> {
                MpvPerformanceSetting.putSyncMode((MpvPerformanceSetting.getSyncMode() + 1) % 2);
                refresh();
            };
            case PlaybackPerformanceCatalog.MPV_FRAME_DROP -> () -> showChoice(title, new String[]{"输出丢帧","关闭","解码丢帧"}, MpvPerformanceSetting.getFrameDropMode(), MpvPerformanceSetting::putFrameDropMode);
            case PlaybackPerformanceCatalog.MPV_INTERPOLATION -> () -> {
                MpvPerformanceSetting.putInterpolation(!MpvPerformanceSetting.isInterpolation());
                refresh();
            };
            case PlaybackPerformanceCatalog.MPV_SOFT_TUNE -> () -> showChoice(title, new String[]{"关闭","温和","积极"}, MpvPerformanceSetting.getSoftTuneMode(), MpvPerformanceSetting::putSoftTuneMode);
            case PlaybackPerformanceCatalog.IJK_SCENE -> () -> showChoice(title, new String[]{"自动","点播","直播稳定","直播低延迟"}, IjkPerformanceSetting.getScene(), IjkPerformanceSetting::putScene);
            case PlaybackPerformanceCatalog.IJK_BUFFER -> () -> showBufferBytesChoice(title);
            case PlaybackPerformanceCatalog.IJK_PACKET_BUFFERING -> () -> {
                IjkPerformanceSetting.putPacketBuffering(!IjkPerformanceSetting.isPacketBuffering());
                refresh();
            };
            case PlaybackPerformanceCatalog.IJK_WATER -> () -> showChoice(title, new String[]{"低","标准","稳定"}, IjkPerformanceSetting.getWaterMode(), IjkPerformanceSetting::putWaterMode);
            case PlaybackPerformanceCatalog.IJK_PICTURE_QUEUE -> () -> showChoice(title, new String[]{"3帧","5帧","8帧"}, IjkPerformanceSetting.getPictureQueue()==3?0:IjkPerformanceSetting.getPictureQueue()==5?1:2, i -> IjkPerformanceSetting.putPictureQueue(new int[]{3,5,8}[i]));
            case PlaybackPerformanceCatalog.IJK_FRAME_DROP -> () -> showChoice(title, new String[]{"关闭","标准","积极"}, IjkPerformanceSetting.getDropMode(), IjkPerformanceSetting::putDropMode);
            case PlaybackPerformanceCatalog.IJK_ACCURATE_SEEK -> () -> {
                IjkPerformanceSetting.putAccurateSeek(!IjkPerformanceSetting.isAccurateSeek());
                refresh();
            };
            case PlaybackPerformanceCatalog.IJK_PROBE -> () -> showChoice(title, new String[]{"系统默认","快速","完整"}, IjkPerformanceSetting.getProbeMode(), IjkPerformanceSetting::putProbeMode);
            case PlaybackPerformanceCatalog.IJK_SOFT_TUNE -> () -> showChoice(title, new String[]{"关闭","温和","积极"}, IjkPerformanceSetting.getSoftTuneMode(), IjkPerformanceSetting::putSoftTuneMode);
            case PlaybackPerformanceCatalog.IJK_RTSP_TRANSPORT -> () -> showChoice(title, new String[]{"自动","TCP","UDP"}, IjkPerformanceSetting.getRtspTransport(), IjkPerformanceSetting::putRtspTransport);
            case PlaybackPerformanceCatalog.IJK_RECONNECT -> () -> {
                IjkPerformanceSetting.putReconnect(!IjkPerformanceSetting.isReconnect());
                refresh();
            };
            case PlaybackPerformanceCatalog.EXO_FRAME_RATE -> () -> showChoice(title, new String[]{"关闭","仅无缝","电影强制","分辨率+刷新率"}, ExoPerformanceSetting.getFrameRateMode(), ExoPerformanceSetting::putFrameRateMode);
            case PlaybackPerformanceCatalog.EXO_START_BUFFER -> () -> showStartBufferChoice(title);
            case PlaybackPerformanceCatalog.EXO_REBUFFER -> () -> showSecondsChoice(title, new int[]{1000,2000,3000,5000,8000,10000,15000}, ExoPerformanceSetting.getRebufferMs(), ExoPerformanceSetting::putRebufferMs);
            case PlaybackPerformanceCatalog.EXO_LEARNING_RESET -> this::confirmResetLearning;
            case PlaybackPerformanceCatalog.EXO_PRIORITIZE_TIME -> () -> {
                ExoPerformanceSetting.putPrioritizeTime(!ExoPerformanceSetting.isPrioritizeTime());
                refresh();
            };
            case PlaybackPerformanceCatalog.EXO_NETWORK_PROTECTION -> () -> {
                ExoPerformanceSetting.putNetworkProtectionMode(ExoPerformanceSetting.nextNetworkProtectionMode());
                refresh();
            };
            default -> null;
        };
    }

    private String learningResetText() {
        int count = ExoPerformanceSetting.getAutoLearningEntryCount();
        return count <= 0 ? getString(R.string.player_performance_exo_learning_empty)
                : getString(R.string.player_performance_exo_learning_count, count);
    }

    private void confirmResetLearning() {
        android.content.Context context = requireContext();
        MaterialTextView message = new MaterialTextView(context);
        message.setText(R.string.player_performance_exo_learning_reset_message);
        message.setTextColor(LightDialog.text(context));
        message.setTextSize(16);
        Dialog[] holder = new Dialog[1];
        holder[0] = LightDialog.create(context,
                getString(R.string.player_performance_exo_learning_reset_title), message,
                getString(R.string.dialog_positive), view -> {
                    ExoPerformanceSetting.resetAutoLearning();
                    holder[0].dismiss();
                    Notify.show(getString(R.string.player_performance_exo_learning_reset_done));
                    refreshRows();
                },
                getString(R.string.dialog_negative), null);
        holder[0].show();
    }

    private void toggle(java.util.function.BooleanSupplier getter, java.util.function.Consumer<Boolean> setter) {
        setter.accept(!getter.getAsBoolean());
        refresh();
    }

    private void togglePlayer(String optionId, java.util.function.BooleanSupplier getter, java.util.function.Consumer<Boolean> setter) {
        setter.accept(!getter.getAsBoolean());
        PlaybackPerformanceSetting.markOverride(optionId);
        refresh();
    }

    private void addHeader(String text) {
        MaterialTextView header = new MaterialTextView(requireContext());
        header.setText(text);
        header.setTextColor(ThemeController.current().colorOnSurfaceVariant());
        header.setTextSize(13);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        params.topMargin = list.getChildCount() == 0 ? 0 : dp(8);
        list.addView(header, params);
    }

    private void addRow(String id, String label, String value, Runnable action) {
        boolean overridden = PlaybackPerformanceSetting.isOverridden(
                PlayerSetting.getPlayer(), id);
        MaterialButton button = new MaterialButton(requireContext());
        button.setTag(id);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setSingleLine(false);
        button.setMinHeight(dp(46));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setText(label + "    " + value);
        button.setTextSize(14);
        button.setTextColor(ColorStateList.valueOf(ThemeController.current().colorOnSurface()));
        button.setBackgroundTintList(ColorStateList.valueOf(overridden
                ? ThemeController.current().colorPrimaryContainer() : ThemeController.current().colorSurfaceContainerLowest()));
        button.setCornerRadius(dp(14));
        button.setStrokeColor(ColorStateList.valueOf(overridden
                ? ThemeController.current().colorPrimary() : ThemeController.current().colorOutlineVariant()));
        button.setStrokeWidth(dp(1));
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        button.setEnabled(action != null);
        button.setOnFocusChangeListener((view, hasFocus) ->
                styleRow(button, action != null, overridden, hasFocus));
        if (action != null) button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        params.bottomMargin = dp(7);
        list.addView(button, params);
    }

    private void styleRow(MaterialButton button, boolean enabled,
                          boolean overridden, boolean focused) {
        ThemeTokens tokens = ThemeController.current();
        int text = focused ? tokens.colorOnPrimary()
                : enabled ? tokens.colorOnSurface() : tokens.colorOnSurfaceVariant();
        int bg = focused ? tokens.colorPrimary()
                : overridden ? tokens.colorPrimaryContainer() : tokens.colorSurfaceContainerLowest();
        int stroke = focused ? tokens.colorPrimary()
                : overridden ? tokens.colorPrimary()
                : tokens.colorOutlineVariant();
        button.setTextColor(ColorStateList.valueOf(text));
        button.setBackgroundTintList(ColorStateList.valueOf(bg));
        button.setStrokeColor(ColorStateList.valueOf(stroke));
        button.setStrokeWidth(dp(focused ? 2 : 1));
    }

    private void toggleRender() {
        PlayerSetting.putRender(PlayerSetting.getRender() == PlayerSetting.RENDER_SURFACE ? PlayerSetting.RENDER_TEXTURE : PlayerSetting.RENDER_SURFACE);
        PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.RENDER);
        refresh();
    }

    /** 多档选项弹窗直选（当前值打勾），替代点一下循环一档。 */
    private void showChoice(String title, String[] labels, int selected, java.util.function.IntConsumer apply) {
        ChoiceDialog.showSingle(getChildFragmentManager(), title, labels,
                Math.max(-1, Math.min(selected, labels.length - 1)),
                which -> { apply.accept(which); refresh(); });
    }

    private void showSecondsChoice(String title, int[] valuesMs, int currentMs, java.util.function.IntConsumer apply) {
        String[] labels = new String[valuesMs.length];
        int selected = 0;
        for (int i = 0; i < valuesMs.length; i++) {
            labels[i] = formatSeconds(valuesMs[i]);
            if (valuesMs[i] == currentMs) selected = i;
        }
        showChoice(title, labels, selected, i -> apply.accept(valuesMs[i]));
    }

    /** 起播阈值：自动学习（按站点学习、封顶3秒）与固定秒数互斥，选自动清 override。 */
    private void showStartBufferChoice(String title) {
        int[] valuesMs = {500, 1000, 1500, 2000, 3000};
        String[] labels = new String[valuesMs.length + 1];
        labels[0] = "自动学习（最高3秒）";
        int selected = ExoPerformanceSetting.isStartBufferAuto() ? 0 : -1;
        for (int i = 0; i < valuesMs.length; i++) {
            labels[i + 1] = formatSeconds(valuesMs[i]);
            if (selected < 0 && valuesMs[i] == ExoPerformanceSetting.getStartBufferMs()) {
                selected = i + 1;
            }
        }
        showChoice(title, labels, selected, i -> {
            if (i == 0) ExoPerformanceSetting.putStartBufferAuto();
            else ExoPerformanceSetting.putStartBufferMs(valuesMs[i - 1]);
        });
    }

    private void showBufferChoice(String title) {
        // 只列整数档（level 0/1/4/7/10）+ 自定义；旧存档在已删小数档时
        // 显示/实际值保持原公式，弹窗里无选中项。
        int[] levels = {0, 1, 4, 7, 10};
        String[] labels = new String[levels.length + 1];
        for (int i = 0; i < levels.length; i++) labels[i] = bufferLevelLabel(levels[i]);
        labels[levels.length] = PlayerSetting.hasCustomBuffer()
                ? "自定义 · " + PlayerSetting.getCustomBufferMinSeconds() + "～" + PlayerSetting.getCustomBufferMaxSeconds() + "秒"
                : "自定义…";
        int current = PlayerSetting.getBuffer();
        int selected = -1;
        for (int i = 0; i < levels.length; i++) if (levels[i] == current) selected = i;
        if (current == com.fongmi.android.tv.setting.KernelPerformanceSetting.BUFFER_CUSTOM_LEVEL) selected = levels.length;
        showChoice(title, labels, selected, which -> {
            if (which == levels.length) {
                showCustomBufferInput(title);
                return;
            }
            PlayerSetting.putBuffer(levels[which]);
            PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.BUFFER_TIME);
        });
    }

    private void showCustomBufferInput(String title) {
        android.content.Context context = requireContext();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText minInput = customSecondsInput(context, "最低",
                PlayerSetting.hasCustomBuffer() ? PlayerSetting.getCustomBufferMinSeconds() : 10);
        android.widget.EditText maxInput = customSecondsInput(context, "最高",
                PlayerSetting.hasCustomBuffer() ? PlayerSetting.getCustomBufferMaxSeconds() : 20);
        MaterialTextView separator = new MaterialTextView(context);
        separator.setText("～");
        separator.setTextColor(LightDialog.text(context));
        separator.setTextSize(16);
        separator.setPadding(dp(8), 0, dp(8), 0);
        MaterialTextView unit = new MaterialTextView(context);
        unit.setText("秒");
        unit.setTextColor(LightDialog.text(context));
        unit.setTextSize(16);
        unit.setPadding(dp(8), 0, 0, 0);
        content.addView(minInput, new LinearLayout.LayoutParams(0, dp(52), 1f));
        content.addView(separator);
        content.addView(maxInput, new LinearLayout.LayoutParams(0, dp(52), 1f));
        content.addView(unit);
        Dialog[] holder = new Dialog[1];
        holder[0] = LightDialog.create(context, title + " · 自定义", content,
                getString(R.string.dialog_positive), view -> {
                    int min = parseSeconds(minInput);
                    int max = parseSeconds(maxInput);
                    if (!com.fongmi.android.tv.setting.KernelPerformanceSetting.isCustomBufferValid(min, max)) {
                        Notify.show("最低至少1秒，最高大于最低且不超过300秒");
                        return;
                    }
                    PlayerSetting.putCustomBuffer(min, max);
                    PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.BUFFER_TIME);
                    holder[0].dismiss();
                    refresh();
                },
                getString(R.string.dialog_negative), null);
        holder[0].show();
    }

    private android.widget.EditText customSecondsInput(android.content.Context context, String hint, int value) {
        android.widget.EditText input = new android.widget.EditText(context);
        input.setHint(hint);
        input.setText(String.valueOf(value));
        input.setSelectAllOnFocus(true);
        input.setSingleLine(true);
        input.setGravity(Gravity.CENTER);
        input.setTextSize(16);
        input.setTextColor(LightDialog.text(context));
        input.setHintTextColor(LightDialog.textSecondary(context));
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setBackgroundResource(R.drawable.selector_dialog_input);
        return input;
    }

    private int parseSeconds(android.widget.EditText input) {
        try {
            return Integer.parseInt(input.getText().toString().trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String bufferLevelLabel(int level) {
        if (PlayerSetting.getPlayer() == PlayerSetting.MPV) {
            return "目标" + (level == 0 ? 8 : Math.min(60, Math.max(15, level * 3))) + "秒";
        }
        if (level == 0) return "8～16秒";
        int minMs = 15_000 + (level - 1) * 15_000 / 9;
        return formatSeconds(minMs).replace("秒", "") + "～" + formatSeconds(minMs * 2);
    }

    private void showBufferBytesChoice(String title) {
        String[] labels = PlayerSetting.getPlayer() == PlayerSetting.MPV
                ? new String[]{"默认64MB", "64MB", "128MB", "256MB"}
                : new String[]{"设备自适应 · 最高256MB", "64MB", "128MB", "256MB"};
        showChoice(title, labels, PlayerSetting.getBufferBytesOption(), option -> {
            PlayerSetting.putBufferBytesOption(option);
            PlaybackPerformanceSetting.markOverride(PlayerSetting.getPlayer() == PlayerSetting.IJK
                    ? PlaybackPerformanceCatalog.IJK_BUFFER
                    : PlaybackPerformanceCatalog.BUFFER_BYTES);
        });
    }

    private void showBackBufferChoice(String title) {
        String[] labels = PlayerSetting.getPlayer() == PlayerSetting.MPV
                ? new String[]{"关闭", "少量 · 至少16MB", "中等 · 至少32MB", "与前向内存相同"}
                : new String[]{"关闭", "15秒", "30秒", "60秒"};
        showChoice(title, labels, PlayerSetting.getBackBufferOption(), option -> {
            PlayerSetting.putBackBufferOption(option);
            PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.BACK_BUFFER);
        });
    }

    private void showPlayCacheChoice(String title) {
        showChoice(title, new String[]{"128MB", "256MB", "512MB", "1GB", "2GB"},
                PlayerSetting.getPlayCacheOption(), option -> {
                    PlayerSetting.putPlayCacheOption(option);
                    PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PLAY_CACHE);
                });
    }

    private void showPreloadSizeChoice(String title) {
        String[] labels = new String[PreloadSetting.getPreloadSizeOptionCount()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = FileUtil.byteCountToDisplaySize(PreloadSetting.getPreloadSizeMbAt(i) * 1024L * 1024L);
        }
        showChoice(title, labels, PreloadSetting.getPreloadSizeIndex(), i -> {
            PreloadSetting.putPreloadSizeMb(PreloadSetting.getPreloadSizeMbAt(i));
            PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD_SIZE);
        });
    }

    private void showPreloadTimeChoice(String title) {
        int count = (PreloadSetting.MAX_TIME_SECONDS - PreloadSetting.MIN_TIME_SECONDS) / PreloadSetting.STEP_TIME_SECONDS + 1;
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) labels[i] = "单次" + (PreloadSetting.MIN_TIME_SECONDS + i * PreloadSetting.STEP_TIME_SECONDS) + "秒";
        int selected = (PreloadSetting.getPreloadTimeSeconds() - PreloadSetting.MIN_TIME_SECONDS) / PreloadSetting.STEP_TIME_SECONDS;
        showChoice(title, labels, selected, i -> {
            PreloadSetting.putPreloadTimeSeconds(PreloadSetting.MIN_TIME_SECONDS + i * PreloadSetting.STEP_TIME_SECONDS);
            PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD_TIME);
        });
    }

    private void showPreloadAheadChoice(String title) {
        String[] labels = new String[PreloadSetting.getPreloadAheadOptionCount()];
        for (int i = 0; i < labels.length; i++) {
            int seconds = PreloadSetting.getPreloadAheadSecondsAt(i);
            labels[i] = seconds == PreloadSetting.WHOLE_MEDIA_AHEAD_SECONDS ? "整部影片" : seconds / 60 + " 分钟";
        }
        showChoice(title, labels, PreloadSetting.getPreloadAheadIndex(), i -> {
            PreloadSetting.putPreloadAheadSeconds(PreloadSetting.getPreloadAheadSecondsAt(i));
            PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD_AHEAD);
        });
    }

    private void cyclePausePreload() {
        PreloadSetting.putPausePreloadPolicy(PreloadSetting.getNextPausePreloadPolicy());
        PlaybackPerformanceSetting.markOverride(PlaybackPerformanceCatalog.PRELOAD_PAUSE);
        refresh();
    }

    private String preloadAheadText() {
        int seconds = PreloadSetting.getPreloadAheadSeconds();
        return seconds == PreloadSetting.WHOLE_MEDIA_AHEAD_SECONDS
                ? "整部影片" : seconds / 60 + " 分钟";
    }

    private String ijkBufferText() {
        long configuredBytes = PlayerSetting.getBufferBytes(PlayerSetting.IJK);
        if (configuredBytes > 0) {
            return FileUtil.byteCountToDisplaySize(configuredBytes);
        }
        return PlaybackPerformanceSetting.isAuto(
                PlayerSetting.IJK,
                PlaybackPerformanceCatalog.IJK_BUFFER)
                ? "自动 · 4～15MB" : IjkPerformanceSetting.getBufferMb() + "MB";
    }

    private String pausePreloadText() {
        return switch (PreloadSetting.getPausePreloadPolicy()) {
            case PreloadSetting.PAUSE_PRELOAD_ALWAYS -> "始终";
            default -> "仅 WiFi";
        };
    }

    private String renderText() {
        return PlayerSetting.getRender() == PlayerSetting.RENDER_SURFACE ? "SurfaceView" : "TextureView";
    }

    private String mpvRenderText() {
        boolean automatic = PlaybackPerformanceSetting.isAuto(
                PlayerSetting.MPV, PlaybackPerformanceCatalog.MPV_RENDER);
        if (PlayerSetting.getMpvRender() == PlayerSetting.MPV_RENDER_VULKAN) {
            return isMpvVulkanAvailable()
                    ? "Vulkan" : "Vulkan（实际回退 OpenGL）";
        }
        String value = isMpvVulkanAvailable()
                ? "OpenGL" : "OpenGL（Vulkan 不可用）";
        return automatic ? "自动 · " + value : value;
    }

    private boolean isMpvVulkanAvailable() {
        return MPVLib.isVulkanRendererAvailable(AppContext.current().context());
    }

    private String onOff(boolean value) {
        return value ? "开" : "关";
    }

    private String formatSeconds(int milliseconds) {
        return milliseconds % 1000 == 0 ? milliseconds / 1000 + "秒" : String.format(java.util.Locale.US, "%.1f秒", milliseconds / 1000f);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
