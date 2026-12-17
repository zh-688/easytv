package com.fongmi.android.tv.ui.dialog;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * 底栏显示：勾选显隐 + 上移/下移排序，改动即时持久化，
 * 回首页 onResume 重建底栏即生效。影视/设置可排序但不可隐藏。
 */
public final class NavItemsDialog {

    private NavItemsDialog() {
    }

    public static void show(Context context, Runnable onChanged) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 8);
        root.setPadding(pad, pad, pad, pad);
        List<String> order = Setting.getNavOrder();
        rebuild(context, root, order, onChanged);
        new WebHtvAlertDialogBuilder(context)
                .setTitle(R.string.setting_nav_items)
                .setView(root)
                .setPositiveButton(R.string.dialog_positive, null)
                .show();
    }

    private static void rebuild(Context context, LinearLayout root, List<String> order, Runnable onChanged) {
        root.removeAllViews();
        for (int i = 0; i < order.size(); i++) {
            String key = order.get(i);
            final int index = i;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));

            CheckBox check = new CheckBox(context);
            check.setChecked(isVisible(key));
            check.setEnabled(!isFixed(key));
            check.setOnCheckedChangeListener((button, checked) -> {
                putVisible(key, checked);
                changed(onChanged);
            });
            row.addView(check);

            TextView label = new TextView(context);
            label.setText(labelRes(key));
            label.setTextSize(16);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            row.addView(moveButton(context, "↑", i > 0, () -> {
                swap(order, index, index - 1);
                Setting.putNavOrder(order);
                rebuild(context, root, order, onChanged);
                changed(onChanged);
            }));
            row.addView(moveButton(context, "↓", i < order.size() - 1, () -> {
                swap(order, index, index + 1);
                Setting.putNavOrder(order);
                rebuild(context, root, order, onChanged);
                changed(onChanged);
            }));
            root.addView(row);
        }
    }

    private static MaterialButton moveButton(Context context, String text, boolean enabled, Runnable action) {
        MaterialButton button = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setText(text);
        button.setEnabled(enabled);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 12), 0, dp(context, 12), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 40));
        params.setMarginStart(dp(context, 8));
        button.setLayoutParams(params);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private static void swap(List<String> order, int a, int b) {
        String tmp = order.get(a);
        order.set(a, order.get(b));
        order.set(b, tmp);
    }

    private static void changed(Runnable onChanged) {
        ConfigEvent.common();
        if (onChanged != null) onChanged.run();
    }

    private static boolean isFixed(String key) {
        return "vod".equals(key) || "setting".equals(key);
    }

    private static boolean isVisible(String key) {
        return switch (key) {
            case "history" -> Setting.isNavHistory();
            case "keep" -> Setting.isNavKeep();
            case "live" -> Setting.isNavLive();
            default -> true;
        };
    }

    private static void putVisible(String key, boolean show) {
        switch (key) {
            case "history" -> Setting.putNavHistory(show);
            case "keep" -> Setting.putNavKeep(show);
            case "live" -> Setting.putNavLive(show);
            default -> { }
        }
    }

    private static int labelRes(String key) {
        return switch (key) {
            case "history" -> R.string.nav_history;
            case "keep" -> R.string.home_keep;
            case "live" -> R.string.nav_live;
            case "setting" -> R.string.nav_setting;
            default -> R.string.nav_vod;
        };
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
