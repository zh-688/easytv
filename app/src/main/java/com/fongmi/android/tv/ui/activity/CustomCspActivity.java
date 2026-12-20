package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivityCustomCspBinding;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.dialog.CustomCspDialog;

/**
 * 自定义站点脚本全屏页：内容复用 CustomCspDialog（已转 Fragment）。
 * 暂存语义：确定才落盘，取消/列表态返回丢弃暂存（批量注入与删除即时生效）；
 * 返回键委托给内容处理（编辑/排序态先退回列表）。
 */
public class CustomCspActivity extends BaseActivity {

    private ActivityCustomCspBinding mBinding;
    private CustomCspDialog content;

    public static void start(Activity activity) {
        // 普通入口走二级页动画（见 FloatingNav#startPage）
        FloatingNav.startPage(activity, new Intent(activity, CustomCspActivity.class));
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityCustomCspBinding.inflate(getLayoutInflater());
    }

    // 不覆写 customWall()：与首页/最近观看共用 CustomWallView 壁纸
    // （用户壁纸/默认梦幻紫霞，进程共享 bitmap 不重复解码）。

    @Override
    protected void initView(Bundle savedInstanceState) {
        // API 34+ 按进入场景登记打开/关闭转场，返回与进入同档成对
        FloatingNav.applyEntryOpenTransition(this);
        FloatingNav.applyEntryCloseTransition(this);
        if (savedInstanceState == null) {
            content = new CustomCspDialog();
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, content)
                    .commitNow();
        } else {
            content = (CustomCspDialog) getSupportFragmentManager().findFragmentById(R.id.container);
        }
    }

    @Override
    public void finish() {
        super.finish();
        // API 34 以下没有预登记关闭转场，finish 后按进入场景覆盖（返回键同路）
        FloatingNav.applyEntryPendingCloseTransition(this);
    }

    @Override
    protected void onBackInvoked() {
        if (content != null && content.isAdded()) content.handleBack();
        else finish();
    }
}
