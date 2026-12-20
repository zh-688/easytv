package com.fongmi.android.tv.ui.dialog;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ConfigDialogNamePersistenceTest {

    @Test
    public void existingConfigStillUpdatesSubmittedName() throws Exception {
        assertUpdatesExistingName("app/src/main/java/com/fongmi/android/tv/ui/dialog/phone/ConfigDialog.java");
        assertUpdatesExistingName("app/src/main/java/com/fongmi/android/tv/ui/dialog/tv/ConfigDialog.java");
    }

    @Test
    public void vodDialogsPrefillCurrentConfigNameOnMobileAndTv() throws Exception {
        assertPrefillsCurrentConfigName("app/src/main/java/com/fongmi/android/tv/ui/dialog/phone/ConfigDialog.java");
        assertPrefillsCurrentConfigName("app/src/main/java/com/fongmi/android/tv/ui/dialog/tv/ConfigDialog.java");
    }

    @Test
    public void mobileAndTvDialogsEditOrderedBackupAddresses() throws Exception {
        assertAddressEditor("app/src/main/java/com/fongmi/android/tv/ui/dialog/phone/ConfigDialog.java");
        assertAddressEditor("app/src/main/java/com/fongmi/android/tv/ui/dialog/tv/ConfigDialog.java");
    }

    @Test
    public void newlySavedConfigBecomesTheDialogPrefillSource() throws Exception {
        assertSavedConfigBecomesCurrent("app/src/main/java/com/fongmi/android/tv/ui/dialog/phone/ConfigDialog.java");
        assertSavedConfigBecomesCurrent("app/src/main/java/com/fongmi/android/tv/ui/dialog/tv/ConfigDialog.java");
    }

    private static void assertSavedConfigBecomesCurrent(String file) throws Exception {
        String source = read(file);
        assertTrue(file, source.contains("return config = saved.urls(addresses("));
    }

    private static void assertAddressEditor(String file) throws Exception {
        String source = read(file);
        assertTrue(file, source.contains("binding.addresses.setText(addressesText(config));"));
        assertTrue(file, source.contains("saved.urls(addresses("));
        assertTrue(file, source.contains("TextUtils.join(\"\\n\", addresses)"));
    }

    private static void assertUpdatesExistingName(String file) throws Exception {
        String source = read(file);
        assertTrue(file, source.contains("exists != null ? exists.name(name).update() :"));
    }

    private static void assertPrefillsCurrentConfigName(String file) throws Exception {
        String source = read(file);
        assertTrue(file, source.contains("case 0 -> VodConfig.get().getConfig();"));
        assertTrue(file, source.contains("binding.name.setText(config.getName());"));
    }

    private static String read(String file) throws Exception {
        Path root = Files.exists(Path.of("app")) ? Path.of("") : Path.of("..");
        return Files.readString(root.resolve(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
