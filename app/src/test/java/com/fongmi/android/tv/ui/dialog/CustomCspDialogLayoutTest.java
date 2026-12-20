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
 * root 铺满整页、只有 contentFrame 吃权重、底部取消/确定 52dp 胶囊贴底。
 * 回归点：旧版 footer 也带 weight=1 与滚动区平分高度，按钮被顶到半屏、
 * 下方大片空白、列表只剩一半高——footer 必须 wrap_content 且无权重。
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
        LinearLayoutCompat.LayoutParams content = (LinearLayoutCompat.LayoutParams) binding.contentFrame.getLayoutParams();
        assertEquals(0, content.height);
        assertEquals(1f, content.weight, 0f);
        LinearLayoutCompat.LayoutParams footer = (LinearLayoutCompat.LayoutParams) binding.footer.getLayoutParams();
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, footer.height);
        assertEquals(0f, footer.weight, 0f);
        assertEquals(dp(20), binding.root.getPaddingLeft());
        assertEquals(dp(20), binding.root.getPaddingRight());
    }

    @Test
    public void bothOrientationsFillPageAndKeepFooterAtBottom() {
        for (int[] screen : SCREENS) {
            measure(binding.root, dp(screen[0]), dp(screen[1]));
            String label = screen[0] + "x" + screen[1];
            assertEquals(label + " root 必须铺满", dp(screen[1]), binding.root.getMeasuredHeight());
            assertEquals(label + " 取消按钮被压扁", dp(52), binding.negative.getMeasuredHeight());
            assertEquals(label + " 确定按钮被压扁", dp(52), binding.positive.getMeasuredHeight());
            assertEquals(label + " 按钮区必须贴底",
                    dp(screen[1]) - binding.root.getPaddingBottom(), binding.footer.getBottom());
            assertEquals(label + " 按钮区只能占按钮高", dp(52), binding.footer.getMeasuredHeight());
            assertTrue(label + " 内容区必须吃剩余空间", binding.contentFrame.getMeasuredHeight() > 0);
            assertTrue(label + " 内容区不能压按钮区", binding.contentFrame.getBottom() <= binding.footer.getTop());
            assertEquals(label + " 列表必须铺满内容区",
                    binding.contentFrame.getMeasuredHeight(), binding.recycler.getMeasuredHeight());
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
