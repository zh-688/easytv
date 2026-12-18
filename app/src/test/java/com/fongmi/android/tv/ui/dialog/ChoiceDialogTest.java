package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChoiceDialogTest {

    @Test
    public void keepsFocusedItemInsideViewportWhenMovingDown() {
        assertEquals(84, ChoiceDialog.calculateItemScrollY(0, 240, 540, 270, 324));
        assertEquals(262, ChoiceDialog.calculateItemScrollY(84, 240, 540, 448, 502));
    }

    @Test
    public void scrollsBackWhenMovingUpAndClampsToContent() {
        assertEquals(120, ChoiceDialog.calculateItemScrollY(180, 240, 540, 120, 174));
        assertEquals(0, ChoiceDialog.calculateItemScrollY(20, 240, 200, 0, 54));
        assertEquals(300, ChoiceDialog.calculateItemScrollY(999, 240, 540, 300, 354));
    }

    @Test
    public void doesNotScrollAlreadyVisibleItems() {
        assertEquals(40, ChoiceDialog.calculateItemScrollY(40, 240, 540, 80, 134));
    }

    /** 紫映 UI 统一 B1/B2：质量弹窗走固定深色 player 面板，裸列表换药丸行。 */
    @Test
    public void qualityAndBareListsUseUnifiedPillRows() throws Exception {
        for (String activity : new String[]{"VideoActivityPhone", "VideoActivityTv"}) {
            String source = readMain("ui/activity/" + activity + ".java");
            assertTrue(activity + " quality uses fixed-dark player panel",
                    source.contains("ChoiceDialog.showSinglePlayer(this, R.string.detail_quality,"));
            assertFalse(activity + " bare single-choice rows must not return",
                    source.contains("setSingleChoiceItems"));
        }
        String tmdb = readMain("ui/activity/TmdbDetailActivity.java");
        assertTrue(tmdb.contains("ChoiceDialog.showSinglePlayer(this, R.string.detail_quality, labels,"));
        assertFalse(tmdb.contains("setSingleChoiceItems"));

        for (String dialog : new String[]{"AudioSourceDialog", "ComicSourceDialog", "NovelSourceDialog",
                "ShortDramaSourceDialog", "TmdbSourceDialog"}) {
            String source = readMain("ui/dialog/" + dialog + ".java");
            assertTrue(dialog + " site manage uses unified multi pill rows",
                    source.contains("ChoiceDialog.showMulti(activity,"));
            assertFalse(dialog + " bare multi-choice rows must not return",
                    source.contains("setMultiChoiceItems"));
        }
        String groupRule = readMain("ui/dialog/GroupRuleDialog.java");
        assertTrue(groupRule.contains("ChoiceDialog.showActions(activity.getSupportFragmentManager(),"));
        assertFalse(groupRule.contains(".setItems(labels"));

        String choice = readMain("ui/dialog/ChoiceDialog.java");
        assertTrue("focused row text is white on the accent fill in both modes",
                choice.contains("int text = focused ? Color.WHITE : LightDialog.text(requireContext());"));
        assertTrue("checked state is marked with a glyph, not fill alone",
                choice.contains("\"✓  \"") && choice.contains("\"○  \""));

        String inline = readMain("ui/adapter/InlineEpisodeAdapter.java");
        for (String retired : new String[]{"0xFF2196F3", "0xCC2AA46B", "0xFF1D8F5A", "0xFF0B5CAD"}) {
            assertFalse("inline episode blue/green retired: " + retired, inline.contains(retired));
        }
        String danmaku = readMain("ui/dialog/DanmakuSearchDialog.java");
        assertFalse(danmaku.contains("#FF1A73E8"));
        assertFalse(danmaku.contains("dp(context, 7)"));
        for (String slider : new String[]{"SliderNumberDialog", "SpeedSettingDialog"}) {
            String source = readMain("ui/dialog/" + slider + ".java");
            assertTrue(slider + " uses dialog accent", source.contains("LightDialog.dialogAccentColor(activity)"));
            assertFalse(slider + " blue retired", source.contains("#1A73E8") || source.contains("#3D5AFE"));
        }
    }

    private static String readMain(String relative) throws Exception {
        Path root = Files.exists(Path.of("app")) ? Path.of("app/src/main/java/com/fongmi/android/tv")
                : Path.of("src/main/java/com/fongmi/android/tv");
        return Files.readString(root.resolve(relative), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
