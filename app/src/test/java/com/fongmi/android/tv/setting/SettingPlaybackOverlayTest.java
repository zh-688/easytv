package com.fongmi.android.tv.setting;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class SettingPlaybackOverlayTest {

    @Test
    public void playbackOverlayDefaultsOnAndPersistsChanges() throws Exception {
        Path root = moduleRoot();
        String settingSource = read(root.resolve(Path.of("src", "main", "java", "com", "fongmi", "android", "tv", "setting", "Setting.java")));

        assertTrue(settingSource.contains("Prefers.getBoolean(\"playback_overlay_enabled\", true)"));
        assertTrue(settingSource.contains("Prefers.put(\"playback_overlay_enabled\", enabled)"));
    }

    @Test
    public void mobileSettingsAndPlayersSharePlaybackOverlayPreference() throws Exception {
        Path root = moduleRoot();
        String personalLayout = read(root.resolve(Path.of("src",  "main", "res", "layout", "fragment_setting_personal.xml")));
        String personalSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "fragment", "SettingPersonalFragment.java")));
        String videoSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "VideoActivityPhone.java")));
        String liveSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "LiveActivityPhone.java")));

        assertTrue(personalLayout.contains("@+id/playbackOverlay"));
        assertTrue(personalLayout.contains("@string/setting_playback_overlay"));
        assertTrue(personalSource.contains("mBinding.playbackOverlay.setOnClickListener(this::setPlaybackOverlay)"));
        assertTrue(personalSource.contains("Setting.putPlaybackOverlayEnabled(!Setting.isPlaybackOverlayEnabled())"));
        assertPlayerAppliesOverlay(videoSource);
        assertPlayerAppliesOverlay(liveSource);

        for (String values : new String[]{"values", "values-zh-rCN", "values-zh-rTW"}) {
            String strings = read(root.resolve(Path.of("src", "main", "res", values, "strings.xml")));
            assertTrue(strings.contains("<string name=\"setting_playback_overlay\">"));
        }
    }

    @Test
    public void leanbackSettingsAndPlayersSharePlaybackOverlayPreference() throws Exception {
        Path root = moduleRoot();
        String personalLayout = read(root.resolve(Path.of("src",  "main", "res", "layout", "activity_setting_personal.xml")));
        String personalSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "SettingPersonalActivity.java")));
        String videoSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "VideoActivityTv.java")));
        String liveSource = read(root.resolve(Path.of("src",  "main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "LiveActivityTv.java")));

        assertTrue(personalLayout.contains("@+id/playbackOverlay"));
        assertTrue(personalLayout.contains("@string/setting_playback_overlay"));
        assertTrue(personalSource.contains("mBinding.playbackOverlay.setOnClickListener(this::setPlaybackOverlay)"));
        assertTrue(personalSource.contains("Setting.putPlaybackOverlayEnabled(!Setting.isPlaybackOverlayEnabled())"));
        assertLeanbackPlayerAppliesOverlay(videoSource);
        assertLeanbackPlayerAppliesOverlay(liveSource);

        // view_control_vod 已池化并按侧拆名为 _tv/_phone；另两个仍在 leanback 源集。
        String vodLayout = read(root.resolve(Path.of("src", "main", "res", "layout", "view_control_vod_tv.xml")));
        assertTrue(vodLayout.contains("android:background=\"@color/transparent\""));
        for (String name : new String[]{"view_control_live.xml"}) {
            String layout = read(root.resolve(Path.of("src", "main", "res", "layout", name)));
            assertTrue(layout.contains("android:background=\"@color/transparent\""));
        }
    }

    private static void assertLeanbackPlayerAppliesOverlay(String source) {
        assertTrue(source.contains("applyPlaybackOverlay();"));
        assertTrue(source.contains("mBinding.control.getRoot().setBackground(PlaybackMenuScrim.create(this))"));
        assertTrue(source.contains("mBinding.control.getRoot().setBackgroundResource(R.color.transparent)"));
    }

    private static void assertPlayerAppliesOverlay(String source) {
        assertTrue(source.contains("mBinding.control.getRoot().setBackgroundResource(R.color.transparent)"));
        assertTrue(source.contains("mBinding.control.bottom.setBackground(PlaybackMenuScrim.create(this))"));
        assertTrue(source.contains("mBinding.control.bottom.setBackgroundResource(R.color.transparent)"));
    }

    /** 读文件；路径不存在时交给 SourcePaths 补 Tv/Phone 后缀（见 sourcePath 的注释）。 */
    private static String read(Path path) throws Exception {
        if (!Files.exists(path)) path = SourcePaths.resolve(path.toString());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path sourcePath() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "java");
    }

    private static Path moduleRoot() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.exists(moduleRelative)) return Path.of(".");
        return Path.of("app");
    }
}
