package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertTrue;

public class DialogRoundedCornerSourceTest {

    @Test
    public void outerDialogsUseTheUnifiedTwentyFourDpRadius() throws Exception {
        String[] drawables = {
                "src/main/res/drawable/shape_shell_proxy_dialog.xml",
                "src/main/res/drawable/shape_one_key_sync_dialog.xml",
                "src/main/res/drawable/shape_config_history_dialog.xml",
                "src/main/res/drawable/shape_site_dialog.xml",
                "src/main/res/drawable/shape_exit_confirm_dialog.xml"
        };

        for (String drawable : drawables) {
            Path path = Path.of(drawable);
            String source = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            assertTrue(drawable + " should use the unified 24dp corner radius",
                    source.contains("<corners android:radius=\"24dp\" />"));
            assertTrue(drawable + " should use the unified dialog outline",
                    source.contains("@color/dialog_dark_outline"));
        }
    }

    @Test
    public void playerPanelsUseTheUnifiedTwentyEightDpRadius() throws Exception {
        // 播放器内面板与 shape_dialog_glass_panel 统一为 28dp（底部抽屉仅顶部两角）。
        String[] drawables = {
                "src/main/res/drawable/shape_display_dialog_panel.xml",
                "src/main/res/drawable/shape_episode_dialog_panel.xml",
                "src/main/res/drawable/shape_dialog_glass_toolbar.xml",
                "src/main/res/drawable/shape_audio_playlist_panel.xml",
                "src/main/res/drawable/shape_disc_menu_panel.xml",
                "src/main/res/drawable/shape_quick_search_dialog.xml",
                "src/main/res/drawable/shape_danmaku_sheet_panel.xml"
        };
        for (String drawable : drawables) {
            String source = Files.readString(Path.of(drawable), StandardCharsets.UTF_8);
            assertTrue(drawable + " should use the unified 28dp corner radius",
                    source.contains("<corners android:radius=\"28dp\" />"));
            assertTrue(drawable + " should use the unified player panel fill",
                    source.contains("#F22E2742"));
        }
    }

    @Test
    public void materialDialogShapeUsesTheUnifiedTwentyTwoDpRadius() throws Exception {
        String styles = Files.readString(Path.of("src/main/res/values/styles.xml"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        assertTrue("Material dialog shape should use the unified 24dp corner radius",
                styles.contains("<style name=\"ShapeAppearance.WebHTV.Dialog\" parent=\"\">\n        <item name=\"cornerFamily\">rounded</item>\n        <item name=\"cornerSize\">24dp</item>\n    </style>"));

        String baseDialog = Files.readString(Path.of("src/main/java/com/fongmi/android/tv/ui/dialog/BaseAlertDialog.java"), StandardCharsets.UTF_8);
        assertTrue("BaseAlertDialog must apply a theme overlay, not leak widget tint into the floating toolbar",
                baseDialog.contains("new WebHtvAlertDialogBuilder(requireActivity(), R.style.ThemeOverlay_WebHTV_Dialog)"));
        assertTrue("BaseAlertDialog must swap the Material window background for the unified shell (Material ignores the style stroke and its fill is recoloured deeper)",
                baseDialog.contains("LightDialog.applyShell(dialog)"));

        String themes = Files.readString(Path.of("src/main/res/values/webhtv_styles.xml"), StandardCharsets.UTF_8);
        int overlayStart = themes.indexOf("<style name=\"ThemeOverlay.WebHTV.Dialog\"");
        String overlay = themes.substring(overlayStart, themes.indexOf("</style>", overlayStart));
        assertTrue("The overlay must keep the rounded panel style scoped to alertDialogStyle",
                overlay.contains("<item name=\"alertDialogStyle\">@style/MaterialAlertDialog.WebHTV.Rounded</item>"));

        String mobileStyles = Files.readString(Path.of("src/main/res/values/styles.xml"), StandardCharsets.UTF_8);
        String leanbackStyles = Files.readString(Path.of("src/main/res/values/styles.xml"), StandardCharsets.UTF_8);
        assertTrue("Mobile theme should apply the unified rounded dialog overlay",
                mobileStyles.contains("<item name=\"materialAlertDialogTheme\">@style/ThemeOverlay.WebHTV.Dialog</item>"));
        assertTrue("Leanback theme should apply the unified rounded dialog overlay",
                leanbackStyles.contains("<item name=\"materialAlertDialogTheme\">@style/ThemeOverlay.WebHTV.Dialog</item>"));
    }
}
