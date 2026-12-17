package com.fongmi.android.tv.theme;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.R;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * The single construction point for Material alert dialogs in this app.
 *
 * <p>{@code MaterialAlertDialogBuilder.show()} is implemented as
 * {@code create().show()} and {@code create()} is virtual, so overriding it here
 * binds the dialog window to the active theme tokens without the caller having to do
 * anything. Dialogs built with the raw Material builder were never passed to
 * {@link ThemeController#bindDialog(android.app.Dialog)}, so their panels and text
 * stayed on the compiled {@code webhtv_color_*} palette no matter which theme the
 * user picked - the reason "theme colour" only appeared to affect the site dialog.
 *
 * <p>Binding is a no-op whenever the active tokens equal the compiled baseline, so
 * the default appearance stays byte-identical to the previous behaviour and there is
 * no cost for users who never change the theme.
 */
public class WebHtvAlertDialogBuilder extends MaterialAlertDialogBuilder {

    private final int themeResId;

    public WebHtvAlertDialogBuilder(Context context) {
        super(context);
        this.themeResId = 0;
    }

    public WebHtvAlertDialogBuilder(Context context, int themeResId) {
        super(context, themeResId);
        this.themeResId = themeResId;
    }

    // Lab 自带固定深色/日夜双表底板，NoInset 变体靠零 inset 保证自算高度不被裁，
    // 两者都不换统一 shell；其余（含无主题的直接确认弹窗）统一 24dp+1dp 紫描边。
    private boolean useUnifiedShell() {
        return themeResId != R.style.Theme_App_Lab_Dialog
                && themeResId != R.style.Theme_App_Lab_DayNight_Dialog
                && themeResId != R.style.ThemeOverlay_WebHTV_Dialog_NoInset
                && themeResId != R.style.ThemeOverlay_WebHTV_LightDialog_NoInset;
    }

    @Override
    public AlertDialog create() {
        AlertDialog dialog = super.create();
        // The panel itself is this builder's window background, not a view background,
        // so it is recoloured separately from the view tree.
        ThemeController.bindWindowBackground(getBackground());
        ThemeController.bindDialog(dialog);
        // 直接 Builder 的确认/列表弹窗此前只吃 Material 自带底板（无描边、填充被
        // 主题绑定改深），与 LightDialog/ChoiceDialog 对不上；在这里统一换 shell。
        // BaseAlertDialog 之后还会调一次 applyShell，靠其幂等标记不叠加。
        if (useUnifiedShell()) com.fongmi.android.tv.ui.dialog.LightDialog.applyShell(dialog);
        // 全局深色面板（字幕搜索同款）：窗口底已由 dialog 主题给深色，
        // 内容里按浅色主题填的深色文字在 show 后统一深色化。
        if (dialog.getWindow() != null) {
            android.view.View decor = dialog.getWindow().getDecorView();
            decor.post(() -> com.fongmi.android.tv.ui.dialog.LightDialog.applyDarkContent(decor));
        }
        return dialog;
    }
}
