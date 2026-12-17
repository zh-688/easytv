package com.fongmi.android.tv.following;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.github.catvod.utils.Prefers;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class FollowingScheduler {

    public static final String PERIODIC_WORK = "webhtv.following.periodic";
    public static final String ONE_SHOT_WORK = "webhtv.following.one-shot";
    public static final String ONE_SHOT_PREFIX = ONE_SHOT_WORK + ".";
    public static final String TAG = "webhtv.following";

    // 追更关着时已取消过全部 Work 的标记。没有它，冷启动每次都要初始化
    // WorkManager（开库）只为再取消一遍不存在的任务；有了它，关着且清理过
    // 就直接跳过。开启追更时清掉标记，下次关闭会重新清理一遍。
    private static final String WORK_CLEANED_KEY = "following_work_cleaned";

    private static volatile long lastEnsureAt;
    private static volatile boolean lastEnsureEnabled;
    private static volatile long lastDueAt;

    private FollowingScheduler() {
    }

    public static void ensurePeriodic(Context context) {
        boolean enabled = FollowingSettings.isEnabled();
        if (!enabled && Prefers.getBoolean(WORK_CLEANED_KEY, false)) return;
        long now = System.currentTimeMillis();
        // 首页 onResume 会反复调用：同状态 1 小时内只入队一次，开关变化立即生效。
        if (now - lastEnsureAt < TimeUnit.HOURS.toMillis(1) && lastEnsureEnabled == enabled && lastEnsureAt != 0) return;
        lastEnsureAt = now;
        lastEnsureEnabled = enabled;
        if (enabled) Prefers.put(WORK_CLEANED_KEY, false);
        FollowingWorkManager.withManager(context, manager -> {
            if (!FollowingSettings.isEnabled()) {
                cancelAll(manager);
                Prefers.put(WORK_CLEANED_KEY, true);
                return;
            }
            PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                    FollowingUpdateWorker.class, 6, TimeUnit.HOURS, 1, TimeUnit.HOURS)
                    .setConstraints(networkConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .addTag(TAG)
                    .build();
            manager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request);
        });
    }

    public static void enqueueDueNow(Context context) {
        enqueueDueNow(context, false);
    }

    public static void enqueueDueNow(Context context, boolean force) {
        // 关着就别为查一次开关去初始化 WorkManager；开启路径（设置页开关）
        // 会先 setEnabled(true) 再调进来，不受影响。
        if (!FollowingSettings.isEnabled()) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastDueAt < TimeUnit.MINUTES.toMillis(5) && lastDueAt != 0) return;
        lastDueAt = now;
        FollowingWorkManager.withManager(context, manager -> {
            if (!FollowingSettings.isEnabled()) return;
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(FollowingUpdateWorker.class)
                    .setConstraints(networkConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .addTag(TAG)
                    .build();
            manager.enqueueUniqueWork(ONE_SHOT_WORK, ExistingWorkPolicy.KEEP, request);
        });
    }

    public static void scheduleNext(Context context, Following item) {
        if (item == null) return;
        // Snapshot the request instead of retaining a mutable Following or an Activity until unlock.
        String identityKey = item.identityKey;
        boolean enabled = item.enabled;
        long nextCheckAt = item.nextCheckAt;
        FollowingWorkManager.withManager(context, manager -> {
            if (!enabled || !FollowingSettings.isEnabled()) {
                if (identityKey != null && !identityKey.isBlank()) manager.cancelUniqueWork(oneShotName(identityKey));
                return;
            }
            long delay = Math.max(FollowingSchedulePolicy.MIN_ONE_SHOT_DELAY, nextCheckAt - System.currentTimeMillis());
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(FollowingUpdateWorker.class)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setConstraints(networkConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .addTag(TAG)
                    .build();
            manager.enqueueUniqueWork(oneShotName(identityKey), ExistingWorkPolicy.REPLACE, request);
        });
    }

    public static void cancelNext(Context context, String identityKey) {
        if (identityKey == null || identityKey.isBlank()) return;
        FollowingWorkManager.withManager(context, manager -> manager.cancelUniqueWork(oneShotName(identityKey)));
    }

    public static void cancelAll(Context context) {
        FollowingWorkManager.withManager(context, manager -> {
            cancelAll(manager);
            Prefers.put(WORK_CLEANED_KEY, true);
        });
    }

    private static void cancelAll(WorkManager manager) {
        manager.cancelUniqueWork(PERIODIC_WORK);
        manager.cancelUniqueWork(ONE_SHOT_WORK);
        manager.cancelAllWorkByTag(TAG);
    }

    private static Constraints networkConstraints() {
        return new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
    }

    private static String oneShotName(String identityKey) {
        return String.format(Locale.US, "%s%08x", ONE_SHOT_PREFIX, identityKey.hashCode());
    }
}
