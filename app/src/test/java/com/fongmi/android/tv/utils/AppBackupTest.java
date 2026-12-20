package com.fongmi.android.tv.utils;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class AppBackupTest {

    @Test
    public void newBackupsUseShortPrefix() {
        String name = AppBackup.fileName();
        assertTrue(name.matches("bak-\\d{8}-\\d{6}\\.zip"));
    }

    @Test
    public void recognizesCurrentAndLegacyBackupNames() {
        assertTrue(AppBackup.isBackupZipName("bak-20260718-2226.zip"));
        assertTrue(AppBackup.isBackupZipName("webhtv-backup-20260718-2226.zip"));
        assertTrue(AppBackup.isBackupManifestName("bak-20260718-2226.json"));
        assertTrue(AppBackup.isBackupManifestName("webhtv-backup-20260718-2226.json"));
        assertFalse(AppBackup.isBackupZipName("backup-20260718-2226.zip"));
    }

    @Test
    public void sortsCurrentAndLegacyNamesByTimestamp() {
        assertEquals("20260718-2226", AppBackup.backupSortKey("bak-20260718-2226.zip"));
        assertEquals("20260718-2225", AppBackup.backupSortKey("webhtv-backup-20260718-2225.zip"));
    }

    @Test
    public void partialBackupsAreMarkedAndRecognized() {
        String name = AppBackup.fileName(true);

        assertTrue(name.matches("bak-\\d{8}-\\d{6}-partial\\.zip"));
        assertTrue(AppBackup.isBackupZipName(name));
        assertTrue(AppBackup.isPartialBackupName(name));
        assertFalse(AppBackup.isPartialBackupName("bak-20260718-2226.zip"));
    }

    @Test
    public void partialSortKeyUsesTimestampAndCompleteWinsTies() {
        String complete = "bak-20260718-2226.zip";
        String partial = "bak-20260718-2226-partial.zip";

        assertEquals("20260718-2226", AppBackup.backupSortKey(partial));
        assertTrue(AppBackup.compareBackupNames(complete, partial) > 0);
        assertTrue(AppBackup.compareBackupNames("bak-20260718-2227-partial.zip", complete) > 0);
    }

    @Test
    public void createdBackupExposesFileAndWarningState() {
        File file = new File("backup.zip");
        AppBackup.CreatedBackup complete = new AppBackup.CreatedBackup(file, new AppBackup.CreateResult(""));
        AppBackup.CreatedBackup partial = new AppBackup.CreatedBackup(file, new AppBackup.CreateResult("warning"));

        assertSame(file, complete.getFile());
        assertFalse(complete.hasWarning());
        assertTrue(partial.hasWarning());
    }

    @Test
    public void preRestoreBackupsAreMarkedAndRecognized() {
        String name = AppBackup.preRestoreFileName();

        assertTrue(name.matches("bak-\\d{8}-\\d{6}-pre-restore\\.zip"));
        assertTrue(AppBackup.isBackupZipName(name));
        assertTrue(AppBackup.isPreRestoreBackupName(name));
        assertFalse(AppBackup.isPartialBackupName(name));
        assertEquals("20260718-222600", AppBackup.backupSortKey("bak-20260718-222600-pre-restore.zip"));
    }

    /**
     * 源数据（self.local）与凭据同级：只有手动勾选才进备份，
     * 自动备份永远不含。源码守卫，防止以后改签名时把门控改丢。
     */
    @Test
    public void spiderLocalOnlyEntersBackupWhenManuallyChecked() throws Exception {
        String database = readSource("db/AppDatabase.java");
        assertTrue(database.contains(
                "AppBackup.create(temporary, progress, includeCredentials && !automatic, includeSpiderLocal && !automatic)"));
        assertTrue(database.contains(
                "backup(new com.fongmi.android.tv.impl.Callback(), null, true, false, false)"));
        String setting = readSource("ui/fragment/SettingFragment.java");
        assertTrue(setting.contains("R.string.backup_include_spider_local"));
        assertTrue(setting.contains("new boolean[]{false, false}"));
    }

    private static String readSource(String relative) throws Exception {
        for (String root : new String[]{
                "src/main/java/com/fongmi/android/tv/",
                "app/src/main/java/com/fongmi/android/tv/"}) {
            java.nio.file.Path path = java.nio.file.Path.of(root + relative);
            if (java.nio.file.Files.isRegularFile(path)) {
                return new String(java.nio.file.Files.readAllBytes(path),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        throw new IllegalStateException("cannot locate " + relative);
    }

    @Test
    public void uniqueFileNameDoesNotOverwriteSameSecondBackup() throws Exception {
        java.nio.file.Path directory = java.nio.file.Files.createTempDirectory("webhtv-backup-unique-");
        try {
            String first = AppBackup.uniqueFileName(directory.toFile(), false);
            java.nio.file.Files.writeString(directory.resolve(first), "first", java.nio.charset.StandardCharsets.UTF_8);
            String second = AppBackup.uniqueFileName(directory.toFile(), false);

            assertFalse(first.equals(second));
            assertTrue(AppBackup.isBackupZipName(second));
        } finally {
            java.io.File[] files = directory.toFile().listFiles();
            if (files != null) for (java.io.File file : files) java.nio.file.Files.deleteIfExists(file.toPath());
            java.nio.file.Files.deleteIfExists(directory);
        }
    }
}
