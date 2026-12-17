package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

public abstract class BaseBottomSheetDialog extends BottomSheetDialogFragment {

    protected abstract ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container);

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            if (!isAdded() || getContext() == null) return;
            setBehavior(dialog);
            hideSystemBarsIfFullscreen(dialog);
        });
        Window window = dialog.getWindow();
        if (window == null) return dialog;
        if (stableOverlay()) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            if (isHostFullscreen()) {
                // 全屏播放时弹窗窗口继承全屏：状态栏/导航栏保持隐藏，
                // 不能因为弹窗是非全屏窗口就把系统栏顶出来。
                WindowCompat.setDecorFitsSystemWindows(window, false);
                Util.hideSystemUI(window);
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                WindowCompat.setDecorFitsSystemWindows(window, true);
            }
        } else {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if (isHostFullscreen()) Util.hideSystemUI(window);
        }
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return getBinding(inflater, container).getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
        // 底部抽屉多为播放器/直播覆盖层，固定深色玻璃不随模式变，内容恒按深色配对。
        LightDialog.applyPlayerContent(view);
        bindDialogTheme();
        initEvent();
    }

    private void bindDialogTheme() {
        Dialog dialog = getDialog();
        if (dialog == null) return;
        ThemeController.bindDialog(dialog);
    }

    /** 宿主是否全屏（手机全屏播放/直播；TV 恒全屏）。竖屏详情态为 false，保持原样。 */
    private boolean isHostFullscreen() {
        return getActivity() != null && Util.isFullscreen(getActivity());
    }

    private void hideSystemBarsIfFullscreen(Dialog dialog) {
        if (!isHostFullscreen() || dialog.getWindow() == null) return;
        Window window = dialog.getWindow();
        Util.hideSystemUI(window);
        // 窗口刚 attach 时 insets 请求可能被系统吞掉，下一帧再补一次。
        window.getDecorView().post(() -> Util.hideSystemUI(window));
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        // 弹窗关闭后宿主仍是全屏播放，系统栏继续保持隐藏。
        if (isHostFullscreen()) Util.hideSystemUI(getActivity());
    }

    protected void initView() {
    }

    protected void initEvent() {
    }

    protected boolean transparent() {
        return false;
    }

    protected boolean stableOverlay() {
        return false;
    }

    /**
     * 强制把窗口设为「稳定遮罩」形态：无遮罩变暗、不随软键盘调整、decor 不接管系统栏。
     * 8 个子类原本各自复制了一份逐字相同的私有 configureWindow(Dialog)，提到这里后
     * 它们只调用本方法，行为逐字保持不变。
     *
     * 名字刻意不叫 configureWindow：ControlDialogTv / LiveDialogPhone /
     * DanmakuSettingDialog 各有一个**签名相同但实现不同**的私有 configureWindow，
     * 同名会在 javac 里判成「试图用 private 覆盖 protected」。
     */
    protected void applyStableWindow(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        Window window = dialog.getWindow();
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.setDimAmount(0f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        WindowCompat.setDecorFitsSystemWindows(window, true);
    }

    protected void setBehavior(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.setClickable(true);
        sheet.setFocusable(true);
        if (transparent()) {
            int color = ResUtil.getColor(R.color.transparent);
            sheet.setBackgroundColor(color);
            if (sheet.getParent() instanceof View) ((View) sheet.getParent()).setBackgroundColor(color);
            Window window = dialog.getWindow();
            if (window != null) window.setBackgroundDrawableResource(android.R.color.transparent);
        }
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }
}
