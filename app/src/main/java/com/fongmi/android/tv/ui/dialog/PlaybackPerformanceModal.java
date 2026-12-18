package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textview.MaterialTextView;

import java.util.function.IntConsumer;

/** Programmatic modal surfaces shared by playback performance settings. */
final class PlaybackPerformanceModal {

    // 配色与 ChoiceDialog/LightDialog 同一套深梅/薰衣草色板，随深浅模式变换，
    // 不再用旧 Google 蓝与固定深色字（深色面板上看不见）。

    private PlaybackPerformanceModal() {
    }

    static Dialog confirm(
            Context context,
            CharSequence title,
            CharSequence message,
            CharSequence cancelLabel,
            CharSequence confirmLabel,
            Runnable onConfirm) {
        Shell shell = createShell(context, title);
        addMessage(context, shell.body(), message);
        addFooterButton(shell, cancelLabel, false, shell.dialog()::dismiss);
        addFooterButton(shell, confirmLabel, true, () -> {
            shell.dialog().dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        return shell.dialog();
    }

    static Dialog choices(
            Context context,
            CharSequence title,
            String[] labels,
            int selected,
            IntConsumer onSelected) {
        Shell shell = createShell(context, title);
        if (labels != null) {
            for (int index = 0; index < labels.length; index++) {
                int choice = index;
                addListButton(
                        context,
                        shell.body(),
                        labels[index],
                        index == selected,
                        () -> {
                            shell.dialog().dismiss();
                            if (onSelected != null) onSelected.accept(choice);
                        });
            }
        }
        return shell.dialog();
    }

    private static Shell createShell(
            Context context,
            CharSequence title) {
        Dialog dialog = new Dialog(context, R.style.Theme_WebHTV_Dialog);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(LightDialog.shell(context));
        root.setPadding(dp(context, 22), dp(context, 20),
                dp(context, 22), dp(context, 18));

        LinearLayout titleBar = new LinearLayout(context);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        MaterialTextView titleView = new MaterialTextView(context);
        titleView.setText(title);
        titleView.setTextColor(LightDialog.text(context));
        titleView.setTextSize(18);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton close = closeButton(context, dialog::dismiss);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                dp(context, 42), dp(context, 42));
        closeParams.leftMargin = dp(context, 12);
        titleBar.addView(close, closeParams);
        root.addView(titleBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 42)));

        ScrollView scroll = new MaxHeightScrollView(
                context,
                Math.min(dp(context, 460),
                        DialogSafeArea.height(context) * 3 / 5));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(context, 12), 0, dp(context, 4));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(context, 12);
        root.addView(footer, footerParams);

        dialog.setContentView(root);
        dialog.setCanceledOnTouchOutside(true);
        // Prefit window size before show so opening does not bounce on resize.
        resize(dialog, context);
        return new Shell(dialog, body, footer);
    }

    private static void resize(Dialog dialog, Context context) {
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = LightDialog.contentWidthPx(context);
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        params.dimAmount = 0.20f;
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }

    private static void addMessage(
            Context context,
            LinearLayout body,
            CharSequence message) {
        MaterialTextView view = new MaterialTextView(context);
        view.setText(message);
        view.setTextColor(LightDialog.textSecondary(context));
        view.setTextSize(14);
        view.setLineSpacing(dp(context, 3), 1f);
        view.setTextIsSelectable(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(context, 8);
        body.addView(view, params);
    }

    private static void addListButton(
            Context context,
            LinearLayout body,
            CharSequence text,
            boolean selected,
            Runnable action) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setSingleLine(false);
        button.setText((selected ? "✓  " : "") + text);
        button.setTextSize(14);
        button.setMinHeight(dp(context, 48));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(context, 14));
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        styleListButton(button, selected, false);
        button.setOnFocusChangeListener((view, focused) ->
                styleListButton(button, selected, focused));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 50));
        params.bottomMargin = dp(context, 7);
        body.addView(button, params);
    }

    private static void styleListButton(
            MaterialButton button,
            boolean selected,
            boolean focused) {
        Context context = button.getContext();
        // 与 ChoiceDialog 行同款：聚焦强调色、选中行色、普通行色，文字恒为面板配对色。
        int background = focused ? LightDialog.dialogAccentColor(context)
                : selected ? LightDialog.rowSelected(context) : LightDialog.row(context);
        int stroke = focused || selected ? LightDialog.text(context) : LightDialog.outline(context);
        button.setTextColor(ColorStateList.valueOf(LightDialog.text(context)));
        button.setBackgroundTintList(ColorStateList.valueOf(background));
        button.setStrokeColor(ColorStateList.valueOf(stroke));
        button.setStrokeWidth(dp(context,
                focused || selected ? 2 : 1));
    }

    private static void addFooterButton(
            Shell shell,
            CharSequence label,
            boolean primary,
            Runnable action) {
        MaterialButton button = actionButton(
                shell.footer().getContext(), label, primary, action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(
                shell.footer().getContext(), 38));
        if (shell.footer().getChildCount() > 0) {
            params.leftMargin = dp(shell.footer().getContext(), 8);
        }
        shell.footer().addView(button, params);
    }

    private static MaterialButton actionButton(
            Context context,
            CharSequence label,
            boolean primary,
            Runnable action) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(label);
        button.setSingleLine(true);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(14);
        button.setMinWidth(dp(context, 72));
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 38));
        button.setMinimumHeight(dp(context, 38));
        button.setPaddingRelative(dp(context, 12), 0, dp(context, 12), 0);
        button.setInsetLeft(0);
        button.setInsetRight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        button.setCornerRadius(dp(context, 19));
        styleActionButton(button, primary);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static void styleActionButton(
            MaterialButton button,
            boolean primary) {
        // 主/次按钮与 LightDialog/ChoiceDialog 共用配色，聚焦态由其状态表处理。
        LightDialog.applyButtonColors(button, primary);
        button.setStrokeWidth(dp(button.getContext(), primary ? 0 : 1));
    }

    private static MaterialButton closeButton(
            Context context,
            Runnable action) {
        MaterialButton button = new MaterialButton(context);
        button.setText("×");
        button.setTextSize(20);
        button.setContentDescription(context.getString(
                R.string.player_performance_help_close));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 32));
        button.setMinimumHeight(dp(context, 32));
        button.setPadding(dp(context, 6), 0, dp(context, 6), 0);
        button.setInsetLeft(0);
        button.setInsetRight(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        button.setCornerRadius(dp(context, 21));
        styleCloseButton(button, false);
        button.setOnFocusChangeListener((view, focused) ->
                styleCloseButton(button, focused));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static void styleCloseButton(
            MaterialButton button,
            boolean focused) {
        Context context = button.getContext();
        button.setTextColor(ColorStateList.valueOf(
                focused ? LightDialog.text(context) : LightDialog.textSecondary(context)));
        button.setBackgroundTintList(ColorStateList.valueOf(
                focused ? LightDialog.rowSelected(context) : LightDialog.row(context)));
        button.setStrokeColor(ColorStateList.valueOf(
                focused ? LightDialog.text(context) : LightDialog.outline(context)));
        button.setStrokeWidth(dp(context, focused ? 1 : 0));
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources()
                .getDisplayMetrics().density + 0.5f);
    }

    private static final class MaxHeightScrollView extends ScrollView {

        private final int maxHeight;

        private MaxHeightScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int cappedHeight = MeasureSpec.makeMeasureSpec(
                    maxHeight, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, cappedHeight);
        }
    }

    private record Shell(
            Dialog dialog,
            LinearLayout body,
            LinearLayout footer) {
    }
}
