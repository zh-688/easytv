package com.fongmi.android.tv.ui.adapter;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.device.DeviceModePolicy;

/** 剧集标题的唯一取用入口，按设备形态选择 TV/phone 实现。 */
public final class EpisodeTitles {

    private EpisodeTitles() {
    }

    public static String getTitle(Episode item) {
        return DeviceModePolicy.current().isTv()
                ? com.fongmi.android.tv.ui.adapter.tv.EpisodeAdapterTv.getTitle(item)
                : com.fongmi.android.tv.ui.adapter.phone.EpisodeAdapterPhone.getTitle(item);
    }
}
