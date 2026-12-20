package com.fongmi.android.tv.setting;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class CustomCspSettingTest {

    @Test
    public void blankSearchMatchesEveryItem() {
        assertTrue(CustomCspSetting.matchesSearch(null, "星河影视", "source-key", "https://example.com/api"));
        assertTrue(CustomCspSetting.matchesSearch("  ", "星河影视", "source-key", "https://example.com/api"));
    }

    @Test
    public void searchMatchesNameKeyAndUrlsIgnoringCase() {
        String[] fields = {"影视仓", "movie-source", "https://Example.com/api", "https://example.com/home"};

        assertTrue(CustomCspSetting.matchesSearch("影视", fields));
        assertTrue(CustomCspSetting.matchesSearch("MOVIE-SOURCE", fields));
        assertTrue(CustomCspSetting.matchesSearch("example.com/api", fields));
        assertTrue(CustomCspSetting.matchesSearch("EXAMPLE.COM/HOME", fields));
        assertFalse(CustomCspSetting.matchesSearch("not-found", fields));
    }

    @Test
    public void searchMatchesLiveUrlAndOtherField() {
        assertTrue(CustomCspSetting.matchesSearch("live.m3u8", "新闻直播", "https://tv.example.com/live.m3u8"));
        assertTrue(CustomCspSetting.matchesSearch("HEADERS", "headers", "token"));
    }

    @Test
    public void safeIdRejectsTraversalAndRegistryNames() {
        assertTrue(CustomCspSetting.isSafeId("local_123_abc"));
        assertTrue(CustomCspSetting.isSafeId("我的站点"));
        assertFalse(CustomCspSetting.isSafeId(null));
        assertFalse(CustomCspSetting.isSafeId(""));
        assertFalse(CustomCspSetting.isSafeId("."));
        assertFalse(CustomCspSetting.isSafeId(".."));
        assertFalse(CustomCspSetting.isSafeId("../outside"));
        assertFalse(CustomCspSetting.isSafeId("a/b"));
        assertFalse(CustomCspSetting.isSafeId("a\\b"));
        assertFalse(CustomCspSetting.isSafeId("registry.json"));
        assertFalse(CustomCspSetting.isSafeId("registry.json.bak"));
    }

    @Test
    public void safeCopyNameOnlyReplacesUrlBreakingChars() {
        assertEquals("missav.py", CustomCspSetting.safeCopyName("missav.py"));
        assertEquals("我的 源.py", CustomCspSetting.safeCopyName("我的 源.py"));
        assertEquals("a_b_c_d.py", CustomCspSetting.safeCopyName("a#b?c%d.py"));
        assertEquals("_.ziying-tmp-x.py", CustomCspSetting.safeCopyName(".ziying-tmp-x.py"));
        assertEquals("", CustomCspSetting.safeCopyName(".."));
        assertEquals("", CustomCspSetting.safeCopyName(null));
    }

    @Test
    public void referencesDirFindsApiPointingAtCopyDir() {
        CustomCspSetting.Item item = new com.google.gson.Gson().fromJson(
                "{\"id\":\"other_id\",\"api\":\"file://Ziying/CustomCsp/abc123/source.py\"}",
                CustomCspSetting.Item.class);
        CustomCspSetting.Registry registry = new CustomCspSetting.Registry();
        registry.setItems(List.of(item));
        assertTrue(CustomCspSetting.referencesDir(registry, "abc123"));
        assertFalse(CustomCspSetting.referencesDir(registry, "abc12"));
        assertFalse(CustomCspSetting.referencesDir(registry, "other_id"));
        assertFalse(CustomCspSetting.referencesDir(null, "abc123"));
    }

    @Test
    public void referencesDirNormalizesDotAndBackslashPaths() {
        CustomCspSetting.Item item = new com.google.gson.Gson().fromJson(
                "{\"id\":\"other_id\",\"api\":\"file://Ziying/CustomCsp/./abc123/source.py\",\"ext\":\"Ziying\\\\CustomCsp\\\\other\\\\..\\\\abc123\\\\ext.json\"}",
                CustomCspSetting.Item.class);
        CustomCspSetting.Registry registry = new CustomCspSetting.Registry();
        registry.setItems(List.of(item));
        assertTrue(CustomCspSetting.referencesDir(registry, "abc123"));
        assertFalse(CustomCspSetting.referencesDir(registry, "other"));
        assertFalse(CustomCspSetting.referencesDir(registry, "x/../abc123"));
    }

    @Test
    public void localCopyFileNameOnlyAcceptsLocalCopyApi() {
        assertEquals("foo.py", CustomCspSetting.localCopyFileName("file://Ziying/CustomCsp/abc123/foo.py", "abc123"));
        assertEquals("foo.PY", CustomCspSetting.localCopyFileName("/storage/emulated/0/Ziying/CustomCsp/abc123/foo.PY", "abc123"));
        assertEquals("foo.js", CustomCspSetting.localCopyFileName("http://127.0.0.1:9978/file/Ziying/CustomCsp/abc123/foo.js", "abc123"));
        // 平铺副本：py 直接在 CustomCsp 根下，任何 id 都认。
        assertEquals("foo.py", CustomCspSetting.localCopyFileName("file://Ziying/CustomCsp/foo.py", "abc123"));
        assertEquals("foo.py", CustomCspSetting.localCopyFileName("http://127.0.0.1:9978/file/Ziying/CustomCsp/foo.py", "abc123"));
        assertNull(CustomCspSetting.localCopyFileName("file://Ziying/CustomCsp/registry.json", "abc123"));
        // 远程地址尾巴同名不是本地副本，批量注入不能拿它当更新目标。
        assertNull(CustomCspSetting.localCopyFileName("https://example.com/foo.py", "abc123"));
        assertNull(CustomCspSetting.localCopyFileName("https://example.com/Ziying/CustomCsp/abc123/foo.py", "abc123"));
        assertNull(CustomCspSetting.localCopyFileName("csp_Foo", "abc123"));
        // 指向别人副本目录的也不算自己的。
        assertNull(CustomCspSetting.localCopyFileName("file://Ziying/CustomCsp/other_id/foo.py", "abc123"));
        assertNull(CustomCspSetting.localCopyFileName(null, "abc123"));
    }
}
