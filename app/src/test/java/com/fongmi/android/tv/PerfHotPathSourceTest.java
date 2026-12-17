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
