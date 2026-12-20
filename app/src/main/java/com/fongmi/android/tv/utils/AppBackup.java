package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.core.ConfigHooks;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Backup;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Local;
import com.github.catvod.utils.Path;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.lang.reflect.Type;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class AppBackup {

    public static final String PREFIX = "bak-";
    public static final String SUFFIX = ".zip";

    private static final String LEGACY_PREFIX = "webhtv-backup-";

    // 带秒：同一分钟内连做两次备份不再同名互相覆盖。旧的分钟级文件名仍可识别/恢复，
    // 排序键是字符串比较，旧名（HHmm）与新名（HHmmss）同分钟时旧名排在前面，顺序仍正确。
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
    private static final String PARTIAL_MARK = "-partial";
    private static final String PRE_RESTORE_MARK = "-pre-restore";
    private static final String PRE_RESTORE_TEMP_FILE = ".pre-restore.tmp";
    private static final String DATA = "backup.json";
    private static final String MANIFEST = "manifest.json";
    private static final String SHARED = "shared-files.zip";
    private static final String LOGIN = "login-state.zip";
    // 源数据段：各站点 self.local 的全部键值（spider_local_* prefs）。
    // 可能含登录态，按凭据级处理：默认不写、手动勾选才写、自动备份永不写；
    // 旧备份无此段，恢复时不触碰本机现有源数据。
    private static final String SPIDER_LOCAL = "spider-local.json";
    private static final String APP_FILES = "app-files/";
    private static final int BUFFER_SIZE = 128 * 1024;
    // 恢复上限：防损坏/恶意 zip 撑爆内存或磁盘（正常备份远小于此）
    private static final long MAX_ENTRY_BYTES = 256L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 1024L * 1024 * 1024;

    private AppBackup() {
    }

    public static String fileName() {
        return fileName(false);
    }

    public static String fileName(boolean partial) {
        return PREFIX + LocalDateTime.now().format(STAMP) + (partial ? PARTIAL_MARK : "") + SUFFIX;
    }

    /** 恢复前自动快照的文件名：仍是普通备份名，恢复列表里能直接选它回滚。 */
    public static String preRestoreFileName() {
        return PREFIX + LocalDateTime.now().format(STAMP) + PRE_RESTORE_MARK + SUFFIX;
    }

    /**
     * 目录内不重名的备份文件名：同秒连做两次备份时给后一份加 -2、-3…，
     * 不覆盖已有备份。序号加在时间戳后、-partial/-pre-restore 标记前，
     * 排序键仍按时间先后（同秒的 -2 排在下一秒之前）。
     */
    public static String uniqueFileName(File directory, boolean partial) {
        return uniqueName(directory, PREFIX + LocalDateTime.now().format(STAMP), partial ? PARTIAL_MARK : "");
    }

    private static String uniqueName(File directory, String base, String mark) {
        String name = base + mark + SUFFIX;
        for (int i = 2; directory != null && new File(directory, name).exists(); i++) {
            name = base + "-" + i + mark + SUFFIX;
        }
        return name;
    }

    public static boolean isBackup(File file) {
        if (file == null || !file.isFile()) return false;
        String name = file.getName();
        return isBackupZipName(name) || (name.endsWith(".bk.gz") && (name.startsWith("tv-") || name.startsWith("WebHomeTV-")));
    }

    public static boolean isBackupZipName(String name) {
        return hasBackupPrefix(name) && name.endsWith(SUFFIX);
    }

    public static boolean isPartialBackupName(String name) {
        return isBackupZipName(name) && name.endsWith(PARTIAL_MARK + SUFFIX);
    }

    public static boolean isPreRestoreBackupName(String name) {
        return isBackupZipName(name) && name.endsWith(PRE_RESTORE_MARK + SUFFIX);
    }

    public static boolean isBackupManifestName(String name) {
        return hasBackupPrefix(name) && name.endsWith(".json");
    }

    public static String backupSortKey(String name) {
        if (!isBackupZipName(name)) return "";
        int prefixLength = name.startsWith(PREFIX) ? PREFIX.length() : LEGACY_PREFIX.length();
        String key = name.substring(prefixLength, name.length() - SUFFIX.length());
        if (key.endsWith(PRE_RESTORE_MARK)) key = key.substring(0, key.length() - PRE_RESTORE_MARK.length());
        if (key.endsWith(PARTIAL_MARK)) key = key.substring(0, key.length() - PARTIAL_MARK.length());
        return key;
    }

    public static int compareBackupNames(String left, String right) {
        int timestamp = backupSortKey(left).compareToIgnoreCase(backupSortKey(right));
        if (timestamp != 0) return timestamp;
        return Boolean.compare(isPartialBackupName(right), isPartialBackupName(left));
    }

    private static boolean hasBackupPrefix(String name) {
        return name != null && (name.startsWith(PREFIX) || name.startsWith(LEGACY_PREFIX));
    }

    public static CreatedBackup createTempResult(Progress progress) throws IOException {
        File file = File.createTempFile(PREFIX, SUFFIX, Path.cache());
        return new CreatedBackup(file, create(file, progress));
    }

    public static CreateResult create(File target) throws IOException {
        return create(target, null);
    }

    /** 默认不含凭据与源数据：自动备份、更新前备份都走这里。 */
    public static CreateResult create(File target, Progress progress) throws IOException {
        return create(target, progress, false, false);
    }

    public static CreateResult create(File target, Progress progress, boolean includeCredentials) throws IOException {
        return create(target, progress, includeCredentials, false);
    }

    /**
     * includeCredentials / includeSpiderLocal 只由手动备份的勾选传入
     * （默认都不勾）：为 true 才写入凭据偏好、疑似凭据的共享文件与
     * 源数据段（spider-local.json）；为 false 时都不进包。恢复不看
     * 这两个开关：备份里有什么就恢复什么，没有源数据段就不触碰本机源数据。
     * 唯一例外是恢复前快照：来备份含源数据段时快照也带上，否则恢复
     * 失败后无从回滚源数据（见 createPreRestoreSnapshot）。
     */
    public static synchronized CreateResult create(File target, Progress progress, boolean includeCredentials, boolean includeSpiderLocal) throws IOException {
        SyncFiles.Archive shared = null;
        try {
            notifyProgress(progress, "整理数据库和设置", 5, 0, 0);
            Backup backup = Backup.create(includeCredentials);
            if (backup.getConfig().isEmpty()) throw new IOException("没有可备份的接口配置");
            notifyProgress(progress, "整理共享数据文件", 15, 0, 0);
            StringBuilder warning = new StringBuilder();
            int customCspSourceFiles = 0;
            int customCspFiles = 0;
            try {
                customCspSourceFiles = SyncFiles.countFiles(SyncFiles.CUSTOM_CSP_PATH, !includeCredentials);
                shared = SyncFiles.createArchive(SyncFiles.getPaths(SyncFiles.DEFAULT_PATHS), !includeCredentials);
                customCspFiles = SyncFiles.countArchiveFiles(shared == null ? null : shared.getFile(), SyncFiles.CUSTOM_CSP_PATH);
                if (customCspFiles < customCspSourceFiles) appendWarning(warning, "站点注入文件未完整写入备份");
            } catch (Throwable e) {
                if (shared != null) shared.delete();
                shared = null;
                appendWarning(warning, "共享数据文件未写入备份");
                SpiderDebug.log("backup", "shared archive warning error=%s", e.getMessage());
                SpiderDebug.log("backup", e);
            }
            notifyProgress(progress, includeCredentials || includeSpiderLocal ? "整理凭据与源数据" : "跳过凭据与源数据", 30, shared == null ? 0 : shared.getZipSize(), 0);
            byte[] spiderLocalData = null;
            int spiderLocalSites = 0;
            if (includeSpiderLocal) {
                try {
                    Map<String, Map<String, String>> spiderLocal = Local.snapshotAll();
                    spiderLocalData = spiderLocalJson(spiderLocal).getBytes(StandardCharsets.UTF_8);
                    spiderLocalSites = spiderLocal.size();
                } catch (Throwable e) {
                    // 勾了却没写进去必须显式警告并标 partial，不能静默缺段。
                    // 只记错误信息，绝不打印源数据内容（可能含登录态）。
                    appendWarning(warning, "源数据未写入备份");
                    SpiderDebug.log("backup", "spider local snapshot warning error=%s", e.getMessage());
                }
            }
            String warningText = warning.toString();
            byte[] data = backup.toString().getBytes(StandardCharsets.UTF_8);
            byte[] manifest = manifest(shared, customCspSourceFiles, customCspFiles, warningText, includeCredentials, spiderLocalData != null, spiderLocalSites).getBytes(StandardCharsets.UTF_8);
            long total = data.length + manifest.length + appFilesSize(Path.files(), Path.files());
            if (spiderLocalData != null) total += spiderLocalData.length;
            if (shared != null) total += shared.getFile().length();
            Counter counter = new Counter(total, progress);
            try (ZipOutputStream output = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(Path.create(target)), BUFFER_SIZE))) {
                addBytes(output, DATA, data, counter);
                addBytes(output, MANIFEST, manifest, counter);
                if (spiderLocalData != null) addBytes(output, SPIDER_LOCAL, spiderLocalData, counter);
                if (shared != null) addFile(output, SHARED, shared.getFile(), counter);
                addAppFiles(output, Path.files(), Path.files(), counter);
            }
            notifyProgress(progress, warningText.isEmpty() ? "备份完成" : "备份完成，但部分数据未写入", 100, target.length(), target.length());
            SpiderDebug.log("backup", "create complete file=%s size=%d warning=%s", target.getAbsolutePath(), target.length(), warningText);
            return new CreateResult(warningText);
        } catch (Throwable e) {
            Path.clear(target);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e);
        } finally {
            if (shared != null) shared.delete();
        }
    }

    /**
     * 恢复前把当前状态自动备份一份到备份目录（Path.tv()，恢复列表可见），
     * 只保留最新一份，旧的 pre-restore 快照在新快照落盘后删除。
     * 先写临时文件再改名，中途失败不会把上一份好快照冲掉。
     * 快照是尽力而为：当前没有可备份配置（例如全新安装第一次恢复）时
     * create() 会抛错，此时返回 null 并继续恢复，不阻断用户。
     */
    private static File createPreRestoreSnapshot(File source, Progress progress, boolean includeSpiderLocal) {
        File directory = Path.tv();
        File temporary = new File(directory, PRE_RESTORE_TEMP_FILE);
        try {
            notifyProgress(progress, "恢复前自动备份当前数据", 48, 0, 0);
            // 来备份含源数据段时快照必须也含：恢复会整体替换源数据，
            // 快照不带就等于失败后回滚不回源数据。凭据仍按既有决定不进快照。
            CreateResult result = create(temporary, null, false, includeSpiderLocal);
            String base = PREFIX + LocalDateTime.now().format(STAMP);
            File target = new File(directory, uniqueName(directory, base, PRE_RESTORE_MARK));
            if (!temporary.renameTo(target)) throw new IOException("Unable to publish pre-restore snapshot: " + target.getAbsolutePath());
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    // 正在恢复的源文件本身可能就是上一份快照（回滚场景），
                    // 不能在恢复完成前把它删掉，否则恢复失败就无路可退。
                    if (!file.equals(target) && !sameFile(file, source) && isPreRestoreBackupName(file.getName())) Path.clear(file);
                }
            }
            SpiderDebug.log("backup", "pre-restore snapshot file=%s size=%d warning=%s", target.getAbsolutePath(), target.length(), result.warning);
            return target;
        } catch (Throwable e) {
            Path.clear(temporary);
            SpiderDebug.log("backup", "pre-restore snapshot failed error=%s", e.getMessage());
            SpiderDebug.log("backup", e);
            return null;
        }
    }

    private static boolean sameFile(File left, File right) {
        if (left == null || right == null) return false;
        try {
            return left.getCanonicalFile().equals(right.getCanonicalFile());
        } catch (IOException e) {
            return left.getAbsoluteFile().equals(right.getAbsoluteFile());
        }
    }

    /** 恢复失败且有恢复前快照时，把快照位置提示给用户（可从恢复列表选它回滚）。 */
    private static void notifyRestoreFailed(File snapshot) {
        if (snapshot == null) return;
        String path = snapshot.getAbsolutePath();
        App.post(() -> Notify.show(ResUtil.getString(R.string.restore_failed_snapshot, path)));
    }

    public static RestoreResult restore(File source) throws IOException {
        return restore(source, null);
    }

    public static synchronized RestoreResult restore(File source, Progress progress) throws IOException {
        long sourceSize = source == null ? 0 : source.length();
        notifyProgress(progress, "读取备份文件", 5, sourceSize, sourceSize);
        if (!isZip(source)) return restoreLegacy(source, progress);
        File shared = null;
        File login = null;
        File snapshot = null;
        // app-files 先落临时暂存目录，校验通过才搬进正式目录：
        // 选错/损坏的 zip 不会先覆盖现状再报错。
        File staging = new File(Path.cache(), "restore-staging-" + System.currentTimeMillis());
        String json = "";
        String manifestJson = "";
        String spiderLocalJson = null;
        int stagedFiles = 0;
        long[] total = {0};
        byte[] buffer = new byte[BUFFER_SIZE];
        try {
            try (ZipInputStream input = new ZipInputStream(new BufferedInputStream(new FileInputStream(source), BUFFER_SIZE))) {
                ZipEntry entry;
                while ((entry = input.getNextEntry()) != null) {
                    String name = safe(entry.getName());
                    if (name.isEmpty() || entry.isDirectory()) {
                        input.closeEntry();
                        continue;
                    }
                    if (DATA.equals(name)) {
                        json = new String(readEntry(input, buffer, total), StandardCharsets.UTF_8);
                    } else if (MANIFEST.equals(name)) {
                        manifestJson = new String(readEntry(input, buffer, total), StandardCharsets.UTF_8);
                    } else if (SPIDER_LOCAL.equals(name)) {
                        spiderLocalJson = new String(readEntry(input, buffer, total), StandardCharsets.UTF_8);
                    } else if (SHARED.equals(name)) {
                        shared = extractTemp(input, "webhtv-shared-restore-", buffer, total);
                    } else if (LOGIN.equals(name)) {
                        drainEntry(input, buffer, total);
                    } else if (name.startsWith(APP_FILES)) {
                        String relative = safe(name.substring(APP_FILES.length()));
                        if (!relative.isEmpty()) {
                            File target = new File(staging, relative).getCanonicalFile();
                            if (inside(staging.getCanonicalFile(), target)) {
                                copyEntry(input, target, buffer, total);
                                stagedFiles++;
                            }
                        }
                    } else {
                        drainEntry(input, buffer, total);
                    }
                    input.closeEntry();
                }
            }
            notifyProgress(progress, "校验备份内容", 45, sourceSize, sourceSize);
            Backup backup = Backup.objectFrom(json);
            if (backup.getConfig().isEmpty()) throw new IOException("备份缺少接口配置数据");
            // 源数据段先解析校验：损坏/非法时在改动任何现状之前整体失败，
            // 不留恢复了一半的状态。旧备份无此段为 null，恢复不触碰源数据。
            Map<String, Map<String, String>> spiderLocal = spiderLocalJson == null ? null : parseSpiderLocal(spiderLocalJson);
            String warning = validateManifest(manifestJson, shared, backup, spiderLocal != null);
            StringBuilder restoreWarning = new StringBuilder(warning);
            // 校验通过、真正改动现状之前，先给当前状态留一份可回滚的快照
            snapshot = createPreRestoreSnapshot(source, progress, spiderLocal != null);
            // 校验通过，暂存的 app-files 才落位
            int appFiles = stagedFiles == 0 ? 0 : moveStaged(staging, Path.files());
            notifyProgress(progress, "恢复共享数据文件", 55, sourceSize, sourceSize);
            int sharedFiles = 0;
            try {
                sharedFiles = shared == null ? 0 : SyncFiles.restoreArchive(shared);
            } catch (Throwable e) {
                appendWarning(restoreWarning, "共享数据文件未能完整恢复");
                SpiderDebug.log("backup", "shared restore warning error=%s", e.getMessage());
            }
            int loginFiles = 0;
            notifyProgress(progress, "恢复数据库和设置", 85, sourceSize, sourceSize);
            backup.restore();
            int spiderLocalSites = 0;
            if (spiderLocal != null) {
                try {
                    // 整体替换且事务安全：先快照、失败回滚（见 Local.replaceAll），
                    // 失败时本机源数据保持原样，只警告不推翻已恢复的其余数据。
                    Local.replaceAll(spiderLocal);
                    spiderLocalSites = spiderLocal.size();
                } catch (Throwable e) {
                    appendWarning(restoreWarning, "源数据未能恢复");
                    SpiderDebug.log("backup", "spider local restore warning error=%s", e.getMessage());
                }
            }
            reload();
            if (restoreWarning.length() > 0) restoreWarning.append("，其余可用数据已恢复");
            String warningText = restoreWarning.toString();
            notifyProgress(progress, warningText.isEmpty() ? "恢复完成" : "恢复完成，但部分数据缺失", 100, sourceSize, sourceSize);
            SpiderDebug.log("backup", "restore complete shared=%d login=%d app=%d spiderLocalSites=%d warning=%s", sharedFiles, loginFiles, appFiles, spiderLocalSites, warningText);
            return new RestoreResult(sharedFiles, loginFiles, appFiles, spiderLocalSites, false, warningText);
        } catch (Throwable e) {
            notifyRestoreFailed(snapshot);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e);
        } finally {
            Path.clear(shared);
            Path.clear(login);
            deleteTree(staging);
        }
    }

    private static int moveStaged(File staging, File root) throws IOException {
        int[] count = {0};
        moveStaged(staging, staging, root, count);
        return count[0];
    }

    private static void moveStaged(File staging, File file, File root, int[] count) throws IOException {
        File[] children = file.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                moveStaged(staging, child, root, count);
                continue;
            }
            String relative = staging.toPath().relativize(child.toPath()).toString();
            File target = new File(root, relative).getCanonicalFile();
            if (!inside(root.getCanonicalFile(), target)) continue;
            Path.create(target);
            if (!child.renameTo(target)) {
                try (FileInputStream input = new FileInputStream(child);
                     BufferedOutputStream output = new BufferedOutputStream(new FileOutputStream(target), BUFFER_SIZE)) {
                    byte[] buffer = new byte[BUFFER_SIZE];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                }
            }
            count[0]++;
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        Path.clear(file);
    }

    private static void checkLimit(long chunk, long[] entryTotal, long[] total) throws IOException {
        entryTotal[0] += chunk;
        total[0] += chunk;
        if (entryTotal[0] > MAX_ENTRY_BYTES) throw new IOException("备份条目过大，疑似损坏文件");
        if (total[0] > MAX_TOTAL_BYTES) throw new IOException("备份解压总量过大，疑似损坏文件");
    }

    private static RestoreResult restoreLegacy(File source, Progress progress) throws IOException {
        File restore = Path.cache("restore-legacy");
        File snapshot = null;
        try {
            FileUtil.gzipDecompress(source, restore);
            Backup backup = Backup.objectFrom(Path.read(restore));
            if (backup.getConfig().isEmpty()) throw new IOException("旧备份文件无有效配置数据");
            // 旧版备份无源数据段：快照不带、恢复不触碰本机源数据
            snapshot = createPreRestoreSnapshot(source, progress, false);
            notifyProgress(progress, "恢复旧版数据库和设置", 75, source.length(), source.length());
            backup.restore();
            reload();
            notifyProgress(progress, "恢复完成", 100, source.length(), source.length());
            return new RestoreResult(0, 0, 0, 0, true, "");
        } catch (Throwable e) {
            notifyRestoreFailed(snapshot);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e);
        } finally {
            Path.clear(restore);
        }
    }

    private static void reload() {
        ConfigHooks.reloadConfigsAfterRestore();
        ConfigEvent.common();
        RefreshEvent.keep();
        RefreshEvent.history();
        RefreshEvent.home();
    }

    private static String manifest(SyncFiles.Archive shared, int customCspSourceFiles, int customCspFiles, String warning, boolean credentialsIncluded, boolean spiderLocalIncluded, int spiderLocalSites) {
        JsonObject object = new JsonObject();
        object.addProperty("app", "WebHTV");
        object.addProperty("version", 3);
        object.addProperty("createdAt", System.currentTimeMillis());
        // 仅供人查看/排查：恢复不依赖它，旧备份无此字段照常恢复其中凭据
        object.addProperty("credentialsIncluded", credentialsIncluded);
        // 源数据段是否实际写入与站点数（不含内容）：恢复校验靠它发现缺段，
        // 旧备份无此字段按未包含处理，不警告、不触碰本机源数据
        object.addProperty("spiderLocalIncluded", spiderLocalIncluded);
        object.addProperty("spiderLocalSites", spiderLocalSites);
        object.addProperty("sharedFiles", shared == null ? 0 : shared.getCount());
        object.addProperty("loginStateFiles", 0);
        object.addProperty("customCspSourceFiles", customCspSourceFiles);
        object.addProperty("customCspFiles", customCspFiles);
        object.addProperty("warning", warning == null ? "" : warning);
        return App.gson().toJson(object);
    }

    private static String validateManifest(String text, File shared, Backup backup, boolean spiderLocalPresent) {
        if (text == null || text.isEmpty()) return "";
        JsonObject object;
        try {
            object = App.gson().fromJson(text, JsonObject.class);
        } catch (Throwable e) {
            SpiderDebug.log("backup", "manifest parse warning error=%s", e.getMessage());
            return "备份清单损坏";
        }
        if (object == null || integer(object, "version") < 3) return "";
        StringBuilder warning = new StringBuilder(string(object, "warning"));
        if (bool(object, "spiderLocalIncluded") && !spiderLocalPresent) appendWarning(warning, "源数据不完整");
        int expectedCustomCsp = Math.max(integer(object, "customCspSourceFiles"), integer(object, "customCspFiles"));
        try {
            int actualCustomCsp = SyncFiles.countArchiveFiles(shared, SyncFiles.CUSTOM_CSP_PATH);
            if (actualCustomCsp < expectedCustomCsp) appendWarning(warning, "站点注入文件不完整");
        } catch (Throwable e) {
            appendWarning(warning, "站点注入文件无法校验");
        }
        if (warning.length() > 0) SpiderDebug.log("backup", "restore manifest warning=%s", warning);
        return warning.toString();
    }

    private static void appendWarning(StringBuilder builder, String message) {
        if (builder.length() > 0) builder.append("、");
        builder.append(message);
    }

    private static int integer(JsonObject object, String key) {
        try {
            return object.has(key) ? Math.max(0, object.get(key).getAsInt()) : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    private static String string(JsonObject object, String key) {
        try {
            return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : "";
        } catch (Throwable e) {
            return "";
        }
    }

    private static boolean bool(JsonObject object, String key) {
        try {
            return object.has(key) && object.get(key).isJsonPrimitive() && object.get(key).getAsBoolean();
        } catch (Throwable e) {
            return false;
        }
    }

    /** 源数据段编码：{spider_local_<hash>: {键: 值}}，值即 self.local 存的 JSON 文本。 */
    static String spiderLocalJson(Map<String, Map<String, String>> spiderLocal) {
        return new Gson().toJson(spiderLocal);
    }

    /**
     * 源数据段解码并校验。任何损坏/非法都抛错，由恢复流程在改动现状
     * 之前整体失败；错误信息不带段内容（可能含登录态）。
     */
    static Map<String, Map<String, String>> parseSpiderLocal(String json) throws IOException {
        if (json == null || json.isBlank()) throw new IOException("备份源数据段损坏");
        Type type = new TypeToken<Map<String, Map<String, String>>>() {}.getType();
        Map<String, Map<String, String>> spiderLocal;
        try {
            spiderLocal = new Gson().fromJson(json, type);
        } catch (Throwable e) {
            throw new IOException("备份源数据段损坏");
        }
        try {
            Local.validateSnapshot(spiderLocal);
        } catch (IllegalArgumentException e) {
            throw new IOException("备份源数据段损坏");
        }
        return spiderLocal;
    }

    private static void addAppFiles(ZipOutputStream output, File root, File file, Counter counter) throws IOException {
        if (file == null || !file.exists() || skipAppFile(root, file)) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) addAppFiles(output, root, child, counter);
            return;
        }
        if (!file.isFile()) return;
        String relative = root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/');
        addFile(output, APP_FILES + relative, file, counter);
    }

    private static long appFilesSize(File root, File file) {
        if (file == null || !file.exists() || skipAppFile(root, file)) return 0;
        if (file.isFile()) return file.length();
        long size = 0;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) size += appFilesSize(root, child);
        return size;
    }

    private static boolean skipAppFile(File root, File file) {
        String relative = root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/');
        if (relative.isEmpty()) return false;
        String first = relative.contains("/") ? relative.substring(0, relative.indexOf('/')) : relative;
        if ("mpv".equals(first)) return "mpv/subfont.ttf".equalsIgnoreCase(relative);
        if (first.startsWith("wallpaper_") && !"wallpaper_cache".equals(first)) return false;
        return true;
    }

    private static void addBytes(ZipOutputStream output, String name, byte[] data, Counter counter) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(System.currentTimeMillis());
        output.putNextEntry(entry);
        output.write(data);
        output.closeEntry();
        counter.add(data.length);
    }

    private static void addFile(ZipOutputStream output, String name, File file, Counter counter) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(file.lastModified());
        output.putNextEntry(entry);
        byte[] buffer = new byte[BUFFER_SIZE];
        try (FileInputStream input = new FileInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                counter.add(read);
            }
        }
        output.closeEntry();
    }

    private static byte[] readEntry(ZipInputStream input, byte[] buffer, long[] total) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        long[] entryTotal = {0};
        int read;
        while ((read = input.read(buffer)) != -1) {
            checkLimit(read, entryTotal, total);
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static void drainEntry(ZipInputStream input, byte[] buffer, long[] total) throws IOException {
        long[] entryTotal = {0};
        int read;
        while ((read = input.read(buffer)) != -1) checkLimit(read, entryTotal, total);
    }

    private static File extractTemp(ZipInputStream input, String prefix, byte[] buffer, long[] total) throws IOException {
        File file = File.createTempFile(prefix, ".zip", Path.cache());
        long[] entryTotal = {0};
        try (FileOutputStream output = new FileOutputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                checkLimit(read, entryTotal, total);
                output.write(buffer, 0, read);
            }
        }
        return file;
    }

    private static void copyEntry(ZipInputStream input, File target, byte[] buffer, long[] total) throws IOException {
        long[] entryTotal = {0};
        try (BufferedOutputStream output = new BufferedOutputStream(new FileOutputStream(Path.create(target)), BUFFER_SIZE)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                checkLimit(read, entryTotal, total);
                output.write(buffer, 0, read);
            }
        }
    }

    private static boolean isZip(File file) throws IOException {
        if (file == null || !file.isFile() || file.length() < 4) return false;
        try (FileInputStream input = new FileInputStream(file)) {
            return input.read() == 'P' && input.read() == 'K';
        }
    }

    private static String safe(String path) {
        if (path == null) return "";
        String value = path.replace('\\', '/');
        while (value.startsWith("/")) value = value.substring(1);
        if (value.isEmpty() || value.equals("..") || value.contains("../") || value.contains("/..")) return "";
        return value;
    }

    private static boolean inside(File root, File file) throws IOException {
        String base = root.getCanonicalPath();
        String path = file.getCanonicalPath();
        return path.equals(base) || path.startsWith(base + File.separator);
    }

    private static void notifyProgress(Progress progress, String stage, int percent, long bytes, long total) {
        if (progress != null) progress.onProgress(stage, percent, bytes, total);
    }

    public interface Progress {

        void onProgress(String stage, int percent, long bytes, long total);
    }

    public static final class CreatedBackup {

        private final File file;
        private final CreateResult result;

        CreatedBackup(File file, CreateResult result) {
            this.file = file;
            this.result = result;
        }

        public File getFile() {
            return file;
        }

        public CreateResult getResult() {
            return result;
        }

        public boolean hasWarning() {
            return result != null && result.hasWarning();
        }
    }

    public static final class CreateResult {

        public final String warning;

        CreateResult(String warning) {
            this.warning = warning == null ? "" : warning;
        }

        public boolean hasWarning() {
            return !warning.isEmpty();
        }
    }

    private static final class Counter {

        private final long total;
        private final Progress progress;
        private long written;

        private Counter(long total, Progress progress) {
            this.total = total;
            this.progress = progress;
        }

        private void add(long size) {
            written += size;
            int percent = total <= 0 ? 40 : 40 + (int) Math.min(55, written * 55 / total);
            notifyProgress(progress, "写入完整备份", percent, written, total);
        }
    }

    public static final class RestoreResult {

        public final int sharedFiles;
        public final int loginFiles;
        public final int appFiles;
        /** 恢复的源数据站点数；备份无源数据段时为 0（未触碰本机源数据）。 */
        public final int spiderLocalSites;
        public final boolean legacy;
        public final String warning;

        private RestoreResult(int sharedFiles, int loginFiles, int appFiles, int spiderLocalSites, boolean legacy, String warning) {
            this.sharedFiles = sharedFiles;
            this.loginFiles = loginFiles;
            this.appFiles = appFiles;
            this.spiderLocalSites = spiderLocalSites;
            this.legacy = legacy;
            this.warning = warning == null ? "" : warning;
        }

        public int fileCount() {
            return sharedFiles + loginFiles + appFiles;
        }

        public boolean hasWarning() {
            return !warning.isEmpty();
        }
    }
}
