package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public abstract class BaseAlertDialog extends DialogFragment {

    protected abstract ViewBinding getBinding();

    protected abstract MaterialAlertDialogBuilder getBuilder();

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = getBuilder().create();
        // 与 LightDialog/ChoiceDialog 同一套进出动画，show() 前写入（见 LightDialog）。
        LightDialog.applyWindowAnimation(dialog);
        // 窗口底板换成统一 shell：Material 自带底板无描边且填充会被主题绑定改深，
        // 分类/筛选等弹窗与其它弹窗对不上（见 LightDialog.applyShell）。
        LightDialog.applyShell(dialog);
        initView();
        initEvent();
        // AlertController installs the custom view and the action buttons during
        // show(). Binding here only registers the binder root; the descendant-count
        // watcher re-walks the tree once those children appear. The dialog's own
        // OnShowListener is deliberately left untouched because
        // MaterialAlertDialogBuilder already owns it for its background insets.
        ThemeController.bindDialog(dialog);
        return dialog;
    }

    protected WebHtvAlertDialogBuilder builder() {
        return new WebHtvAlertDialogBuilder(requireActivity(), R.style.ThemeOverlay_WebHTV_Dialog);
    }

    protected void initView() {
    }

    protected void initEvent() {
    }

    /** 内容类弹窗宽度档：竖屏 0.92 屏宽（横屏 0.62、封顶 720dp），见 LightDialog。 */
    protected void setContentWidth() {
        setWindowWidth(LightDialog.contentWidthPx(requireContext()));
    }

    /** 选择类弹窗宽度档：min(380dp, 82% 屏宽)，见 LightDialog。 */
    protected void setChoiceWidth() {
        setWindowWidth(LightDialog.choiceWidthPx(requireContext()));
    }

    private void setWindowWidth(int width) {
        if (getDialog() == null || getDialog().getWindow() == null) return;
        WindowManager.LayoutParams params = getDialog().getWindow().getAttributes();
        params.width = width;
        getDialog().getWindow().setAttributes(params);
    }
}
