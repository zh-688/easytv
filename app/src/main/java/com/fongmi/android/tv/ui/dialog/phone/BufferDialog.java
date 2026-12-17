package com.fongmi.android.tv.ui.dialog.phone;

import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.DialogBufferTvBinding;
import com.fongmi.android.tv.databinding.DialogBufferPhoneBinding;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.impl.BufferListener;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.fongmi.android.tv.ui.dialog.BaseAlertDialog;
import com.fongmi.android.tv.ui.dialog.LightDialog;
import com.fongmi.android.tv.ui.dialog.BaseAlertDialog;
import com.fongmi.android.tv.ui.dialog.LightDialog;

public class BufferDialog extends BaseAlertDialog {

    private ViewBinding binding;
    private android.view.ViewGroup root;
    private com.google.android.material.slider.Slider slider;
    private int value;

    public static void show(Fragment fragment) {
        new BufferDialog().show(fragment.getChildFragmentManager(), null);
    }

    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = LightDialog.create(requireContext(), getString(R.string.player_buffer), getBinding().getRoot(), getString(R.string.dialog_positive), view -> {
            onPositive(null, 0);
            dismiss();
        }, getString(R.string.dialog_negative), view -> {
            onNegative(null, 0);
            dismiss();
        });
        initView();
        return dialog;
    }

    @Override
    protected ViewBinding getBinding() {
        if (DeviceModePolicy.current().isTv()) {
            DialogBufferTvBinding tv = DialogBufferTvBinding.inflate(getLayoutInflater());
            slider = tv.slider; root = tv.getRoot(); return binding = tv;
        }
        DialogBufferPhoneBinding phone = DialogBufferPhoneBinding.inflate(getLayoutInflater());
        slider = phone.slider; root = phone.getRoot(); return binding = phone;
    }

    @Override
    protected MaterialAlertDialogBuilder getBuilder() {
        return builder().setTitle(R.string.player_buffer).setView(getBinding().getRoot()).setPositiveButton(R.string.dialog_positive, this::onPositive).setNegativeButton(R.string.dialog_negative, this::onNegative);
    }

    @Override
    protected void initView() {
        // level=0 是新增的 8~16 秒档，滑杆范围仍是 1~15：钳到范围内再 setValue，
        // 否则 Material Slider 对超界值抛 IllegalArgumentException。value 保留原值供取消恢复。
        value = PlayerSetting.getBuffer();
        this.slider.setValue(Math.max(this.slider.getValueFrom(), Math.min(this.slider.getValueTo(), value)));
    }

    private void onPositive(DialogInterface dialog, int which) {
        ((BufferListener) requireParentFragment()).setBuffer((int) this.slider.getValue());
    }

    private void onNegative(DialogInterface dialog, int which) {
        ((BufferListener) requireParentFragment()).setBuffer(value);
    }
}
