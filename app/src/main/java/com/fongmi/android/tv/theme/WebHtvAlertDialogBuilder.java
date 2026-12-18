package com.fongmi.android.tv.theme;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.Button;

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
    private boolean destructivePositive;
    private boolean destructiveNeutral;

    public WebHtvAlertDialogBuilder(Context context) {
        super(context);
        this.themeResId = 0;
    }

    public WebHtvAlertDialogBuilder(Context context, int themeResId) {
        super(context, themeResId);
        this.themeResId = themeResId;
    }

    // 链式调用保持 WebHtv 类型，否则 setTitle().setDestructivePositiveButton() 编译不过
    // （父类方法返回 MaterialAlertDialogBuilder）。只覆盖确认弹窗常用的链式方法。
    @Override public WebHtvAlertDialogBuilder setTitle(CharSequence title) { super.setTitle(title); return this; }
    @Override public WebHtvAlertDialogBuilder setTitle(int titleId) { super.setTitle(titleId); return this; }
    @Override public WebHtvAlertDialogBuilder setMessage(CharSequence message) { super.setMessage(message); return this; }
    @Override public WebHtvAlertDialogBuilder setMessage(int messageId) { super.setMessage(messageId); return this; }
    @Override public WebHtvAlertDialogBuilder setView(View view) { super.setView(view); return this; }
    @Override public WebHtvAlertDialogBuilder setView(int layoutResId) { super.setView(layoutResId); return this; }
    @Override public WebHtvAlertDialogBuilder setCancelable(boolean cancelable) { super.setCancelable(cancelable); return this; }
    @Override public WebHtvAlertDialogBuilder setPositiveButton(CharSequence text, DialogInterface.OnClickListener listener) { super.setPositiveButton(text, listener); return this; }
    @Override public WebHtvAlertDialogBuilder setPositiveButton(int textId, DialogInterface.OnClickListener listener) { super.setPositiveButton(textId, listener); return this; }
    @Override public WebHtvAlertDialogBuilder setNegativeButton(CharSequence text, DialogInterface.OnClickListener listener) { super.setNegativeButton(text, listener); return this; }
    @Override public WebHtvAlertDialogBuilder setNegativeButton(int textId, DialogInterface.OnClickListener listener) { super.setNegativeButton(textId, listener); return this; }
    @Override public WebHtvAlertDialogBuilder setNeutralButton(CharSequence text, DialogInterface.OnClickListener listener) { super.setNeutralButton(text, listener); return this; }
    @Override public WebHtvAlertDialogBuilder setNeutralButton(int textId, DialogInterface.OnClickListener listener) { super.setNeutralButton(textId, listener); return this; }

    /**
     * 破坏性确认（删除/清空/重置/停用等）的肯定按钮：调用方传贴合动作的动词文案
     * （删除/清空/重置…，不要再用「确定」），这里统一红字警示并把默认焦点落在
     * 取消按钮上，遥控器连按确认也不会误删。普通确认仍用 setPositiveButton。
     */
    public WebHtvAlertDialogBuilder setDestructivePositiveButton(int textResId, DialogInterface.OnClickListener listener) {
        destructivePositive = true;
        setPositiveButton(textResId, listener);
        return this;
    }

    public WebHtvAlertDialogBuilder setDestructivePositiveButton(CharSequence text, DialogInterface.OnClickListener listener) {
        destructivePositive = true;
        setPositiveButton(text, listener);
        return this;
    }

    /** 编辑弹窗里的破坏性中性按钮（如「删除」）：只标红，不抢默认焦点。 */
    public WebHtvAlertDialogBuilder setDestructiveNeutralButton(int textResId, DialogInterface.OnClickListener listener) {
        destructiveNeutral = true;
        setNeutralButton(textResId, listener);
        return this;
    }

    public WebHtvAlertDialogBuilder setDestructiveNeutralButton(CharSequence text, DialogInterface.OnClickListener listener) {
        destructiveNeutral = true;
        setNeutralButton(text, listener);
        return this;
    }

    private void styleDestructive(AlertDialog dialog) {
        if (destructivePositive) styleDangerButton(dialog.getButton(DialogInterface.BUTTON_POSITIVE));
        if (destructiveNeutral) styleDangerButton(dialog.getButton(DialogInterface.BUTTON_NEUTRAL));
        if (destructivePositive) {
            Button negative = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
            if (negative != null) {
                negative.setFocusable(true);
                negative.post(negative::requestFocus);
            }
        }
    }

    private void styleDangerButton(Button button) {
        if (button == null) return;
        if (button instanceof com.google.android.material.button.MaterialButton material) {
            com.fongmi.android.tv.ui.dialog.LightDialog.applyDangerButtonColors(material);
        } else {
            button.setTextColor(com.fongmi.android.tv.ui.dialog.LightDialog.dangerColor(button.getContext()));
        }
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
        // 系统栏图标明暗照抄宿主，避免弹窗一开状态栏图标翻色闪变（见 LightDialog）。
        com.fongmi.android.tv.ui.dialog.LightDialog.applySystemBars(dialog);
        // 全局深色面板（字幕搜索同款）：窗口底已由 dialog 主题给深色，
        // 内容里按浅色主题填的深色文字在 show 后统一深色化。
        if (dialog.getWindow() != null) {
            android.view.View decor = dialog.getWindow().getDecorView();
            decor.post(() -> com.fongmi.android.tv.ui.dialog.LightDialog.applyDarkContent(decor));
            // 破坏性按钮标红 + 取消默认焦点：排在 applyDarkContent 之后，避免被内容深色化覆盖。
            if (destructivePositive || destructiveNeutral) decor.post(() -> styleDestructive(dialog));
        }
        return dialog;
    }
}
