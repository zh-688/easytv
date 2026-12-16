package com.fongmi.android.tv.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.widget.TintableImageSourceView;

/**
 * Theme-aware rendering for the player OSD/button settings rows.
 *
 * <p>The legacy rows paired a fixed light card with dark-theme foregrounds.
 * This renderer owns both sides of the color pair. Its text and icons opt out
 * of baseline recoloring: an active dark color can equal a different light
 * baseline role and must not be interpreted twice.
 */
public final class PlayerSettingsRowTheme {

    private static final int ROW_RADIUS_DP = 14;
    // 深色：深梅行+紫描边；浅色：白行+浅紫描边（随深浅模式，与弹窗双色板一致）。
    private static boolean night(Context context) {
        return ThemeController.isNight(context);
    }

    private static int rowFill(Context context) {
        return night(context) ? 0xFF352E47 : 0xFFFFFFFF;
    }

    private static int rowStroke(Context context) {
        return night(context) ? 0xFF5A4A7D : 0xFFC9BCE0;
    }

    private static int focusFill(Context context) {
        return night(context) ? 0xFF4A3D66 : 0xFFE9E1F7;
    }

    private static int accent(Context context) {
        return night(context) ? 0xFFC9B4FF : 0xFF6D4FC2;
    }
    private static final int SWITCH_RADIUS_DP = 24;

    private PlayerSettingsRowTheme() {
    }

    /** Applies the row surface and the visible/hidden label role. */
    public static void apply(View row, TextView name, ThemeTokens tokens, boolean visible) {
        ThemeTokens safe = tokens == null ? ThemeTokens.dark() : tokens;
        if (row != null) row.setBackground(rowBackground(row.getContext(), safe));
        if (name != null) {
            name.setTag("webhtv:ignore");
            name.setAlpha(1f);
            boolean night = night(name.getContext());
            name.setTextColor(visible ? (night ? 0xFFFFFFFF : 0xFF2E1B57) : (night ? 0xFFB8B8C0 : 0xFF6B5B8E));
        }
    }

    /** Applies the semantic surface and icon roles to the eye/eye-slash control. */
    public static void applySwitch(ImageView view, ThemeTokens tokens) {
        if (view == null) return;
        ThemeTokens safe = tokens == null ? ThemeTokens.dark() : tokens;
        view.setTag("webhtv:ignore");
        view.setBackground(switchBackground(view.getContext(), safe));
        ColorStateList tint = switchTint(view.getContext(), safe);
        if (view instanceof TintableImageSourceView support) support.setSupportImageTintList(tint);
        view.setImageTintList(tint);
    }

    static Drawable rowBackground(Context context, ThemeTokens tokens) {
        // Keep the fill stable when a child takes focus: its label does not own
        // the child's drawable state. The ring alone identifies the focused row.
        int ring = accent(context);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                shape(context, focusFill(context), ring, 2, ROW_RADIUS_DP));
        states.addState(new int[]{android.R.attr.state_pressed},
                shape(context, focusFill(context), ring, 2, ROW_RADIUS_DP));
        states.addState(new int[]{},
                shape(context, rowFill(context), rowStroke(context), 1, ROW_RADIUS_DP));
        return states;
    }

    static Drawable switchBackground(Context context, ThemeTokens tokens) {
        int ring = accent(context);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                shape(context, focusFill(context), ring, 2, SWITCH_RADIUS_DP));
        states.addState(new int[]{android.R.attr.state_pressed},
                shape(context, focusFill(context), ring, 2, SWITCH_RADIUS_DP));
        states.addState(new int[]{},
                shape(context, rowFill(context), rowStroke(context), 1, SWITCH_RADIUS_DP));
        return states;
    }

    private static ColorStateList switchTint(Context context, ThemeTokens tokens) {
        int[][] states = new int[][]{
                {android.R.attr.state_focused},
                {android.R.attr.state_pressed},
                {}
        };
        boolean night = night(context);
        int[] colors = new int[]{
                night ? 0xFFFFFFFF : 0xFF2E1B57,
                night ? 0xFFFFFFFF : 0xFF2E1B57,
                night ? 0xFFCFC4E8 : 0xFF6D4FC2
        };
        return new ColorStateList(states, colors);
    }

    private static GradientDrawable shape(Context context, int fill, int stroke, int widthDp, int radiusDp) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fill);
        drawable.setCornerRadius(radiusDp * density);
        drawable.setStroke(Math.max(1, Math.round(widthDp * density)), stroke);
        return drawable;
    }
}
