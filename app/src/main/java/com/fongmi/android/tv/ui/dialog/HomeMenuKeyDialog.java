package com.fongmi.android.tv.ui.dialog;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.Setting;

public class HomeMenuKeyDialog {

    public static void show(FragmentActivity activity, Runnable callback) {
        String[] items = activity.getResources().getStringArray(R.array.select_home_menu_key);
        int current = Setting.getHomeMenuKey();

        ChoiceDialog.showSingle(activity, R.string.setting_home_menu_key, items, current, which -> {
            Setting.putHomeMenuKey(which);
            if (callback != null) callback.run();
        });
    }
}
