package com.fongmi.android.tv.setting;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PlaybackStatsSettingTest {

    @Test
    public void fontClampKeepsSliderRange() {
        assertEquals(PlaybackStatsSetting.FONT_MIN_SP, PlaybackStatsSetting.clampFontSp(1));
        assertEquals(PlaybackStatsSetting.FONT_MAX_SP, PlaybackStatsSetting.clampFontSp(99));
        assertEquals(12, PlaybackStatsSetting.clampFontSp(12));
    }

    @Test
    public void everyOverlayRowHasAToggle() throws Exception {
        String osd = read("src/main/java/com/fongmi/android/tv/ui/custom/PlayerOsdController.java");
        for (PlaybackStatsSetting.Group group : PlaybackStatsSetting.Group.values()) {
            assertTrue("覆盖层行未接开关: " + group,
                    osd.contains("statsShown(PlaybackStatsSetting.Group." + group.name() + ")"));
        }
        assertTrue("覆盖层字号必须读播放参数设置", osd.contains("PlaybackStatsSetting.resolveFontSp"));
    }

    @Test
    public void statsRowSitsBelowCaptionStyleOnBothSettingPages() throws Exception {
        for (String layout : new String[]{
                "src/main/res/layout/fragment_setting_player.xml",
                "src/main/res/layout/activity_setting_player.xml"}) {
            String xml = read(layout);
            int caption = xml.indexOf("@+id/caption\"");
            int stats = xml.indexOf("@+id/playbackStats\"");
            int osd = xml.indexOf("@+id/osd\"");
            assertTrue(layout + " 缺字幕样式行", caption >= 0);
            assertTrue(layout + " 播放参数行必须在字幕样式下面", stats > caption);
            assertTrue(layout + " 播放参数行必须在屏显设置上面", stats < osd);
        }
    }

    private static String read(String relative) throws Exception {
        Path path = Path.of(relative);
        if (!Files.exists(path)) path = Path.of("app").resolve(relative);
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
