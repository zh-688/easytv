package androidx.media3.mpvplayer;

import androidx.annotation.Nullable;

import com.fongmi.android.tv.player.cache.DiskCacheCapacityPolicy;
import com.fongmi.android.tv.utils.FileUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Process-wide coordinator for the MPV HLS proxy cache.
 *
 * <p>The coordinator only guards local cache state. Network requests are deliberately kept
 * outside its lock. A reservation accounts for the bytes that have not yet reached the temp
 * file. Bytes already on disk are counted incrementally under the lock: the directory is
 * scanned once at construction, then writes ({@code recordWritten}) add and deletions
 * (prune/abort/commit/clear) subtract, so a per-segment reservation never enumerates the
 * directory. Only a failed prune may rescan, throttled, to heal drift from external
 * changes to the directory.</p>
 */
public final class MpvHlsCacheCoordinator {

    private static final long META_RESERVATION_BYTES = 256;
    private static final long DEFAULT_CIRCUIT_RETRY_DELAY_MS = 30_000;
    private static final long DEFAULT_ORPHAN_AGE_MS = 5 * 60_000;
    private static final long RESCAN_THROTTLE_MS = 30_000;
    private static final String CACHE_SUFFIX = ".bin";
    private static final String META_SUFFIX = ".meta";
    private static final String TEMP_SUFFIX = ".tmp";

    private static final Map<String, MpvHlsCacheCoordinator> SHARED = new ConcurrentHashMap<>();
    private static final AtomicLong NEXT_CLIENT_ID = new AtomicLong();
    private static final AtomicLong NEXT_TEMP_ID = new AtomicLong();

    private final File directory;
    private final StorageProbe storageProbe;
    private final Clock clock;
    private final long circuitRetryDelayMs;
    private final long orphanAgeMs;
    private final Object lock = new Object();
    private final Map<String, WriteReservation> writers = new HashMap<>();
    private final Map<String, Integer> readers = new HashMap<>();
    private final Map<Long, ClientLease> clients = new HashMap<>();
    private final Map<Long, Runnable> circuitListeners = new HashMap<>();

    private boolean circuitOpen;
    private long circuitOpenedAtMs;

    // Incremental on-disk accounting, all guarded by lock (construction scan runs before
    // the instance is published). physicalBytes covers every regular file in the
    // directory (.bin + .meta + .tmp + strays), matching the old full-directory scan.
    // cachedFiles maps each .bin name to the byte count included above for it, so
    // eviction checks and prune candidate lookup need no directory enumeration.
    private long physicalBytes;
    private boolean physicalBytesKnown;
    private final Map<String, Long> cachedFiles = new HashMap<>();
    private long lastRescanAtMs = Long.MIN_VALUE;

    public static MpvHlsCacheCoordinator shared(File directory) {
        String key = canonicalPath(directory);
        return SHARED.computeIfAbsent(key, ignored -> new MpvHlsCacheCoordinator(directory));
    }

    public MpvHlsCacheCoordinator(File directory) {
        this(directory, MpvHlsCacheCoordinator::probeStorage, System::currentTimeMillis,
                DEFAULT_CIRCUIT_RETRY_DELAY_MS, DEFAULT_ORPHAN_AGE_MS);
    }

    MpvHlsCacheCoordinator(File directory, StorageProbe storageProbe, Clock clock,
                           long circuitRetryDelayMs, long orphanAgeMs) {
        this.directory = directory;
        this.storageProbe = storageProbe;
        this.clock = clock;
        this.circuitRetryDelayMs = Math.max(0, circuitRetryDelayMs);
        this.orphanAgeMs = Math.max(0, orphanAgeMs);
        recoverOrphansAndCount();
    }

    public ClientLease registerClient(long configuredCapacityBytes, @Nullable Runnable onCircuitOpen) {
        long id = NEXT_CLIENT_ID.incrementAndGet();
        ClientLease lease = new ClientLease(id, Math.max(0, configuredCapacityBytes));
        synchronized (lock) {
            clients.put(id, lease);
            if (onCircuitOpen != null) circuitListeners.put(id, onCircuitOpen);
        }
        return lease;
    }

