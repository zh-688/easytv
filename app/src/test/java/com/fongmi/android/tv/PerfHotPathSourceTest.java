package com.fongmi.android.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/** 性能热路径契约：后台服务离开主线程、封面按显示尺寸解码、失败缓存有上限。 */
public class PerfHotPathSourceTest {

    @Test
    public void backgroundServicesStartOffMainThread() throws Exception {
        String app = read("app/src/main/java/com/fongmi/android/tv/App.java");
        assertTrue(app.contains("Task.execute(this::startBackgroundServicesNow)"));
        assertTrue(app.contains("backgroundServicesWanted"));
    }

    @Test
    public void artworkDecodesAtDisplaySizeAndFailedCacheIsBounded() throws Exception {
        String img = read("app/src/main/java/com/fongmi/android/tv/utils/ImgUtil.java");
        assertTrue(img.contains("preloadArtwork"));
        assertTrue(img.contains("FAILED_CAP"));
        assertFalse(img.contains("SIZE_ORIGINAL"));
    }

    @Test
    public void wallpaperPreloadAndLoadShareCappedSize() throws Exception {
        String img = read("app/src/main/java/com/fongmi/android/tv/utils/ImgUtil.java");
        // 预载与整屏加载同一 1280 封顶尺寸，命中同一 Glide 缓存，不重复全屏解码。
        assertTrue(img.contains("override(wallWidth(), wallHeight())"));
        assertFalse(img.contains("override(ResUtil.getScreenWidth(), ResUtil.getScreenHeight())"));
    }

    @Test
    public void periodicHistorySaveIsLightweightOnTvAndTmdb() throws Exception {
        String tv = read("app/src/main/java/com/fongmi/android/tv/ui/activity/VideoActivityTv.java");
        String tmdb = read("app/src/main/java/com/fongmi/android/tv/ui/activity/TmdbDetailActivity.java");
        assertTrue(tv.contains("syncHistoryProgress()"));
        assertTrue(tv.contains("history::saveProgress"));
        assertFalse(tv.contains("Log.d("));
        assertTrue(tmdb.contains("syncInlineHistoryProgress()"));
        assertTrue(tmdb.contains("snapshot::saveProgress"));
        // 后台保存只写快照副本，不再把主线程共用的 history 对象丢给 Task。
        assertFalse(tmdb.contains("Task.execute(() -> history.save())"));
    }

    @Test
    public void remoteSyncDoesNotWakeWhenDisabled() throws Exception {
        String syncer = read("app/src/main/java/com/fongmi/android/tv/playback/PlaybackRemoteSyncer.java");
        String store = read("app/src/main/java/com/fongmi/android/tv/playback/ViewingRecordSyncStore.java");
        assertTrue(syncer.contains("onEnabledChanged(boolean enabled)"));
        assertTrue(syncer.contains("if (!started || !ViewingRecordSyncStore.isEnabled()) return;"));
        assertTrue(store.contains("PlaybackRemoteSyncer.onEnabledChanged(enabled)"));
    }

    @Test
    public void categoryFilterExtendLivesInHostAdapter() throws Exception {
        String vodFragment = read("app/src/main/java/com/fongmi/android/tv/ui/fragment/VodFragment.java");
        String vodActivity = read("app/src/main/java/com/fongmi/android/tv/ui/activity/VodActivity.java");
        String folderPhone = read("app/src/main/java/com/fongmi/android/tv/ui/fragment/phone/FolderFragmentPhone.java");
        String folderTv = read("app/src/main/java/com/fongmi/android/tv/ui/fragment/tv/FolderFragmentTv.java");
        assertTrue(vodFragment.contains("CategoryFilterExtends filterExtends"));
        assertTrue(vodActivity.contains("CategoryFilterExtends filterExtends"));
        assertTrue(folderPhone.contains("getCategoryExtend(getKey(), mType)"));
        assertTrue(folderTv.contains("getCategoryExtend(getKey(), mType)"));
    }

    @Test
    public void followingSchedulingIsDeduped() throws Exception {
        String scheduler = read("app/src/main/java/com/fongmi/android/tv/following/FollowingScheduler.java");
        assertTrue(scheduler.contains("lastEnsureAt"));
        assertTrue(scheduler.contains("enqueueDueNow(Context context, boolean force)"));
    }

    private static String read(String relative) throws Exception {
        Path path = Path.of("").toAbsolutePath();
        while (path != null && !Files.exists(path.resolve("app/src/main/AndroidManifest.xml"))) path = path.getParent();
        if (path == null) throw new AssertionError("repository root not found");
        return Files.readString(path.resolve(relative));
    }
}
