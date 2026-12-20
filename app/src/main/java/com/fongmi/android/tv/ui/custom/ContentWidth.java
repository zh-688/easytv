package com.fongmi.android.tv.ui.custom;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;

/**
 * 大屏内容限宽：把目标 View 的宽度封顶为 {@code maxDp} 并在父容器内水平居中，
 * 窄屏（父宽不足封顶值）时仍占满可用宽度，行为与限宽前一致。
 *
 * <p>宽度随父容器变化自动跟随：监听目标自身 bounds 变化（旋转/分屏时父宽变化
 * 必然带动居中后的左右位置或宽度变化），每次按当前父宽重算
 * {@code min(可用宽, 封顶宽)}。可用宽扣除父 padding 与目标自身左右 margin，
 * 故带 margin 的控件（如搜索分段条 16dp 边距）窄屏宽度与原来逐像素一致。
 *
 * <p>居中只处理 LinearLayout / FrameLayout（写 layout_gravity）与
 * RelativeLayout（CENTER_HORIZONTAL 规则）三种父容器，本工程的调用点都在其内；
 * 其它父容器只限宽不居中。
 */
public final class ContentWidth {

    private ContentWidth() {
    }

    public static void applyMaxWidth(View view, int maxDp) {
        if (view == null || maxDp <= 0) return;
        int maxPx = Math.round(maxDp * view.getResources().getDisplayMetrics().density);
        view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> update(v, maxPx));
        update(view, maxPx);
    }

    private static void update(View view, int maxPx) {
        if (!(view.getParent() instanceof View parent)) return;
        int available = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params == null || available <= 0) return;
        if (params instanceof ViewGroup.MarginLayoutParams margin) available -= margin.leftMargin + margin.rightMargin;
        int target = Math.min(available, maxPx);
        if (target <= 0) return;
        boolean changed = params.width != target;
        params.width = target;
        if (params instanceof LinearLayout.LayoutParams linear) {
            int gravity = centerHorizontal(linear.gravity);
            changed |= linear.gravity != gravity;
            linear.gravity = gravity;
        } else if (params instanceof FrameLayout.LayoutParams frame) {
            int gravity = centerHorizontal(frame.gravity);
            changed |= frame.gravity != gravity;
            frame.gravity = gravity;
        } else if (params instanceof RelativeLayout.LayoutParams relative) {
            changed |= relative.getRules()[RelativeLayout.CENTER_HORIZONTAL] == 0;
            relative.addRule(RelativeLayout.CENTER_HORIZONTAL);
        }
        if (changed) view.setLayoutParams(params);
    }

    /** gravity 未指定（-1）按 0 处理，避免位运算把纵向位全置 1。 */
    private static int centerHorizontal(int gravity) {
        return ((gravity < 0 ? 0 : gravity) & ~Gravity.HORIZONTAL_GRAVITY_MASK) | Gravity.CENTER_HORIZONTAL;
    }
}
