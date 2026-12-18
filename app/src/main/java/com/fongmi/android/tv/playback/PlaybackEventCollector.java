package com.fongmi.android.tv.playback;

import androidx.annotation.Nullable;

import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.playstate.PlaybackStateView;

/**
 * Bridges playback call sites to {@link PlaybackRuntime}.
 *
 * <p>观影同步/Webhook 删除后，这里只剩一件事：把当前历史与播放器发布给
 * 本机消费者（广告统计的站点/剧集身份）。播放进度与历史的落库仍走各
 * Activity 自己的 {@code History.save()} 路径，不经过这里。
 *
 * <p>保留原有方法签名，避免为删功能改动六个播放页文件；状态类回调
 * （pause/resume/stop/ended）过去只服务 Webhook 事件，现为空操作。
 */
public final class PlaybackEventCollector {

    private static final PlaybackEventCollector INSTANCE = new PlaybackEventCollector();

    private PlaybackEventCollector() {
    }

    public static PlaybackEventCollector get() {
        return INSTANCE;
    }

    public void setPlayer(@Nullable PlaybackStateView player) {
    }

    public void updateHistory(@Nullable History history) {
        PlaybackRuntime.updateHistory(history);
    }

    public void onProgress(@Nullable History history, @Nullable PlaybackStateView player) {
        updateHistory(history);
    }

    public void onPlaybackStateChanged(@Nullable PlaybackStateView player, int state) {
    }

    public void onIsPlayingChanged(@Nullable PlaybackStateView player, boolean isPlaying) {
    }

    public void onStop(@Nullable PlaybackStateView player) {
    }
}
