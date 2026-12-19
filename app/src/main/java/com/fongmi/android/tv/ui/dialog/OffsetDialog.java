package com.fongmi.android.tv.ui.dialog;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.databinding.DialogOffsetPhoneBinding;
import com.fongmi.android.tv.playstate.MediaTuning;
import com.fongmi.android.tv.utils.ResUtil;

public final class OffsetDialog {

    private MediaTuning player;
    private int type;

    public static OffsetDialog create() {
        return new OffsetDialog();
    }

    public OffsetDialog player(MediaTuning player) {
        this.player = player;
        return this;
    }

    public OffsetDialog type(int type) {
        this.type = type;
        return this;
    }

    public void show(FragmentActivity activity) {
        FragmentManager manager = activity.getSupportFragmentManager();
        for (Fragment f : manager.getFragments()) if (f instanceof BottomSheet || f instanceof SideSheet) return;
        new BottomSheet(player, type).show(manager, null);

    }

    /** 单包化（4.6-c6）：两份布局 id 集合相同，由运行期形态在选择点决定用哪份。 */
    private static ViewBinding inflate(LayoutInflater inflater, ViewGroup container) {
        
        return DialogOffsetPhoneBinding.inflate(inflater, container, false);
    }

    public static final class BottomSheet extends BaseBottomSheetDialog {

        private ViewBinding binding;
        private final MediaTuning player;
        private final int type;

        BottomSheet(MediaTuning player, int type) {
            this.player = player;
            this.type = type;
        }

        @Override
        protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
            return binding = OffsetDialog.inflate(inflater, container);
        }

        @Override
        protected void initView() {
            new OffsetPanel(binding, player, type).bind();
        }

        @Override
        protected boolean transparent() {
            return true;
        }

        @Override
        protected boolean stableOverlay() {
            return true;
        }
    }

    public static final class SideSheet extends BaseSideSheetDialog {

        private ViewBinding binding;
        private final MediaTuning player;
        private final int type;

        SideSheet(MediaTuning player, int type) {
            this.player = player;
            this.type = type;
        }

        @Override
        protected int getWidth() {
            return Math.min(ResUtil.dp2px(320), ResUtil.getScreenWidth() / 2);
        }

        @Override
        protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
            return binding = OffsetDialog.inflate(inflater, container);
        }

        @Override
        protected void initView() {
            new OffsetPanel(binding, player, type).bind();
        }
    }
}
