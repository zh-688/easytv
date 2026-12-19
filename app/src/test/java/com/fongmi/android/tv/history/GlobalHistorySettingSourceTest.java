package com.fongmi.android.tv.history;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class GlobalHistorySettingSourceTest {

    @Test
    public void settingDefinesThreeStateGlobalHistoryModeDefaultingOff() throws Exception {
        String source = read("app/src/main/java/com/fongmi/android/tv/setting/Setting.java");

        assertTrue(source.contains("GLOBAL_HISTORY_OFF = 0"));
        assertTrue(source.contains("GLOBAL_HISTORY_AUTO = 1"));
        assertTrue(source.contains("GLOBAL_HISTORY_SEARCH = 2"));
        assertTrue(source.contains("getAll().get(\"global_history_mode\")"));
        assertTrue(source.contains("Prefers.put(\"global_history_mode\""));
    }

    @Test
    public void explicitGlobalHistoryOffIsPersistedDistinctly() throws Exception {
        String source = read("app/src/main/java/com/fongmi/android/tv/setting/Setting.java");

        assertTrue(source.contains("mode == GLOBAL_HISTORY_OFF ? -1 : mode"));
        assertTrue(source.contains("value instanceof Boolean legacy"));
        assertTrue(source.contains("value instanceof Number number"));
        assertTrue(source.contains("return clampGlobalHistoryMode(number.intValue())"));
    }

    @Test
    public void bothPersonalSettingScreensExposeGlobalHistoryMode() throws Exception {
        String mobile = read("app/src/main/java/com/fongmi/android/tv/ui/fragment/SettingPersonalFragment.java");
        String leanback = read("app/src/main/java/com/fongmi/android/tv/ui/activity/SettingPersonalActivity.java");
        String mobileLayout = read("app/src/main/res/layout/fragment_setting_personal.xml");
        String leanbackLayout = read("app/src/main/res/layout/activity_setting_personal.xml");

        assertTrue(mobile.contains("mBinding.globalHistory"));
        assertTrue(mobile.contains("event.getActionMasked() == MotionEvent.ACTION_DOWN"));
        assertFalse(mobile.contains("event.getActionMasked() == MotionEvent.ACTION_UP"));
        assertTrue(mobile.contains("MotionEvent.ACTION_CANCEL) globalHistoryTouchStarted = false"));
        assertTrue(mobile.contains("if (!globalHistoryTouchStarted) return"));
        assertTrue(mobile.contains("globalHistoryTouchStarted = false"));
        assertTrue(mobile.contains("select_global_history_mode"));
        assertTrue(leanback.contains("mBinding.globalHistory"));
        assertTrue(leanback.contains("select_global_history_mode"));
        assertTrue(mobileLayout.contains("@+id/globalHistory"));
        assertTrue(leanbackLayout.contains("@+id/globalHistory"));
    }

    @Test
    public void backupIncludesGlobalHistoryAndDeadTmdbKey() throws Exception {
        String source = read("app/src/main/java/com/fongmi/android/tv/bean/Backup.java");

        assertTrue(source.contains("\"global_history_mode\""));
        assertTrue(source.contains("\"history_aggregation_by_tmdb\""));
    }


    private static String read(String relative) throws Exception {
        Path path = Path.of(relative);
        if (!Files.exists(path) && relative.startsWith("app/")) path = Path.of(relative.substring(4));
        if (!Files.exists(path)) path = SourcePaths.resolve(relative);
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
