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
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

public abstract class BaseBottomSheetDialog extends BottomSheetDialogFragment {

    private final DialogSystemBars systemBars = new DialogSystemBars();

    protected abstract ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container);

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        // 打开前先记录宿主系统栏状态；弹窗上屏后宿主 insets 会误报不可见。
        systemBars.capture(getActivity());
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            if (!isAdded() || getContext() == null) return;
            // setBehavior 必须在 OnShow（dialog 已 show）时做：曾提前到
            // onViewCreated 上屏前 setState(EXPANDED)，面板不可见却占屏
            // 吃点击，播放页视轨/字幕等按钮全无反应（ffb7760 回滚）。
            // 防闪靠 onViewCreated 的 prepareSheet 提前定几何，不提前置状态。
            applyBehavior(dialog);
            systemBars.applyPosted(dialog.getWindow());
        });
        Window window = dialog.getWindow();
        if (window == null) return dialog;
        if (stableOverlay()) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            // 窗口布局形态保持已知可用的样子（decor 接管系统栏），全屏时
            // 只额外隐藏系统栏，不改 decorFits，避免面板布局被带偏。
            WindowCompat.setDecorFitsSystemWindows(window, true);
            // 全屏播放时保持隐藏不顶出来；竖屏详情保持显示，不误伤。
            systemBars.apply(window);
        } else {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            systemBars.apply(window);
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
        // 安全防闪：上屏前只定几何与透明底板，不碰 behavior 状态。
        // setState/STATE_EXPANDED 仍在 OnShow（ffb7760 提前置状态导致
        // 面板不可见却占屏吃点击，已回滚 d0e83ef）。
        if (getDialog() instanceof BottomSheetDialog sheetDialog) prepareSheet(sheetDialog);
        initView();
        // 底部抽屉多为播放器/直播覆盖层，固定深色玻璃不随模式变，内容恒按深色配对。
        LightDialog.applyPlayerContent(view);
        bindDialogTheme();
        initEvent();
    }

    private void applyBehavior(BottomSheetDialog dialog) {
        if (dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet) == null) return;
        setBehavior(dialog);
    }

    private void bindDialogTheme() {
        Dialog dialog = getDialog();
        if (dialog == null) return;
        ThemeController.bindDialog(dialog);
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        // 精确恢复到打开前：竖屏详情恢复显示，真全屏保持隐藏。
        systemBars.restore(getActivity());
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
     * 名字刻意不叫 configureWindow：ControlDialogTv /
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
        // 上面清掉 FLAG_FULLSCREEN 后按打开前记录重设系统栏，子类 onStart 调用不带偏。
        systemBars.apply(window);
    }

    /**
     * 上屏前准备：只定宽度/边距/透明底板，绝不碰 behavior 状态。
     * 子类覆写时先 super 再定自己的几何；OnShow 的 setBehavior 会
     * 幂等地再定一次并展开，sheet 上屏前不存在时也不影响功能。
     */
    protected void prepareSheet(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null || !transparent()) return;
        int color = ResUtil.getColor(R.color.transparent);
        sheet.setBackgroundColor(color);
        if (sheet.getParent() instanceof View) ((View) sheet.getParent()).setBackgroundColor(color);
        Window window = dialog.getWindow();
        if (window != null) window.setBackgroundDrawableResource(android.R.color.transparent);
    }

    protected void setBehavior(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.setClickable(true);
        sheet.setFocusable(true);
        prepareSheet(dialog);
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }
}
