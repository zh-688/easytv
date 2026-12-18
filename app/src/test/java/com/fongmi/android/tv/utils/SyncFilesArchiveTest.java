package com.fongmi.android.tv.utils;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SyncFilesArchiveTest {

    @Test
    public void overlappingTargetsProduceOneValidArchiveWithoutRuntimeTrees() throws Exception {
        Path workspace = Files.createTempDirectory("sync-files-archive-");
        Path root = Files.createDirectories(workspace.resolve("root"));
        Path cache = Files.createDirectories(workspace.resolve("cache"));
        Path customCsp = Files.createDirectories(root.resolve("TV/CustomCsp"));
        Path log = Files.createDirectories(root.resolve("TV/log"));
        Files.writeString(root.resolve("TV/data.json"), "data", StandardCharsets.UTF_8);
        Files.writeString(customCsp.resolve("config.json"), "config", StandardCharsets.UTF_8);
        Files.writeString(log.resolve("ignored.log"), "ignored", StandardCharsets.UTF_8);
        SyncFiles.Archive archive = null;
        try {
            archive = SyncFiles.createArchive(root.toFile(), cache.toFile(), List.of("TV", "TV/CustomCsp", "TV/log"));

            assertTrue(archive != null && archive.getFile().isFile());
            assertEquals(2, archive.getCount());
            List<String> entries = entries(archive.getFile());
            assertEquals(1, Collections.frequency(entries, "TV/"));
            assertEquals(1, Collections.frequency(entries, "TV/CustomCsp/"));
            assertEquals(1, Collections.frequency(entries, "TV/CustomCsp/config.json"));
            assertEquals(1, Collections.frequency(entries, "TV/data.json"));
            assertFalse(entries.stream().anyMatch(name -> name.equals("TV/log/") || name.startsWith("TV/log/")));
        } finally {
            if (archive != null) archive.delete();
            deleteTree(workspace);
        }
    }

    @Test
    public void credentialFilesExcludedWhenRequested() throws Exception {
        Path workspace = Files.createTempDirectory("sync-files-credentials-");
        Path root = Files.createDirectories(workspace.resolve("root"));
        Path cache = Files.createDirectories(workspace.resolve("cache"));
        Path tv = Files.createDirectories(root.resolve("TV"));
        Files.writeString(tv.resolve("data.json"), "data", StandardCharsets.UTF_8);
        Files.writeString(tv.resolve("aliyun_token.json"), "tok", StandardCharsets.UTF_8);
        Files.writeString(tv.resolve("115cookie.txt"), "ck", StandardCharsets.UTF_8);
        Files.writeString(tv.resolve("author.json"), "plain", StandardCharsets.UTF_8);
        SyncFiles.Archive archive = null;
        try {
            archive = SyncFiles.createArchive(root.toFile(), cache.toFile(), List.of("TV"), true);

            List<String> entries = entries(archive.getFile());
            assertTrue(entries.contains("TV/data.json"));
            assertTrue(entries.contains("TV/author.json"));
            assertFalse(entries.contains("TV/aliyun_token.json"));
            assertFalse(entries.contains("TV/115cookie.txt"));
        } finally {
            if (archive != null) archive.delete();
            deleteTree(workspace);
        }
    }

    @Test
    public void credentialFileNameMatching() {
        assertTrue(SyncFiles.isCredentialFileName("TV/cookie.txt"));
        assertTrue(SyncFiles.isCredentialFileName("TV/quark_token"));
        assertTrue(SyncFiles.isCredentialFileName("TV/auth"));
        assertTrue(SyncFiles.isCredentialFileName("TV/session.json"));
        assertFalse(SyncFiles.isCredentialFileName("TV/author.json"));
        assertFalse(SyncFiles.isCredentialFileName("TV/config.json"));
    }

    private static List<String> entries(File archive) throws Exception {
        List<String> entries = new ArrayList<>();
        try (ZipInputStream input = new ZipInputStream(new FileInputStream(archive))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                entries.add(entry.getName());
                input.closeEntry();
            }
        }
        return entries;
    }

    private static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            Path[] items = paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new);
            for (Path item : items) Files.deleteIfExists(item);
        }
    }
}
