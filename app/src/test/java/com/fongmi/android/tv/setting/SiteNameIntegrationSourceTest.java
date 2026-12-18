package com.fongmi.android.tv.setting;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SiteNameIntegrationSourceTest {

    @Test
    public void selectiveBackupIncludesSiteNames() throws Exception {
        String backup = read("app/src/main/java/com/fongmi/android/tv/bean/Backup.java");
        assertTrue(backup.contains("\"site_names\""));
        assertTrue(backup.contains("if (\"site_names\".equals(key)) return options.isConfig() || options.isSettings();"));
    }

    @Test
    public void bothSiteAdaptersDisplayCustomNames() throws Exception {
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/adapter/phone/SiteAdapterPhone.java").contains("getDisplayName()"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/adapter/tv/SiteAdapterTv.java").contains("getDisplayName()"));
    }

    @Test
    public void bothSettingPagesExposeSiteNameManagement() throws Exception {
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/fragment/SettingEnhanceFragment.java").contains("SiteNameDialog"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/activity/SettingEnhanceActivity.java").contains("SiteNameDialog"));
    }

    @Test
    public void searchAndCollectionSurfacesDisplayCustomNames() throws Exception {
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/adapter/phone/CollectAdapterPhone.java").contains("getDisplayName()"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/adapter/tv/CollectAdapterTv.java").contains("getDisplayName()"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/fragment/SearchFragment.java").contains("site.getDisplayName()"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/ui/activity/SearchActivity.java").contains("site.getDisplayName()"));
    }

    @Test
    public void sourceManagementDialogsDisplayCustomNamesWithoutChangingRuleMatching() throws Exception {
        String tmdb = read("app/src/main/java/com/fongmi/android/tv/ui/dialog/TmdbSourceDialog.java");
        assertTrue(tmdb.contains("site.getDisplayName()"));
        // T9-2：按 key/name 命中站点的逐字副本已收进 SiteRuleMatcher。
        // 不变量仍然是「规则匹配只认 getName()，不认 getDisplayName()」——
        // 否则用户改显示名会连带改变规则命中结果。断言跟着实现搬到它的宿主。
        String matcher = read("app/src/main/java/com/fongmi/android/tv/ui/helper/SiteRuleMatcher.java");
        assertTrue(matcher.contains("site.getName()"));
        assertFalse(matcher.contains("site.getDisplayName()"));
        for (String dialog : new String[]{tmdb}) {
            assertTrue(dialog.contains("SiteRuleMatcher."));
        }
    }

    @Test
    public void historyAndKeepsResolveCurrentCustomNames() throws Exception {
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/bean/History.java").contains("getDisplayName()"));
        assertTrue(read("app/src/main/java/com/fongmi/android/tv/bean/Keep.java").contains("SiteNameStore.getDisplayName"));
    }
    private static String read(String file) throws Exception {
        Path root = Files.exists(Path.of("app")) ? Path.of("") : Path.of("..");
        return Files.readString(root.resolve(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
