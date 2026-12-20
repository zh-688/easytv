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
        MANIFEST_BODY("清单体"),
        MANIFEST_CLEAN("清洗"),
        SEGMENT_REQ("分片请求"),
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
    private static volatile long startedAtMs = -1;
    // 分片 read 热路径短路标记（volatile 无锁读）：轨道发布后字节统计冻结、
    // 首数据已标记后不再每读一次就进同步块调 mark。begin 时复位。
    private static volatile boolean segmentBytesFrozen;
    private static volatile boolean segmentDataMarked;
    // 首分片窗口内前景读到的分片字节（清单不计）：轨道时刻已下多少，
    // 区分「数据被单连接限速 pacing」与「数据早到、某个 format 队列迟到」。
    private static long segmentBytes;
    private static long segmentBytesAtTracks = -1;
    // 清单类型/CODECS 注入状态（取流层写入），OSD 起播行尾显示，判别 chunkless 是否生效。
    private static String manifestNote;
    private static String gatingNote;
    // 清单后 position=0 分片 open 次数：>1 说明窗口内藏了 loader 重试退避。
    private static int segmentOpens;

    private StartupTiming() {
    }

    public static synchronized void begin(String reason) {
        TIMES.clear();
        segmentBytes = 0;
        segmentBytesAtTracks = -1;
        segmentBytesFrozen = false;
        segmentDataMarked = false;
        manifestNote = null;
        gatingNote = null;
        segmentOpens = 0;
        startedAtMs = SystemClock.elapsedRealtime();
        TIMES.put(Stage.ENTER, startedAtMs);
        if (SpiderDebug.isEnabled()) SpiderDebug.log("startup-timing", "begin reason=%s", reason);
    }

    public static synchronized void mark(Stage stage) {
        if (startedAtMs < 0 || stage == null || TIMES.containsKey(stage)) return;
        long now = SystemClock.elapsedRealtime();
        TIMES.put(stage, now);
        if (stage == Stage.SEGMENT_DATA) segmentDataMarked = true;
        if (stage == Stage.TRACKS) {
            segmentBytesAtTracks = segmentBytes;
            segmentBytesFrozen = true;
        }
        if (SpiderDebug.isEnabled()) {
            SpiderDebug.log("startup-timing", "stage=%s elapsed=%dms", stage.label, now - startedAtMs);
        }
        if (stage == Stage.FIRST_FRAME && SpiderDebug.isEnabled()) {
            SpiderDebug.log("startup-timing", "summary %s", summaryLocked());
        }
    }

    /** 前景分片读字节累计（清单/key 不计），轨道后不再需要精确值。 */
    public static void addSegmentBytes(int count) {
        // 热路径先无锁短路：未开始/已冻结（轨道后整个播放期）直接返回，
        // 不进同步块；窗口内才同步累计，首数据只标记一次。
        if (count <= 0 || startedAtMs < 0 || segmentBytesFrozen) return;
        synchronized (StartupTiming.class) {
            if (startedAtMs < 0 || segmentBytesAtTracks >= 0) return;
            segmentBytes += count;
            if (!segmentDataMarked) mark(Stage.SEGMENT_DATA);
        }
    }

    public static synchronized void setManifestNote(String note) {
        if (startedAtMs < 0 || note == null || note.isEmpty()) return;
        manifestNote = note;
        if (SpiderDebug.isEnabled()) SpiderDebug.log("startup-timing", "manifest %s", note);
    }

    /** 追加注记（如学习结果），不覆盖清单类型注记。 */
    public static synchronized void appendManifestNote(String note) {
        if (startedAtMs < 0 || note == null || note.isEmpty()) return;
        if (manifestNote != null && manifestNote.contains(note)) return;
        manifestNote = manifestNote == null ? note : manifestNote + " " + note;
        if (SpiderDebug.isEnabled()) SpiderDebug.log("startup-timing", "manifest %s", manifestNote);
    }

    public static synchronized void setGatingNote(String note) {
        if (startedAtMs < 0 || note == null || note.isEmpty()) return;
        gatingNote = note;
        if (SpiderDebug.isEnabled()) SpiderDebug.log("startup-timing", "gating %s", note);
    }

    public static synchronized void countSegmentOpen() {
        // 首帧后冻结：否则前向缓冲的后续分片会不断抬高计数，
        // open=6/12 只是正常分片数，不是失败重试次数。
        if (startedAtMs >= 0 && !TIMES.containsKey(Stage.FIRST_FRAME)) segmentOpens++;
    }

    public static synchronized boolean hasFirstFrame() {
        return TIMES.containsKey(Stage.FIRST_FRAME);
    }

    public static synchronized boolean hasStage(Stage stage) {
        return stage != null && TIMES.containsKey(stage);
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
            if (stage == Stage.TRACKS && segmentBytesAtTracks >= 0) {
                builder.append(" 已下").append(segmentBytesAtTracks / 1024).append("KB");
            }
            // 就绪/首帧顺序可能互换，增量不为负、基准只前进不后退。
            previous = Math.max(previous, elapsed);
        }
        if (manifestNote != null) builder.append(' ').append(manifestNote);
        if (gatingNote != null) builder.append(' ').append(gatingNote);
        if (segmentOpens > 0) builder.append(" 分片open=").append(segmentOpens);
        return builder.toString();
    }
}
