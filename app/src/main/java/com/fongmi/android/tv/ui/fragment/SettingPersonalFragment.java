package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.FragmentSettingPersonalBinding;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.AutoBackupPolicy;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.ContentWidth;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.SliderNumberDialog;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.utils.AppBackup;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.utils.Path;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class SettingPersonalFragment extends BaseFragment {

    private FragmentSettingPersonalBinding mBinding;
    private String[] searchUi;
    private String[] siteColumn;
    private String[] globalHistoryMode;
    private String[] interfaceFailoverMode;
    private String[] searchResultSort;
    private String[] pageTransitionStyle;
    private String[] settingTransitionStyle;
    // 设置页动画弹窗顺序：缩放淡入（默认）/纯淡入/轻移淡入/整页滑入/无动画，
    // 与 select_setting_transition_style 一一对应到样式值
    private static final int[] SETTING_TRANSITION_VALUES = {
            Setting.PAGE_TRANSITION_SCALE, Setting.PAGE_TRANSITION_FADE,
            Setting.PAGE_TRANSITION_SHIFT, Setting.PAGE_TRANSITION_SLIDE,
            Setting.PAGE_TRANSITION_NONE};
    private boolean globalHistoryTouchStarted;

    public static SettingPersonalFragment newInstance() {
        return new SettingPersonalFragment();
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSettingPersonalBinding.inflate(inflater, container, false);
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
        setText();
    }

    @Override
    protected void initEvent() {
        mBinding.searchThread.setOnClickListener(this::setSearchThread);
        mBinding.navItems.setOnClickListener(this::setNavItems);
        mBinding.toolbarItems.setOnClickListener(this::setToolbarItems);
        mBinding.pageTransition.setOnClickListener(this::setPageTransition);
        mBinding.detailTransition.setOnClickListener(this::setDetailTransition);
        mBinding.tabTransition.setOnClickListener(this::setTabTransition);
        mBinding.settingTransition.setOnClickListener(this::setSettingTransition);
        mBinding.detailBackdrop.setOnClickListener(this::setDetailBackdrop);
        mBinding.autoBackup.setOnClickListener(this::setAutoBackup);
        mBinding.playbackOverlay.setOnClickListener(this::setPlaybackOverlay);
        mBinding.episodeHistory.setOnClickListener(this::setEpisodeHistory);
        // Require a touch sequence which starts on this row. Keep the marker through
        // ACTION_UP so the following real click can change the persisted mode.
        mBinding.globalHistory.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) globalHistoryTouchStarted = true;
            else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) globalHistoryTouchStarted = false;
            return false;
        });
        mBinding.globalHistory.setOnClickListener(view -> {
            if (!globalHistoryTouchStarted) return;
            globalHistoryTouchStarted = false;
            setGlobalHistory(view);
        });
        mBinding.interfaceFailover.setOnClickListener(this::setInterfaceFailover);
        mBinding.searchUi.setOnClickListener(this::setSearchUi);
        mBinding.siteColumn.setOnClickListener(this::setSiteColumn);
        mBinding.searchResultSort.setOnClickListener(this::setSearchResultSort);
        mBinding.resetApp.setOnClickListener(this::showResetAppDialog);
    }

    private void setText() {
        mBinding.searchThreadText.setText(String.valueOf(Setting.getSearchThread()));
        mBinding.navItemsText.setText(getString(R.string.setting_nav_items_summary, 2 + (Setting.isNavHistory() ? 1 : 0) + (Setting.isNavKeep() ? 1 : 0)));
        mBinding.toolbarItemsText.setText(getString(R.string.setting_toolbar_items_summary, Setting.getToolbarItems().size()));
        mBinding.pageTransitionText.setText((pageTransitionStyle = getResources().getStringArray(R.array.select_page_transition_style))[Setting.getPageTransitionStyle()]);
        mBinding.detailTransitionText.setText(pageTransitionStyle[Setting.getDetailTransitionStyle()]);
        mBinding.tabTransitionText.setText(pageTransitionStyle[Setting.getTabTransitionStyle()]);
        settingTransitionStyle = getResources().getStringArray(R.array.select_setting_transition_style);
        mBinding.settingTransitionText.setText(settingTransitionStyle[settingTransitionIndex()]);
        mBinding.detailBackdropText.setText(getSwitch(Setting.isDetailBackdrop()));
        mBinding.autoBackupText.setText(getAutoBackupText());
        mBinding.playbackOverlayText.setText(getSwitch(Setting.isPlaybackOverlayEnabled()));
        mBinding.episodeHistoryText.setText(getSwitch(Setting.isEpisodeHistory()));
        mBinding.globalHistoryText.setText((globalHistoryMode = getResources().getStringArray(R.array.select_global_history_mode))[Setting.getGlobalHistoryMode()]);
        mBinding.interfaceFailoverText.setText((interfaceFailoverMode = getResources().getStringArray(R.array.select_interface_failover_mode))[Setting.getInterfaceFailoverMode()]);
        mBinding.searchUiText.setText((searchUi = getResources().getStringArray(R.array.select_search_ui))[Setting.getSearchUi()]);
        mBinding.siteColumnText.setText((siteColumn = getResources().getStringArray(R.array.select_site_column))[Setting.getSiteColumn() - 1]);
        mBinding.searchResultSortText.setText((searchResultSort = getResources().getStringArray(R.array.select_search_result_sort))[Setting.getSearchResultSort()]);
    }


    private void setSearchThread(View view) {
        SliderNumberDialog.show(requireActivity(), R.string.setting_search_thread, Setting.getSearchThread(), 1, 30, value -> {
            Setting.putSearchThread(value);
            setText();
        });
    }

    private void setNavItems(View view) {
        // 勾选显隐 + 上移/下移排序，影视/设置保底不可隐藏；改动即时生效
        com.fongmi.android.tv.ui.dialog.NavItemsDialog.show(requireContext(), this::setText);
    }

    private void setToolbarItems(View view) {
        // 勾选显隐 + 上移/下移排序，最多 3 个，三点菜单恒保留；改动即时生效
        com.fongmi.android.tv.ui.dialog.ToolbarItemsDialog.show(requireContext(), this::setText);
    }

    private void setAutoBackup(View view) {
        if (isAutoBackupEnabled()) {
            Setting.putAutoBackup(false);
            setText();
            return;
        }
        PermissionUtil.requestFile(this, allGranted -> {
            if (!allGranted) {
                Notify.show(R.string.backup_permission_denied);
                return;
            }
            Setting.putAutoBackup(true);
            setText();
        });
    }

    private boolean isAutoBackupEnabled() {
        return AutoBackupPolicy.isEffective(Setting.isAutoBackup(), Setting.hasFileAccess());
    }

    // 自动备份默认保持关（auto_backup 默认 false）；摘要只多带上次备份时间。
    // 没有单独的时间存储：自动/手动备份都落在 Path.tv() 目录，取其中最新
    // 备份文件（AppBackup.isBackup）的修改时间，无文件即从未备份。
    private String getAutoBackupText() {
        long lastBackup = lastBackupTime();
        String last = lastBackup <= 0
                ? getString(R.string.setting_auto_backup_never)
                : getString(R.string.setting_auto_backup_last_time,
                        new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(lastBackup)));
        return getSwitch(isAutoBackupEnabled()) + " · " + last;
    }

    private long lastBackupTime() {
        // 不用 Path.tv()，避免仅打开设置页就在外部存储建 Ziying 目录。
        File[] files = new File(Path.root(), "Ziying").listFiles();
        long latest = 0;
        if (files != null) {
            for (File file : files) {
                if (AppBackup.isBackup(file)) latest = Math.max(latest, file.lastModified());
            }
        }
        return latest;
    }

    private void setPlaybackOverlay(View view) {
        Setting.putPlaybackOverlayEnabled(!Setting.isPlaybackOverlayEnabled());
        setText();
    }

    private void setDetailBackdrop(View view) {
        Setting.putDetailBackdrop(!Setting.isDetailBackdrop());
        setText();
    }

    // 分场景动画四行：每行独立弹窗一次显示完，行尾显示当前档，进/返成对
    private void setPageTransition(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_page_transition_animation, pageTransitionStyle, Setting.getPageTransitionStyle(), which -> {
            Setting.putPageTransitionStyle(which);
            setText();
        });
    }

    private void setDetailTransition(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_detail_transition_animation, pageTransitionStyle, Setting.getDetailTransitionStyle(), which -> {
            Setting.putDetailTransitionStyle(which);
            setText();
        });
    }

    private void setTabTransition(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_tab_transition_animation, pageTransitionStyle, Setting.getTabTransitionStyle(), which -> {
            Setting.putTabTransitionStyle(which);
            // 首页 OPEN 转场在 onCreate 预登记，底栏档变更后同步刷新，免得胶囊回首页仍按旧值
            if (getActivity() != null) FloatingNav.applyTabOpenTransition(getActivity());
            setText();
        });
    }

    private void setSettingTransition(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_setting_transition_animation, settingTransitionStyle, settingTransitionIndex(), which -> {
            Setting.putSettingTransitionStyle(SETTING_TRANSITION_VALUES[which]);
            setText();
        });
    }

    private int settingTransitionIndex() {
        int style = Setting.getSettingTransitionStyle();
        for (int i = 0; i < SETTING_TRANSITION_VALUES.length; i++)
            if (SETTING_TRANSITION_VALUES[i] == style) return i;
        return 0;
    }

    private void setEpisodeHistory(View view) {
        Setting.putEpisodeHistory(!Setting.isEpisodeHistory());
        setText();
    }

    private void setGlobalHistory(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_global_history, globalHistoryMode, Setting.getGlobalHistoryMode(), which -> {
            Setting.putGlobalHistoryMode(which);
            RefreshEvent.history();
            setText();
        });
    }

    private void setInterfaceFailover(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_interface_failover, interfaceFailoverMode, Setting.getInterfaceFailoverMode(), which -> {
            Setting.putInterfaceFailoverMode(which);
            setText();
        });
    }



    private void setSearchUi(View view) {
        Setting.putSearchUi((Setting.getSearchUi() + 1) % searchUi.length);
        setText();
    }


    private void setSiteColumn(View view) {
        Setting.putSiteColumn(Setting.getSiteColumn() == 1 ? 2 : 1);
        setText();
    }

    private void setSearchResultSort(View view) {
        Setting.putSearchResultSort((Setting.getSearchResultSort() + 1) % searchResultSort.length);
        setText();
    }

    private void showResetAppDialog(View view) {
        new WebHtvAlertDialogBuilder(requireActivity())
                .setTitle(R.string.dialog_reset_app)
                .setMessage(R.string.dialog_reset_app_data)
                .setNegativeButton(R.string.dialog_negative, null)
                .setDestructivePositiveButton(R.string.setting_reset, (dialog, which) -> resetApp())
                .show();
    }


    private void resetApp() {
        if (!Util.resetApp()) Notify.show(R.string.reset_app_failed);
    }

    @Override
    public void onResume() {
        super.onResume();
        setText();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (!hidden) setText();
    }
}
