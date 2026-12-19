package com.fongmi.android.tv.bean;

import java.util.ArrayList;
import java.util.List;

/** 历史列表展示投影：过滤空项并按最近观看排序。 */
public final class HistoryDisplayPolicy {

    private HistoryDisplayPolicy() {
    }

    public static List<History> project(List<History> source) {
        List<History> items = new ArrayList<>();
        if (source != null) for (History item : source) if (item != null) items.add(item);
        items.sort((first, second) -> Long.compare(second.getCreateTime(), first.getCreateTime()));
        return items;
    }
}
