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
    private boolean behaviorApplied;

    protected abstract ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container);

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        // 打开前先记录宿主系统栏状态；弹窗上屏后宿主 insets 会误报不可见。
        systemBars.capture(getActivity());
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            if (!isAdded() || getContext() == null) return;
            // 正常路径 setBehavior 已在 onViewCreated（上屏前）做完，这里
            // 只兜底 sheet 当时不存在的情况，避免上屏后再改尺寸/底板闪几下。
            if (!behaviorApplied) applyBehavior(dialog);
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
        initView();
        // 底部抽屉多为播放器/直播覆盖层，固定深色玻璃不随模式变，内容恒按深色配对。
        LightDialog.applyPlayerContent(view);
        bindDialogTheme();
        initEvent();
        // 尺寸/边距/透明底板必须在上屏前定好：super.onViewCreated 已
        // setContentView，sheet 已存在，而 dialog.show() 在 onStart 才发生。
        // 之前放在 OnShow 里，首帧先按默认全宽+默认底板上屏，再缩到面板宽
        // （轨道面板上限 640dp、字幕浮条 232dp）并换透明底板，平板屏宽与
        // 面板宽差距大，闪几下；手机近全宽不明显；弹幕面板不改宽所以不闪。
        if (getDialog() instanceof BottomSheetDialog bottomSheet) applyBehavior(bottomSheet);
    }

    private void applyBehavior(BottomSheetDialog dialog) {
        if (dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet) == null) return;
        setBehavior(dialog);
        behaviorApplied = true;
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