    public ReservationDecision tryReserve(String key, File file, long expectedBytes,
                                          long configuredCapacityBytes, WriterType type) {
        if (key == null || key.isEmpty() || file == null || expectedBytes <= 0) {
            return denied(DenyReason.INVALID_REQUEST);
        }
        synchronized (lock) {
            long configured = effectiveConfiguredCapacityLocked(configuredCapacityBytes);
            if (configured <= 0) return denied(DenyReason.CACHE_DISABLED);
            if (file.isFile() && file.length() > 0) {
                accountExternalFileLocked(file);
                return denied(DenyReason.ALREADY_CACHED);
            }
            if (file.isFile()) {
                // A zero-length final file is an incomplete artifact from an older writer.
                // It is never exposed as a readable cache object.
                deleteCountedCacheFileLocked(file);
                deleteMetaLocked(file);
            }
            if (writers.containsKey(key)) return denied(DenyReason.DUPLICATE_KEY);
            if (!ensureDirectoryLocked()) return denied(DenyReason.DIRECTORY_UNAVAILABLE);

            if (circuitOpen && !circuitCanRecoverLocked(configured, expectedBytes)) {
                return denied(DenyReason.CIRCUIT_OPEN);
            }

            for (int attempt = 0; attempt < 3; attempt++) {
                CapacitySnapshot snapshot = snapshotLocked(configured);
                if (snapshot.policy().state() == DiskCacheCapacityPolicy.State.UNAVAILABLE) {
                    return denied(DenyReason.STORAGE_UNAVAILABLE, snapshot);
                }
                if (snapshot.policy().state() == DiskCacheCapacityPolicy.State.DISABLED) {
                    return denied(DenyReason.CACHE_DISABLED, snapshot);
                }
                long reservationBytes = reservationBytes(expectedBytes);
                long writable = subtractNonNegative(snapshot.policy().newWriteBudgetBytes(), snapshot.reservedBytes());
                long need = Math.max(0, reservationBytes - writable);
                long reclaim = Math.max(snapshot.policy().reclaimBytes(), need);
                if (reclaim > 0) {
                    long deleted = pruneLocked(reclaim);
                    if (deleted > 0) continue;
                    return denied(snapshot.policy().reclaimBytes() > 0 ? DenyReason.RECLAIM_REQUIRED : DenyReason.NO_GROWTH, snapshot);
                }
                if (writable < reservationBytes) {
                    return denied(DenyReason.NO_GROWTH, snapshot);
                }
                File temp = tempFileLocked(file);
                WriteReservation reservation = new WriteReservation(this, key, file, temp,
                        expectedBytes, reservationBytes, type);
                writers.put(key, reservation);
                if (circuitOpen) {
                    circuitOpen = false;
                    circuitOpenedAtMs = 0;
                }
                return new ReservationDecision(reservation, DenyReason.NONE, snapshot);
            }
            return denied(DenyReason.NO_GROWTH);
        }
    }

    public boolean canStartPreload(long configuredCapacityBytes) {
        return preloadSnapshot(configuredCapacityBytes).allowed();
    }

    public PreloadCapacitySnapshot preloadSnapshot(long configuredCapacityBytes) {
        synchronized (lock) {
            long configured = effectiveConfiguredCapacityLocked(configuredCapacityBytes);
            CapacitySnapshot snapshot = snapshotLocked(configured);
            if (configured <= 0 || circuitOpen) {
                return new PreloadCapacitySnapshot(snapshot, false);
            }
            if (snapshot.policy().state() == DiskCacheCapacityPolicy.State.UNAVAILABLE
                    || snapshot.policy().state() == DiskCacheCapacityPolicy.State.DISABLED) {
                return new PreloadCapacitySnapshot(snapshot, false);
            }
            boolean allowed = snapshot.policy().newWriteBudgetBytes()
                    > snapshot.reservedBytes() || hasEvictableFileLocked();
            return new PreloadCapacitySnapshot(snapshot, allowed);
        }
    }

