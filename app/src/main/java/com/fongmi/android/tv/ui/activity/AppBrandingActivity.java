package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivityAppBrandingBinding;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.setting.AppBranding;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;

public class AppBrandingActivity extends BaseActivity {

    private ActivityAppBrandingBinding mBinding;
    private int selectedIconMode;

    /**
     * 个性设置里的独立整页：手机端与实验室/插件管理统一走 180ms 纯淡入，
     * 避免全局转场（淡入右移 + 旧页淡到 0.6）中间帧两页半透明透底闪一下，
     * 返回同路。TV 主题本就无转场，保持直开。
     */
    public static void start(Activity activity) {
        if (!DeviceModePolicy.current().isTv())
            FloatingNav.startTab(activity, new Intent(activity, AppBrandingActivity.class));
        else activity.startActivity(new Intent(activity, AppBrandingActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityAppBrandingBinding.inflate(getLayoutInflater());
    }

    @Override
    public void finish() {
        super.finish();
        // API 34 以下没有预登记关闭转场，淡入进入时 finish 后覆盖为淡入/垫底。
        if (FloatingNav.isTabEntry(this)) FloatingNav.applyPendingTabTransition(this);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        // 淡入进入（见 start）打开/返回都走淡入掩盖。
        if (FloatingNav.isTabEntry(this)) {
            FloatingNav.applyTabOpenTransition(this);
            FloatingNav.applyTabCloseTransition(this);
        }
        selectedIconMode = AppBranding.getIconMode(this);
        updateSelection();
        mBinding.toolbar.setNavigationOnClickListener(v -> finish());
    }

    @Override
    protected void initEvent() {
        mBinding.iconCurrent.setOnClickListener(v -> selectIcon(AppBranding.ICON_CURRENT));
        mBinding.iconHistory.setOnClickListener(v -> selectIcon(AppBranding.ICON_HISTORY));
        mBinding.cancel.setOnClickListener(v -> finish());
        mBinding.save.setOnClickListener(v -> save());
    }

    private void selectIcon(int mode) {
        selectedIconMode = mode;
        updateSelection();
    }

    private void updateSelection() {
        setSelected(mBinding.iconCurrent, mBinding.iconCurrentText, selectedIconMode == AppBranding.ICON_CURRENT);
        setSelected(mBinding.iconHistory, mBinding.iconHistoryText, selectedIconMode == AppBranding.ICON_HISTORY);
    }

    private void setSelected(LinearLayoutCompat container, TextView label, boolean selected) {
        container.setSelected(selected);
        label.setTextColor(selected ? getColor(R.color.display_option_bg_selected) : getColor(R.color.white));
    }

    private void save() {
        AppBranding.putIconMode(selectedIconMode);
        AppBranding.applyLauncherIcon(this);
        setResult(RESULT_OK);
        Intent intent = AppBranding.launcherIntent(this)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }
}
