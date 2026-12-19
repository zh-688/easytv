package com.fongmi.android.tv.trace;

import android.os.SystemClock;

import com.github.catvod.crawler.SpiderDebug;

import java.util.EnumMap;

/**
 * 起播分段计时：进详情→详情请求→详情返回→取流请求→地址解析→首清单→首分片→首帧。
 * 只记几个时间戳（常开也无感）；日志随调试日志开关，OSD 随播放参数「起播」组显示，
 * 日常不打扰。每次进详情/点集重新 begin，mark 只记首次到达。
 */
public final class StartupTiming {

    public enum Stage {
        ENTER("进详情"),
        DETAIL_REQ("详情请求"),
        DETAIL_RESP("详情返回"),
        PLAYER_REQ("取流请求"),
        PARSE_DONE("地址解析"),
        MANIFEST("首清单"),
        SEGMENT("首分片"),
        SEGMENT_DATA("首数据"),
        TRACKS("轨道"),
        READY("就绪"),
        FIRST_FRAME("首帧");

        final String label;

        Stage(String label) {
            this.label = label;
        }
    }

    private static final EnumMap<Stage, Long> TIMES = new EnumMap<>(Stage.class);
    private static long startedAtMs = -1;

    private StartupTiming() {
    }

    public static synchronized void begin(String reason) {
        TIMES.clear();
        startedAtMs = SystemClock.elapsedRealtime();
        TIMES.put(Stage.ENTER, startedAtMs);
        if (SpiderDebug.isEnabled()) SpiderDebug.log("startup-timing", "begin reason=%s", reason);
    }

    public static synchronized void mark(Stage stage) {
        if (startedAtMs < 0 || stage == null || TIMES.containsKey(stage)) return;
        long now = SystemClock.elapsedRealtime();
        TIMES.put(stage, now);
        if (SpiderDebug.isEnabled()) {
            SpiderDebug.log("startup-timing", "stage=%s elapsed=%dms", stage.label, now - startedAtMs);
        }
        if (stage == Stage.FIRST_FRAME && SpiderDebug.isEnabled()) {
            SpiderDebug.log("startup-timing", "summary %s", summaryLocked());
        }
    }

    /** OSD 用：各段累计耗时与段间增量，如 进详情0 详情请求120(+120) … 首帧1800(+300)。 */
    public static synchronized String summary() {
        return startedAtMs < 0 ? "" : summaryLocked();
    }

    private static String summaryLocked() {
        StringBuilder builder = new StringBuilder();
        long previous = 0;
        for (Stage stage : Stage.values()) {
            Long time = TIMES.get(stage);
            if (time == null) continue;
            long elapsed = Math.max(0, time - startedAtMs);
            if (builder.length() > 0) builder.append(' ');
            builder.append(stage.label).append(elapsed);
            if (previous > 0 || stage != Stage.ENTER) {
                builder.append("(+").append(Math.max(0, elapsed - previous)).append(')');
            }
            // 就绪/首帧顺序可能互换，增量不为负、基准只前进不后退。
            previous = Math.max(previous, elapsed);
        }
        return builder.toString();
    }
}
