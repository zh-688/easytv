package com.fongmi.android.tv.ui.dialog;

import android.content.res.Resources;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.PlayerSetting;

import java.util.Arrays;

public final class PlayerKernelDialog {

    public interface Listener {
        void onSelected(int player);
    }

    public interface ExternalListener {
        void onExternal();
    }

    private PlayerKernelDialog() {
    }

    public static void show(FragmentActivity activity, int selected, Listener listener) {
        show(activity, selected, listener, null);
    }

    /** 播放器内选内核：固定深色小面板。设置页请用 {@link #showSetting}。 */
    public static void show(FragmentActivity activity, int selected, Listener listener, ExternalListener external) {
        int current = PlayerSetting.sanitizePlayer(selected);
        String[] kernel = kernels(activity.getResources());
        String[] items = withExternal(kernel, external, activity.getString(R.string.player_kernel_external));
        ChoiceDialog.showSinglePlayerNoCancel(activity, R.string.player_kernel, items, PlayerSetting.kernelRank(current), which -> notifySelected(kernel.length, current, which, listener, external));
    }

    /** 设置页选内核：随深浅模式的普通选择弹窗。 */
    public static void showSetting(FragmentActivity activity, int selected, Listener listener) {
        int current = PlayerSetting.sanitizePlayer(selected);
        String[] kernel = kernels(activity.getResources());
        ChoiceDialog.showSingleNoCancel(activity, R.string.player_kernel, kernel, PlayerSetting.kernelRank(current), which -> notifySelected(kernel.length, current, which, listener, null));
    }

    public static void showSetting(Fragment fragment, int selected, Listener listener) {
        int current = PlayerSetting.sanitizePlayer(selected);
        String[] kernel = kernels(fragment.getResources());
        ChoiceDialog.showSingleNoCancel(fragment, R.string.player_kernel, kernel, PlayerSetting.kernelRank(current), which -> notifySelected(kernel.length, current, which, listener, null));
    }

    public static void show(Fragment fragment, int selected, Listener listener) {
        show(fragment, selected, listener, null);
    }

    public static void show(Fragment fragment, int selected, Listener listener, ExternalListener external) {
        int current = PlayerSetting.sanitizePlayer(selected);
        String[] kernel = kernels(fragment.getResources());
        String[] items = withExternal(kernel, external, fragment.getString(R.string.player_kernel_external));
        ChoiceDialog.showSinglePlayerNoCancel(fragment, R.string.player_kernel, items, PlayerSetting.kernelRank(current), which -> notifySelected(kernel.length, current, which, listener, external));
    }

    /** 内核标签，按 EXO → IJK → MPV → 系统 的优先级顺序排列。 */
    public static String[] kernels(Resources resources) {
        return PlayerSetting.orderKernels(resources.getStringArray(R.array.select_player_kernel));
    }

    private static String[] withExternal(String[] kernel, ExternalListener external, String label) {
        if (external == null) return kernel;
        String[] items = Arrays.copyOf(kernel, kernel.length + 1);
        items[kernel.length] = label;
        return items;
    }

    private static void notifySelected(int count, int current, int selected, Listener listener, ExternalListener external) {
        if (external != null && selected >= count) {
            external.onExternal();
            return;
        }
        int target = PlayerSetting.kernelAt(selected);
        if (target != current && listener != null) listener.onSelected(target);
    }
}
