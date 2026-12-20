package com.fongmi.android.tv.ui.dialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.widget.LinearLayoutCompat;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogCustomCspBinding;
import com.fongmi.android.tv.utils.ResUtil;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/**
 * 自定义站点脚本已改全屏界面（CustomCspActivity 承载）：布局契约固定为
 * root 铺满整页、滚动区吃权重、底部取消/确定 44dp 贴底不被遮挡。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CustomCspDialogLayoutTest {

    private static final int[][] SCREENS = {
            {393, 873}, {360, 640}, {412, 915}, {686, 386}, {960, 540}, {915, 412},
    };

    private DialogCustomCspBinding binding;

    @Before
    public void setUp() {
        new App();
        ContextThemeWrapper context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_WebHTV_Dialog);
        binding = DialogCustomCspBinding.inflate(LayoutInflater.from(context));
    }

    @Test
    public void pageLayoutParamsFillWholePage() {
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, binding.root.getLayoutParams().width);
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, binding.root.getLayoutParams().height);
        LinearLayoutCompat.LayoutParams scroll = (LinearLayoutCompat.LayoutParams) binding.contentScroll.getLayoutParams();
        assertEquals(0, scroll.height);
        assertEquals(1f, scroll.weight, 0f);
    }

    @Test
    public void bothOrientationsFillPageAndKeepFooterAtBottom() {
        for (int[] screen : SCREENS) {
            binding.recycler.setMinimumHeight(dp(2000));
            measure(binding.root, dp(screen[0]), dp(screen[1]));
            String label = screen[0] + "x" + screen[1];
            assertEquals(label + " root 必须铺满", dp(screen[1]), binding.root.getMeasuredHeight());
            assertEquals(label + " 取消按钮被压扁", dp(44), binding.negative.getMeasuredHeight());
            assertEquals(label + " 确定按钮被压扁", dp(44), binding.positive.getMeasuredHeight());
            assertEquals(label + " 按钮区必须贴底",
                    dp(screen[1]) - binding.root.getPaddingBottom(), binding.footer.getBottom());
            assertTrue(label + " 滚动区必须吃剩余空间", binding.contentScroll.getMeasuredHeight() > 0);
            assertTrue(label + " 滚动区不能压按钮区", binding.contentScroll.getBottom() <= binding.footer.getTop());
        }
    }

    private void measure(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }
}
