package com.fongmi.android.tv.bean;

import com.google.gson.annotations.SerializedName;

/**
 * 源在播放结果中声明的跳过片段，与 FongMi 蜂蜜影视同一格式：
 * {@code "skips":[{"type":"opening","start":0,"end":90000},
 * {"type":"ending","start":2400000}]}，时间单位毫秒，
 * ending 不给 end 表示一直到文件结束。
 */
public class SkipSegment {

    @SerializedName("type")
    private String type;
    @SerializedName("start")
    private Long start;
    @SerializedName("end")
    private Long end;

    public boolean isOpening() {
        return "opening".equals(type);
    }

    public boolean isMiddle() {
        return "middle".equals(type);
    }

    public boolean isEnding() {
        return "ending".equals(type);
    }

    public long getStart() {
        return start == null ? -1 : start;
    }

    public long getEnd() {
        return end == null ? -1 : end;
    }

    public boolean isToEnd() {
        return end == null;
    }

    public boolean isValid() {
        if (getStart() < 0 || (!isOpening() && !isMiddle() && !isEnding())) return false;
        return isToEnd() ? isEnding() && getStart() > 0 : getEnd() > getStart();
    }
}