    public boolean isKeyBusyOrCached(String key, File file) {
        synchronized (lock) {
            return writers.containsKey(key) || (file != null && file.isFile() && file.length() > 0);
        }
    }

    @Nullable
    public ReadLease openRead(File file) throws IOException {
        if (file == null) return null;
        synchronized (lock) {
            if (!file.isFile() || file.length() <= 0) return null;
            String key = file.getName();
            FileInputStream input;
            try {
                input = new FileInputStream(file);
            } catch (IOException error) {
                return null;
            }
            accountExternalFileLocked(file);
            readers.put(key, readers.getOrDefault(key, 0) + 1);
            //noinspection ResultOfMethodCallIgnored
            file.setLastModified(clock.now());
            return new ReadLease(key, input);
        }
    }

    public void prune(long configuredCapacityBytes) {
        synchronized (lock) {
            long configured = effectiveConfiguredCapacityLocked(configuredCapacityBytes);
            if (configured <= 0) return;
            CapacitySnapshot snapshot = snapshotLocked(configured);
            if (snapshot.policy().state() == DiskCacheCapacityPolicy.State.UNAVAILABLE
                    || snapshot.policy().state() == DiskCacheCapacityPolicy.State.DISABLED) return;
            if (snapshot.policy().reclaimBytes() > 0) pruneLocked(snapshot.policy().reclaimBytes());
        }
    }

    public long cacheBytes() {
        synchronized (lock) {
            return physicalBytesLocked();
        }
    }

    public boolean clearIfIdle() {
        synchronized (lock) {
            if (!writers.isEmpty() || !readers.isEmpty() || !clients.isEmpty()) return false;
            File[] files = directory.listFiles();
            if (files == null) return !directory.exists();
            boolean success = true;
            for (File file : files) {
                if (!file.isFile()) continue;
                long length = Math.max(0, file.length());
                if (file.delete()) {
                    addPhysicalLocked(-length);
                    cachedFiles.remove(file.getName());
                } else {
                    success = false;
                }
            }
            if (success) {
                // Every regular file is gone; drop any residual drift with them.
                physicalBytes = 0;
                physicalBytesKnown = true;
                cachedFiles.clear();
                circuitOpen = false;
            }
            return success;
        }
    }

    public long effectiveCapacityBytes(long configuredCapacityBytes) {
        synchronized (lock) {
            long configured = effectiveConfiguredCapacityLocked(configuredCapacityBytes);
            return snapshotLocked(configured).policy().effectiveCapacityBytes();
        }
    }

    public boolean isCircuitOpen() {
        synchronized (lock) {
            return circuitOpen;
        }
    }

    public CapacitySnapshot snapshot(long configuredCapacityBytes) {
        synchronized (lock) {
            return snapshotLocked(effectiveConfiguredCapacityLocked(configuredCapacityBytes));
        }
    }

    private ReservationDecision denied(DenyReason reason) {
        synchronized (lock) {
            return denied(reason, snapshotLocked(effectiveConfiguredCapacityLocked(0)));
        }
    }

    private ReservationDecision denied(DenyReason reason, CapacitySnapshot snapshot) {
        return new ReservationDecision(null, reason, snapshot);
    }

    private CapacitySnapshot snapshotLocked(long configuredCapacityBytes) {
        StorageFacts storage = storageProbe.probe(directory);
        long physical = physicalBytesLocked();
        long reserved = reservedBytesLocked();
        DiskCacheCapacityPolicy.Decision policy = DiskCacheCapacityPolicy.resolve(
                storage.available(), configuredCapacityBytes, physical,
                storage.availableBytes(), storage.totalBytes());
        return new CapacitySnapshot(policy, physical, reserved, circuitOpen);
    }

