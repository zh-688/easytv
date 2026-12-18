package com.fongmi.android.tv.ui.custom;

import android.view.ViewGroup;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.fongmi.android.tv.R;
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
     * @param animate 是否播设置子页 fade-through 转场（淡入 + 轻微上浮 + 极小
     *                缩放，进出对称）。底栏切换全无动画（首页内点播↔设置、
     *                最近观看/收藏 tab 跳转都传 false 瞬间切换）；设置子页、
     *                返回键等非底栏路径传 true。
     */
    public boolean change(int position, boolean animate) {
        String tag = getTag(position);
        Fragment expected = factory.apply(position);
        if (expected == null) return false;
        Fragment fragment = fm.findFragmentByTag(tag);
        // 设置子页转场只播一层 fade-through（setting_page_enter/exit）：旧版
        // TRANSIT_FRAGMENT_OPEN 的主题横滑再叠 animateIn 淡入上浮，两层打架
        // 且横滑生硬。animate=false（底栏切换）四槽全 0 瞬间切换，连事务
        // 转场一起关，否则 hide/show 照样播动画、tab 切换画面抽一下。
        FragmentTransaction ft = begin(animate);
        if (fragment != null && fragment.getClass() != expected.getClass()) {
            ft.remove(fragment).commitNowAllowingStateLoss();
            fragment = null;
            ft = begin(animate);
        }
        if (fragment == null) {
            fragment = expected;
            ft.add(container.getId(), fragment, tag);
        }
        Fragment current = fm.getPrimaryNavigationFragment();
        if (current != null && current != fragment) ft.hide(current);
        boolean switching = current != null && current != fragment;
        ft.show(fragment).setPrimaryNavigationFragment(fragment).setReorderingAllowed(true).commitNowAllowingStateLoss();
        if (fragment.getView() != null && !(switching && animate)) {
            // 无动画切换（或原地重选）清掉属性动画残留：旧版 animateIn 的
            // alpha/位移若播到一半被窗口遮住暂停，回来续播半截画面会抽一下。
            // fade-through 走 View 动画不写这些属性，复位不影响它。
            fragment.getView().animate().cancel();
            fragment.getView().setAlpha(1f);
            fragment.getView().setTranslationX(0f);
            fragment.getView().setTranslationY(0f);
            fragment.getView().setScaleX(1f);
            fragment.getView().setScaleY(1f);
        }
        return true;
    }

    private FragmentTransaction begin(boolean animate) {
        FragmentTransaction ft = fm.beginTransaction();
        if (animate) ft.setCustomAnimations(R.anim.setting_page_enter, R.anim.setting_page_exit,
                R.anim.setting_page_enter, R.anim.setting_page_exit);
        else ft.setCustomAnimations(0, 0, 0, 0);
        return ft;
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
