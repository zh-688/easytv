package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VideoAspectUiSourceTest {

    @Test
    public void scaleArraysKeepStableModeIds() throws Exception {
        assertScaleArray(mainRes("values", "strings.xml"));
        assertScaleArray(mainRes("values-zh-rCN", "strings.xml"));
        assertScaleArray(mainRes("values-zh-rTW", "strings.xml"));
    }

    @Test
    public void playerControlLayoutsUseOneAspectPickerEntry() throws Exception {
        assertSingleAspectEntry(source("mobile", "res", "layout", "dialog_control.xml"));
        assertSingleAspectEntry(source("leanback", "res", "layout", "dialog_control.xml"));
        assertSingleAspectEntry(source("mobile", "res", "layout", "dialog_live_control.xml"));
    }

    @Test
    public void playbackEntryPointsUseSharedSingleChoicePicker() throws Exception {
        String playback = read(source("main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "PlaybackActivity.java"));
        assertTrue(playback.contains("VideoAspectModeDialog.show("));
        assertFalse(playback.contains("selectResizeMode("));

        assertPickerEntry(source("mobile", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "ControlDialog.java"));
        assertPickerEntry(source("leanback", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "ControlDialog.java"));
        assertDisplayedModeLookup(source("mobile", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "ControlDialog.java"));
        assertDisplayedModeLookup(source("leanback", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "ControlDialog.java"));
        assertPickerEntry(source("mobile", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "LiveControlDialog.java"));
    }

    @Test
    public void playerSettingsUseSharedSingleChoicePicker() throws Exception {
        String mobile = read(source("mobile", "java", "com", "fongmi", "android", "tv", "ui", "fragment", "SettingPlayerFragment.java"));
        String leanback = read(source("leanback", "java", "com", "fongmi", "android", "tv", "ui", "activity", "SettingPlayerActivity.java"));
        assertTrue(mobile.contains("VideoAspectModeDialog.show("));
        assertTrue(leanback.contains("VideoAspectModeDialog.show("));
    }

    @Test
    public void customRatioDialogDefinesTvFocusNavigation() throws Exception {
        String dialog = read(source("main", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "VideoAspectRatioDialog.java"));
        assertTrue(dialog.contains("setNextFocusRightId"));
        assertTrue(dialog.contains("setNextFocusDownId"));
        assertTrue(dialog.contains("KeyEvent.KEYCODE_DPAD_DOWN"));
        assertTrue(dialog.contains("KeyEvent.KEYCODE_DPAD_UP"));
        assertTrue(dialog.contains("if (leanback) view.setFocusableInTouchMode(true)"));
        assertFalse(dialog.contains("setFocusableInTouchMode(leanback)"));
    }

    @Test
    public void choiceDialogPrefitsHeightBeforeShowAndKeepsSequentialDpadFocus() throws Exception {
        String dialog = read(source("main", "java", "com", "fongmi", "android", "tv", "ui", "dialog", "ChoiceDialog.java"));
        // Height is fixed before show(): the old flow capped the list at 300dp initially
        // then grew it to 360dp in a post-layout callback, so the window visibly bounced.
        assertTrue("choice list height must be prefitted before the content view is set",
                dialog.indexOf("prefitListHeight(root, width);") >= 0
                        && dialog.indexOf("prefitListHeight(root, width);") < dialog.indexOf("dialog.setContentView(root);"));
        assertFalse("choice list height must not resize after show", dialog.contains("adaptListHeight(window)"));
        assertFalse("choice list initial height must not use the old 300dp cap", dialog.contains("actionCount() > 0 ? 300 : 360"));
        assertTrue("choice list height must derive fixed chrome from pre-measured root and list heights",
                dialog.contains("calculateDialogChromeHeight(root.getMeasuredHeight(), desired)"));
        assertTrue("choice list height must clamp to the bar-safe area", dialog.contains("DialogSafeArea.height(requireContext())"));
        assertTrue("choice list must hide the default black scrollbar", dialog.contains("scroll.setVerticalScrollBarEnabled(false)"));
        assertTrue("TV choice list must move focus to the next real item", dialog.contains("focusAdjacentItem(position, 1)"));
        assertTrue("TV choice list must move focus to the previous real item", dialog.contains("focusAdjacentItem(position, -1)"));
        assertTrue("the last item must still allow focus to enter the action buttons", dialog.contains("focusFirstAction(root)"));
    }

    @Test
    public void choiceDialogHeightKeepsSafeMarginWithoutTrustingClippedWindowHeight() {
        assertEquals(351, ChoiceDialog.calculateDialogChromeHeight(1075, 724));
        assertEquals(0, ChoiceDialog.calculateDialogChromeHeight(300, 400));
        assertEquals(640, ChoiceDialog.calculateAdaptiveListHeight(1000, 56, 1000, 320, 40));
        assertEquals(24, ChoiceDialog.calculateAdaptiveListHeight(1000, 56, 100, 36, 40));
        assertEquals(240, ChoiceDialog.calculateAdaptiveListHeight(240, 56, 1000, 320, 40));
        assertEquals(697, ChoiceDialog.calculateAdaptiveListHeight(724, 56, 1080, 351, 32));
        assertEquals(16, ChoiceDialog.calculateAdaptiveListHeight(56, 56, 376, 320, 40));
        assertEquals(68, ChoiceDialog.calculateAdaptiveListHeight(108, 56, 428, 320, 40));
    }

    @Test
    public void playbackAndMpvApplyNativeAspectPolicy() throws Exception {
        String playback = read(source("main", "java", "com", "fongmi", "android", "tv", "ui", "activity", "PlaybackActivity.java"));
        assertTrue(playback.contains("VideoAspectMode.resolve("));
        assertTrue(playback.contains("player().setVideoAspect("));

        String mpv = read(source("main", "java", "androidx", "media3", "mpvplayer", "MpvPlayer.java"));
        assertTrue(mpv.contains("\"keepaspect\""));
        assertTrue(mpv.contains("\"video-aspect-override\""));
    }

    @Test
    public void backupIncludesCustomAspectPreferences() throws Exception {
        String backup = read(source("main", "java", "com", "fongmi", "android", "tv", "bean", "Backup.java"));
        assertTrue(backup.contains("\"custom_aspect_width\""));
        assertTrue(backup.contains("\"custom_aspect_height\""));
    }

    private static void assertScaleArray(Path path) throws Exception {
        String xml = read(path);
        int start = xml.indexOf("<string-array name=\"select_scale\">");
        int end = xml.indexOf("</string-array>", start);
        assertTrue("select_scale missing in " + path, start >= 0 && end > start);
        String array = xml.substring(start, end);
        assertEquals("select_scale must contain eight stable mode labels in " + path, 8, count(array, "<item>"));
        assertTrue(array.contains("21:9"));
    }

    private static void assertSingleAspectEntry(Path path) throws Exception {
        String xml = read(path);
        assertTrue(path + " missing scale picker", xml.contains("@+id/scale"));
        assertFalse(path + " still exposes mode buttons", xml.contains("@+id/scale_0"));
        assertFalse(path + " still exposes mode buttons", xml.contains("@+id/scale_7"));
    }

    private static void assertPickerEntry(Path path) throws Exception {
        String source = read(path);
        assertTrue(path + " must open VideoAspectModeDialog", source.contains("VideoAspectModeDialog.show("));
        assertFalse(path + " must not manage eight scale buttons", source.contains("binding.scale7"));
    }

    private static void assertDisplayedModeLookup(Path path) throws Exception {
        String source = read(path);
        assertTrue(path + " must preserve temporary or preview scale modes", source.contains("TextUtils.equals(scale[mode], current)"));
    }

    private static int count(String source, String token) {
        int count = 0;
        for (int index = 0; (index = source.indexOf(token, index)) >= 0; index += token.length()) count++;
        return count;
    }

    private static Path mainRes(String folder, String file) {
        return source("main", "res", folder, file);
    }

    /** 段式定位：main 直接落 src/main，mobile/leanback 走 resolveForSide。 */
    private static Path source(String... parts) {
        String first = parts[0];
        String rest = String.join("/", java.util.Arrays.copyOfRange(parts, 1, parts.length));
        if ("main".equals(first)) {
            return com.fongmi.android.tv.testutil.SourcePaths.resolve("src/main/" + rest);
        }
        // rest 已含 java/ 或 res/ 段。
        return com.fongmi.android.tv.testutil.SourcePaths.resolveForSide("src/main/" + rest, first);
    }

    private static String read(Path path) throws Exception {
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
