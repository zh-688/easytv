package com.fongmi.android.tv.ui.dialog;

import android.content.Context;
import android.util.DisplayMetrics;

/**
 * Single width rule for the playback bottom panels (track/audio/subtitle
 * sheet, subtitle search bar, subtitle source picker and results panel) so
 * they all line up edge to edge: at most {@link #MAX_WIDTH_DP} wide and
 * centered (the track sheet's previous Material bottom-sheet cap), never
 * closer than {@link #MIN_SIDE_MARGIN_DP} to either screen edge. In
 * landscape on a phone the cap decides; in portrait the minimum margin
 * does.
 */
final class BottomPanelWidth {

    static final int MAX_WIDTH_DP = 640;
    static final int MIN_SIDE_MARGIN_DP = 16;

    private BottomPanelWidth() {
    }

    static int sideMarginPx(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int capped = (metrics.widthPixels - Math.round(MAX_WIDTH_DP * metrics.density)) / 2;
        int minimum = Math.round(MIN_SIDE_MARGIN_DP * metrics.density);
        return Math.max(minimum, capped);
    }

    static int widthPx(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return metrics.widthPixels - 2 * sideMarginPx(context);
    }

    static int maxWidthPx(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return Math.round(MAX_WIDTH_DP * metrics.density);
    }
}
