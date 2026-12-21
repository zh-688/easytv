package com.fongmi.android.tv.cache;

import java.io.File;

/**
 * Shared filesystem checks for cache scans and cleanup candidates.
 */
final class CachePathSafety {

    private CachePathSafety() {
    }

    /**
     * Returns whether the final path component itself is a symbolic link.
     *
     * <p>Only the final component counts: some Android builds expose the data directory through
     * a symlinked ancestor such as {@code /data/user/0 -> /data/data}, and that alias must not
     * make every cache path look like a link (the inventory would report zero bytes and cleanup
     * would silently skip every file).</p>
     *
     * <p>The check is a single {@code lstat} of the path itself. It used to canonicalize both
     * the file and its parent and compare the composed name, which resolves every path
     * component on every entry of every scan and deletion walk; the cache trees this runs over
     * hold thousands of files, so the canonical resolution dominated the scan cost while
     * answering a question {@code lstat} answers directly.</p>
     *
     * <p>{@code java.nio.file} only exists from API 26 and the app still supports API 24, so a
     * missing NIO class falls back to {@code Os.lstat} (API 21+). A path that does not exist is
     * not a link; callers check existence separately. Any other failure to stat the path is
     * treated as a link, so an entry that can not be inspected is skipped rather than deleted.</p>
     */
    static boolean isSymbolicLink(File file) {
        if (file == null) return true;
        try {
            return java.nio.file.Files.isSymbolicLink(file.toPath());
        } catch (Throwable ignored) {
            // API 24/25 have no java.nio.file; fall through to lstat below.
        }
        try {
            return android.system.OsConstants.S_ISLNK(
                    android.system.Os.lstat(file.getAbsolutePath()).st_mode);
        } catch (android.system.ErrnoException error) {
            return error.errno != android.system.OsConstants.ENOENT;
        } catch (Throwable ignored) {
            return true;
        }
    }
}
