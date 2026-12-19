package com.fongmi.android.tv.ui.adapter;

import com.fongmi.android.tv.bean.Episode;

/** 剧集标题的唯一取用入口。 */
public final class EpisodeTitles {

    private EpisodeTitles() {
    }

    public static String getTitle(Episode item) {
        return com.fongmi.android.tv.ui.adapter.phone.EpisodeAdapterPhone.getTitle(item);
    }
}
