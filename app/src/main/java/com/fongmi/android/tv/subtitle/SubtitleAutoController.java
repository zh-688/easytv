package com.fongmi.android.tv.subtitle;

import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.SettingKeys;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchResult;
import com.fongmi.android.tv.subtitle.model.SubtitleRequest;
import com.fongmi.android.tv.utils.Task;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class SubtitleAutoController {

    public interface Callback {
        void onSubtitleResult(SubtitleRequest request, SubtitleMatchResult result);
    }

    private final SubtitleMatchService matchService;
    private final Callback callback;
    private final Map<String, ScheduledFuture<?>> scheduled;
    private final Map<String, Integer> generations;

    public SubtitleAutoController(Callback callback) {
        this(new SubtitleMatchService(), callback);
    }

    SubtitleAutoController(SubtitleMatchService matchService, Callback callback) {
        this.matchService = matchService;
        this.callback = callback;
        this.scheduled = new ConcurrentHashMap<>();
        this.generations = new ConcurrentHashMap<>();
    }

    public void onPlaybackStarted(SubtitleRequest request) {
        // 延后到首帧之后，避免自动匹配与首分片同窗口抢连接/RTT
        // （实测轨道段 3.5–5.3 秒，固定延时仍落在窗口内）。
        schedule(request, 500L, System.currentTimeMillis() + 15_000L);
    }

    public void onEpisodeChanged(SubtitleRequest request) {
        schedule(request, 250L);
    }

    public void onSourceChanged(SubtitleRequest request) {
        schedule(request, 250L);
    }

    public void onStop(String playbackKey) {
        if (playbackKey == null) return;
        generations.merge(playbackKey, 1, Integer::sum);
        ScheduledFuture<?> future = scheduled.remove(playbackKey);
        if (future != null) future.cancel(false);
        matchService.cancel(playbackKey);
    }

    private void schedule(SubtitleRequest request, long delayMs) {
        schedule(request, delayMs, 0L);
    }

    private void schedule(SubtitleRequest request, long delayMs, long firstFrameDeadlineMs) {
        if (request == null || request.getPlaybackKey().isEmpty()) return;
        if (!SettingSource.current().getBoolean(SettingKeys.SUBTITLE_AUTO_MATCH_ENABLED, false)) return;
        String playbackKey = request.getPlaybackKey();
        ScheduledFuture<?> old = scheduled.remove(playbackKey);
        if (old != null) old.cancel(false);
        int generation = generations.merge(playbackKey, 1, Integer::sum);
        ScheduledFuture<?> future = Task.scheduler().schedule(() -> {
            if (generation != generations.getOrDefault(playbackKey, 0)) return;
            if (firstFrameDeadlineMs > 0 && !com.fongmi.android.tv.trace.StartupTiming.hasFirstFrame()
                    && System.currentTimeMillis() < firstFrameDeadlineMs) {
                schedule(request, 500L, firstFrameDeadlineMs);
                return;
            }
            matchService.autoMatch(request, (currentRequest, result) -> {
                if (generation != generations.getOrDefault(playbackKey, 0)) return;
                callback.onSubtitleResult(currentRequest, result);
            });
        }, delayMs, TimeUnit.MILLISECONDS);
        scheduled.put(playbackKey, future);
    }
}
