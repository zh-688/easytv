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

    @Override
    public int getTheme() {
        // transparent() 子类内容自带底板，sheet 必须首帧就透明：走透明
        // 主题变体在建窗时定死，而不是 OnShow 后再改背景色（OnShow 是
        // 异步消息，落在首帧之后，默认底板先露一帧再变透明，平板闪）。
        // 弹幕内容全宽盖住底板所以不闪，视轨/字幕窄面板露出底板才闪。
        return transparent() ? R.style.ThemeOverlay_WebHTV_BottomSheet_Transparent : super.getTheme();
    }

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
            // 防闪靠建窗时定死几何与透明底板（prepareWindow + 透明主题），
            // OnShow 只展开，不再改宽度/背景——OnShow 是异步消息，落在
            // 首帧之后，改几何必然先露一帧旧形态（fc3ac4f 仍闪的原因：
            // onViewCreated 时 sheet 还没建，prepareSheet 实际是空转）。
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
        // 窗口几何在建窗时定死（show 之前）：子类覆写 prepareWindow 定
        // 窗口宽/位置，首帧即目标形态，与弹幕一样上屏后不再改几何。
        prepareWindow(window);
        return dialog;
    }

    /** 建窗时定窗口几何（宽/高/gravity），show 前生效，首帧即目标形态。 */
    protected void prepareWindow(@NonNull Window window) {
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return getBinding(inflater, container).getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // 注意：此时 dialog 还没 setContentView（DialogFragment 在 onStart
        // 才 setContentView + show），design_bottom_sheet 不存在，
        // prepareSheet 在这里实际空转。防闪几何/透明已在建窗时定死
        // （prepareWindow + 透明主题），这里只保留调用作兜底。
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
     * 透明底板兜底：首帧透明已由透明主题保证（见 getTheme），这里在
     * OnShow 再幂等刷一次，防个别子类主题被覆盖时底板露出来。
     * 不在这里改几何——OnShow 落在首帧之后，改宽必闪。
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
