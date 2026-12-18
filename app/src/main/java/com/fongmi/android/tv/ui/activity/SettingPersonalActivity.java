package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.HomeButton;
import com.fongmi.android.tv.databinding.ActivitySettingPersonalBinding;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.following.FollowingScheduler;
import com.fongmi.android.tv.following.FollowingSettings;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.AppBranding;
import com.fongmi.android.tv.setting.AutoBackupPolicy;
import com.fongmi.android.tv.setting.GroupRuleConfig;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.GroupRuleDialog;
import com.fongmi.android.tv.ui.dialog.HomeButtonDialog;
import com.fongmi.android.tv.ui.dialog.HomeMenuKeyDialog;
import com.fongmi.android.tv.ui.dialog.SliderNumberDialog;
import com.fongmi.android.tv.ui.helper.TouchOptimizationHelper;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.Util;


public class SettingPersonalActivity extends BaseActivity {

    private ActivitySettingPersonalBinding mBinding;
    private String[] fullscreenMenuKey;
    private String[] homeMenuKey;
    private String[] searchUi;
    private String[] searchColumn;
    private String[] searchResultSort;
    private String[] globalHistoryMode;
    private String[] interfaceFailoverMode;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, SettingPersonalActivity.class));
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivitySettingPersonalBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        mBinding.homeVodAutoLoad.requestFocus();
        setText();
    }

    @Override
    protected void initEvent() {
        mBinding.homeVodAutoLoad.setOnClickListener(this::setHomeVodAutoLoad);
        mBinding.following.setOnClickListener(this::setFollowing);
        mBinding.personalRecommendation.setOnClickListener(this::setPersonalRecommendation);
        mBinding.homeSiteLock.setOnClickListener(this::setHomeSiteLock);
        mBinding.autoBackup.setOnClickListener(this::setAutoBackup);
        mBinding.homeButtons.setOnClickListener(this::onHomeButtons);
        mBinding.fullscreenMenuKey.setOnClickListener(this::setFullscreenMenuKey);
        mBinding.homeMenuKey.setOnClickListener(this::setHomeMenuKey);
        mBinding.playbackOverlay.setOnClickListener(this::setPlaybackOverlay);
        mBinding.episodeHistory.setOnClickListener(this::setEpisodeHistory);
        mBinding.globalHistory.setOnClickListener(this::setGlobalHistory);
        mBinding.interfaceFailover.setOnClickListener(this::setInterfaceFailover);
        mBinding.groupRule.setOnClickListener(this::setGroupRule);
        mBinding.homeHistory.setOnClickListener(this::setHomeHistory);
        mBinding.searchThread.setOnClickListener(this::setSearchThread);
        mBinding.searchUi.setOnClickListener(this::setSearchUi);
        mBinding.searchResultSort.setOnClickListener(this::setSearchResultSort);
        // mBinding.searchColumn.setOnClickListener(this::setSearchColumn); // 在搜索页面切换更方便
        mBinding.appBranding.setOnClickListener(this::startAppBranding);
        mBinding.resetApp.setOnClickListener(this::showResetAppDialog);
        mBinding.touchOptimization.setOnClickListener(this::setTouchOptimization);
    }

    @Override
    protected void onResume() {
        super.onResume();
        setText();
    }

    private void setText() {
        mBinding.homeVodAutoLoadText.setText(getSwitch(SettingSource.current().getBoolean("home_vod_auto_load", true)));
        mBinding.followingText.setText(getSwitch(FollowingSettings.isEnabled()));
        mBinding.personalRecommendationText.setText(getSwitch(Setting.isPersonalRecommendation()));
        mBinding.homeSiteLockText.setText(getSwitch(Setting.isHomeSiteLock()));
        mBinding.autoBackupText.setText(getSwitch(isAutoBackupEnabled()));
        mBinding.homeButtonsText.setText(getString(R.string.home_buttons_selected, HomeButton.getButtons().size(), HomeButton.all().size()));
        mBinding.fullscreenMenuKeyText.setText((fullscreenMenuKey = getResources().getStringArray(R.array.select_fullscreen_menu_key))[Setting.getFullscreenMenuKey()]);
        mBinding.homeMenuKeyText.setText((homeMenuKey = getResources().getStringArray(R.array.select_home_menu_key))[Setting.getHomeMenuKey()]);
        mBinding.playbackOverlayText.setText(getSwitch(Setting.isPlaybackOverlayEnabled()));
        mBinding.episodeHistoryText.setText(getSwitch(Setting.isEpisodeHistory()));
        mBinding.globalHistoryText.setText((globalHistoryMode = getResources().getStringArray(R.array.select_global_history_mode))[Setting.getGlobalHistoryMode()]);
        mBinding.interfaceFailoverText.setText((interfaceFailoverMode = getResources().getStringArray(R.array.select_interface_failover_mode))[Setting.getInterfaceFailoverMode()]);
        mBinding.groupRuleText.setText(getString(R.string.setting_group_rule_summary, GroupRuleConfig.enabledCount(), GroupRuleConfig.totalCount()));
        mBinding.homeHistoryText.setText(getSwitch(Setting.isHomeHistory()));
        mBinding.searchThreadText.setText(String.valueOf(Setting.getSearchThread()));
        mBinding.searchUiText.setText((searchUi = getResources().getStringArray(R.array.select_search_ui))[Setting.getSearchUi()]);
        mBinding.searchResultSortText.setText((searchResultSort = getResources().getStringArray(R.array.select_search_result_sort))[Setting.getSearchResultSort()]);
        // mBinding.searchColumnText.setText(getSearchColumnText()); // 在搜索页面切换更方便
        mBinding.appBrandingText.setText(AppBranding.getSummary(this));
        mBinding.touchOptimizationText.setText(getSwitch(Setting.isTouchOptimized()));
    }

    private String getSearchColumnText() {
        searchColumn = getResources().getStringArray(R.array.select_search_column);
        int column = Setting.getSearchColumn();
        if (column >= 0 && column < searchColumn.length) {
            return searchColumn[column];
        }
        return searchColumn[0]; // 默认返回第一项
    }

    private void setHomeVodAutoLoad(View view) {
        Setting.putHomeVodAutoLoad(!SettingSource.current().getBoolean("home_vod_auto_load", true));
        setText();
    }

    private void setFollowing(View view) {
        boolean enabled = !FollowingSettings.isEnabled();
        FollowingSettings.setEnabled(enabled);
        if (enabled) {
            FollowingScheduler.ensurePeriodic(this);
            FollowingScheduler.enqueueDueNow(this);
        } else {
            FollowingScheduler.cancelAll(this);
        }
        ConfigEvent.common();
        RefreshEvent.home();
        setText();
    }

    // 个性推荐开关与手机端一致：同一 pref key（personal_recommendation，默认关），
    // 开启前走同一隐私确认弹窗；TV 消费处（VideoActivityTv）读的也是
    // Setting.isPersonalRecommendation()，此前 TV 无入口只能靠手机端/备份改值。
    private void setPersonalRecommendation(View view) {
        if (Setting.isPersonalRecommendation()) {
            Setting.putPersonalRecommendation(false);
            setText();
            return;
        }
        new WebHtvAlertDialogBuilder(this)
                .setTitle(R.string.personal_recommendation_confirm_title)
                .setMessage(R.string.personal_recommendation_confirm_message)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
                    Setting.putPersonalRecommendation(true);
                    setText();
                })
                .show();
    }

    private void setHomeSiteLock(View view) {
        Setting.putHomeSiteLock(!Setting.isHomeSiteLock());
        setText();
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

    private void onHomeButtons(View view) {
        HomeButtonDialog.show(this, this::setText);
    }

    private void setFullscreenMenuKey(View view) {
        ChoiceDialog.showSingle(this, R.string.setting_fullscreen_menu_key, fullscreenMenuKey, Setting.getFullscreenMenuKey(), which -> {
            Setting.putFullscreenMenuKey(which);
            setText();
        });
    }

    private void setHomeMenuKey(View view) {
        HomeMenuKeyDialog.show(this, this::setText);
    }

    private void setPlaybackOverlay(View view) {
        Setting.putPlaybackOverlayEnabled(!Setting.isPlaybackOverlayEnabled());
        setText();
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


    private void setGroupRule(View view) {
        GroupRuleDialog.create(this).onChanged(this::setText).show();
    }

    private void setHomeHistory(View view) {
        Setting.putHomeHistory(!Setting.isHomeHistory());
        RefreshEvent.history();
        setText();
    }

    private void setSearchThread(View view) {
        SliderNumberDialog.show(this, R.string.setting_search_thread, Setting.getSearchThread(), 1, 30, value -> {
            Setting.putSearchThread(value);
            setText();
        });
    }

    private void setSearchUi(View view) {
        Setting.putSearchUi((Setting.getSearchUi() + 1) % searchUi.length);
        setText();
    }

    private void setSearchResultSort(View view) {
        Setting.putSearchResultSort((Setting.getSearchResultSort() + 1) % searchResultSort.length);
        setText();
    }

    private void showResetAppDialog(View view) {
        new WebHtvAlertDialogBuilder(this)
                .setTitle(R.string.dialog_reset_app)
                .setMessage(R.string.dialog_reset_app_data)
                .setNegativeButton(R.string.dialog_negative, null)
                .setDestructivePositiveButton(R.string.setting_reset, (dialog, which) -> resetApp())
                .show();
    }

    private void startAppBranding(View view) {
        AppBrandingActivity.start(this);
    }

    private void setTouchOptimization(View view) {
        boolean enabled = !Setting.isTouchOptimized();
        Setting.putTouchOptimized(enabled);
        mBinding.touchOptimizationText.setText(getSwitch(enabled));
        TouchOptimizationHelper.sync(getWindow().getDecorView());
    }

    private void resetApp() {
        if (!Util.resetApp()) Notify.show(R.string.reset_app_failed);
    }

    // 在搜索页面切换更方便，此处不再提供设置入口
    /*
    private void setSearchColumn(View view) {
        int current = Setting.getSearchColumn();
        int next = (current + 1) % 3; // 0: 自适应, 1: 1列, 2: 默认5列
        Setting.putSearchColumn(next);
        setText();
    }
    */

}
