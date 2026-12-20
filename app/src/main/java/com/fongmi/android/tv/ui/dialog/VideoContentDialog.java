package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogVideoContentBinding;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

public class VideoContentDialog extends BaseBottomSheetDialog {

    private DialogVideoContentBinding binding;
    private CharSequence content;

    public static VideoContentDialog create() {
        return new VideoContentDialog();
    }

    public VideoContentDialog content(CharSequence content) {
        this.content = content;
        return this;
    }

    public void show(FragmentActivity activity) {
        if (TextUtils.isEmpty(content)) return;
        for (Fragment fragment : activity.getSupportFragmentManager().getFragments()) if (fragment instanceof VideoContentDialog) return;
        show(activity.getSupportFragmentManager(), null);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        applyStableWindow(dialog);
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        applyStableWindow(getDialog());
        applySheetHeight();
    }

    // sheet 高度在 onStart 同步定死（super.onStart 已 setContentView+show，
    // 但 OnShow 是异步消息、首帧还没画）：原来在 setBehavior（OnShow）里
    // 改高度，首帧先按默认高度上屏再跳变，平板闪。setState 不提前，
    // 仍留在 OnShow 的 setBehavior 里（提前 EXPANDED 会不可见吃点击）。
    private void applySheetHeight() {
        if (!(getDialog() instanceof BottomSheetDialog dialog)) return;
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.setBackgroundColor(ResUtil.getColor(R.color.transparent));
        ViewGroup.LayoutParams params = sheet.getLayoutParams();
        if (params == null) params = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, getPanelHeight());
        else params.height = getPanelHeight();
        sheet.setLayoutParams(params);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return binding = DialogVideoContentBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        binding.content.setText(content);
        binding.scroll.post(() -> binding.scroll.scrollTo(0, 0));
    }

    @Override
    protected boolean transparent() {
        return true;
    }

    @Override
    protected boolean stableOverlay() {
        return true;
    }

    @Override
    protected void setBehavior(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setPeekHeight(getPanelHeight());
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);
        behavior.setDraggable(false);
    }

    private int getPanelHeight() {
        int screen = ResUtil.getScreenHeight(requireContext());
        if (ResUtil.isLand(requireContext())) return Math.max(ResUtil.dp2px(240), Math.min(ResUtil.dp2px(400), Math.round(screen * 0.70f)));
        return Math.max(ResUtil.dp2px(280), Math.min(ResUtil.dp2px(500), Math.round(screen * 0.50f)));
    }
}
