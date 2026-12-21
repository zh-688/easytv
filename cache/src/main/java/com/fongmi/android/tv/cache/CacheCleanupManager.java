package com.fongmi.android.tv.cache;


import com.fongmi.android.tv.core.AppContext;
import com.fongmi.android.tv.core.CacheHooks;
import com.fongmi.android.tv.core.ThreadingHooks;
import com.github.catvod.crawler.DebugLogStore;
import com.github.catvod.utils.Path;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class CacheCleanupManager {

    /**
     * Cache owners register their clear/enforce operations here. {@code cache} is the policy
     * layer and {@code player} owns the caches; this class used to import the player classes
     * to call their clear methods while MediaSourceFactory imports four cache classes, which
     * was a cache <-> player cycle built entirely out of "who frees memory when".
     */
    public interface Clearer {
        boolean clear();
    }

    private static final java.util.Map<String, Clearer> CLEARERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, java.util.function.BooleanSupplier> ENFORCERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void onClear(String owner, Clearer clearer) {
        if (owner != null && clearer != null) CLEARERS.put(owner, clearer);
    }

    public static void onEnforceCapacity(String owner, java.util.function.BooleanSupplier enforcer) {
        if (owner != null && enforcer != null) ENFORCERS.put(owner, enforcer);
    }

    static boolean clearOwner(String owner) {
        Clearer clearer = CLEARERS.get(owner);
        return clearer == null || clearer.clear();
    }

    /**
     * Asks an owner to shrink its cache to its configured capacity.
     *
     * @return whether the owner accepted the request; {@code false} when no enforcer is
     * registered or the owner can not shrink right now (for EXO: no live cache to rebuild),
     * so a caller that must reach a byte target knows to fall back instead of assuming the
     * bytes are on their way out
     */
    public static boolean enforceCapacity(String owner) {
        java.util.function.BooleanSupplier enforcer = ENFORCERS.get(owner);
        return enforcer != null && enforcer.getAsBoolean();
    }

    private static final long TEMP_RETENTION_MS = 24L * 60L * 60L * 1000L;
    private static final long TEMP_MINIMUM_AGE_MS = 60L * 60L * 1000L;
    private static final long LEGACY_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final Set<String> PROTECTED_NAMES = Set.of(
            "mpv-playback-recovery.lock",
            "mpv-playback-recovery.state",
            "mpv-playback-recovery.result"
    );
    /**
     * Modules whose files total-limit convergence may delete directly, oldest first.
     *
     * <p>These are exactly the modules whose cleanup already is a plain tree/file deletion.
     * The owner-managed modules (EXO's SimpleCache, Glide, the OkHttp response cache, the
     * diagnostic log writer, the MPV HLS coordinator) are absent on purpose: their files sit
     * under a live index or journal, so convergence shrinks them through their owner instead
     * of pulling files out from under it.</p>
     */
    private static final Set<CacheModuleId> DIRECT_TRIM_MODULES = Set.of(
            CacheModuleId.MPV_DEMUXER,
            CacheModuleId.MPV_RUNTIME,
            CacheModuleId.TEMP_FILES,
            CacheModuleId.LEGACY_FILES
    );
    private static final AtomicBoolean CANCELLED = new AtomicBoolean();
    private static final Object RUN_LOCK = new Object();
    private static volatile boolean running;

    private CacheCleanupManager() {
    }

    public static void execute(CacheCleanupPlan plan, Consumer<CacheCleanupResult> callback) {
        execute(plan, "manual", null, callback);
    }

    public static void execute(CacheCleanupPlan plan, String reason, Consumer<CacheCleanupResult> callback) {
        execute(plan, reason, null, callback);
    }

    public static void execute(CacheCleanupPlan plan, Consumer<CacheCleanupProgress> progress,
                               Consumer<CacheCleanupResult> callback) {
        execute(plan, "manual", progress, callback);
    }

    public static void execute(CacheCleanupPlan plan, String reason,
                               Consumer<CacheCleanupProgress> progress,
                               Consumer<CacheCleanupResult> callback) {
        if (plan == null || plan.modules().isEmpty()) {
            ThreadingHooks.post(() -> callback.accept(new CacheCleanupResult(null, CacheCleanupStatus.NOT_ALLOWED,
                    0, 0, 0, 0, List.of("empty plan"))));
            return;
        }
        synchronized (RUN_LOCK) {
            if (running) {
                ThreadingHooks.post(() -> callback.accept(new CacheCleanupResult(plan.modules().get(0),
                        CacheCleanupStatus.FAILED, 0, 0, 0, 0, List.of("cleanup already running"))));
                return;
            }
            running = true;
            CANCELLED.set(false);
        }
        new Thread(() -> run(plan, reason, progress, callback), "cache-cleanup").start();
    }

    public static boolean isRunning() {
        return running;
    }

    public static void cancel() {
        if (running) CANCELLED.set(true);
    }

    public static void applyConfiguredLimits() {
        // EPG 模块已随直播删除；其余模块的限额在清理执行时按需读取，这里只广播变化。
        CacheCenter.get().notifyChanged();
    }

    private static void run(CacheCleanupPlan plan, String reason,
                            Consumer<CacheCleanupProgress> progress,
                            Consumer<CacheCleanupResult> callback) {
        long startedAt = System.currentTimeMillis();
        ArrayList<CacheCleanupResult> results = new ArrayList<>();
        try {
            if (plan.mode() == CacheCleanupMode.FULL) {
                results.add(cleanEverything(plan, progress));
            } else if (plan.mode() == CacheCleanupMode.CONVERGE) {
                results.add(convergeToLimit(plan, progress));
            } else {
                int total = plan.modules().size();
                for (int index = 0; index < total; index++) {
                    CacheModuleId id = plan.modules().get(index);
                    if (CANCELLED.get()) {
                        results.add(new CacheCleanupResult(id, CacheCleanupStatus.CANCELLED,
                                0, 0, 0, 0, List.of("cancelled")));
                        break;
                    }
                    if (progress != null) {
                        int completed = index;
                        ThreadingHooks.post(() -> progress.accept(new CacheCleanupProgress(id, completed, total, 0, 0)));
                    }
                    results.add(cleanModule(id, plan.mode()));
                }
            }
        } catch (Throwable error) {
            CacheModuleId id = plan.modules().get(0);
            results.add(new CacheCleanupResult(id, CacheCleanupStatus.FAILED,
                    0, 0, 0, 0, List.of(error.getClass().getSimpleName())));
        } finally {
            synchronized (RUN_LOCK) {
                running = false;
            }
        }
        long finishedAt = System.currentTimeMillis();
        CacheCleanupResult result = aggregate(results);
        CacheCleanupJournal.record(new CacheCleanupRecord(
                startedAt, Math.max(0, finishedAt - startedAt), reason == null ? "manual" : reason,
                plan.mode(), result.status(), result.bytesBefore(), result.bytesAfter(),
                result.deletedFiles(), result.skippedFiles(), result.warnings()));
        // Any cleanup mutates the disk, so the cached inventory is stale and every cache surface
        // (settings row, panel summary) must re-read it. Without this the settings row keeps the
        // pre-cleanup value until the user leaves and re-enters the page.
        ThreadingHooks.post(CacheCenter.get()::invalidate);
        ThreadingHooks.post(() -> callback.accept(result));
        ThreadingHooks.post(CacheCenter.get()::publishChanged);
    }

    /**
     * Clears everything the registry can name, then whatever no module claimed.
     *
     * <p>The settings row's plain click is the one-key clear from before the cache management
     * split, so it must not inherit the tiered plans' deliberate omissions: L1/L2
     * keep age windows, L3 still skips the diagnostic log family and the report-only unclassified
     * cache. Here every module is cleaned through its owner first - several caches (Exo's
     * SimpleCache, Glide's disk cache, the rolling diagnostic log) must be released by their owner
     * instead of having files pulled out from under an open journal - and the residual sweep then
     * removes the leftovers, the spider script directories and the unclassified report.</p>
     *
     * <p>Only two carve-outs survive a full clean, because deleting them can not be undone by a
     * re-download: a transfer that is running right now, and the roots of a playback cache that has
     * to wait for playback to stop.</p>
     */
    private static CacheCleanupResult cleanEverything(CacheCleanupPlan plan,
                                                      Consumer<CacheCleanupProgress> progress) {
        File cache = AppContext.current().context().getCacheDir();
        List<CacheModule> registry = CacheModuleRegistry.modules(cache);
        CacheUsage before = measureCache(cache);
        ArrayList<String> warnings = new ArrayList<>();
        ArrayList<File> preserved = new ArrayList<>();
        boolean success = true;
        boolean deferred = false;
        boolean cancelled = false;
        int total = plan.modules().size() + 1;
        for (int index = 0; index < plan.modules().size(); index++) {
            if (CANCELLED.get()) {
                cancelled = true;
                break;
            }
            CacheModuleId id = plan.modules().get(index);
            if (progress != null) {
                int completed = index;
                ThreadingHooks.post(() -> progress.accept(new CacheCleanupProgress(id, completed, total, 0, 0)));
            }
            CacheCleanupStatus gate = CachePolicyEngine.directCleanupStatus(id, PlaybackGate.isRunning());
            if (gate == CacheCleanupStatus.DEFERRED) {
                deferred = true;
                preserved.addAll(moduleRoots(id, registry));
                warnings.add(id.id() + ": " + gate.name().toLowerCase(Locale.ROOT));
                continue;
            }
            // A module the UI may not clean directly (spider scripts, the report-only unclassified
            // cache) is not skipped: the residual sweep below removes exactly the same files with
            // the running loader's scripts and the in-flight transfers preserved.
            if (gate != CacheCleanupStatus.COMPLETED) continue;
            try {
                Outcome outcome = executeCleanup(id, CacheCleanupMode.FULL);
                success &= outcome.success();
                warnings.addAll(outcome.warnings());
            } catch (Throwable error) {
                success = false;
                warnings.add(id.id() + ": " + error.getClass().getSimpleName());
            }
        }
        if (!cancelled) {
            if (progress != null) {
                int completed = total - 1;
                ThreadingHooks.post(() -> progress.accept(new CacheCleanupProgress(
                        CacheModuleId.UNCLASSIFIED, completed, total, 0, 0)));
            }
            preserved.addAll(activePluginScripts(cache));
            sweepResidual(cache, preserved, CacheHooks.isUpdating(), warnings);
        }
        CacheUsage after = measureCache(cache);
        CacheCleanupStatus status = cancelled ? CacheCleanupStatus.CANCELLED
                : success && !deferred ? CacheCleanupStatus.COMPLETED : CacheCleanupStatus.PARTIAL;
        return new CacheCleanupResult(plan.modules().isEmpty() ? null : plan.modules().get(0), status,
                before.bytes(), after.bytes(), Math.max(0, before.files() - after.files()),
                after.files(), warnings);
    }

    /**
     * Measures the whole cache directory the same way the inventory measures a module root, so the
     * released-bytes figure a full clean reports is comparable with the number the panel shows for
     * the same files.
     */
    private static CacheUsage measureCache(File cache) {
        CacheMeasurement measurement = CacheInventory.measureRoots(CacheModuleId.UNCLASSIFIED,
                List.of(CacheRoot.tree(cache)));
        return new CacheUsage(measurement.bytes(), measurement.fileCount());
    }

    /**
     * The roots a module owns, taken from the registry rather than rebuilt from literal names, so a
     * preserved playback cache is exactly the tree the inventory counts for that module.
     */
    private static List<File> moduleRoots(CacheModuleId id, List<CacheModule> registry) {
        ArrayList<File> roots = new ArrayList<>();
        for (CacheModule module : registry) {
            if (module.id() != id) continue;
            for (CacheRoot root : module.roots()) if (root.root() != null) roots.add(root.root());
        }
        return roots;
    }

    /**
     * The script files of the loaders that are running right now.
     *
     * <p>These are the only spider-script files a full clean keeps: deleting the script a site is
     * loading from would break that site, and unlike a cache nothing re-downloads it before the
     * next use.</p>
     */
    private static List<File> activePluginScripts(File cache) {
        ArrayList<File> scripts = new ArrayList<>();
        for (String key : CacheHooks.activePluginKeys()) {
            if (key == null || key.isEmpty()) continue;
            scripts.add(new File(new File(cache, "jar"), key + ".jar"));
            scripts.add(new File(new File(cache, "py"), key + ".py"));
            scripts.add(new File(new File(cache, "js"), key + ".js"));
        }
        return scripts;
    }

    /**
     * Removes whatever is left after every module was cleared through its owner: the leftovers, the
     * spider script directories and the unclassified cache a tiered plan deliberately protects.
     *
     * <p>Carve-outs, in the order they are checked: a subtree the caller preserved (a playback cache
     * that has to wait for playback to stop, the script of a running loader), a file a transfer is
     * using right now, the mpv recovery files, and symbolic links. A directory that still holds one
     * of these keeps existing, because deleting it would take the preserved entry with it.</p>
     */
    static void sweepResidual(File cache, List<File> preserved, boolean updaterDownloading,
                              List<String> warnings) {
        File[] children = cache == null ? null : cache.listFiles();
        if (children == null) {
            warnings.add("cache root unreadable");
            return;
        }
        HashSet<String> kept = new HashSet<>();
        for (File file : preserved) if (file != null) kept.add(file.getAbsolutePath());
        for (File child : children) sweepEntry(child, kept, updaterDownloading, warnings);
    }

    private static void sweepEntry(File file, Set<String> preserved, boolean updaterDownloading,
                                   List<String> warnings) {
        if (file == null || !file.exists() || preserved.contains(file.getAbsolutePath())) return;
        if (CachePathSafety.isSymbolicLink(file)) {
            warnings.add("symbolic link skipped: " + file.getName());
            return;
        }
        if (PROTECTED_NAMES.contains(file.getName())) {
            warnings.add("protected file skipped: " + file.getName());
            return;
        }
        if (CacheTempFilePolicy.isInUse(file.getName(), updaterDownloading)) {
            warnings.add("in use skipped: " + file.getName());
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                warnings.add("unreadable directory: " + file.getName());
                return;
            }
            for (File child : children) sweepEntry(child, preserved, updaterDownloading, warnings);
            File[] remaining = file.listFiles();
            if (remaining != null && remaining.length > 0) return;
        }
        if (!file.delete()) warnings.add("delete failed: " + file.getName());
    }

    /**
     * Brings the cache total back under the configured limit by removing the excess, not by
     * clearing every module the plan names.
     *
     * <p>The previous convergence ran each plan module's full cleanup in turn, so exceeding a
     * 1 GB total by a few megabytes wiped the playback, image and HTTP caches whole and the
     * next sessions re-downloaded all of it. This pass instead measures once, computes the
     * excess over the effective limit, and stops as soon as that many bytes are gone:</p>
     *
     * <ol>
     *   <li>Directly deletable modules ({@link #DIRECT_TRIM_MODULES}) lose their oldest files
     *   first, across all of them together, until the excess is covered. Candidates are the
     *   same registry-filtered files the inventory reports, with symbolic links, protected
     *   names and in-use transfers excluded.</li>
     *   <li>If excess remains, the EXO owner is asked to shrink to its idle capacity, which is
     *   the total limit minus the other modules (capped by its configured ceiling): its rebuild
     *   evicts least-recently-used spans
     *   down to that budget, which is the excess. The rebuild is asynchronous, so the pass
     *   reports {@link CacheCleanupStatus#PARTIAL} and the scheduler's verification treats the
     *   remainder as retryable instead of clearing more modules while the eviction is in
     *   flight. The snapshot is refreshed first so the budget the owner reads matches the
     *   post-trim disk state.</li>
     *   <li>Only when the EXO owner can not shrink (no live cache, playback running) are the
     *   remaining owner-managed modules cleared through their owners, smallest first and
     *   stopping as soon as the excess is covered, with a whole EXO clear as the last
     *   resort.</li>
     * </ol>
     *
     * <p>Plugin scripts and the unclassified cache never participate: the plan already excludes
     * them, and the candidate set is built from the plan. Bytes are accounted from the opening
     * snapshot plus per-module re-measurement after an owner clear, so a clear that released
     * nothing can not report convergence it did not achieve.</p>
     */
    private static CacheCleanupResult convergeToLimit(CacheCleanupPlan plan,
                                                      Consumer<CacheCleanupProgress> progress) {
        File cache = AppContext.current().context().getCacheDir();
        long effective = CacheTotalLimitPolicy.effectiveLimit(CachePolicyStore.getTotalLimitBytes());
        CacheSnapshot snapshot = CacheCenter.get().refreshSnapshotNow();
        long beforeBytes = snapshot.totalBytes();
        long beforeFiles = snapshot.modules().stream()
                .mapToLong(module -> Math.max(0, module.fileCount())).sum();
        CacheModuleId first = plan.modules().get(0);
        if (effective <= 0 || beforeBytes <= effective) {
            return new CacheCleanupResult(first, CacheCleanupStatus.COMPLETED,
                    beforeBytes, beforeBytes, 0, beforeFiles, List.of());
        }
        long excess = beforeBytes - effective;
        int total = plan.modules().size();
        ArrayList<String> warnings = new ArrayList<>();
        long freed = 0;
        long deleted = 0;
        boolean playing = PlaybackGate.isRunning();

        if (!CANCELLED.get()) {
            reportProgress(progress, first, 0, total);
            List<File> candidates = convergenceCandidates(cache, plan.modules(),
                    CacheHooks.isUpdating(), playing);
            TrimOutcome trim = deleteOldestUntil(candidates, excess, warnings, CANCELLED::get);
            freed += trim.freedBytes();
            deleted += trim.deletedFiles();
        }

        boolean exoDispatched = false;
        if (freed < excess && !CANCELLED.get()
                && plan.modules().contains(CacheModuleId.EXO)
                && snapshot.find(CacheModuleId.EXO).bytes() > 0
                && CachePolicyEngine.directCleanupStatus(CacheModuleId.EXO, playing)
                        == CacheCleanupStatus.COMPLETED) {
            reportProgress(progress, CacheModuleId.EXO, total - 1, total);
            CacheCenter.get().refreshSnapshotNow();
            exoDispatched = enforceCapacity("exo");
            if (exoDispatched) warnings.add("exo: lru trim dispatched");
        }

        if (!exoDispatched && freed < excess && !CANCELLED.get()) {
            ArrayList<CacheModuleId> owners = new ArrayList<>();
            for (CacheModuleId id : plan.modules()) {
                if (!DIRECT_TRIM_MODULES.contains(id) && id != CacheModuleId.EXO) owners.add(id);
            }
            owners.sort(Comparator.<CacheModuleId>comparingLong(id -> snapshot.find(id).bytes()));
            if (plan.modules().contains(CacheModuleId.EXO)) owners.add(CacheModuleId.EXO);
            for (CacheModuleId id : owners) {
                if (freed >= excess || CANCELLED.get()) break;
                CacheMeasurement moduleBefore = snapshot.find(id);
                if (moduleBefore.bytes() <= 0) continue;
                CacheCleanupStatus gate = CachePolicyEngine.directCleanupStatus(id, playing);
                if (gate != CacheCleanupStatus.COMPLETED) {
                    warnings.add(id.id() + ": " + gate.name().toLowerCase(Locale.ROOT));
                    continue;
                }
                reportProgress(progress, id, total - 1, total);
                try {
                    Outcome outcome = executeCleanup(id, CacheCleanupMode.CONVERGE);
                    warnings.addAll(outcome.warnings());
                } catch (Throwable error) {
                    warnings.add(id.id() + ": " + error.getClass().getSimpleName());
                }
                CacheMeasurement after = measure(id);
                long released = Math.max(0, moduleBefore.bytes() - after.bytes());
                if (released == 0) warnings.add(id.id() + ": no bytes released");
                freed += released;
                deleted += Math.max(0, moduleBefore.fileCount() - after.fileCount());
            }
        }

        CacheCleanupStatus status = CANCELLED.get() ? CacheCleanupStatus.CANCELLED
                : freed >= excess ? CacheCleanupStatus.COMPLETED : CacheCleanupStatus.PARTIAL;
        return new CacheCleanupResult(first, status, beforeBytes,
                Math.max(0, beforeBytes - freed), deleted,
                Math.max(0, beforeFiles - deleted), warnings);
    }

    private static void reportProgress(Consumer<CacheCleanupProgress> progress, CacheModuleId id,
                                       int completed, int total) {
        if (progress != null) {
            ThreadingHooks.post(() -> progress.accept(new CacheCleanupProgress(id, completed, total, 0, 0)));
        }
    }

    /**
     * The files convergence may delete directly: the registry-filtered contents of the plan's
     * directly deletable modules, which is the same set the inventory reports for them.
     *
     * <p>Playback modules are excluded while playback runs, mirroring the per-module gate, and
     * a temporary file a transfer is using stays protected in every mode.</p>
     */
    static List<File> convergenceCandidates(File cache, List<CacheModuleId> ids,
                                            boolean updaterDownloading, boolean playing) {
        ArrayList<File> candidates = new ArrayList<>();
        if (cache == null || ids == null) return candidates;
        for (CacheModule module : CacheModuleRegistry.modules(cache)) {
            if (!ids.contains(module.id()) || !DIRECT_TRIM_MODULES.contains(module.id())) continue;
            if (CachePolicyEngine.directCleanupStatus(module.id(), playing)
                    != CacheCleanupStatus.COMPLETED) continue;
            for (CacheRoot root : module.roots()) {
                if (root != null && root.root() != null) {
                    collectCandidate(root.root(), root, 0, updaterDownloading, candidates);
                }
            }
        }
        return candidates;
    }

    /** Mirrors the inventory scan's filter semantics so reported files are the deletable files. */
    private static void collectCandidate(File file, CacheRoot root, int depth,
                                         boolean updaterDownloading, List<File> candidates) {
        if (file == null || CachePathSafety.isSymbolicLink(file)) return;
        if (root.excludeNames().contains(file.getName())
                || PROTECTED_NAMES.contains(file.getName())) return;
        if (matchesAnyPrefix(file.getName(), root.excludePrefixes())) return;
        if (file.isFile()) {
            if (!root.recursive() && depth > 1) return;
            if (!root.includePrefixes().isEmpty()
                    && !matchesAnyPrefix(file.getName(), root.includePrefixes())) return;
            if (!root.excludeSuffixes().isEmpty()
                    && matchesAnySuffix(file.getName(), root.excludeSuffixes())) return;
            if (!root.includeSuffixes().isEmpty()
                    && !matchesAnySuffix(file.getName(), root.includeSuffixes())) return;
            if (CacheTempFilePolicy.isInUse(file.getName(), updaterDownloading)) return;
            candidates.add(file);
            return;
        }
        if (!file.isDirectory()) return;
        if (!root.recursive() && depth > 0) return;
        File[] children = file.listFiles();
        if (children == null) return;
        for (File child : children) {
            collectCandidate(child, root, depth + 1, updaterDownloading, candidates);
        }
    }

    private static boolean matchesAnyPrefix(String name, Set<String> prefixes) {
        for (String prefix : prefixes) if (name.startsWith(prefix)) return true;
        return false;
    }

    private static boolean matchesAnySuffix(String name, Set<String> suffixes) {
        for (String suffix : suffixes) if (name.endsWith(suffix)) return true;
        return false;
    }

    /**
     * Deletes the oldest candidates until {@code excessBytes} are freed, then stops.
     *
     * <p>Age ties break toward the larger file, so covering the excess takes fewer deletions,
     * and then by path so a run is deterministic. A file whose modification time is unknown
     * (0) sorts as oldest. Nothing outside {@code candidates} is touched, and the newest files
     * survive whenever the excess is smaller than the candidate total.</p>
     */
    static TrimOutcome deleteOldestUntil(List<File> candidates, long excessBytes,
                                         List<String> warnings,
                                         java.util.function.BooleanSupplier cancelled) {
        if (candidates == null || excessBytes <= 0) return new TrimOutcome(0, 0);
        ArrayList<File> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingLong(File::lastModified)
                .thenComparing(Comparator.comparingLong(File::length).reversed())
                .thenComparing(File::getAbsolutePath));
        long freed = 0;
        long deleted = 0;
        for (File file : ordered) {
            if (freed >= excessBytes || cancelled.getAsBoolean()) break;
            long size = Math.max(0, file.length());
            if (file.delete()) {
                freed += size;
                deleted++;
            } else {
                warnings.add("delete failed: " + file.getName());
            }
        }
        return new TrimOutcome(freed, deleted);
    }

    record TrimOutcome(long freedBytes, long deletedFiles) {
    }

    private static CacheCleanupResult cleanModule(CacheModuleId id, CacheCleanupMode mode) {
        CacheMeasurement before = measure(id);
        boolean playing = PlaybackGate.isRunning();
        CacheCleanupStatus gate = CachePolicyEngine.directCleanupStatus(id, playing);
        if (gate != CacheCleanupStatus.COMPLETED) {
            return new CacheCleanupResult(id, gate, before.bytes(), before.bytes(), 0,
                    before.fileCount(), List.of(gate.name().toLowerCase()));
        }
        Outcome outcome;
        try {
            outcome = executeCleanup(id, mode);
        } catch (Throwable error) {
            return new CacheCleanupResult(id, CacheCleanupStatus.FAILED,
                    before.bytes(), before.bytes(), 0, before.fileCount(),
                    List.of(error.getClass().getSimpleName()));
        }
        CacheMeasurement after = measure(id);
        long deleted = Math.max(0, before.fileCount() - after.fileCount());
        long skipped = Math.max(0, after.fileCount());
        return new CacheCleanupResult(id,
                outcome.success ? CacheCleanupStatus.COMPLETED : CacheCleanupStatus.PARTIAL,
                before.bytes(), after.bytes(), deleted, skipped, outcome.warnings);
    }

    private static Outcome executeCleanup(CacheModuleId id, CacheCleanupMode mode) {
        File cache = AppContext.current().context().getCacheDir();
        long limit = CachePolicyStore.getLimit(id);
        long retention = CachePolicyStore.getRetentionDays() * 24L * 60L * 60L * 1000L;
        boolean now = explicitRequest(mode);
        return switch (id) {
            case EXO -> outcome(clearOwner("exo"));
            case MPV_HLS -> outcome(CacheHooks.clearMpvHlsCache());
            case MPV_DEMUXER -> clearTree(new File(cache, "mpv-demuxer-cache"));
            case MPV_RUNTIME -> clearTrees(new File(cache, "mpv_lut_shaders"), new File(cache, "fontconfig"));
            case GLIDE -> {
                CacheHooks.clearGlideDiskCache();
                yield new Outcome(true, List.of());
            }
            case PLUGIN_SCRIPTS -> clearPluginCache(explicitRetention(mode, retention),
                    Set.copyOf(CacheHooks.activePluginKeys()));
            case TEMP_FILES -> clearTemporaryFiles(cache, explicitRetention(mode, TEMP_RETENTION_MS), limit,
                    CacheHooks.isUpdating(), System.currentTimeMillis());
            case DIAGNOSTIC_LOGS -> outcome(clearDiagnosticLogs());
            case HTTP_RESPONSE -> outcome(com.github.catvod.net.OkHttp.evictHttpCache());
            case LEGACY_FILES -> clearLegacyPaths(cache, mode);
            // Owner-managed and deliberately unreported: a cleanup must not guess at caches whose
            // owner is unknown, so this module is only ever measured. The full sweep is the one
            // caller that may remove it, because that is its documented job.
            case UNCLASSIFIED -> new Outcome(true, List.of());
        };
    }

    /**
     * True when the user asked for exactly these files (the per-row button, or the settings row's
     * "clear everything" tap).
     *
     * <p>An explicit request ignores the age windows a tiered or automatic run keeps. That rule
     * already applied to the legacy paths, and the temporary-file row was the one module that
     * missed it: the row reported freshly written {@code webhtv-*.zip} / {@code update.apk}
     * leftovers, the button applied the 24-hour retention meant for background runs, and the result
     * was "released nothing, deleted 0 files" with the reported files still on disk. Files a
     * running transfer is using stay protected in every mode.</p>
     */
    static boolean explicitRequest(CacheCleanupMode mode) {
        return mode == CacheCleanupMode.MODULE || mode == CacheCleanupMode.FULL
                || mode == CacheCleanupMode.CONVERGE;
    }

    /**
     * The age window a deletion helper is handed: an explicit request keeps nothing back, a tiered
     * or automatic run keeps the background window.
     *
     * <p>Every age-windowed module funnels through this single expression so the rule can be
     * verified without an Android runtime and can not be re-broken at one call site. That is
     * exactly how the temporary-file row came to report files it would not delete: the row's own
     * button passed the 24-hour window meant for background runs.</p>
     */
    static long explicitRetention(CacheCleanupMode mode, long backgroundRetentionMs) {
        return explicitRequest(mode) ? 0L : backgroundRetentionMs;
    }

    /**
     * Clears exactly the paths the legacy rule table reports.
     *
     * <p>The previous implementation measured an inverted orphan tree and then deleted only
     * {@code restore-legacy}, so the module could report megabytes it would never remove. Both
     * sides now iterate the same rule table.</p>
     *
     * <p>A MODULE-level clean (the per-row button) means "remove this legacy path now" and ignores
     * the retention window; the tiered L1/L3 runs keep the 7-day age guard so an upgrade never
     * deletes a staging directory that the current process is still using.</p>
     */
    private static Outcome clearLegacyPaths(File cache, CacheCleanupMode mode) {
        long retentionMs = explicitRetention(mode, LEGACY_RETENTION_MS);
        boolean success = true;
        ArrayList<String> warnings = new ArrayList<>();
        for (CacheLegacyRules.Rule rule : CacheLegacyRules.rules()) {
            Outcome result = clearTree(new File(cache, rule.name()), retentionMs);
            success &= result.success();
            warnings.addAll(result.warnings());
        }
        return new Outcome(success, warnings);
    }

    /**
     * Deletes the diagnostic log family through its owner.
     *
     * <p>{@code DebugLogStore.clear()} also drops the in-memory buffer and re-opens collection, so
     * the next log line recreates the file. Deleting the files directly would leave the writer
     * pointing at removed descriptors.</p>
     */
    private static boolean clearDiagnosticLogs() {
        try {
            DebugLogStore.clear();
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * Removes the cache-root temporary family.
     *
     * <p>Every input is passed in instead of being re-read, so the clock and the transfer state that
     * decide a deletion can be verified without an Android runtime, and the reporting call and the
     * deleting call can never disagree about them.</p>
     */
    static Outcome clearTemporaryFiles(File cache, long retentionMs, long limitBytes,
                                       boolean updaterDownloading, long now) {
        File[] files = cache == null ? null : cache.listFiles(File::isFile);
        if (files == null) return new Outcome(false, List.of("cache root unreadable"));
        boolean success = true;
        ArrayList<String> warnings = new ArrayList<>();
        ArrayList<File> remaining = new ArrayList<>();
        TemporaryFamily family = temporaryFamily(cache);
        for (File file : files) {
            String name = file.getName();
            if (!family.matches(name)) continue;
            if (!isExpired(file, now, retentionMs)
                    || CacheTempFilePolicy.isInUse(name, updaterDownloading)) {
                remaining.add(file);
                continue;
            }
            if (!file.delete()) {
                success = false;
                warnings.add("delete failed: " + name);
            }
        }
        success &= CacheRetentionManager.enforceFileLimit(cache, remaining, limitBytes,
                TEMP_MINIMUM_AGE_MS, now);
        return new Outcome(success, warnings);
    }

    private static Outcome clearPluginCache(long retentionMs, Set<String> activeKeys) {
        File cache = AppContext.current().context().getCacheDir();
        boolean success = true;
        ArrayList<String> warnings = new ArrayList<>();
        success &= deleteExpiredPluginFiles(new File(cache, "jar"), ".jar", activeKeys, retentionMs, warnings);
        success &= deleteExpiredPluginFiles(new File(cache, "py"), ".py", activeKeys, retentionMs, warnings);
        success &= deleteExpiredPluginFiles(new File(cache, "js"), ".js", activeKeys, retentionMs, warnings);
        return new Outcome(success, warnings);
    }

    private static boolean deleteExpiredPluginFiles(File root, String suffix, Set<String> activeKeys,
                                                    long retentionMs, List<String> warnings) {
        if (!root.isDirectory()) return true;
        File[] files = root.listFiles(File::isFile);
        if (files == null) return false;
        long now = System.currentTimeMillis();
        boolean success = true;
        for (File file : files) {
            String name = file.getName();
            if (!name.endsWith(suffix)) continue;
            String key = name.substring(0, name.length() - suffix.length());
            if (activeKeys.contains(key) || !isExpired(file, now, retentionMs)) continue;
            if (!file.delete()) {
                success = false;
                warnings.add("delete failed: " + name);
            }
        }
        return success;
    }

    /**
     * Clears a tree, optionally keeping entries newer than {@code retentionMs}.
     *
     * <p>{@code retentionMs <= 0} removes the whole tree; a positive value removes only entries
     * last modified before the cutoff.</p>
     */
    private static Outcome clearTree(File root, long retentionMs) {
        if (root == null || !root.exists()) return new Outcome(true, List.of());
        if (retentionMs <= 0) return clearTree(root);
        long cutoff = System.currentTimeMillis() - retentionMs;
        ArrayList<String> warnings = new ArrayList<>();
        boolean success = deleteAged(root, cutoff, warnings);
        return new Outcome(success, warnings);
    }

    private static boolean deleteAged(File file, long cutoff, List<String> warnings) {
        if (file == null || !file.exists()) return true;
        if (CachePathSafety.isSymbolicLink(file)) {
            warnings.add("symbolic link skipped: " + file.getName());
            return true;
        }
        boolean success = true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                warnings.add("unreadable directory: " + file.getName());
                return false;
            }
            for (File child : children) success &= deleteAged(child, cutoff, warnings);
        }
        if (file.lastModified() >= cutoff) return success;
        if (!file.delete()) {
            warnings.add("delete failed: " + file.getName());
            return false;
        }
        return success;
    }

    private static Outcome clearTrees(File... roots) {
        boolean success = true;
        ArrayList<String> warnings = new ArrayList<>();
        for (File root : roots) {
            Outcome result = clearTree(root);
            success &= result.success;
            warnings.addAll(result.warnings);
        }
        return new Outcome(success, warnings);
    }

    private static Outcome clearTree(File root) {
        if (root == null || !root.exists()) return new Outcome(true, List.of());
        ArrayList<String> warnings = new ArrayList<>();
        boolean success = deleteTree(root, warnings);
        return new Outcome(success, warnings);
    }

    private static boolean deleteTree(File file, List<String> warnings) {
        if (file == null || !file.exists()) return true;
        if (CachePathSafety.isSymbolicLink(file)) {
            warnings.add("symbolic link skipped: " + file.getName());
            return true;
        }
        if (PROTECTED_NAMES.contains(file.getName())) {
            warnings.add("protected file skipped: " + file.getName());
            return true;
        }
        boolean success = true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                warnings.add("unreadable directory: " + file.getName());
                return false;
            }
            for (File child : children) success &= deleteTree(child, warnings);
        }
        if (file.exists() && !file.delete()) {
            warnings.add("delete failed: " + file.getName());
            return false;
        }
        return success;
    }

    private static boolean isExpired(File file, long now, long retentionMs) {
        long modified = file.lastModified();
        return retentionMs <= 0 || modified > 0 && now - modified >= retentionMs;
    }

    /**
     * Builds the temporary-file candidate set from the registry definition of the
     * {@link CacheModuleId#TEMP_FILES} module, so cleanup can delete exactly the same family the
     * inventory reports ("reported is what gets deleted"). The previous hand-rolled prefix list
     * skipped {@code .zip}/{@code .log} siblings the registry counts and re-invented the naming
     * scheme in two places.
     */
    static TemporaryFamily temporaryFamily(File cache) {
        HashSet<String> suffixes = new HashSet<>();
        HashSet<String> excludeNames = new HashSet<>();
        for (CacheModule module : CacheModuleRegistry.modules(cache)) {
            if (module.id() != CacheModuleId.TEMP_FILES) continue;
            for (CacheRoot root : module.roots()) {
                suffixes.addAll(root.includeSuffixes());
                excludeNames.addAll(root.excludeNames());
            }
        }
        return new TemporaryFamily(suffixes, excludeNames);
    }

    /**
     * A candidate set over the cache-root temporary files, derived from the registry.
     */
    record TemporaryFamily(Set<String> suffixes, Set<String> excludeNames) {

        boolean matches(String name) {
            if (name == null || excludeNames.contains(name)) return false;
            for (String suffix : suffixes) if (name.endsWith(suffix)) return true;
            return false;
        }
    }

    private static CacheMeasurement measure(CacheModuleId id) {
        CacheModule module = CacheInventory.find(id);
        return module == null ? CacheMeasurement.unavailable(id, "unknown module")
                : CacheInventory.measure(module, Long.MAX_VALUE);
    }

    private static CacheCleanupResult aggregate(List<CacheCleanupResult> results) {
        if (results.isEmpty()) return new CacheCleanupResult(null, CacheCleanupStatus.NOT_ALLOWED,
                0, 0, 0, 0, List.of("empty results"));
        long before = 0, after = 0, deleted = 0, skipped = 0;
        ArrayList<String> warnings = new ArrayList<>();
        for (CacheCleanupResult result : results) {
            before += result.bytesBefore();
            after += result.bytesAfter();
            deleted += result.deletedFiles();
            skipped += result.skippedFiles();
            warnings.addAll(result.warnings());
        }
        CacheCleanupStatus status = results.stream().anyMatch(r -> r.status() == CacheCleanupStatus.CANCELLED)
                ? CacheCleanupStatus.CANCELLED
                : results.stream().anyMatch(r -> r.status() == CacheCleanupStatus.FAILED)
                ? CacheCleanupStatus.FAILED
                : results.stream().anyMatch(r -> r.status() == CacheCleanupStatus.DEFERRED
                || r.status() == CacheCleanupStatus.PARTIAL)
                ? CacheCleanupStatus.PARTIAL
                : results.stream().allMatch(r -> r.status() == CacheCleanupStatus.NOT_ALLOWED)
                ? CacheCleanupStatus.NOT_ALLOWED : CacheCleanupStatus.COMPLETED;
        return new CacheCleanupResult(results.get(0).id(), status, before, after, deleted, skipped, warnings);
    }

    private static Outcome outcome(boolean success) {
        return new Outcome(success, success ? List.of() : List.of("owner cleanup failed"));
    }

    /**
     * Bytes and files of one measurement, kept local so the full-clean progress does not depend on
     * a module id it does not have.
     */
    private record CacheUsage(long bytes, long files) {
    }

    record Outcome(boolean success, List<String> warnings) {
    }
}