    private long effectiveConfiguredCapacityLocked(long requested) {
        long configured = Math.max(0, requested);
        long minimum = Long.MAX_VALUE;
        boolean hasPositiveClient = false;
        for (ClientLease client : clients.values()) {
            long value = client.configuredCapacityBytes;
            if (value > 0) {
                hasPositiveClient = true;
                minimum = Math.min(minimum, value);
            }
        }
        if (hasPositiveClient) configured = configured == 0 ? minimum : Math.min(configured, minimum);
        return configured;
    }

    private boolean circuitCanRecoverLocked(long configured, long expectedBytes) {
        if (!circuitOpen) return true;
        if (clock.now() - circuitOpenedAtMs < circuitRetryDelayMs) return false;
        CapacitySnapshot snapshot = snapshotLocked(configured);
        if (snapshot.policy().state() == DiskCacheCapacityPolicy.State.UNAVAILABLE
                || snapshot.policy().state() == DiskCacheCapacityPolicy.State.DISABLED) return false;
        long writable = subtractNonNegative(snapshot.policy().newWriteBudgetBytes(), snapshot.reservedBytes());
        return writable >= reservationBytes(expectedBytes) || hasEvictableFileLocked();
    }

    private boolean ensureDirectoryLocked() {
        return directory.exists() || directory.mkdirs();
    }

    private long pruneLocked(long bytes) {
        return pruneLocked(bytes, true);
    }

    private long pruneLocked(long bytes, boolean mayRescan) {
        if (bytes <= 0) return 0;
        List<File> candidates = new ArrayList<>();
        for (String name : cachedFiles.keySet()) {
            if (readers.getOrDefault(name, 0) > 0 || writers.containsKey(name)) continue;
            candidates.add(new File(directory, name));
        }
        Map<String, Long> modified = new HashMap<>();
        for (File file : candidates) modified.put(file.getName(), file.lastModified());
        candidates.sort(Comparator.comparingLong((File file) -> modified.get(file.getName()))
                .thenComparing(File::getName));
        long deleted = 0;
        for (File file : candidates) {
            if (deleted >= bytes) break;
            long counted = cachedFiles.getOrDefault(file.getName(), Math.max(0, file.length()));
            if (file.delete() || !file.exists()) {
                // Subtract what the counter holds for this file, not a fresh length:
                // the two match unless the file changed outside the coordinator.
                addPhysicalLocked(-counted);
                cachedFiles.remove(file.getName());
                deleteMetaLocked(file);
                deleted = saturatedAdd(deleted, counted);
            }
        }
        if (deleted < bytes && mayRescan && rescanIfStaleLocked()) {
            // The index found too little to reclaim: files may have been added or
            // removed outside the coordinator. One throttled rescan rebuilds the
            // counter/index from disk, then prune retries against ground truth.
            deleted = saturatedAdd(deleted, pruneLocked(bytes - deleted, false));
        }
        return deleted;
    }

    private boolean hasEvictableFileLocked() {
        for (String name : cachedFiles.keySet()) {
            if (readers.getOrDefault(name, 0) == 0 && !writers.containsKey(name)) return true;
        }
        return false;
    }

    private long physicalBytesLocked() {
        if (!physicalBytesKnown) rescanLocked();
        return physicalBytes;
    }

    /** Adds {@code delta} (may be negative) to the counter, clamped at zero. */
    private void addPhysicalLocked(long delta) {
        physicalBytes = delta >= 0
                ? saturatedAdd(physicalBytes, delta)
                : Math.max(0, physicalBytes + delta);
    }

    /**
     * Accounts for a .bin (and its .meta) that appeared outside this coordinator, e.g.
     * written by another process. No-op when the file is already in the index, which is
     * the normal case for files counted at startup or published by {@link #commit}.
     */
    private void accountExternalFileLocked(File file) {
        String name = file.getName();
        if (!name.endsWith(CACHE_SUFFIX) || cachedFiles.containsKey(name)) return;
        long length = Math.max(0, file.length());
        cachedFiles.put(name, length);
        addPhysicalLocked(length);
        File meta = metaFile(file);
        if (meta.isFile()) addPhysicalLocked(Math.max(0, meta.length()));
    }

