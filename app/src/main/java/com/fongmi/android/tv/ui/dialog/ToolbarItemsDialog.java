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
import com.fongmi.android.tv.utils.Notify;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * 顶部快捷入口：勾选显隐 + 上移/下移排序，与底栏显示（{@link NavItemsDialog}）
 * 同一套交互，改动即时持久化，回首页 onHiddenChanged/onResume 重建工具栏即生效。
 * 最多勾选 {@link Setting#TOOLBAR_MAX} 个显示为顶部图标，超限提示并回退勾选；
 * 未勾选的全部收进三点菜单，三点恒保留且不计入上限，7 项不重复不遗漏。
 */
public final class ToolbarItemsDialog {

    private ToolbarItemsDialog() {
    }

    public static void show(Context context, Runnable onChanged) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 8);
        root.setPadding(pad, pad, pad, pad);
        TextView hint = new TextView(context);
        hint.setText(R.string.setting_toolbar_items_hint);
        hint.setTextSize(14);
        hint.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 8));
        root.addView(hint);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        root.addView(rows);
        List<String> order = Setting.getToolbarOrder();
        rebuild(context, rows, order, onChanged);
        new WebHtvAlertDialogBuilder(context)
                .setTitle(R.string.setting_toolbar_items)
                .setView(root)
                .setPositiveButton(R.string.dialog_positive, null)
                .show();
    }

    private static void rebuild(Context context, LinearLayout root, List<String> order, Runnable onChanged) {
        root.removeAllViews();
        List<String> selected = Setting.getToolbarItems();
        for (int i = 0; i < order.size(); i++) {
            String key = order.get(i);
            final int index = i;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));

            CheckBox check = new CheckBox(context);
            check.setChecked(selected.contains(key));
            check.setOnCheckedChangeListener((button, checked) -> {
                List<String> items = Setting.getToolbarItems();
                if (checked && !items.contains(key) && items.size() >= Setting.TOOLBAR_MAX) {
                    // 超限：回退本次勾选（监听器会再以 false 回调，下方分支因未包含而无动作）
                    button.setChecked(false);
                    Notify.show(R.string.setting_toolbar_items_max);
                    return;
                }
                if (checked) {
                    if (!items.contains(key)) items.add(key);
                } else {
                    items.remove(key);
                }
                // 已选按当前排序落盘，顶部图标从左到右与本列表一致
                List<String> sorted = new ArrayList<>();
                for (String k : order) if (items.contains(k)) sorted.add(k);
                Setting.putToolbarItems(sorted);
                changed(onChanged);
            });
            row.addView(check);

            TextView label = new TextView(context);
            label.setText(labelRes(key));
            label.setTextSize(16);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            row.addView(moveButton(context, "↑", i > 0, () -> {
                swap(order, index, index - 1);
                Setting.putToolbarOrder(order);
                syncItems(order);
                rebuild(context, root, order, onChanged);
                changed(onChanged);
            }));
            row.addView(moveButton(context, "↓", i < order.size() - 1, () -> {
                swap(order, index, index + 1);
                Setting.putToolbarOrder(order);
                syncItems(order);
                rebuild(context, root, order, onChanged);
                changed(onChanged);
            }));
            root.addView(row);
        }
    }

    /** 排序变更后，已选集合不变、顺序跟随新排序。 */
    private static void syncItems(List<String> order) {
        List<String> items = Setting.getToolbarItems();
        List<String> sorted = new ArrayList<>();
        for (String k : order) if (items.contains(k)) sorted.add(k);
        Setting.putToolbarItems(sorted);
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

    private static int labelRes(String key) {
        return switch (key) {
            case "history" -> R.string.app_history;
            case "keep" -> R.string.app_keep;
            case "custom_csp" -> R.string.setting_custom_csp;
            case "danmaku" -> R.string.home_cast;
            case "refresh" -> R.string.live_refresh;
            case "enhance" -> R.string.setting_enhance;
            default -> R.string.menu_search;
        };
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
