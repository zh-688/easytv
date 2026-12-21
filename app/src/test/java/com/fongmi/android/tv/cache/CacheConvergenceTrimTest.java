package com.fongmi.android.tv.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Locks the total-limit trim contract: convergence removes the excess oldest-first from the
 * directly deletable modules and stops, instead of clearing every module the plan names.
 * Owner-managed trees (EXO, Glide) and plugin scripts are never direct candidates.
 */
public class CacheConvergenceTrimTest {

    private static final long T0 = 1_700_000_000_000L;

    @Test
    public void trimDeletesOldestOnlyUntilExcessIsCovered() throws Exception {
        Path root = tempDir("trim-oldest");
        try {
            File oldest = write(root, "oldest.bin", 100, T0);
            File middle = write(root, "middle.bin", 100, T0 + 1_000);
            File newest = write(root, "newest.bin", 100, T0 + 2_000);

            CacheCleanupManager.TrimOutcome outcome = CacheCleanupManager.deleteOldestUntil(
                    List.of(newest, oldest, middle), 150, new ArrayList<>(), () -> false);

            assertEquals(200, outcome.freedBytes());
            assertEquals(2, outcome.deletedFiles());
            assertFalse(oldest.exists());
            assertFalse(middle.exists());
            assertTrue("newest file survives a small excess", newest.exists());
        } finally {
            delete(root.toFile());
        }
    }

    @Test
    public void trimStopsAtExcessAndHonoursCancellation() throws Exception {
        Path root = tempDir("trim-cancel");
        try {
            File first = write(root, "first.bin", 100, T0);
            File second = write(root, "second.bin", 100, T0 + 1_000);

            CacheCleanupManager.TrimOutcome cancelled = CacheCleanupManager.deleteOldestUntil(
                    List.of(first, second), 100, new ArrayList<>(), () -> true);
            assertEquals(0, cancelled.freedBytes());
            assertTrue(first.exists());

            CacheCleanupManager.TrimOutcome outcome = CacheCleanupManager.deleteOldestUntil(
                    List.of(first, second), 100, new ArrayList<>(), () -> false);
            assertEquals(100, outcome.freedBytes());
            assertFalse(first.exists());
            assertTrue(second.exists());
        } finally {
            delete(root.toFile());
        }
    }

    @Test
    public void candidatesExcludeOwnerTreesPluginScriptsLinksAndProtectedNames() throws Exception {
        Path cache = tempDir("trim-candidates");
        Path outside = tempDir("trim-outside");
        try {
            write(cache.resolve("mpv-demuxer-cache"), "segment.bin", 10, T0);
            write(cache.resolve("mpv-demuxer-cache"), "mpv-playback-recovery.state", 10, T0);
            write(cache.resolve("exo"), "span.bin", 10, T0);
            write(cache.resolve("image_manager_disk_cache"), "image.bin", 10, T0);
            write(cache.resolve("py"), "script.py", 10, T0);
            write(cache, "leftover.zip", 10, T0);
            File victim = write(outside, "victim.bin", 10, T0);
            boolean linked = true;
            try {
                Files.createSymbolicLink(cache.resolve("mpv-demuxer-cache/link.bin"), victim.toPath());
            } catch (UnsupportedOperationException | FileSystemException error) {
                linked = false;
            }

            List<File> candidates = CacheCleanupManager.convergenceCandidates(cache.toFile(),
                    List.of(CacheModuleId.values()), false, false);
            List<String> names = candidates.stream().map(File::getName).toList();

            assertTrue(names.contains("segment.bin"));
            assertTrue(names.contains("leftover.zip"));
            assertFalse("owner-managed EXO tree is not a direct candidate", names.contains("span.bin"));
            assertFalse("owner-managed Glide tree is not a direct candidate", names.contains("image.bin"));
            assertFalse("plugin scripts never participate", names.contains("script.py"));
            assertFalse("protected recovery state survives", names.contains("mpv-playback-recovery.state"));
            if (linked) assertFalse("symbolic links are skipped", names.contains("link.bin"));
            assertTrue(victim.exists());
        } finally {
            delete(cache.toFile());
            delete(outside.toFile());
        }
    }

    @Test
    public void candidatesRespectPlaybackGateAndInUseTransfer() throws Exception {
        Path cache = tempDir("trim-gates");
        try {
            write(cache.resolve("mpv-demuxer-cache"), "segment.bin", 10, T0);
            write(cache, "update.apk", 10, T0);
            write(cache, "leftover.zip", 10, T0);
            List<CacheModuleId> ids = List.of(CacheModuleId.values());

            List<String> playing = CacheCleanupManager.convergenceCandidates(
                    cache.toFile(), ids, true, true).stream().map(File::getName).toList();
            assertFalse("playback cache is deferred while playing", playing.contains("segment.bin"));
            assertFalse("in-use update package is protected", playing.contains("update.apk"));
            assertTrue(playing.contains("leftover.zip"));

            List<String> idle = CacheCleanupManager.convergenceCandidates(
                    cache.toFile(), ids, false, false).stream().map(File::getName).toList();
            assertTrue(idle.contains("segment.bin"));
            assertTrue("finished update package is an ordinary temp file", idle.contains("update.apk"));
        } finally {
            delete(cache.toFile());
        }
    }

    private static Path tempDir(String prefix) throws Exception {
        return Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")).toRealPath(), prefix);
    }

    private static File write(Path dir, String name, int bytes, long modifiedMs) throws Exception {
        Files.createDirectories(dir);
        Path file = dir.resolve(name);
        Files.writeString(file, "x".repeat(bytes), StandardCharsets.UTF_8);
        assertTrue(file.toFile().setLastModified(modifiedMs));
        return file.toFile();
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
