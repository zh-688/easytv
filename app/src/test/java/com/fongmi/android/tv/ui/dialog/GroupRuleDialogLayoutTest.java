package com.fongmi.android.tv.ui.dialog;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertTrue;
import com.fongmi.android.tv.testutil.SourcePaths;

public class GroupRuleDialogLayoutTest {

    @Test
    public void groupRuleDialogMatchesTvChromeAndFocus() throws Exception {
        String source = read(findMainJavaPath().resolve(Path.of("com", "fongmi", "android", "tv", "ui", "dialog", "GroupRuleDialog.java")));
        String layout = read(findMainResPath().resolve(Path.of("layout", "dialog_group_rule_edit.xml")));

        assertTrue("Group rule editor should use the light panel background",
                layout.contains("android:background=\"?attr/colorSurfaceContainerLow\""));
        assertTrue("Group rule editor should group fields into light dialog cards",
                layout.contains("com.google.android.material.card.MaterialCardView")
                        && layout.contains("app:cardCornerRadius=\"18dp\"")
                        && layout.contains("app:strokeColor=\"?attr/colorOutlineVariant\""));
        assertTrue("Group rule editor inputs should use stable TV heights",
                layout.contains("android:layout_height=\"44dp\""));

        assertTrue("Group rule dialog should use LightDialog theme",
                source.contains("Theme_WebHTV_Dialog") && source.contains("LightDialog.apply"));
        assertTrue("Group rule editor should wire an explicit DPAD focus chain after AlertDialog buttons exist",
                source.contains("wireTextDpadFocus(nameInput, null, regexInput, null, null)")
                        && source.contains("wireTextDpadFocus(regexInput, nameInput, positive, null, null)"));
        assertTrue("Group rule editor should keep text editing usable by only leaving horizontal inputs at cursor edges",
                source.contains("private static void wireTextDpadFocus(EditText view, View up, View down, View left, View right)")
                        && source.contains("isCursorAtStart(view)")
                        && source.contains("isCursorAtEnd(view)"));
        assertTrue("Stored rule mutations should use the interface snapshot captured when the dialog opened",
                source.contains("AiGroupRuleStore.update(configKey, rule)")
                        && source.contains("showEditor(rule, configKey)")
                        && source.contains("AiGroupRuleStore.delete(configKey, existing.getId())"));
        assertTrue("Stored rule mutations must not resolve the interface key only when the user clicks",
                !source.contains("AiGroupRuleStore.update(currentConfigKey(), rule)")
                        && !source.contains("AiGroupRuleStore.delete(currentConfigKey(), existing.getId())"));
    }

    /** 读文件；路径不存在时交给 SourcePaths 补 Tv/Phone 后缀（见 sourcePath 的注释）。 */
    private static String read(Path path) throws Exception {
        if (!Files.exists(path)) path = SourcePaths.resolve(path.toString());
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path findMainJavaPath() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "java");
    }

    private static Path findMainResPath() {
        Path moduleRelative = Path.of("src", "main", "res");
        if (Files.exists(moduleRelative)) return moduleRelative;
        return Path.of("src", "main", "res");
    }
}
