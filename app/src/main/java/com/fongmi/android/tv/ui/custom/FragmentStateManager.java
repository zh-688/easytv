package com.fongmi.android.tv.ui.custom;

import static androidx.fragment.app.FragmentTransaction.TRANSIT_FRAGMENT_OPEN;
import static androidx.fragment.app.FragmentTransaction.TRANSIT_NONE;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.fongmi.android.tv.ui.base.BaseFragment;

import java.util.function.IntFunction;

public class FragmentStateManager {

    private final ViewGroup container;
    private final FragmentManager fm;
    private final IntFunction<Fragment> factory;

    public FragmentStateManager(ViewGroup container, FragmentManager fm, IntFunction<Fragment> factory) {
        this.container = container;
        this.factory = factory;
        this.fm = fm;
    }

    public boolean change(int position) {
        return change(position, true);
    }

    /**
     * @param animate 是否播淡入上浮。底栏切换全无动画（首页内点播↔设置、
     *                最近观看/收藏 tab 跳转都传 false 瞬间切换）；设置子页、
     *                返回键等非底栏路径传 true 保持原体感。
     */
    public boolean change(int position, boolean animate) {
        String tag = getTag(position);
        Fragment expected = factory.apply(position);
        if (expected == null) return false;
        Fragment fragment = fm.findFragmentByTag(tag);
        // 无动画切换必须连事务转场一起关：此前 animate=false 只抑制了 animateIn，
        // ft 仍带 TRANSIT_FRAGMENT_OPEN，hide/show 照样播主题的 fragment 进出
        // 动画，tab 切换时画面抽一下。animate=true（设置子页等非底栏路径）
        // 保持原转场。
        FragmentTransaction ft = fm.beginTransaction()
                .setTransition(animate ? TRANSIT_FRAGMENT_OPEN : TRANSIT_NONE);
        if (!animate) ft.setCustomAnimations(0, 0, 0, 0);
        if (fragment != null && fragment.getClass() != expected.getClass()) {
            ft.remove(fragment).commitNowAllowingStateLoss();
            fragment = null;
            ft = fm.beginTransaction()
                    .setTransition(animate ? TRANSIT_FRAGMENT_OPEN : TRANSIT_NONE);
            if (!animate) ft.setCustomAnimations(0, 0, 0, 0);
        }
        if (fragment == null) {
            fragment = expected;
            ft.add(container.getId(), fragment, tag);
        }
        Fragment current = fm.getPrimaryNavigationFragment();
        if (current != null && current != fragment) ft.hide(current);
        boolean switching = current != null && current != fragment;
        ft.show(fragment).setPrimaryNavigationFragment(fragment).setReorderingAllowed(true).commitNowAllowingStateLoss();
        if (switching && animate) animateIn(fragment.getView());
        else if (fragment.getView() != null) {
            // 无动画切换必须清掉上一次 animateIn 的残留：快速点播→最近观看→设置时
            // 设置页的淡入上浮可能播到一半就被窗口遮住暂停，回来再续播半截，
            // alpha/位移没归位，画面抽一下。取消动画并复位到完全不透明、无位移。
            fragment.getView().animate().cancel();
            fragment.getView().setAlpha(1f);
            fragment.getView().setTranslationX(0f);
            fragment.getView().setTranslationY(0f);
            fragment.getView().setScaleX(1f);
            fragment.getView().setScaleY(1f);
        }
        return true;
    }

    /** 非底栏切换：新页淡入 + 轻微上浮，与页面转场同一节奏；首次进入不播，避免冷启动多一层动画。 */
    private void animateIn(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(view.getResources().getDisplayMetrics().density * 10f);
        view.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private String getTag(int position) {
        return "android:switcher:" + position;
    }

    public BaseFragment getFragment(int position) {
        return (BaseFragment) fm.findFragmentByTag(getTag(position));
    }

    public boolean isVisible(int position) {
        Fragment fragment = getFragment(position);
        return fragment != null && fragment.isVisible();
    }

    public boolean canBack(int position) {
        BaseFragment fragment = getFragment(position);
        return fragment != null && fragment.canBack();
    }
}
