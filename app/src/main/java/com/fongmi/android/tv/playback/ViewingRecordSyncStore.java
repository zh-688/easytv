package com.fongmi.android.tv.playback;

import android.content.Context;

import com.fongmi.android.tv.R;
import com.github.catvod.utils.Prefers;

public final class ViewingRecordSyncStore {

    private static final String KEY_ENABLED = "viewing_record_sync_enabled";
    private static final String KEY_LOCAL_WRITE = "viewing_record_sync_local_write";
    /** 一次性重置标记：已登记进 Backup.DEVICE_LOCAL_PREFS（不同步、全量备份保留）。 */
    private static final String KEY_DEFAULT_OFF_MIGRATED = "viewing_record_sync_default_off_v1";

    private ViewingRecordSyncStore() {
    }

    /**
     * 观影记录同步总开关，默认关：history/current/progress 端点、远程同步与
     * Webhook 都受它门控，不用跨设备同步时不应默认向局域网暴露观影记录。
     * 设置里仍有入口（ViewingRecordSyncDialog）可手动开启。
     *
     * <p>旧版默认开，且开关被拨动过/从旧备份恢复过的设备已持久化 true，
     * 改默认值覆盖不了存量值，故做一次性重置：标记缺失时强制写 false 并落标记，
     * 之后用户手动开启不再被重置。代价：真正用着同步的用户升级后需重新开启一次
     * （本机自用、已批准默认关，可接受）。恢复旧备份仍可能把 true 带回
     * （viewing_record_sync_enabled 随设置备份），那是用户主动恢复的选择，不拦截。
     */
    public static boolean isEnabled() {
        if (!Prefers.getPrefers().contains(KEY_DEFAULT_OFF_MIGRATED)) {
            Prefers.put(KEY_DEFAULT_OFF_MIGRATED, true);
            Prefers.put(KEY_ENABLED, false);
            return false;
        }
        return Prefers.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(boolean enabled) {
        Prefers.put(KEY_ENABLED, enabled);
        // 关闭时停掉 5 分钟周期唤醒，开启时恢复调度（后台服务未启动时无副作用）。
        PlaybackRemoteSyncer.onEnabledChanged(enabled);
    }

    public static boolean isLocalWriteEnabled() {
        return Prefers.getBoolean(KEY_LOCAL_WRITE, false);
    }

    public static void setLocalWriteEnabled(boolean enabled) {
        Prefers.put(KEY_LOCAL_WRITE, enabled);
    }

    public static String summary(Context context) {
        String state = context.getString(isEnabled() ? R.string.setting_enable : R.string.setting_disable);
        return context.getString(R.string.viewing_record_sync_entry_summary,
                state,
                PlaybackRemoteSyncStore.activeCount(),
                PlaybackRemoteSyncStore.totalCount(),
                PlaybackWebhookStore.activeCount(),
                PlaybackWebhookStore.totalCount());
    }
}
