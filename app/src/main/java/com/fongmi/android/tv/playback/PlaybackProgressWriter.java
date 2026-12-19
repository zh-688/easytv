package com.fongmi.android.tv.playback;

import android.text.TextUtils;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.PlaybackDeleteTombstone;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.db.dao.HistoryDao;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.following.FollowingStore;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.SettingKeys;
import com.fongmi.android.tv.bean.PlaybackConfigIdentity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PlaybackProgressWriter {

    private PlaybackProgressWriter() {
    }

    // Temporary or unsaved VOD configs legitimately persist local History rows with cid 0.
    // Only a deliberate user deletion may target those rows; API and sync deletes still
    // require a stable, positive config mapping.
    static boolean canDeleteCid(int cid, boolean userInitiated) {
        return cid > 0 || (userInitiated && cid == 0);
    }

    static boolean requiresSourceIdentity(PlaybackProgressDeleteInput input) {
        return input != null && !input.isAllScope() && !input.isSiteScope();
    }

    public static PlaybackProgressApplyResult applyFromLocalApi(PlaybackProgressInput input) {
        if (!ViewingRecordSyncStore.isEnabled()) return PlaybackProgressApplyResult.failed(input, "观影记录同步未开启");
        if (!ViewingRecordSyncStore.isLocalWriteEnabled()) return PlaybackProgressApplyResult.failed(input, "本机 API 修改未开启");
        return applyInternal(input, PlaybackDeleteTombstoneStore.snapshot(), false);
    }

    public static PlaybackProgressBatchResult applyFromLocalApi(List<PlaybackProgressInput> inputs) {
        PlaybackProgressBatchResult batch = new PlaybackProgressBatchResult();
        if (!ViewingRecordSyncStore.isEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressInput) null, "观影记录同步未开启"));
            return batch;
        }
        if (!ViewingRecordSyncStore.isLocalWriteEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressInput) null, "本机 API 修改未开启"));
            return batch;
        }
        return applyInternal(inputs, PlaybackDeleteTombstoneStore.snapshot(), false);
    }

    public static PlaybackProgressBatchResult deleteFromLocalApi(List<PlaybackProgressDeleteInput> inputs) {
        PlaybackProgressBatchResult batch = new PlaybackProgressBatchResult();
        if (!ViewingRecordSyncStore.isEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressDeleteInput) null, "观影记录同步未开启"));
            return batch;
        }
        if (!ViewingRecordSyncStore.isLocalWriteEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressDeleteInput) null, "本机 API 修改未开启"));
            return batch;
        }
        if (inputs == null || inputs.isEmpty()) return batch;
        for (PlaybackProgressDeleteInput input : inputs) batch.add(deleteInternal(input, null, false, false));
        return batch;
    }

    /** Called by the history UI for a deliberate user deletion. */
    public static PlaybackProgressApplyResult deleteFromUser(History history) {
        if (history == null) return PlaybackProgressApplyResult.failed((PlaybackProgressDeleteInput) null, "记录不存在");
        return deleteInternal(createDeleteInput(history), null, false, true);
    }

    static PlaybackProgressDeleteInput createDeleteInput(History history) {
        PlaybackProgressDeleteInput input = new PlaybackProgressDeleteInput();
        if (history == null) return input;
        input.cid = history.getCid();
        input.historyKey = history.getKey();
        input.siteKey = history.getSiteKey();
        input.vodId = history.getVodId();
        input.episodeName = history.getVodRemarks();
        input.deletedAt = System.currentTimeMillis();
        return input.normalize();
    }

    /** Called by the history UI for a deliberate clear-all operation. */
    public static PlaybackProgressApplyResult deleteAllFromUser(int cid) {
        PlaybackProgressDeleteInput input = new PlaybackProgressDeleteInput();
        input.cid = cid;
        input.scope = "all";
        input.confirm = true;
        input.deletedAt = System.currentTimeMillis();
        return deleteInternal(input, null, false, true);
    }

    public static PlaybackProgressBatchResult applyFromRemoteSync(List<PlaybackProgressInput> inputs, RemoteSyncConfig config) {
        PlaybackProgressBatchResult batch = new PlaybackProgressBatchResult();
        if (!ViewingRecordSyncStore.isEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressInput) null, "观影记录同步未开启"));
            return batch;
        }
        List<PlaybackDeleteTombstone> tombstones = PlaybackDeleteTombstoneStore.snapshot();
        if (inputs != null) for (PlaybackProgressInput input : inputs) {
            input = input == null ? null : input.normalize();
            if (input == null) {
                batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressInput) null, "请求体不能为空"));
            } else if (config != null && !config.matchesSite(input.siteKey)) {
                batch.add(PlaybackProgressApplyResult.skipped(input, input.targetHistoryKey(targetCid(input)), "站点不匹配", 0));
            } else if (!TextUtils.isEmpty(input.configKey) && targetCid(input) <= 0) {
                batch.add(PlaybackProgressApplyResult.skipped(input, input.historyKey, "接口不匹配", 0));
            } else {
                batch.add(applyInternal(input, tombstones, true));
            }
        }
        return batch;
    }

    /** Applies delete operations from a delete-aware remote response. */
    public static PlaybackProgressBatchResult deleteFromRemoteSync(List<PlaybackProgressDeleteInput> inputs, RemoteSyncConfig config) {
        PlaybackProgressBatchResult batch = new PlaybackProgressBatchResult();
        if (!ViewingRecordSyncStore.isEnabled()) {
            batch.add(PlaybackProgressApplyResult.failed((PlaybackProgressDeleteInput) null, "观影记录同步未开启"));
            return batch;
        }
        if (inputs != null) for (PlaybackProgressDeleteInput input : inputs) {
            batch.add(deleteInternal(input, config, true, false));
        }
        return batch;
    }

    private static PlaybackProgressBatchResult applyInternal(List<PlaybackProgressInput> inputs,
                                                              List<PlaybackDeleteTombstone> tombstones,
                                                              boolean remote) {
        PlaybackProgressBatchResult batch = new PlaybackProgressBatchResult();
        if (inputs == null || inputs.isEmpty()) return batch;
        for (PlaybackProgressInput input : inputs) batch.add(applyInternal(input, tombstones, remote));
        return batch;
    }

    private static synchronized PlaybackProgressApplyResult applyInternal(PlaybackProgressInput input,
                                                                           List<PlaybackDeleteTombstone> tombstones,
                                                                           boolean remote) {
        if (SettingSource.current().getBoolean(SettingKeys.INCOGNITO, false)) return PlaybackProgressApplyResult.failed(input, "隐身模式不允许写入");
        if (input == null) return PlaybackProgressApplyResult.failed((PlaybackProgressInput) null, "请求体不能为空");
        input.normalize();
        int cid = targetCid(input);
        if (cid <= 0) return PlaybackProgressApplyResult.skipped(input, input.historyKey, "接口不匹配", 0);
        long remoteUpdatedAt = input.updatedAt;
        long deletedAt = PlaybackDeleteTombstoneStore.latest(tombstones, input.configKey, cid,
                input.historyKey, input.siteKey, input.vodId);
        if (remote) {
            // The caller's snapshot may have been taken just before a local delete.
            // Re-read while holding the writer lock so an in-flight tombstone wins.
            deletedAt = Math.max(deletedAt, PlaybackDeleteTombstoneStore.latest(
                    PlaybackDeleteTombstoneStore.snapshot(), input.configKey, cid,
                    input.historyKey, input.siteKey, input.vodId));
        }
        if (remote && remoteUpdatedAt <= 0 && deletedAt > 0) {
            return PlaybackProgressApplyResult.skipped(input, input.historyKey, "记录已删除且远端缺少更新时间", deletedAt);
        }
        String error = input.validate(!remote || deletedAt <= 0);
        if (!TextUtils.isEmpty(error)) return PlaybackProgressApplyResult.failed(input, error);
        if (input.updatedAt <= 0) input.updatedAt = System.currentTimeMillis();
        if (deletedAt > 0 && input.updatedAt <= deletedAt) {
            return PlaybackProgressApplyResult.skipped(input, input.historyKey, "记录已被删除", deletedAt);
        }
        String requestedKey = input.targetHistoryKey(cid);
        History local = findLocal(cid, input, requestedKey);
        if (local != null && input.updatedAt <= local.getCreateTime()) {
            return PlaybackProgressApplyResult.skipped(input, local.getKey(), "远端记录不新于本地", local.getCreateTime());
        }
        String key = local == null ? requestedKey : local.getKey();
        History history = local == null ? new History() : local.copy();
        boolean sameEpisode = isSameEpisode(local, input);
        history.setKey(key);
        history.setCid(cid);
        history.setVodName(input.vodName);
        history.setVodPic(input.vodPic);
        history.setVodFlag(input.flag);
        applySourceBindingKey(history, input);
        history.setVodRemarks(input.episodeName);
        history.setEpisodeUrl(resolveEpisodeUrl(local, input, sameEpisode));
        history.setPosition(input.positionMs);
        history.setDuration(input.durationMs);
        applySpeed(history, input.speed, input.speedOverride);
        history.setCreateTime(input.updatedAt);
        AppDatabase.get().runInTransaction(() -> AppDatabase.get().getHistoryDao().insertOrUpdate(history));
        FollowingStore.project(history);
        RefreshEvent.history();
        return local == null ? PlaybackProgressApplyResult.created(input, history.getKey()) : PlaybackProgressApplyResult.updated(input, history.getKey());
    }

    static boolean isSameEpisode(History local, PlaybackProgressInput input) {
        if (local == null || input == null) return false;
        return Episode.create(input.episodeName, input.episodeUrl).matchesPlayback(local.getEpisode());
    }

    /**
     * 决定这次写入要把 {@code episodeUrl} 落成什么。
     *
     * <p>为什么不能无条件写入入参：只读 API（{@code apiSafe()}）**故意不输出**
     * {@code episodeUrl}（那是带时效签名的播放地址），只输出它的指纹 {@code episodeId}。
     * 对端把刚读到的记录原样回推时就没有 {@code episodeUrl}，无条件写入会把本地那条
     * 历史已落库的播放地址抹成空串——而地址是「从历史继续播放」定位集条目的依据
     * （{@code History.getEpisode()}），抹掉后用户从历史点进去会定位不到那一集。
     *
     * <p>但也不能一律保留本地地址：对端推来的可能是**另一集**，那时留着旧地址会把
     * 上一集的地址挂到新集的进度上。所以只在能证明「同一集」时才保留：
     * 既有的 {@code sameEpisode} 容错语义，或集指纹相等
     * （没有季集号时指纹是唯一的集身份）。
     *
     * <p>抽成静态纯函数是为了让"保留/清空"这个决策本身可被单测直接锁定——
     * 只测 {@link #sameEpisodeFingerprint} 无法阻止调用点退回无条件写入。
     */
    static String resolveEpisodeUrl(History local, PlaybackProgressInput input, boolean sameEpisode) {
        if (input == null || TextUtils.isEmpty(input.episodeUrl)) {
            if (local == null || sameEpisode || sameEpisodeFingerprint(local, input)) {
                return local == null ? "" : local.getEpisodeUrl();
            }
            return "";
        }
        return input.episodeUrl;
    }

    /**
     * 入参与本地历史是否指向**同一集**，用集指纹（{@code episodeUrl} 的 SHA-256）判定。
     *
     * <p>为什么需要它：{@link #isSameEpisode} 依赖集名或地址匹配，而只读 API
     * （{@code apiSafe()}）故意不输出 {@code episodeUrl}，对端回推时往往只有一个
     * 指纹 {@code episodeId}。没有季集号的内容就只有指纹能证明"这是同一集"，
     * 否则会误判成换集、把本地已落库的播放地址抹掉。
     *
     * <p>只在**双方都有**指纹且相等时才为真：单侧有指纹无法证明同一集
     * （对端可能是另一条线路的同名集），此时宁可保守地按换集处理。
     */
    static boolean sameEpisodeFingerprint(History local, PlaybackProgressInput input) {
        if (local == null || input == null) return false;
        String localId = PlaybackRecord.episodeId(local.getEpisodeUrl());
        String inputId = input.episodeId;
        return !TextUtils.isEmpty(localId) && !TextUtils.isEmpty(inputId) && localId.equals(inputId);
    }

    static void applySpeed(History history, float speed, Boolean speedOverride) {
        if (history == null) return;
        float value = speed <= 0 ? 1f : speed;
        if (speedOverride == null) {
            history.setSpeed(value);
        } else if (speedOverride) {
            history.setUserSpeed(value);
        } else {
            history.setSpeed(1f);
            history.setSpeedOverride(false);
        }
    }

    static void applySourceBindingKey(History history, PlaybackProgressInput input) {
        if (history == null || input == null) return;
        history.setSourceBindingKey(input.sourceBindingKey);
    }

    static synchronized PlaybackProgressApplyResult deleteInternal(
            PlaybackProgressDeleteInput input,
            RemoteSyncConfig filter,
            boolean remote,
            boolean userInitiated) {
        if (!userInitiated && SettingSource.current().getBoolean(SettingKeys.INCOGNITO, false)) {
            return PlaybackProgressApplyResult.failed(input, "隐身模式不允许清理");
        }
        if (input == null) return PlaybackProgressApplyResult.failed((PlaybackProgressDeleteInput) null, "请求体不能为空");
        input.normalize();
        if (!matchesFilter(input, filter)) return PlaybackProgressApplyResult.skipped(input, input.historyKey, "站点不匹配");
        int cid = targetCid(input, userInitiated);
        if (!canDeleteCid(cid, userInitiated)) return PlaybackProgressApplyResult.skipped(input, input.historyKey, "接口不匹配");
        if (remote && input.deletedAt <= 0) return PlaybackProgressApplyResult.failed(input, "远端删除记录缺少deletedAt");
        if (!remote && input.isAllScope() && !input.confirm) return PlaybackProgressApplyResult.failed(input, "全量清理需要confirm=true");
        if (input.isSiteScope() && TextUtils.isEmpty(input.siteKey)) return PlaybackProgressApplyResult.failed(input, "按站点清理需要siteKey");
        if (requiresSourceIdentity(input) && TextUtils.isEmpty(input.historyKey)
                && (TextUtils.isEmpty(input.siteKey) || TextUtils.isEmpty(input.vodId))) {
            return PlaybackProgressApplyResult.failed(input, "historyKey、siteKey+vodId或siteKey不能为空");
        }
        PlaybackProgressApplyResult[] result = {null};
        AppDatabase.get().runInTransaction(() -> result[0] = deleteInternalTransaction(input, filter, remote, userInitiated));
        return result[0];
    }

    private static PlaybackProgressApplyResult deleteInternalTransaction(
            PlaybackProgressDeleteInput input,
            RemoteSyncConfig filter,
            boolean remote,
            boolean userInitiated) {
        int cid = targetCid(input, userInitiated);
        if (input.deletedAt <= 0) input.deletedAt = System.currentTimeMillis();
        PlaybackDeleteTombstoneStore.record(input, cid, filter);
        List<PlaybackDeleteTombstone> tombstones = PlaybackDeleteTombstoneStore.snapshot();
        HistoryDao dao = AppDatabase.get().getHistoryDao();
        List<History> candidates = candidates(dao, cid, input);
        int affected = 0;
        int newer = 0;
        for (History history : candidates) {
            if (filter != null && !filter.matchesSite(history.getSiteKey())) continue;
            long cutoff = Math.max(input.deletedAt, PlaybackDeleteTombstoneStore.latest(tombstones, input.configKey, cid,
                    history.getKey(), history.getSiteKey(), history.getVodId()));
            if (remote && history.getCreateTime() > cutoff) {
                newer++;
                continue;
            }
            int count = dao.delete(cid, history.getKey());
            if (count <= 0) continue;
            AppDatabase.get().getTrackDao().delete(history.getKey());
            affected += count;
        }
        if (affected > 0 && !userInitiated) RefreshEvent.history();
        if (userInitiated) PlaybackEventCollector.get().onHistoryDeleted(input, cid);
        if (affected > 0) return PlaybackProgressApplyResult.deleted(input, resultKey(input), affected);
        if (newer > 0) return PlaybackProgressApplyResult.skipped(input, resultKey(input), "本地记录更新于删除事件");
        return PlaybackProgressApplyResult.skipped(input, resultKey(input), "本地记录不存在");
    }

    private static List<History> candidates(HistoryDao dao, int cid, PlaybackProgressDeleteInput input) {
        Map<String, History> result = new LinkedHashMap<>();
        if (!TextUtils.isEmpty(input.historyKey)) {
            History exact = dao.find(cid, input.historyKey);
            if (exact != null) result.put(exact.getKey(), exact);
            // A history key from another device normally contains a different cid suffix.
            if (result.isEmpty() && !TextUtils.isEmpty(input.siteKey) && !TextUtils.isEmpty(input.vodId)) addByItem(dao, cid, input, result);
        } else if (!TextUtils.isEmpty(input.siteKey) && !TextUtils.isEmpty(input.vodId)) {
            addByItem(dao, cid, input, result);
        } else {
            for (History history : dao.findAll(cid)) result.put(history.getKey(), history);
        }
        if (input.isSiteScope() && !TextUtils.isEmpty(input.siteKey)) {
            result.entrySet().removeIf(entry -> !TextUtils.equals(RemoteSyncConfig.normalize(entry.getValue().getSiteKey()), RemoteSyncConfig.normalize(input.siteKey)));
        }
        if (!input.isAllScope() && !input.isSiteScope() && TextUtils.isEmpty(input.historyKey)
                && (TextUtils.isEmpty(input.siteKey) || TextUtils.isEmpty(input.vodId))) result.clear();
        return new ArrayList<>(result.values());
    }

    private static void addByItem(HistoryDao dao, int cid, PlaybackProgressDeleteInput input, Map<String, History> result) {
        String baseKey = input.siteKey + AppDatabase.SYMBOL + input.vodId;
        History base = dao.find(cid, baseKey);
        if (base != null) result.put(base.getKey(), base);
        for (History item : dao.findByKeyPrefix(cid, baseKey + AppDatabase.SYMBOL)) result.put(item.getKey(), item);
    }

    private static boolean matchesFilter(PlaybackProgressDeleteInput input, RemoteSyncConfig filter) {
        if (filter == null || filter.siteKeys == null || filter.siteKeys.isEmpty()) return true;
        if (input.isAllScope()) return true;
        return !TextUtils.isEmpty(input.siteKey) && filter.matchesSite(input.siteKey);
    }

    private static String resultKey(PlaybackProgressDeleteInput input) {
        if (!TextUtils.isEmpty(input.historyKey)) return input.historyKey;
        if (!TextUtils.isEmpty(input.siteKey) && !TextUtils.isEmpty(input.vodId)) return input.siteKey + AppDatabase.SYMBOL + input.vodId;
        return "";
    }

    private static History findLocal(int cid, PlaybackProgressInput input, String key) {
        History exact = AppDatabase.get().getHistoryDao().find(cid, key);
        if (exact != null) return exact;
        String baseKey = input.siteKey + AppDatabase.SYMBOL + input.vodId;
        History base = AppDatabase.get().getHistoryDao().find(cid, baseKey);
        if (base != null) return base;
        List<History> items = AppDatabase.get().getHistoryDao().findByKeyPrefix(cid, baseKey + AppDatabase.SYMBOL);
        if (items.isEmpty()) return null;
        return bestEpisodeMatch(items, input);
    }

    private static History bestEpisodeMatch(List<History> items, PlaybackProgressInput input) {
        for (History item : items) if (!TextUtils.isEmpty(input.episodeUrl) && TextUtils.equals(input.episodeUrl, item.getEpisodeUrl())) return item;
        for (History item : items) if (!TextUtils.isEmpty(input.flag) && TextUtils.equals(input.flag, item.getVodFlag()) && TextUtils.equals(input.episodeName, item.getVodRemarks())) return item;
        for (History item : items) if (TextUtils.equals(input.episodeName, item.getVodRemarks())) return item;
        return items.get(0);
    }

    private static int targetCid(PlaybackProgressInput input) {
        int cid = PlaybackConfigIdentity.cidForKey(input.configKey);
        if (cid > 0) return cid;
        if (!TextUtils.isEmpty(input.configKey)) return 0;
        return input.cid > 0 ? input.cid : VodConfig.getCid();
    }

    static int targetCid(PlaybackProgressDeleteInput input, boolean userInitiated) {
        return userInitiated ? input.cid : targetCid(input);
    }

    private static int targetCid(PlaybackProgressDeleteInput input) {
        int cid = PlaybackConfigIdentity.cidForKey(input.configKey);
        if (cid > 0) return cid;
        if (!TextUtils.isEmpty(input.configKey)) return 0;
        if (input.cid > 0) return input.cid;
        try {
            int index = input.historyKey.lastIndexOf(AppDatabase.SYMBOL);
            if (index >= 0) return Integer.parseInt(input.historyKey.substring(index + AppDatabase.SYMBOL.length()));
        } catch (Exception ignored) {
        }
        return VodConfig.getCid();
    }
}