    /** Deletes a .bin, subtracting its counted bytes only when it is actually gone. */
    private void deleteCountedCacheFileLocked(File file) {
        Long counted = cachedFiles.get(file.getName());
        long bytes = counted != null ? counted : Math.max(0, file.length());
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        if (!file.exists()) {
            addPhysicalLocked(-bytes);
            cachedFiles.remove(file.getName());
        }
    }

    /** Deletes a reservation temp file, subtracting the bytes recordWritten added. */
    private void deleteTempLocked(WriteReservation reservation) {
        //noinspection ResultOfMethodCallIgnored
        reservation.tempFile.delete();
        if (!reservation.tempFile.exists()) {
            addPhysicalLocked(-reservation.writtenBytes);
            reservation.writtenBytes = 0;
        }
    }

    private void deleteMetaLocked(File file) {
        File meta = metaFile(file);
        long length = meta.isFile() ? Math.max(0, meta.length()) : 0;
        //noinspection ResultOfMethodCallIgnored
        meta.delete();
        if (!meta.exists()) addPhysicalLocked(-length);
    }

    /** Throttled rescan; returns true when a rescan actually ran and succeeded. */
    private boolean rescanIfStaleLocked() {
        long now = clock.now();
        if (lastRescanAtMs != Long.MIN_VALUE && now - lastRescanAtMs < RESCAN_THROTTLE_MS) {
            return false;
        }
        lastRescanAtMs = now;
        return rescanLocked();
    }

    /**
     * Rebuilds the counter and .bin index from one directory enumeration. Runs at most
     * once per throttle window from prune, or whenever the startup scan failed and the
     * counter is still unknown. In-flight temp bytes are taken from disk here; any
     * written-but-unflushed bytes drop out until recordWritten/commit accounting and
     * the next rescan, a bounded undercount in a path that only runs on drift.
     */
    private boolean rescanLocked() {
        File[] files = directory.listFiles(File::isFile);
        if (files == null) {
            if (!directory.exists()) {
                physicalBytes = 0;
                physicalBytesKnown = true;
                cachedFiles.clear();
                return true;
            }
            return false;
        }
        long total = 0;
        Map<String, Long> index = new HashMap<>();
        for (File file : files) {
            long length = Math.max(0, file.length());
            total = saturatedAdd(total, length);
            if (file.getName().endsWith(CACHE_SUFFIX)) index.put(file.getName(), length);
        }
        physicalBytes = total;
        physicalBytesKnown = true;
        cachedFiles.clear();
        cachedFiles.putAll(index);
        return true;
    }

    private long reservedBytesLocked() {
        long total = 0;
        for (WriteReservation reservation : writers.values()) {
            total = saturatedAdd(total, reservation.remainingReservationBytes);
        }
        return total;
    }

    private File tempFileLocked(File file) {
        File temp;
        do {
            String suffix = "." + NEXT_TEMP_ID.incrementAndGet() + TEMP_SUFFIX;
            temp = new File(directory, file.getName() + suffix);
        } while (temp.exists());
        return temp;
    }

    private void releaseReservationLocked(WriteReservation reservation) {
        if (writers.get(reservation.key) == reservation) writers.remove(reservation.key);
    }

    private boolean recordWritten(WriteReservation reservation, long bytes) {
        synchronized (lock) {
            if (writers.get(reservation.key) != reservation || reservation.closed || circuitOpen) return false;
            if (bytes < 0 || bytes > reservation.remainingDataBytes) return false;
            reservation.writtenBytes = saturatedAdd(reservation.writtenBytes, bytes);
            // Callers write the temp file before recording, so these bytes are on
            // disk now: move them from reservation accounting to physical accounting
            // without double counting (remainingReservationBytes drops by the same).
            addPhysicalLocked(bytes);
            reservation.remainingDataBytes -= bytes;
            reservation.remainingReservationBytes -= bytes;
            return true;
        }
    }

