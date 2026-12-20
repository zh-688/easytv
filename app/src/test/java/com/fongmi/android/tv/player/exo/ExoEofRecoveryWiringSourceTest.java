package com.fongmi.android.tv.player.exo;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertTrue;

/**
 * Pins the foreground HTTP EOF recovery wiring.
 *
 * <p>This is a source guard rather than a behavioral test because building the real data source
 * chain needs {@code App.get()}, which is unavailable in a plain JVM test. The contract is small and
 * structural, so reading it is both sufficient and stable.
 */
public class ExoEofRecoveryWiringSourceTest {

    @Test
    public void foregroundPathUsesEofRecovery() throws Exception {
        String factory = read("MediaSourceFactory.java");
        String cacheDataSource = methodBody(
                factory,
                "private CacheDataSource.Factory getCacheDataSource(\n            DataSource.Factory upstreamFactory, Map<String, String> headers)",
                "private OkHttpDataSource.Factory getHttpDataSourceFactory()");

        assertTrue("the cache-backed foreground path must recover truncated responses",
                cacheDataSource.contains("new HttpEofRecoveryDataSource.Factory(upstreamFactory)"));
    }

    private static String methodBody(String source, String signature, String nextSignature) {
        int start = source.indexOf(signature);
        assertTrue("missing signature: " + signature, start >= 0);
        int end = source.indexOf(nextSignature, start);
        assertTrue("missing following signature: " + nextSignature, end > start);
        return source.substring(start, end);
    }

    private static String read(String fileName) throws Exception {
        // Gradle may run from the repository root or the module directory; try both, and normalize
        // line endings so the guards below are not defeated by CRLF.
        Path root = Path.of("").toAbsolutePath();
        Path relative = Path.of("src", "main", "java", "com", "fongmi", "android", "tv",
                "player", "exo", fileName);
        Path source = root.resolve(relative);
        if (!Files.exists(source)) source = root.resolve(Path.of("src", "main", "java", "com",
                "fongmi", "android", "tv", "player", "exo", fileName));
        assertTrue("missing source file: " + source, Files.exists(source));
        return Files.readString(source, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
