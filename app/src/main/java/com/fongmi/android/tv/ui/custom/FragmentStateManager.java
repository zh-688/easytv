package com.fongmi.android.tv.ui.custom;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.fongmi.android.tv.setting.Setting;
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

    /**
     * @param style   转场样式（Setting.PAGE_TRANSITION_*）：底栏切换传底栏档
     *                （纯淡入/轻移淡入/整页滑入/无动画），设置一二级页传设置档
     *                （多一档缩放淡入，默认）；初始/恢复/tab 跳回传无动画，
     *                只留 Activity 转场一层（防抽动）。
     * @param forward 进入方向：true 新页从右侧进（影视→设置、一级→二级），
     *                false 从左侧进（返回），轻移/整页档进返方向成对；
     *                纯淡入/缩放淡入无方向。
     *
     *                转场不用 FragmentTransaction 自定义动画：hide/show 配
     *                fillAfter 的退出动画结束时序不可靠，旧页会半透明残留在
     *                新页上叠影（2026-12-18 真机）。改为事务无动画同步
     *                hide 旧页（commitNow 后旧页 View 立即 GONE），只对新页
     *                View 做属性动画，结束/取消都强制复位 alpha/位移/缩放，
     *                保证任何时刻最多一页可见、结束新页完全不透明。
     *                时长与 Activity 侧同档：纯淡入/轻移淡入 120ms（同
     *                nav_fade/activity_open），缩放淡入 180ms（现行），
     *                整页滑入 250ms（整页位移略放慢，避免甩页感）。
     */
    public boolean change(int position, int style, boolean forward) {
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
            if (switching) animateIn(view, style, forward);
            else reset(view);
        }
        return true;
    }

    private void animateIn(View view, int style, boolean forward) {
        int width = view.getWidth() > 0 ? view.getWidth() : container.getWidth();
        float sign = forward ? 1f : -1f;
        switch (style) {
            case Setting.PAGE_TRANSITION_FADE -> {
                view.setAlpha(0f);
                view.animate().alpha(1f).setDuration(120)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> reset(view))
                        .start();
            }
            case Setting.PAGE_TRANSITION_SHIFT -> {
                view.setAlpha(0f);
                view.setTranslationX(sign * width * 0.06f);
                view.animate().alpha(1f).translationX(0f).setDuration(120)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> reset(view))
                        .start();
            }
            case Setting.PAGE_TRANSITION_SLIDE -> {
                view.setTranslationX(sign * width);
                view.animate().translationX(0f).setDuration(250)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> reset(view))
                        .start();
            }
            case Setting.PAGE_TRANSITION_SCALE -> {
                view.setAlpha(0f);
                view.setScaleX(0.97f);
                view.setScaleY(0.97f);
                view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(new DecelerateInterpolator())
                        .withEndAction(() -> reset(view))
                        .start();
            }
            default -> reset(view);
        }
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
