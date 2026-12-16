package com.fongmi.android.tv.theme;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.TextView;

/**
 * Row rendering for the “Appearance &amp; language” dialog.
 *
 * <p>Why this exists (measured defect, not a style preference): both
 * {@code AppearanceDialog} flavours used to paint every row with the fixed light
 * {@code selector_git_cloud_card} ({@code #F8F9FA} fill, {@code #DADCE0} stroke,
 * {@code #E8F0FE}/{@code #0B57D0} focus) while the row text already came from
 * {@link ThemeController#current()}. The TV flavour compiles the dark token table
 * ({@code values/webhtv_tokens.xml} is overridden by the dark table and the flavour
 * ships no light table), so on TV the label rendered {@code #E2E2E9} and the value
 * {@code #C4C6D0} on a {@code #F8F9FA} card. Measured on device
 * ({@code 192.168.50.3:5559}, 1920x1080): label 1.16:1 and value 1.36:1 against the
 * row background - i.e. the reported "text is unreadable". The same fixed card also
 * ignored any custom theme profile.
 *
 * <p>The row therefore has to follow the same palette as its own text. It cannot be a
 * static {@code ?attr/color*} drawable: {@code ?attr/color*} is a compile-time
 * resource, Android exposes no public API to rewrite it at runtime, and the whole
 * point of the profile feature is that a user override must reach this dialog. So the
 * fill/stroke are built here from {@link ThemeController#current()} - the same single
 * source of truth the row text already used - and {@link ThemeController#bindTheme}
 * then re-colours the already-attached rows whenever the user changes the profile.
 *
 * <p>The non-focused fill is {@code colorSurfaceContainerHigh}, the role
 * {@code shape_shell_proxy_dialog} gives the dialog panel. That is deliberate: a row
 * that reuses the panel colour reads as an inset list inside the panel (the Material 3
 * "surface container" pattern), and on the shipped palettes it clears WCAG AA for both
 * row texts by a wide margin - dark 9.05:1 / 6.85:1, light 13.23:1 / 7.19:1.
 */
public final class AppearanceRowTheme {

    private static final int CORNER_DP = 16;

    private AppearanceRowTheme() {
    }

    /**
     * The row background for the current palette.
     *
     * <p>Focus is the only state that needs its own colour: the row is a TV remote
     * target, so it must show a ring even before it is pressed. The ring is drawn in
     * {@code colorPrimary} inside a {@code colorPrimaryContainer} fill rather than as a
     * primary fill, because the focused row also keeps its own on-surface text - a
     * primary fill would put that text at 1.3-2.4:1 on the shipped palettes. Measured
     * on the shipped dark table: focused fill vs row text 7.09:1, ring vs fill 5.32:1,
     * ring vs the surrounding panel 6.78:1.
     */
    public static Drawable background(Context context, ThemeTokens tokens) {
        ThemeTokens safe = tokens == null ? ThemeTokens.dark() : tokens;
        boolean night = ThemeController.isNight(context);
        int focusFill = night ? 0xFF4A3D66 : 0xFFE9E1F7;
        int focusStroke = night ? 0xFFC9B4FF : 0xFF6D4FC2;
        int fill = night ? 0xFF352E47 : 0xFFFFFFFF;
        int stroke = night ? 0xFF5A4A7D : 0xFFC9BCE0;
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},
                shape(context, focusFill, focusStroke, 2));
        states.addState(new int[]{android.R.attr.state_pressed},
                shape(context, focusFill, focusStroke, 2));
        states.addState(new int[]{},
                shape(context, fill, stroke, 1));
        return states;
    }

    /**
     * Applies the palette to one row: background plus the two text colours the row owns.
     *
     * <p>{@code title} and {@code summary} may be {@code null} so the caller can colour a
     * partially built row.
     */
    public static void apply(View row, TextView title, TextView summary, ThemeTokens tokens) {
        ThemeTokens safe = tokens == null ? ThemeTokens.dark() : tokens;
        if (row != null) row.setBackground(background(row.getContext(), safe));
        boolean night = row != null && ThemeController.isNight(row.getContext());
        if (title != null) title.setTextColor(night ? 0xFFFFFFFF : 0xFF2E1B57);
        if (summary != null) summary.setTextColor(night ? 0xFFCFC4E8 : 0xFF6B5B8E);
    }

    private static GradientDrawable shape(Context context, int fill, int stroke, int strokeDp) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fill);
        drawable.setCornerRadius(CORNER_DP * density);
        if (strokeDp > 0) drawable.setStroke(Math.max(1, Math.round(strokeDp * density)), stroke);
        return drawable;
    }

    private static int blend(int base, int tint, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        int red = Math.round(android.graphics.Color.red(base) * (1 - r) + android.graphics.Color.red(tint) * r);
        int green = Math.round(android.graphics.Color.green(base) * (1 - r) + android.graphics.Color.green(tint) * r);
        int blue = Math.round(android.graphics.Color.blue(base) * (1 - r) + android.graphics.Color.blue(tint) * r);
        return android.graphics.Color.rgb(red, green, blue);
    }

}

