package com.fongmi.android.tv.ui.custom;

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
     * @param animate 是否播设置子页转场（新页淡入 + 轻微上浮）。底栏切换全无
     *                动画（首页内点播↔设置、最近观看/收藏 tab 跳转都传 false
     *                瞬间切换）；设置子页、返回键等非底栏路径传 true。
     *
     *                转场不用 FragmentTransaction 自定义动画：hide/show 配
     *                fillAfter 的退出动画结束时序不可靠，旧页会半透明残留在
     *                新页上叠影（2026-12-18 真机）。改为事务无动画同步
     *                hide 旧页（commitNow 后旧页 View 立即 GONE），只对新页
     *                View 做属性动画淡入上浮，结束/取消都强制复位
     *                alpha/位移/缩放，保证任何时刻最多一页可见、结束新页
     *                完全不透明。
     */
    public boolean change(int position, boolean animate) {
        String tag = getTag(position);
        Fragment expected = factory.apply(position);
        if (expected == null) return false;
        Fragment fragment = fm.findFragmentByTag(tag);
        // 切页前先清掉所有页面的动画残留（属性动画 + 旧版 View 动画），
        // 防止上一轮转场被打断后 alpha/位移停在半截。
        for (Fragment f : fm.getFragments()) reset(f.getView());
        FragmentTransaction ft = begin();
        if (fragment != null && fragment.getClass() != expected.getClass()) {
            ft.remove(fragment).commitNowAllowingStateLoss();
            fragment = null;
            ft = begin();
        }
        if (fragment == null) {
            fragment = expected;
            ft.add(container.getId(), fragment, tag);
        }
        Fragment current = fm.getPrimaryNavigationFragment();
        boolean switching = current != null && current != fragment;
        if (switching) ft.hide(current);
        ft.show(fragment).setPrimaryNavigationFragment(fragment).setReorderingAllowed(true).commitNowAllowingStateLoss();
        // 事务无动画，hide 已同步生效；再兜底确保旧页 View 真正 GONE。
        if (switching && current.getView() != null) current.getView().setVisibility(View.GONE);
        View view = fragment.getView();
        if (view != null) {
            view.setVisibility(View.VISIBLE);
            if (switching && animate) {
                float rise = view.getHeight() > 0 ? view.getHeight() * 0.015f
                        : 16f * view.getResources().getDisplayMetrics().density;
                view.setAlpha(0f);
                view.setTranslationY(rise);
                view.animate().alpha(1f).translationY(0f).setDuration(200)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> reset(view))
                        .start();
            } else {
                reset(view);
            }
        }
        return true;
    }

    private void reset(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.clearAnimation();
        view.setAlpha(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    private FragmentTransaction begin() {
        // 四槽全 0：hide/show 不播事务动画，旧页同步隐藏，杜绝叠影残留。
        return fm.beginTransaction().setCustomAnimations(0, 0, 0, 0);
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
