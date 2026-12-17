package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.ResUtil;

import java.util.List;

/**
 * Toolbar 三点菜单自绘版：MaterialToolbar 子菜单弹窗不吃 popupTheme 里的
 * 宽度/行背景（真机一直是宽白矩形），改用 PopupWindow 自己画，
 * 196dp 宽、每项棒状胶囊行、颜色走 dialog_dark_* 随深浅模式。
 */
public final class ToolbarPillMenu {

    public record Item(int id, int iconRes, int titleRes) {
    }

    public interface Listener {
        void onItem(int id);
    }

    private ToolbarPillMenu() {
    }

    public static void show(View anchor, List<Item> items, Listener listener) {
        Context context = anchor.getContext();
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.shape_toolbar_popup);
        int pad = ResUtil.dp2px(8);
        panel.setPadding(pad, pad, pad, pad);

        PopupWindow popup = new PopupWindow(panel, ResUtil.dp2px(196),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(ResUtil.dp2px(12));
        popup.setOutsideTouchable(true);

        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.selector_toolbar_popup_item);
            row.setPadding(ResUtil.dp2px(14), 0, ResUtil.dp2px(14), 0);
            row.setClickable(true);
            row.setFocusable(true);

            ImageView icon = new ImageView(context);
            icon.setImageResource(item.iconRes());
            icon.setColorFilter(ContextCompat.getColor(context, R.color.dialog_dark_accent));
            row.addView(icon, new LinearLayout.LayoutParams(ResUtil.dp2px(22), ResUtil.dp2px(22)));

            TextView title = new TextView(context);
            title.setText(item.titleRes());
            title.setTextSize(15);
            title.setTextColor(ContextCompat.getColor(context, R.color.dialog_dark_text));
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            titleLp.setMarginStart(ResUtil.dp2px(12));
            row.addView(title, titleLp);

            row.setOnClickListener(view -> {
                popup.dismiss();
                listener.onItem(item.id());
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(50));
            if (i > 0) rowLp.topMargin = ResUtil.dp2px(6);
            panel.addView(row, rowLp);
        }

        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        int x = location[0] + anchor.getWidth() - ResUtil.dp2px(196) - ResUtil.dp2px(12);
        int y = location[1] + anchor.getHeight() + ResUtil.dp2px(4);
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
    }
}