    private boolean canWrite(WriteReservation reservation, long bytes) {
        synchronized (lock) {
            return writers.get(reservation.key) == reservation && !reservation.closed
                    && !circuitOpen && bytes >= 0 && bytes <= reservation.remainingDataBytes;
        }
    }

    private boolean commit(WriteReservation reservation, String mime) throws IOException {
        synchronized (lock) {
            if (writers.get(reservation.key) != reservation || reservation.closed) return false;
            if (reservation.remainingDataBytes != 0 || !reservation.tempFile.isFile()) return false;
            if (reservation.finalFile.isFile() && reservation.finalFile.length() > 0) {
                reservation.closed = true;
                releaseReservationLocked(reservation);
                deleteTempLocked(reservation);
                accountExternalFileLocked(reservation.finalFile);
                return false;
            }
            long staleCounted = 0;
            if (reservation.finalFile.isFile()) {
                staleCounted = cachedFiles.getOrDefault(reservation.finalFile.getName(), 0L);
                deleteCountedCacheFileLocked(reservation.finalFile);
                deleteMetaLocked(reservation.finalFile);
                if (!reservation.finalFile.exists()) staleCounted = 0;
            }
            if (!reservation.tempFile.renameTo(reservation.finalFile)) {
                reservation.closed = true;
                releaseReservationLocked(reservation);
                deleteTempLocked(reservation);
                throw new IOException("cache commit failed");
            }
            // Rename moves the already-counted temp bytes to the final name: the
            // physical total is unchanged, only the .bin index gains the entry.
            // (staleCounted covers a zero-length final file that could not be deleted
            // but was renamed over; its counted bytes leave with it.)
            addPhysicalLocked(-staleCounted);
            cachedFiles.put(reservation.finalFile.getName(), reservation.writtenBytes);
            writeMetaLocked(reservation.finalFile, mime);
            reservation.closed = true;
            reservation.remainingReservationBytes = 0;
            releaseReservationLocked(reservation);
            return true;
        }
    }

    private void writeMetaLocked(File file, String mime) {
        File meta = metaFile(file);
        File temp = new File(meta.getParentFile(), meta.getName() + "." + NEXT_TEMP_ID.incrementAndGet() + TEMP_SUFFIX);
        String value = mime == null || mime.isEmpty() ? "application/octet-stream" : mime;
        long oldLength = meta.isFile() ? Math.max(0, meta.length()) : 0;
        boolean oldDeleted = false;
        try (OutputStream output = new java.io.FileOutputStream(temp)) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            int count = Math.min(bytes.length, (int) META_RESERVATION_BYTES);
            output.write(bytes, 0, count);
            output.flush();
            //noinspection ResultOfMethodCallIgnored
            meta.delete();
            oldDeleted = !meta.exists();
            //noinspection ResultOfMethodCallIgnored
            if (temp.renameTo(meta)) {
                // The temp meta bytes were never counted; only the published meta is.
                addPhysicalLocked(count - (oldDeleted ? oldLength : 0));
            } else {
                if (oldDeleted) addPhysicalLocked(-oldLength);
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        } catch (Throwable ignored) {
            // The binary cache remains valid; MIME falls back to the URL when metadata is absent.
            if (oldDeleted) addPhysicalLocked(-oldLength);
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    private void abort(WriteReservation reservation, @Nullable Throwable error) {
        List<Runnable> callbacks = List.of();
        boolean notify = false;
        synchronized (lock) {
            if (reservation.closed) return;
            reservation.closed = true;
            reservation.remainingReservationBytes = 0;
            releaseReservationLocked(reservation);
            deleteTempLocked(reservation);
            if (isNoSpace(error) && !circuitOpen) {
                circuitOpen = true;
                circuitOpenedAtMs = clock.now();
                long configured = effectiveConfiguredCapacityLocked(0);
                if (configured > 0) {
                    CapacitySnapshot snapshot = snapshotLocked(configured);
                    if (snapshot.policy().state() != DiskCacheCapacityPolicy.State.UNAVAILABLE
                            && snapshot.policy().state() != DiskCacheCapacityPolicy.State.DISABLED
                            && snapshot.policy().reclaimBytes() > 0) {
                        pruneLocked(snapshot.policy().reclaimBytes());
                    }
                }
                callbacks = new ArrayList<>(circuitListeners.values());
                notify = true;
            }
        }
        if (notify) for (Runnable callback : callbacks) runCallback(callback);
    }

    private void runCallback(Runnable callback) {
        try {
            callback.run();
        } catch (Throwable ignored) {
        }
    }

    private void releaseRead(String key) {
        synchronized (lock) {
            int count = readers.getOrDefault(key, 0);
            if (count <= 1) readers.remove(key);
            else readers.put(key, count - 1);
        }
    }

    /**
     * Startup scan (the only unconditional enumeration): deletes stale temp files and
     * orphan metas, then seeds the incremental counter and .bin index from what
     * remains. Runs in the constructor before the instance is published, so it needs
     * no lock. If the directory exists but cannot be listed, the counter stays
     * unknown and physicalBytesLocked retries the scan on demand.
     */
    private void recoverOrphansAndCount() {
        if (!directory.exists()) {
            physicalBytesKnown = true;
            return;
        }
        File[] files = directory.listFiles(File::isFile);
        if (files == null) return;
        long cutoff = clock.now() - orphanAgeMs;
        Set<String> complete = new HashSet<>();
        for (File file : files) if (file.getName().endsWith(CACHE_SUFFIX)) complete.add(file.getName());
        long total = 0;
        for (File file : files) {
            boolean orphan = file.lastModified() <= cutoff
                    && (file.getName().endsWith(TEMP_SUFFIX)
                    || (file.getName().endsWith(META_SUFFIX)
                    && !complete.contains(file.getName().substring(0, file.getName().length() - META_SUFFIX.length()))));
            if (orphan) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                if (!file.exists()) continue;
            }
            long length = Math.max(0, file.length());
            total = saturatedAdd(total, length);
            if (file.getName().endsWith(CACHE_SUFFIX)) cachedFiles.put(file.getName(), length);
        }
        physicalBytes = total;
        physicalBytesKnown = true;
    }

    private static File metaFile(File file) {
        return new File(file.getParentFile(), file.getName() + META_SUFFIX);
    }

    private static StorageFacts probeStorage(File directory) {
        FileUtil.StorageSpace storage = FileUtil.getStorageSpace(directory);
        return new StorageFacts(storage.available(), storage.availableBytes(), storage.totalBytes());
    }

    private static String canonicalPath(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException ignored) {
            return file.getAbsolutePath();
        }
    }

    private static long reservationBytes(long expectedBytes) {
        return saturatedAdd(expectedBytes, META_RESERVATION_BYTES);
    }

    private static long subtractNonNegative(long value, long subtraction) {
        return value <= subtraction ? 0 : value - subtraction;
    }

    private static long saturatedAdd(long first, long second) {
        return second > 0 && first > Long.MAX_VALUE - second ? Long.MAX_VALUE : first + second;
    }

    private static boolean isNoSpace(@Nullable Throwable error) {
        Set<Throwable> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable current = error; current != null && visited.add(current); current = current.getCause()) {
            String message = current.getMessage();
            if (message == null) continue;
            String value = message.toLowerCase(java.util.Locale.ROOT);
            if (value.contains("enospc") || value.contains("no space left on device") || value.contains("errno 28")) return true;
        }
        return false;
    }

    public enum WriterType {
        FOREGROUND,
        PREFETCH
    }

    public enum DenyReason {
        NONE,
        INVALID_REQUEST,
        CACHE_DISABLED,
        ALREADY_CACHED,
        DUPLICATE_KEY,
        DIRECTORY_UNAVAILABLE,
        STORAGE_UNAVAILABLE,
        CIRCUIT_OPEN,
        RECLAIM_REQUIRED,
        NO_GROWTH
    }

    @FunctionalInterface
    interface StorageProbe {
        StorageFacts probe(File directory);
    }

    @FunctionalInterface
    interface Clock {
        long now();
    }

    public record StorageFacts(boolean available, long availableBytes, long totalBytes) {
    }

    public record CapacitySnapshot(DiskCacheCapacityPolicy.Decision policy, long physicalBytes,
                                   long reservedBytes, boolean circuitOpen) {
    }

    public record PreloadCapacitySnapshot(CapacitySnapshot capacity, boolean allowed) {
    }

    public record ReservationDecision(@Nullable WriteReservation reservation, DenyReason reason,
                                      CapacitySnapshot snapshot) {

        public boolean granted() {
            return reservation != null;
        }
    }

    public final class ClientLease implements AutoCloseable {

        private final long id;
        private long configuredCapacityBytes;
        private boolean closed;

        private ClientLease(long id, long configuredCapacityBytes) {
            this.id = id;
            this.configuredCapacityBytes = configuredCapacityBytes;
        }

        public void update(long configuredCapacityBytes) {
            synchronized (lock) {
                if (!closed) {
                    this.configuredCapacityBytes = Math.max(0, configuredCapacityBytes);
                    clients.put(id, this);
                }
            }
        }

        @Override
        public void close() {
            synchronized (lock) {
                if (closed) return;
                closed = true;
                clients.remove(id);
                circuitListeners.remove(id);
            }
        }
    }

    public final class WriteReservation implements AutoCloseable {

        private final MpvHlsCacheCoordinator owner;
        private final String key;
        private final File finalFile;
        private final File tempFile;
        private final long expectedBytes;
        private final WriterType type;
        private long remainingDataBytes;
        private long remainingReservationBytes;
        private long writtenBytes;
        private boolean closed;

        private WriteReservation(MpvHlsCacheCoordinator owner, String key, File finalFile, File tempFile,
                                  long expectedBytes, long reservationBytes, WriterType type) {
            this.owner = owner;
            this.key = key;
            this.finalFile = finalFile;
            this.tempFile = tempFile;
            this.expectedBytes = expectedBytes;
            this.remainingDataBytes = expectedBytes;
            this.remainingReservationBytes = reservationBytes;
            this.type = type;
        }

        public File tempFile() {
            return tempFile;
        }

        public File finalFile() {
            return finalFile;
        }

        public long expectedBytes() {
            return expectedBytes;
        }

        public long writtenBytes() {
            synchronized (lock) {
                return writtenBytes;
            }
        }

        public WriterType type() {
            return type;
        }

        public boolean canWrite(long bytes) {
            return owner.canWrite(this, bytes);
        }

        public boolean recordWritten(long bytes) {
            return owner.recordWritten(this, bytes);
        }

        public boolean commit(String mime) throws IOException {
            return owner.commit(this, mime);
        }

        public void abort() {
            owner.abort(this, null);
        }

        public void fail(@Nullable Throwable error) {
            owner.abort(this, error);
        }

        @Override
        public void close() {
            abort();
        }
    }

    public final class ReadLease extends FilterInputStream {

        private final String key;
        private boolean released;

        private ReadLease(String key, InputStream input) {
            super(input);
            this.key = key;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value == -1) release();
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int value = super.read(buffer, offset, length);
            if (value == -1) release();
            return value;
        }

        @Override
        public void close() throws IOException {
            try {
                super.close();
            } finally {
                release();
            }
        }

        private synchronized void release() {
            if (released) return;
            released = true;
            releaseRead(key);
        }
    }
}
