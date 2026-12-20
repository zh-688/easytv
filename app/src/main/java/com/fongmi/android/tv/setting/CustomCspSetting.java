package com.fongmi.android.tv.setting;

import android.net.Uri;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.ExtAdapter;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.utils.UrlUtil;
import com.fongmi.android.tv.core.AppContext;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Path;
import com.github.catvod.utils.Util;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public class CustomCspSetting {

    private static final String DIR = "Ziying/CustomCsp";
    private static final String REGISTRY = "registry.json";
    // 上一份可解析的 registry 副本：主文件损坏/半截时 load() 回退到它，而不是空表丢站。
    private static final String REGISTRY_BACKUP = "registry.json.bak";
    // 主文件损坏且成功回退/被覆盖前，把损坏原文留一份，方便手动抢救手改内容。
    private static final String REGISTRY_CORRUPT = "registry.json.corrupt";
    private static final String TMP_PREFIX = ".ziying-tmp-";
    // registry 与副本文件的全部读写串行化：Manage 是 HTTP 线程、Dialog 是 UI 线程、
    // 配置加载在后台线程，三者并发时不许读到半截文件或互相删正在导入的副本。
    // synchronized 可重入，save() 内部再 load()/deleteFiles() 不会自锁。
    private static final Object LOCK = new Object();
    // 已验证可解析的 bak 指纹（mtime:length），仅在 LOCK 内读写：load() 高频调用，
    // bak 没变就不重复解析整份 registry，只在指纹变化时才验一次。
    private static String validatedBackupStamp;
    private static final String PREFIX = "__custom_csp_";
    private static final int MAX_INSERT_INDEX = 9;
    // WebHome 已删除：kind="webHome" 的存量条目在 Registry.normalize 时整条丢弃（见 Item.isLegacyWebHome）。
    private static final String KIND_CSP = "csp";
    private static final String KIND_LIVE = "live";
    private static final String KIND_OTHER = "other";
    private static final long MAX_SUMMARY_REGISTRY_SIZE = 8L * 1024 * 1024;
    private static final Set<String> ROOT_SKIP_FIELDS = Set.of("enabled", "insertIndex", "homeKey", "items", "sites", "lives", "proxy");
    private static final List<String> ROOT_OTHER_FIELD_LIST = List.of("spider", "parses", "doh", "hosts", "headers", "rules", "ads", "flags", "wallpaper", "logo", "notice", "home", "parse", "urls", "msg");
    private static final Set<String> ROOT_OTHER_FIELDS = new HashSet<>(ROOT_OTHER_FIELD_LIST);
    private static final Set<String> ROOT_OTHER_STRING_FIELDS = Set.of("spider", "wallpaper", "logo", "notice", "home", "parse", "msg");
    private static final Pattern PYTHON_LIVE_METHOD = Pattern.compile("(?m)^\\s*def\\s+liveContent\\s*\\(");
    private static final Pattern JS_LIVE_METHOD = Pattern.compile("(?m)(?:^|[,{;]\\s*)(?:async\\s+)?liveContent\\s*(?:[:=]\\s*(?:async\\s*)?(?:function\\s*)?|\\()", Pattern.CASE_INSENSITIVE);

    public static Registry load() {
        synchronized (LOCK) {
            return loadLocked();
        }
    }

    /**
     * 读 registry：主文件缺失/为空/损坏时回退 {@code registry.json.bak} 并自愈主文件，
     * 绝不因为一次半截写入就回退空表（空表再被 save 写回，站点就永久丢了）。
     * 主文件是合法 JSON 但 items 为空时尊重它——那是用户主动清空，不拿 bak 复活。
     * 两份都坏时返回空表但不覆盖损坏原文，留给用户手动抢救；下次 save 覆盖前会另存 .corrupt。
     */
    private static Registry loadLocked() {
        File file = registryFile();
        String text = file.isFile() && file.length() > 0 ? Path.read(file) : "";
        if (!text.isEmpty()) {
            try {
                Registry registry = parse(text);
                seedBackup(text);
                return registry;
            } catch (Exception e) {
                SpiderDebug.log("custom-csp", "registry corrupt, trying backup error=%s", e.toString());
                Registry backup = readBackup();
                if (backup != null) {
                    preserveCorrupt(text);
                    healRegistry();
                    return backup;
                }
                return new Registry();
            }
        }
        Registry backup = readBackup();
        if (backup != null) {
            SpiderDebug.log("custom-csp", "registry missing/empty, restored from backup");
            healRegistry();
            return backup;
        }
        return new Registry();
    }

    private static Registry readBackup() {
        File backup = backupFile();
        if (!backup.isFile() || backup.length() == 0) return null;
        try {
            Registry registry = parse(Path.read(backup));
            validatedBackupStamp = stampOf(backup);
            return registry;
        } catch (Exception e) {
            validatedBackupStamp = null;
            SpiderDebug.log("custom-csp", "registry backup corrupt error=%s", e.toString());
            return null;
        }
    }

    private static String stampOf(File file) {
        return file.lastModified() + ":" + file.length();
    }

    /** bak 是否存在且可解析；指纹未变时直接信任上次验证结果，不重复解析。 */
    private static boolean backupValid() {
        File backup = backupFile();
        if (!backup.isFile() || backup.length() == 0) return false;
        if (stampOf(backup).equals(validatedBackupStamp)) return true;
        return readBackup() != null;
    }

    /**
     * 主文件完好时保证 bak 也完好：存量安装还没有 bak 时补一份，
     * bak 已损坏/为空时用当前好主文件刷新——否则 bak 坏了永远没人修，
     * 等主文件再坏就两份一起丢。
     */
    private static void seedBackup(String text) {
        if (!Setting.hasFileAccess() || backupValid()) return;
        try {
            atomicWrite(backupFile(), text.getBytes(StandardCharsets.UTF_8));
            validatedBackupStamp = stampOf(backupFile());
        } catch (Throwable e) {
            SpiderDebug.log("custom-csp", "registry backup seed failed error=%s", e.toString());
        }
    }

    /**
     * registry 主文件指纹（mtime:length:sha256），供编辑界面 save 前比对：
     * 打开期间被局域网管理页/另一处改过时能提示，而不是静默覆盖对方的修改。
     * 文件不存在返回 "missing"。
     */
    public static String registryStamp() {
        synchronized (LOCK) {
            File file = registryFile();
            if (!file.isFile()) return "missing";
            try {
                return stampOf(file) + ":" + sha256(file, file.length());
            } catch (Throwable e) {
                return stampOf(file) + ":unreadable";
            }
        }
    }

    /** 用 bak 原文原子重写主文件；无写权限等失败只记日志，本次仍返回 bak 内容。 */
    private static void healRegistry() {
        if (!Setting.hasFileAccess()) return;
        try {
            atomicWrite(registryFile(), Path.read(backupFile()).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable e) {
            SpiderDebug.log("custom-csp", "registry heal failed error=%s", e.toString());
        }
    }

    private static void preserveCorrupt(String text) {
        if (!Setting.hasFileAccess()) return;
        try {
            File corrupt = new File(dir(), REGISTRY_CORRUPT);
            if (!text.equals(Path.read(corrupt))) atomicWrite(corrupt, text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable e) {
            SpiderDebug.log("custom-csp", "preserve corrupt registry failed error=%s", e.toString());
        }
    }

    public static Registry objectFrom(String text) {
        try {
            return parse(text);
        } catch (Exception e) {
            return new Registry();
        }
    }

    public static Registry parse(String text) throws Exception {
        if (TextUtils.isEmpty(text)) return new Registry();
        JsonElement element = parseFlexible(text);
        if (element.isJsonNull()) return new Registry();
        if (element.isJsonArray()) return new Registry().items(itemsFrom(element.getAsJsonArray())).normalize();
        if (!element.isJsonObject()) throw new IllegalArgumentException("Invalid custom CSP JSON");
        JsonObject object = element.getAsJsonObject();
        if (object.has("items")) {
            Registry registry = App.gson().fromJson(object, Registry.class);
            if (registry != null && object.has("home") && !object.has("homeKey")) registry.setHomeKey(object.get("home").getAsString());
            if (registry != null && object.get("items").isJsonArray()) registry.setItems(itemsFrom(object.getAsJsonArray("items")));
            return registry == null ? new Registry() : registry.normalize();
        }
        Registry registry = new Registry();
        if (object.has("enabled")) registry.setEnabled(object.get("enabled").getAsBoolean());
        if (object.has("insertIndex")) registry.setInsertIndex(object.get("insertIndex").getAsInt());
        if (object.has("homeKey")) registry.setHomeKey(object.get("homeKey").getAsString());
        else if (object.has("home")) registry.setHomeKey(object.get("home").getAsString());
        registry.items(itemsFrom(object));
        return registry.normalize();
    }

    public static JsonElement parseFlexible(String text) {
        String value = stripTrailingCommas(text);
        try {
            return JsonParser.parseString(value);
        } catch (Exception e) {
            if (!looksLikeRootFields(value)) throw e;
            return JsonParser.parseString("{" + stripTrailingCommas(value) + "}");
        }
    }

    private static boolean looksLikeRootFields(String value) {
        if (TextUtils.isEmpty(value) || value.startsWith("{") || value.startsWith("[")) return false;
        return value.startsWith("\"") && value.contains("\":");
    }

    private static String stripTrailingCommas(String text) {
        String value = text == null ? "" : text.trim();
        if (TextUtils.isEmpty(value)) return "";
        StringBuilder builder = new StringBuilder(value.length());
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (inString) {
                builder.append(c);
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') {
                inString = true;
                builder.append(c);
                continue;
            }
            if (c == ',') {
                int next = nextNonWhitespace(value, i + 1);
                if (next >= 0 && (value.charAt(next) == ']' || value.charAt(next) == '}')) continue;
            }
            builder.append(c);
        }
        value = builder.toString().trim();
        while (value.endsWith(",") || value.endsWith(";") || value.endsWith("；")) value = value.substring(0, value.length() - 1).trim();
        return value;
    }

    private static int nextNonWhitespace(String text, int start) {
        for (int i = start; i < text.length(); i++) if (!Character.isWhitespace(text.charAt(i))) return i;
        return -1;
    }

    private static List<Item> itemsFrom(JsonObject object) {
        List<Item> items = new ArrayList<>();
        if (object.has("sites") && object.get("sites").isJsonArray()) items.addAll(itemsFrom(object.getAsJsonArray("sites"), false));
        if (object.has("lives") && object.get("lives").isJsonArray()) items.addAll(itemsFrom(object.getAsJsonArray("lives"), true));
        items.addAll(othersFrom(object, !items.isEmpty()));
        if (items.isEmpty()) items.add(itemFrom(object, isLiveObject(object)));
        return items;
    }

    private static List<Item> othersFrom(JsonObject object, boolean rootConfig) {
        if (!rootConfig && !hasRootOtherField(object)) return Collections.emptyList();
        if (!rootConfig && (object.has("key") || object.has("site") || object.has("live"))) return Collections.emptyList();
        List<Item> items = new ArrayList<>();
        for (String key : object.keySet()) {
            if (ROOT_SKIP_FIELDS.contains(key)) continue;
            items.add(otherItem(key, object.get(key)));
        }
        return items;
    }

    private static Item otherItem(String key, JsonElement value) {
        Item item = new Item();
        item.setKind(KIND_OTHER);
        item.setName(key);
        item.setOther(key, value);
        return item.normalize();
    }

    private static boolean hasRootOtherField(JsonObject object) {
        for (String key : ROOT_OTHER_FIELDS) if (object.has(key)) return true;
        return false;
    }

    private static List<Item> itemsFrom(JsonArray array) {
        return itemsFrom(array, null);
    }

    private static List<Item> itemsFrom(JsonArray array, Boolean live) {
        List<Item> items = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) continue;
            JsonObject object = element.getAsJsonObject();
            items.add(itemFrom(object, live == null ? isLiveObject(object) : live));
        }
        return items;
    }

    private static Item itemFrom(JsonObject object, boolean live) {
        Item item = App.gson().fromJson(object, Item.class);
        if (live) {
            item.setKind(KIND_LIVE);
            if (!object.has("live")) item.setLive(object.deepCopy());
        } else if (isOtherObject(object) || (!object.has("site") && !object.has("key") && hasRootOtherField(object))) {
            item.setKind(KIND_OTHER);
            if (!object.has("other") || !object.get("other").isJsonObject()) item.setOther(otherObjectFromItem(object));
        } else if (!isOtherObject(object) && !object.has("site")) {
            item.setSite(object.deepCopy());
        }
        return item.normalize();
    }

    private static JsonObject otherObjectFromItem(JsonObject object) {
        JsonObject other = new JsonObject();
        Set<String> meta = Set.of("id", "name", "kind", "enabled", "site", "live", "other", "webHome");
        for (String key : object.keySet()) {
            if (meta.contains(key) || ROOT_SKIP_FIELDS.contains(key)) continue;
            other.add(key, object.get(key).deepCopy());
        }
        return other;
    }

    private static boolean isOtherObject(JsonObject object) {
        if (object.has("kind") && object.get("kind").isJsonPrimitive()) return KIND_OTHER.equals(object.get("kind").getAsString());
        return object.has("other") && object.get("other").isJsonObject();
    }

    private static boolean isLiveObject(JsonObject object) {
        if (object.has("kind") && object.get("kind").isJsonPrimitive()) return KIND_LIVE.equals(object.get("kind").getAsString());
        if (object.has("live") && object.get("live").isJsonObject()) return true;
        if (object.has("site") || object.has("key")) return false;
        if (object.has("url") || object.has("groups") || object.has("epg")) return true;
        String api = Json.safeString(object, "api");
        return hasLocalLiveMethod(api) || hasLiveScriptConvention(api);
    }

    private static boolean hasLocalLiveMethod(String api) {
        if (TextUtils.isEmpty(api)) return false;
        try {
            String value = api.trim();
            String path;
            if (value.startsWith("file://")) path = value.substring("file://".length());
            else {
                Uri uri = Uri.parse(value);
                if (!isLocalHost(uri.getHost()) || uri.getPath() == null || !uri.getPath().startsWith("/file/")) return false;
                path = uri.getPath().substring("/file/".length());
            }
            File file = Path.local(path);
            if (!file.isFile()) return false;
            String script = Path.read(file);
            boolean live = hasLiveMethod(api, script);
            if (live) SpiderDebug.log("custom-csp", "recognized live spider by method api=%s", api);
            return live;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isLocalHost(String host) {
        return "127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host);
    }

    public static boolean isRemoteScript(String api) {
        if (TextUtils.isEmpty(api)) return false;
        try {
            Uri uri = Uri.parse(api.trim());
            String scheme = uri.getScheme();
            String path = uri.getPath();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) || TextUtils.isEmpty(path)) return false;
            String lower = path.toLowerCase(Locale.ROOT);
            return lower.endsWith(".py") || lower.endsWith(".js");
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean hasLiveMethod(String api, String script) {
        if (TextUtils.isEmpty(api) || TextUtils.isEmpty(script)) return false;
        String path;
        try {
            path = Uri.parse(api.trim()).getPath();
        } catch (Exception e) {
            path = api;
        }
        String lower = TextUtils.isEmpty(path) ? api.toLowerCase(Locale.ROOT) : path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".py")) return PYTHON_LIVE_METHOD.matcher(script).find();
        if (lower.endsWith(".js")) return JS_LIVE_METHOD.matcher(script).find();
        return false;
    }

    private static boolean hasLiveScriptConvention(String api) {
        if (TextUtils.isEmpty(api)) return false;
        String value = api.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        boolean script = value.endsWith(".py") || value.endsWith(".js");
        boolean liveDirectory = value.contains("/py_live/") || value.contains("/js_live/") || value.contains("/live_spider/");
        if (script && liveDirectory) SpiderDebug.log("custom-csp", "recognized live spider by path convention api=%s", api);
        return script && liveDirectory;
    }

    public static void save(Registry registry) {
        synchronized (LOCK) {
            ensureFileAccess();
            Registry before = loadLocked();
            File file = registryFile();
            String text = App.gson().toJson(registry.normalize());
            String current = file.isFile() && file.length() > 0 ? Path.read(file) : "";
            if (text.equals(current)) return;
            try {
                if (!current.isEmpty()) {
                    // 先把上一份好 registry 轮转进 bak，再原子替换主文件：
                    // 任一步崩溃/断电，主文件要么是旧的要么是新的，不会出现半截。
                    boolean currentValid;
                    try {
                        parse(current);
                        currentValid = true;
                    } catch (Exception e) {
                        currentValid = false;
                    }
                    if (currentValid) {
                        atomicWrite(backupFile(), current.getBytes(StandardCharsets.UTF_8));
                        validatedBackupStamp = stampOf(backupFile());
                    } else {
                        preserveCorrupt(current);
                        // 主文件已坏且没能自愈（bak 同样坏/缺失）：bak 刷新为本次内容，
                        // 否则损坏的 bak 会一直留着，下次主文件再坏仍无可回退。
                        if (!backupValid()) {
                            atomicWrite(backupFile(), text.getBytes(StandardCharsets.UTF_8));
                            validatedBackupStamp = stampOf(backupFile());
                        }
                    }
                } else if (!backupValid()) {
                    // 首次保存没有上一份（或 bak 已损坏），bak 直接存本次内容，
                    // 主文件日后损坏也能原样恢复；bak 完好时它是上一份，不覆盖。
                    atomicWrite(backupFile(), text.getBytes(StandardCharsets.UTF_8));
                    validatedBackupStamp = stampOf(backupFile());
                }
                atomicWrite(file, text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw saveFailed(file, e);
            }
            ensureWritten(file, text);
            cleanupRemovedFiles(before, registry);
            cleanupEmptyDirs();
            cleanupStaleTmp(dir());
            // 改了 key/api/ext/jar、增删站点后，已加载的 spider 实例按旧 key/旧代码缓存着，
            // 必须失效。调用方（Dialog/Manage）随后还会重载配置全量 clear，这里先失效是
            // 保证任何只 save 不重载的调用方也不会继续跑旧实例；clear 是异步队列，不阻塞保存。
            if (spiderRelevantChanged(before, registry)) BaseLoader.get().clear("custom-csp-save");
        }
    }

    /**
     * 把本地脚本复制进 {@code CustomCsp/<id>/} 并返回 file:// 地址。
     * 先写同目录临时文件、fsync 后原子 rename 覆盖：复制失败/断电时旧副本原样保留，
     * 不留半成品。id 必须是单个目录名（防 ../ 穿越到 CustomCsp 之外），
     * 文件名里会破坏 URL 的字符（# ? % 等）替换为下划线，中文/空格原样保留。
     * 同名覆盖且内容变了时失效已加载 spider，避免继续跑内存里的旧代码。
     */
    public static String copyFile(File source, String id) {
        synchronized (LOCK) {
            ensureFileAccess();
            // 空文件直接失败：覆盖更新时绝不能拿 0 字节把好脚本冲掉，批量注入也靠它兜底。
            if (source == null || !source.isFile() || source.length() == 0 || !isSafeId(id)) throw saveFailed(source, null);
            String name = safeCopyName(source.getName());
            if (name.isEmpty()) throw saveFailed(source, null);
            File destDir = new File(dir(), id);
            File dest = new File(destDir, name);
            try {
                if (source.getCanonicalPath().equals(dest.getCanonicalPath())) return localUrl(id, name);
                if (!destDir.isDirectory() && !destDir.mkdirs() && !destDir.isDirectory()) throw new IOException("mkdir failed: " + destDir);
                // id 目录若被换成符号链接（指向外部或别的站点目录），canonical 父目录不再是根目录，拒绝写入。
                File root = dir().getCanonicalFile();
                File canonicalDestDir = destDir.getCanonicalFile();
                if (!root.equals(canonicalDestDir.getParentFile())) throw new IOException("dest dir escapes: " + destDir);
                cleanupStaleTmp(destDir);
                boolean existed = dest.isFile();
                long oldSize = existed ? dest.length() : -1;
                long sourceSize = source.length();
                // 覆盖前先算旧副本哈希（大小不同则必变，不必算），覆盖后比对决定是否失效缓存。
                String oldHash = existed && oldSize == sourceSize ? sha256(dest, oldSize) : null;
                File tmp = tmpFile(destDir);
                String copiedHash;
                try {
                    copiedHash = copyToTmp(source, tmp, sourceSize);
                    atomicMove(tmp, dest);
                } catch (IOException e) {
                    deleteQuietly(tmp);
                    throw e;
                }
                dest.setReadable(true);
                dest.setWritable(true);
                if (existed && !copiedHash.equals(oldHash)) BaseLoader.get().clear("custom-csp-copy-overwrite");
                return localUrl(id, name);
            } catch (IOException e) {
                throw saveFailed(dest, e);
            }
        }
    }

    public static void deleteFiles(String id) {
        synchronized (LOCK) {
            deleteFilesLocked(id, null);
        }
    }

    /**
     * 删除某站点的副本目录。只删 CustomCsp 之内、且不是根目录本身的目录：
     * id="." 以前 canonical 等于根目录，会把整个 CustomCsp（含 registry）删掉；
     * id="registry.json" 则会删主文件。现在两者都被拒绝。
     * 若现存 registry 里还有条目引用该目录（改 id 后 api 仍指向旧目录、或两站共用同一副本），
     * 跳过删除，避免删掉仍在用的脚本，留待用户改掉引用后下次清理。
     */
    private static void deleteFilesLocked(String id, Registry current) {
        // id 必须是单个目录名：含分隔符/.. 的 id（如 "x/../abc"）归一化后会指向
        // 别的站点目录，而 referencesDir 按原文比对查不到引用，保护会被绕过。
        if (!isSafeId(id)) {
            if (!TextUtils.isEmpty(id)) SpiderDebug.log("custom-csp", "delete files rejected unsafe id=%s", id);
            return;
        }
        try {
            File root = dir().getCanonicalFile();
            File raw = new File(root, id);
            // id 是符号链接时只删链接本身，绝不顺着链接删目标目录。
            if (Files.isSymbolicLink(raw.toPath())) {
                deleteQuietly(raw);
                return;
            }
            File target = raw.getCanonicalFile();
            // 只删根目录的直接子目录，嵌套路径一律不碰。
            if (!target.isDirectory() || !root.equals(target.getParentFile())) return;
            if (referencesDir(current == null ? loadLocked() : current, id)) {
                SpiderDebug.log("custom-csp", "keep files still referenced id=%s", id);
                return;
            }
            Path.clear(target);
        } catch (Throwable e) {
            SpiderDebug.log("custom-csp", "delete files failed id=%s error=%s", id, e.toString());
        }
    }

    /** id 只能是单个目录名：拒绝分隔符、. / .. 以及与 registry 文件重名。 */
    static boolean isSafeId(String id) {
        if (id == null || id.isEmpty() || ".".equals(id) || "..".equals(id)) return false;
        if (REGISTRY.equals(id) || REGISTRY_BACKUP.equals(id) || REGISTRY_CORRUPT.equals(id)) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c == '/' || c == '\\' || c == '\0') return false;
        }
        return true;
    }

    /** 副本文件名：只替换会破坏 file:// URL 解析的字符，其余（含中文、空格）原样保留。 */
    public static String safeCopyName(String name) {
        if (name == null) return "";
        StringBuilder builder = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            builder.append(c == '#' || c == '?' || c == '%' || c == '/' || c == '\\' || c < 0x20 || c == 0x7f ? '_' : c);
        }
        String value = builder.toString().trim();
        if (".".equals(value) || "..".equals(value)) return "";
        // 不能与临时文件同前缀，否则下次清理 stale tmp 会误删这份副本。
        return value.startsWith(TMP_PREFIX) ? "_" + value : value;
    }

    /** registry 里是否还有条目引用 CustomCsp/<id>/ 下的文件（api/ext/jar/site/live/other 全文查）。 */
    static boolean referencesDir(Registry registry, String id) {
        if (registry == null || !isSafeId(id)) return false;
        for (Item item : registry.getItems()) {
            if (item == null) continue;
            try {
                if (referencesDir(App.gson().toJsonTree(item), id)) return true;
            } catch (Exception e) {
                return true;
            }
        }
        return false;
    }

    private static boolean referencesDir(JsonElement element, String id) {
        if (element == null || element.isJsonNull()) return false;
        if (element.isJsonPrimitive()) {
            return element.getAsJsonPrimitive().isString() && normalizedPathReferences(element.getAsString(), id);
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) if (referencesDir(child, id)) return true;
            return false;
        }
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            if (normalizedPathReferences(entry.getKey(), id) || referencesDir(entry.getValue(), id)) return true;
        }
        return false;
    }

    /**
     * 路径归一化后是否指向 Ziying/CustomCsp/<id>/…：反斜杠、重复斜杠、
     * ./ 与 ../ 段先折叠再比对，手写 api 用 "CustomCsp/./abc/x.py" 或
     * "CustomCsp/other/../abc/x.py" 也查得到，不会被删除保护漏掉。
     */
    private static boolean normalizedPathReferences(String value, String id) {
        List<String> segments = normalizedSegments(value);
        for (int i = 0; i + 2 < segments.size(); i++) {
            if ("Ziying".equals(segments.get(i)) && "CustomCsp".equals(segments.get(i + 1)) && id.equals(segments.get(i + 2))) return true;
        }
        return false;
    }

    private static List<String> normalizedSegments(String value) {
        List<String> segments = new ArrayList<>();
        if (value == null || value.isEmpty()) return segments;
        String path = value.trim().replace('\\', '/');
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        int fragment = path.indexOf('#');
        if (fragment >= 0) path = path.substring(0, fragment);
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) continue;
            if ("..".equals(segment)) {
                if (!segments.isEmpty()) segments.remove(segments.size() - 1);
                continue;
            }
            segments.add(segment);
        }
        return segments;
    }

    /**
     * api 是否指向本机副本目录 {@code Ziying/CustomCsp/<id>/<文件名>}，是则返回文件名。
     * 批量注入同名更新只认这种本地副本：远程 http(s) 地址即使尾巴同名
     * （如 https://example.com/foo.py）也绝不能被当成本地站更新冲掉；
     * 本机回环的 /file/ 路由与 file://、绝对/相对路径的副本地址都认。
     * 目录 id 必须与条目 id 一致，指向别人副本目录的不算自己的更新目标。
     */
    public static String localCopyFileName(String api, String id) {
        if (api == null || api.isEmpty() || !isSafeId(id)) return null;
        String value = api.trim();
        int scheme = value.indexOf("://");
        if (scheme >= 0) {
            String protocol = value.substring(0, scheme).toLowerCase(Locale.ROOT);
            if ("http".equals(protocol) || "https".equals(protocol)) {
                String rest = value.substring(scheme + 3);
                int slash = rest.indexOf('/');
                String host = slash >= 0 ? rest.substring(0, slash) : rest;
                int colon = host.indexOf(':');
                if (colon >= 0) host = host.substring(0, colon);
                if (!isLocalHost(host)) return null;
            } else if (!"file".equals(protocol)) {
                return null;
            }
        }
        List<String> segments = normalizedSegments(value);
        int size = segments.size();
        if (size < 4) return null;
        if (!"Ziying".equals(segments.get(size - 4)) || !"CustomCsp".equals(segments.get(size - 3))) return null;
        if (!id.equals(segments.get(size - 2))) return null;
        String name = segments.get(size - 1);
        return name.isEmpty() ? null : name;
    }

    private static boolean spiderRelevantChanged(Registry before, Registry after) {
        return !spiderSignatures(before).equals(spiderSignatures(after));
    }

    private static Map<String, String> spiderSignatures(Registry registry) {
        Map<String, String> signatures = new HashMap<>();
        if (registry == null) return signatures;
        for (Item item : registry.getItems()) {
            if (item == null) continue;
            String signature = item.isOther()
                    ? item.getOtherText()
                    : item.getKind() + "|" + item.getKey() + "|" + item.getApi() + "|" + item.getExt() + "|" + item.getJar() + "|" + item.getUrl() + "|" + item.getClick();
            signatures.put(item.getId(), signature);
        }
        return signatures;
    }

    private static IllegalStateException saveFailed(File file, Throwable cause) {
        String message = AppContext.current().context().getString(R.string.setting_custom_csp_save_failed, file == null ? "" : file.getAbsolutePath());
        return cause == null ? new IllegalStateException(message) : new IllegalStateException(message, cause);
    }

    /** 同目录临时文件 + fsync + rename：读者永远只看到旧文件或新文件，没有中间态。 */
    private static void atomicWrite(File file, byte[] data) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) throw new IOException("mkdir failed: " + parent);
        File tmp = tmpFile(parent);
        try {
            try (FileOutputStream output = new FileOutputStream(tmp)) {
                output.write(data);
                output.flush();
                output.getFD().sync();
            }
            atomicMove(tmp, file);
        } catch (IOException e) {
            deleteQuietly(tmp);
            throw e;
        }
        file.setReadable(true);
        file.setWritable(true);
    }

    private static void atomicMove(File tmp, File dest) throws IOException {
        try {
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // 外置存储 FUSE 上 ATOMIC_MOVE 可能直接抛 IOException；tmp 还在就退回普通 rename。
            if (!tmp.exists()) throw e;
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static File tmpFile(File parent) throws IOException {
        for (int i = 0; i < 100; i++) {
            File tmp = new File(parent, TMP_PREFIX + System.nanoTime() + "-" + Thread.currentThread().getId() + "-" + i + ".tmp");
            if (tmp.createNewFile()) return tmp;
        }
        throw new IOException("cannot create tmp file in " + parent);
    }

    /** 流式复制并算 SHA-256；源文件在复制途中被改动（长度变化）视为失败，旧副本不动。 */
    private static String copyToTmp(File source, File tmp, long sourceSize) throws IOException {
        MessageDigest digest = newDigest();
        long copied = 0;
        try (InputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                copied += read;
            }
            output.flush();
            output.getFD().sync();
        }
        if (copied != sourceSize || source.length() != sourceSize) throw new IOException("source changed while copying: " + source);
        return hex(digest.digest());
    }

    private static String sha256(File file, long expectedSize) throws IOException {
        MessageDigest digest = newDigest();
        long read = 0;
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
                read += count;
            }
        }
        if (read != expectedSize) throw new IOException("size changed while hashing: " + file);
        return hex(digest.digest());
    }

    private static MessageDigest newDigest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) builder.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        return builder.toString();
    }

    private static void deleteQuietly(File file) {
        try {
            if (file != null && file.exists() && !file.delete()) SpiderDebug.log("custom-csp", "delete tmp failed file=%s", file.getAbsolutePath());
        } catch (Throwable ignored) {
        }
    }

    /** 清理崩溃遗留的临时文件；调用时持有 LOCK，不会误删本进程正在写的 tmp。 */
    private static void cleanupStaleTmp(File parent) {
        File[] files = parent == null ? null : parent.listFiles();
        if (files == null) return;
        for (File file : files) if (file.isFile() && file.getName().startsWith(TMP_PREFIX)) deleteQuietly(file);
    }

    /** 只清空目录（不碰有文件的孤儿目录：可能是正在编辑、尚未保存的新站点副本）。 */
    private static void cleanupEmptyDirs() {
        File[] files = dir().listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!file.isDirectory()) continue;
            String[] children = file.list();
            if (children != null && children.length == 0) deleteQuietly(file);
        }
    }

    private static Set<String> itemIds(Registry registry) {
        Set<String> ids = new HashSet<>();
        if (registry == null) return ids;
        for (Item item : registry.getItems()) if (item != null && !TextUtils.isEmpty(item.getId())) ids.add(item.getId());
        return ids;
    }

    private static void cleanupRemovedFiles(Registry before, Registry after) {
        Set<String> afterIds = itemIds(after);
        for (String id : itemIds(before)) if (!afterIds.contains(id)) deleteFilesLocked(id, after);
    }

    private static void ensureFileAccess() {
        if (!Setting.hasFileAccess()) throw new IllegalStateException(AppContext.current().context().getString(R.string.setting_custom_csp_permission_required));
    }

    private static void ensureWritten(File file, String text) {
        if (!file.exists() || !TextUtils.equals(Path.read(file), text)) throw new IllegalStateException(AppContext.current().context().getString(R.string.setting_custom_csp_save_failed, file.getAbsolutePath()));
    }

    public static File dir() {
        File dir = Path.root(DIR);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File file(String id, String name) {
        if (!isSafeId(id) || TextUtils.isEmpty(name) || ".".equals(name) || "..".equals(name) || name.contains("/") || name.contains("\\") || name.indexOf('\0') >= 0) throw new IllegalArgumentException("invalid custom csp path: " + id + "/" + name);
        return new File(new File(dir(), id), name);
    }

    public static String localUrl(String id, String name) {
        return "file://" + DIR + "/" + id + "/" + name;
    }

    public static Result inject(List<Site> sites) {
        Registry registry = load();
        if (!registry.isEnabled()) return Result.empty();
        Server.get().start();
        List<Site> items = registry.sites();
        if (items.isEmpty()) return Result.empty();
        for (Site site : items) sites.remove(site);
        int index = Math.max(0, Math.min(registry.getInsertIndex(), sites.size()));
        sites.addAll(index, items);
        Site home = items.stream().filter(site -> site.getKey().equals(registry.getHomeKey())).findFirst().orElse(new Site());
        return new Result(home);
    }

    public static void inject(List<Live> lives, String spider) {
        Registry registry = load();
        if (!registry.isEnabled()) return;
        List<Live> items = registry.lives(spider);
        if (items.isEmpty()) return;
        for (Live live : items) lives.remove(live);
        int index = Math.max(0, Math.min(registry.getInsertIndex(), lives.size()));
        lives.addAll(index, items);
    }

    public static void inject(JsonObject object) {
        Registry registry = load();
        if (!registry.isEnabled() || object == null) return;
        for (Item item : registry.getItems()) {
            if (!item.isEnabled() || !item.isOther() || !item.isValid()) continue;
            mergeRoot(object, item.getOther());
        }
    }

    private static void mergeRoot(JsonObject target, JsonObject source) {
        for (String key : source.keySet()) {
            if (ROOT_SKIP_FIELDS.contains(key) || "sites".equals(key) || "lives".equals(key)) continue;
            JsonElement value = source.get(key);
            if (value == null || value.isJsonNull()) continue;
            if (value.isJsonArray()) mergeArray(target, key, value.getAsJsonArray());
            else if (value.isJsonObject()) mergeObject(target, key, value.getAsJsonObject());
            else if (!target.has(key) || target.get(key).isJsonNull() || isEmptyPrimitive(target.get(key))) target.add(key, value.deepCopy());
        }
    }

    private static void mergeArray(JsonObject target, String key, JsonArray source) {
        if (source.size() == 0) return;
        JsonArray array = target.has(key) && target.get(key).isJsonArray() ? target.getAsJsonArray(key) : new JsonArray();
        Set<String> exists = new HashSet<>();
        for (JsonElement element : array) exists.add(App.gson().toJson(element));
        for (JsonElement element : source) {
            String id = App.gson().toJson(element);
            if (exists.add(id)) array.add(element.deepCopy());
        }
        target.add(key, array);
    }

    private static void mergeObject(JsonObject target, String key, JsonObject source) {
        if (source.size() == 0) return;
        if (!target.has(key) || !target.get(key).isJsonObject()) {
            target.add(key, source.deepCopy());
            return;
        }
        JsonObject object = target.getAsJsonObject(key);
        for (String child : source.keySet()) {
            JsonElement value = source.get(child);
            if (!object.has(child) || object.get(child).isJsonNull() || isEmptyPrimitive(object.get(child))) object.add(child, value.deepCopy());
        }
    }

    private static boolean isEmptyPrimitive(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() && TextUtils.isEmpty(element.getAsString());
    }

    public static boolean hasLives() {
        Registry registry = load();
        return registry.isEnabled() && registry.getItems().stream().anyMatch(item -> item.isEnabled() && item.isLive() && item.isValid());
    }

    public static int countItems() {
        return load().getItems().size();
    }

    public static boolean matchesSearch(Item item, String query) {
        if (item == null) return false;
        if (item.isOther()) return matchesSearch(query, item.getName(), item.getOtherKey(), item.getOtherKeys(), item.getOtherText());
        return matchesSearch(query, item.getName(), item.getKey(), item.getApi(), item.getUrl(), item.getExt(), item.getJar());
    }

    public static boolean matchesSearch(String query, String... fields) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) return true;
        if (fields == null) return false;
        for (String field : fields) if (field != null && field.toLowerCase(Locale.ROOT).contains(needle)) return true;
        return false;
    }

    public static Count count() {
        return count(load());
    }

    public static Count count(Registry registry) {
        if (registry == null) registry = new Registry();
        int enabled = 0;
        int active = 0;
        for (Item item : registry.getItems()) {
            if (!item.isEnabled()) continue;
            if (!item.isOther()) enabled++;
            if (registry.isEnabled() && item.isInjectable()) active++;
        }
        return new Count(active, enabled);
    }

    public static Status status() {
        try {
            File file = registryFile();
            if (file.isFile() && file.length() > MAX_SUMMARY_REGISTRY_SIZE) {
                SpiderDebug.log("custom-csp", "summary skipped registry too large size=%d", file.length());
                return Status.unavailable();
            }
            Registry registry = load();
            return new Status(true, registry.isEnabled(), count(registry));
        } catch (Throwable e) {
            SpiderDebug.log("custom-csp", "summary failed error=%s", e.toString());
            return Status.unavailable();
        }
    }

    public static Item createDefaultItem() {
        Item item = new Item();
        item.setId("local_" + System.currentTimeMillis() + "_" + Long.toHexString(System.nanoTime()));
        item.setKey(PREFIX + item.getId());
        item.setKind(KIND_CSP);
        item.setType(3);
        return item;
    }

    public static List<String> otherFields() {
        return new ArrayList<>(ROOT_OTHER_FIELD_LIST);
    }

    public static JsonElement defaultOtherValue(String key) {
        return ROOT_OTHER_STRING_FIELDS.contains(key) ? new JsonPrimitive("") : new JsonArray();
    }

    public static boolean isOtherStringField(String key) {
        return ROOT_OTHER_STRING_FIELDS.contains(key);
    }

    public record Count(int active, int enabled) {
    }

    public record Status(boolean available, boolean enabled, Count count) {

        public static Status unavailable() {
            return new Status(false, false, new Count(0, 0));
        }
    }

    private static File registryFile() {
        return new File(dir(), REGISTRY);
    }

    private static File backupFile() {
        return new File(dir(), REGISTRY_BACKUP);
    }

    public record Result(Site home) {

        public static Result empty() {
            return new Result(new Site());
        }
    }

    public static class Registry {

        @SerializedName("enabled")
        private Boolean enabled;
        @SerializedName("insertIndex")
        private Integer insertIndex;
        @SerializedName("homeKey")
        private String homeKey;
        @SerializedName("items")
        private List<Item> items;

        public Registry normalize() {
            if (items == null) items = new ArrayList<>();
            items.removeIf(Objects::isNull);
            List<Item> expanded = new ArrayList<>();
            for (Item item : items) {
                // WebHome 已删除：存量 WebHome 条目整条丢弃，不注入成坏站点；
                // 下次 save 写回时 registry.json 里也不再有它。
                if (item.isLegacyWebHome()) continue;
                item.clearLegacyWebHomeFields();
                item.normalize();
                expanded.addAll(item.splitOther());
            }
            items = expanded;
            Set<String> ids = new HashSet<>();
            Set<String> keys = new HashSet<>();
            List<Item> unique = new ArrayList<>();
            for (Item item : items) {
                String oldKey = item.peekKey();
                item.normalize();
                // 首页指针只在首个持有该 key 的条目被改名时跟随；后续同 key 条目
                // 被加后缀时首页仍指向首个，不能被重复条目抢走。
                boolean homeKeyAlreadyKept = keys.contains(oldKey);
                item.ensureUniqueKey(keys);
                if (!homeKeyAlreadyKept && !TextUtils.isEmpty(oldKey) && oldKey.equals(homeKey) && !oldKey.equals(item.getKey())) homeKey = item.getKey();
                if (!ids.add(item.getId())) continue;
                unique.add(item);
            }
            items = unique;
            // 首页指针归一化：只保留指向现存通用 CSP 条目的 key，
            // 指向已删条目/直播/其他条目/空串的悬空指针一律清掉，
            // 免得注入时拿不到首页、或 other 变 CSP 时被空 key 误认成首页。
            homeKey = homeKey == null ? "" : homeKey.trim();
            if (!homeKey.isEmpty()) {
                String home = homeKey;
                boolean exists = items.stream().anyMatch(item -> !item.isLive() && !item.isOther() && home.equals(item.getKey()));
                if (!exists) homeKey = "";
            }
            return this;
        }

        public boolean isEnabled() {
            return enabled == null || enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getInsertIndex() {
            return insertIndex == null ? 0 : Math.max(0, Math.min(MAX_INSERT_INDEX, insertIndex));
        }

        public void setInsertIndex(int insertIndex) {
            this.insertIndex = Math.max(0, Math.min(MAX_INSERT_INDEX, insertIndex));
        }

        public String getHomeKey() {
            return TextUtils.isEmpty(homeKey) ? "" : homeKey;
        }

        public void setHomeKey(String homeKey) {
            this.homeKey = homeKey;
        }

        public List<Item> getItems() {
            return items == null ? Collections.emptyList() : items;
        }

        public void setItems(List<Item> items) {
            this.items = items;
        }

        public Registry items(List<Item> items) {
            setItems(items);
            return this;
        }

        public Item addDefault() {
            Item item = createDefaultItem();
            if (items == null) items = new ArrayList<>();
            items.add(item);
            return item;
        }

        public List<Site> sites() {
            return getItems().stream().filter(Item::isEnabled).filter(item -> !item.isLive() && !item.isOther()).filter(Item::isValid).map(Item::site).filter(site -> !site.isEmpty()).toList();
        }

        public List<Live> lives(String spider) {
            return getItems().stream().filter(Item::isEnabled).filter(Item::isLive).filter(Item::isValid).map(item -> item.live(spider)).filter(live -> !live.isEmpty()).toList();
        }
    }

    public static class Item {

        @SerializedName("id")
        private String id;
        @SerializedName("key")
        private String key;
        @SerializedName("name")
        private String name;
        @SerializedName("enabled")
        private Boolean enabled;
        @SerializedName("kind")
        private String kind;
        // 以下三字段仅为识别存量 WebHome 条目而保留解析（isLegacyWebHome），
        // 不再有任何 UI/注入读取方；条目被丢弃后随 save 一并消失。
        @SerializedName("webHome")
        private Boolean webHome;
        @SerializedName("type")
        private Integer type;
        @SerializedName("playerType")
        private Integer playerType;
        @SerializedName("api")
        private String api;
        @SerializedName("ext")
        @JsonAdapter(ExtAdapter.class)
        private String ext;
        @SerializedName("jar")
        private String jar;
        @SerializedName("homePage")
        private String homePage;
        @SerializedName("extensions")
        private JsonElement extensions;
        @SerializedName("click")
        private String click;
        @SerializedName("playUrl")
        private String playUrl;
        @SerializedName("url")
        private String url;
        @SerializedName("logo")
        private String logo;
        @SerializedName("epg")
        private String epg;
        @SerializedName("ua")
        private String ua;
        @SerializedName("origin")
        private String origin;
        @SerializedName("referer")
        private String referer;
        @SerializedName("timeZone")
        private String timeZone;
        @SerializedName("timeout")
        private Integer timeout;
        @SerializedName("hide")
        private Integer hide;
        @SerializedName("searchable")
        private Integer searchable;
        @SerializedName("changeable")
        private Integer changeable;
        @SerializedName("quickSearch")
        private Integer quickSearch;
        @SerializedName("site")
        private JsonObject site;
        @SerializedName("live")
        private JsonObject live;
        @SerializedName("other")
        private JsonObject other;

        public Item normalize() {
            normalizeKind();
            if (isOther()) name = TextUtils.isEmpty(getOtherKey()) ? "other" : getOtherKey();
            if (TextUtils.isEmpty(id)) id = isOther() ? "other_" + Util.md5(App.gson().toJson(getOther())).substring(0, 8) : Util.md5(getKey() + getName() + getApi() + getUrl());
            if (isOther()) return this;
            if (!isLive() && TextUtils.isEmpty(key)) {
                String siteKey = getSiteString("key");
                key = TextUtils.isEmpty(siteKey) ? PREFIX + id : siteKey;
            }
            if (!isLive() && shouldUseNameKey(key)) key = keyFromName(getName(), id);
            return this;
        }

        private void normalizeKind() {
            if (!TextUtils.isEmpty(kind)) return;
            if (other != null) kind = KIND_OTHER;
            else
            if (live != null) kind = KIND_LIVE;
            else kind = KIND_CSP;
        }

        public boolean isEnabled() {
            return enabled == null || enabled;
        }

        /** 存量 WebHome 条目判定（kind/webHome 标记，或 homePage + 内置 api）。 */
        boolean isLegacyWebHome() {
            if (isLive() || isOther()) return false;
            return "webHome".equals(kind) || (webHome != null && webHome) || isWebHomeByFields();
        }

        /** 非 WebHome 条目上残留的旧字段清掉，save 写回不再带它们。 */
        void clearLegacyWebHomeFields() {
            webHome = null;
            homePage = null;
            extensions = null;
            if (site != null) {
                site.remove("homePage");
                site.remove("home_page");
                site.remove("web_home");
                site.remove("extensions");
                site.remove("chromeMode");
                site.remove("webHomeChrome");
                if (site.has("webHome") && site.get("webHome").isJsonPrimitive() && site.getAsJsonPrimitive("webHome").isBoolean()) site.remove("webHome");
            }
        }

        private boolean isWebHomeByFields() {
            return webHome == null ? inferWebHome() : webHome;
        }

        private boolean inferWebHome() {
            String apiValue = !TextUtils.isEmpty(api) ? api.trim() : getSiteString("api");
            String homeValue = !TextUtils.isEmpty(homePage) ? homePage.trim() : getSiteString("homePage");
            if (TextUtils.isEmpty(homeValue)) homeValue = getSiteHomeAlias();
            return !homeValue.isEmpty() && isBuiltinApi(apiValue);
        }

        public boolean isLive() {
            normalizeKind();
            return KIND_LIVE.equals(kind);
        }

        public boolean isOther() {
            normalizeKind();
            return KIND_OTHER.equals(kind);
        }

        public String getKind() {
            normalizeKind();
            return isOther() ? KIND_OTHER : isLive() ? KIND_LIVE : KIND_CSP;
        }

        public boolean isValid() {
            if (isOther()) return other != null && other.size() > 0;
            if (isLive()) return !getName().isEmpty() && (!getUrl().isEmpty() || !getApi().isEmpty() || hasLiveGroups());
            return !getApi().isEmpty();
        }

        public boolean isInjectable() {
            return !isOther() && isValid();
        }

        public String getDefaultName() {
            return isOther() ? "其他" : isLive() ? "直播" : "通用 CSP";
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public void setKind(String kind) {
            boolean wasLive = isLive();
            boolean wasOther = isOther();
            this.kind = KIND_OTHER.equals(kind) ? KIND_OTHER : KIND_LIVE.equals(kind) ? KIND_LIVE : KIND_CSP;
            this.webHome = false;
            if (KIND_OTHER.equals(this.kind)) {
                key = null;
                site = null;
                live = null;
                // type/playerType 是 CSP/直播各自的语义，切到 other 就清掉，
                // 免得经 other 中转再切回来时把旧 kind 的 type 带进新 kind。
                type = null;
                playerType = null;
                other = other == null ? new JsonObject() : other;
                return;
            }
            other = null;
            if (KIND_LIVE.equals(this.kind) && live == null) live = new JsonObject();
            if (KIND_LIVE.equals(this.kind)) {
                key = null;
                if (!wasLive) {
                    // 直播 type 只认 0/1/2：CSP 的 type=3 等越界值重置为 0，
                    // 导入的直播条目自带合法 type 时保留。
                    if (type == null || type < 0 || type > 2) type = 0;
                    if (playerType == null) playerType = 2;
                    if (TextUtils.isEmpty(ua)) ua = "okhttp";
                }
                playUrl = null;
                hide = null;
                searchable = null;
                changeable = null;
                quickSearch = null;
                site = null;
            } else {
                live = null;
                // 直播/other 的 type 不能带进 CSP（getType 默认 3）。
                if (wasLive || wasOther) type = null;
                url = null;
                logo = null;
                epg = null;
                ua = null;
                playerType = null;
                origin = null;
                referer = null;
                timeZone = null;
                timeout = null;
            }
        }

        public String getId() {
            normalize();
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public void setKey(String key) {
            this.key = key;
            putSite("key", key);
        }

        public void setName(String name) {
            this.name = name;
            if (isOther()) return;
            if (!isLive() && shouldUseNameKey(getKey())) setKey(keyFromName(getName(), getId()));
            if (isLive()) putLive("name", name);
            else putSite("name", name);
        }

        public void setType(Integer type) {
            this.type = type;
            if (isLive()) putLive("type", type);
            else putSite("type", type);
        }

        public Integer getType() {
            return type == null ? isLive() ? getLiveInt("type", 0) : getSiteInt("type", 3) : type;
        }

        public void setPlayerType(Integer playerType) {
            this.playerType = playerType;
            if (playerType == null) removeLive("playerType");
            else putLive("playerType", playerType);
        }

        public Integer getPlayerType() {
            return playerType == null ? getLiveInt("playerType", null) : playerType;
        }

        public Integer getHide() {
            return hide == null ? getSiteInt("hide", 0) : hide;
        }

        public Integer getSearchable() {
            return searchable == null ? getSiteInt("searchable", 1) : searchable;
        }

        public Integer getChangeable() {
            return changeable == null ? getSiteInt("changeable", 1) : changeable;
        }

        public Integer getQuickSearch() {
            return quickSearch == null ? getSiteInt("quickSearch", 1) : quickSearch;
        }

        public void setApi(String api) {
            this.api = api;
            if (isLive()) putLive("api", api);
            else putSite("api", api);
        }

        public void setExt(String ext) {
            this.ext = ext;
            if (isLive()) putLive("ext", ext);
            else putSite("ext", ext);
        }

        public void setJar(String jar) {
            this.jar = jar;
            if (isLive()) putLive("jar", jar);
            else putSite("jar", jar);
        }

        public void setClick(String click) {
            this.click = click;
            if (isLive()) putLive("click", click);
            else putSite("click", click);
        }

        public void setPlayUrl(String playUrl) {
            this.playUrl = playUrl;
            putSite("playUrl", playUrl);
        }

        public void setUrl(String url) {
            this.url = url;
            putLive("url", url);
        }

        public void setLogo(String logo) {
            this.logo = logo;
            putLive("logo", logo);
        }

        public void setEpg(String epg) {
            this.epg = epg;
            putLive("epg", epg);
        }

        public void setUa(String ua) {
            this.ua = ua;
            putLive("ua", ua);
        }

        public void setOrigin(String origin) {
            this.origin = origin;
            putLive("origin", origin);
        }

        public void setReferer(String referer) {
            this.referer = referer;
            putLive("referer", referer);
        }

        public void setTimeZone(String timeZone) {
            this.timeZone = timeZone;
            putLive("timeZone", timeZone);
        }

        public void setTimeout(Integer timeout) {
            this.timeout = timeout;
            if (timeout == null) removeLive("timeout");
            else putLive("timeout", timeout);
        }

        public void setHide(Integer hide) {
            this.hide = hide;
            putSite("hide", hide);
        }

        public void setSearchable(Integer searchable) {
            this.searchable = searchable;
            putSite("searchable", searchable);
        }

        public void setChangeable(Integer changeable) {
            this.changeable = changeable;
            putSite("changeable", changeable);
        }

        public void setQuickSearch(Integer quickSearch) {
            this.quickSearch = quickSearch;
            putSite("quickSearch", quickSearch);
        }

        public void setSite(JsonObject site) {
            this.site = site;
        }

        public void setLive(JsonObject live) {
            this.live = live;
        }

        public void setOther(JsonObject other) {
            this.other = other;
        }

        public void setOther(String key, JsonElement value) {
            String field = TextUtils.isEmpty(key) ? ROOT_OTHER_FIELD_LIST.get(1) : key.trim();
            JsonObject object = new JsonObject();
            object.add(field, value == null || value.isJsonNull() ? defaultOtherValue(field) : value.deepCopy());
            this.other = object;
            this.name = field;
        }

        public void setOtherKey(String key) {
            String oldKey = getOtherKey();
            JsonElement value = getOtherValue();
            if (value == null || value.isJsonNull()) value = defaultOtherValue(key);
            setOther(key, value);
            if (!TextUtils.equals(oldKey, key)) id = null;
        }

        public void setOtherValue(JsonElement value) {
            setOther(getOtherKey(), value);
            id = null;
        }

        public String getKey() {
            return !TextUtils.isEmpty(key) ? key.trim() : getSiteString("key");
        }

        public String getName() {
            if (isOther()) return TextUtils.isEmpty(getOtherKey()) ? "other" : getOtherKey();
            String value = !TextUtils.isEmpty(name) ? name.trim() : isLive() ? getLiveString("name") : getSiteString("name");
            return TextUtils.isEmpty(value) ? getKey() : value;
        }

        public JsonObject getOther() {
            return other == null ? new JsonObject() : other;
        }

        public String getOtherKey() {
            if (other == null || other.size() == 0) return "";
            for (String key : other.keySet()) return key;
            return "";
        }

        public JsonElement getOtherValue() {
            String key = getOtherKey();
            return TextUtils.isEmpty(key) || other == null || !other.has(key) ? JsonNull.INSTANCE : other.get(key);
        }

        public String getOtherText() {
            JsonElement value = getOtherValue();
            return value == null || value.isJsonNull() ? "" : App.gson().toJson(value);
        }

        public String getOtherKeys() {
            if (other == null || other.size() == 0) return "";
            return String.join(", ", other.keySet());
        }

        public String getApi() {
            return !TextUtils.isEmpty(api) ? api.trim() : isLive() ? getLiveString("api") : getSiteString("api");
        }

        public String getExt() {
            return !TextUtils.isEmpty(ext) ? ext.trim() : isLive() ? getLiveString("ext") : getSiteString("ext");
        }

        public String getJar() {
            return !TextUtils.isEmpty(jar) ? jar.trim() : isLive() ? getLiveString("jar") : getSiteString("jar");
        }

        public String getClick() {
            return !TextUtils.isEmpty(click) ? click.trim() : isLive() ? getLiveString("click") : getSiteString("click");
        }

        public String getPlayUrl() {
            return !TextUtils.isEmpty(playUrl) ? playUrl.trim() : getSiteString("playUrl");
        }

        public String getUrl() {
            return !TextUtils.isEmpty(url) ? url.trim() : getLiveString("url");
        }

        public String getLogo() {
            return !TextUtils.isEmpty(logo) ? logo.trim() : getLiveString("logo");
        }

        public String getEpg() {
            return !TextUtils.isEmpty(epg) ? epg.trim() : getLiveString("epg");
        }

        public String getUa() {
            return !TextUtils.isEmpty(ua) ? ua.trim() : getLiveString("ua");
        }

        public String getOrigin() {
            return !TextUtils.isEmpty(origin) ? origin.trim() : getLiveString("origin");
        }

        public String getReferer() {
            return !TextUtils.isEmpty(referer) ? referer.trim() : getLiveString("referer");
        }

        public String getTimeZone() {
            return !TextUtils.isEmpty(timeZone) ? timeZone.trim() : getLiveString("timeZone");
        }

        public Integer getTimeout() {
            return timeout == null ? getLiveInt("timeout", null) : timeout;
        }

        public Site site() {
            if (isLive() || isOther()) return new Site();
            normalize();
            if (site != null) return siteFromJson();
            Site site = new Site();
            site.setKey(getKey());
            site.setName(getName());
            site.setType(getType());
            site.setApi(UrlUtil.convert(getApi()));
            site.setExt(UrlUtil.convert(getExt()));
            site.setJar(getJar());
            site.setClick(getClick());
            site.setPlayUrl(getPlayUrl());
            site.setHide(getHide());
            site.setSearchable(getSearchable());
            site.setChangeable(getChangeable());
            site.setQuickSearch(getQuickSearch());
            site.setStyle(Style.rect());
            return site;
        }

        public Live live(String spider) {
            normalize();
            return Live.objectFrom(liveObject(), spider);
        }

        private JsonObject liveObject() {
            JsonObject object = live == null ? new JsonObject() : live.deepCopy();
            if (!TextUtils.isEmpty(name)) object.addProperty("name", name.trim());
            else if (!object.has("name")) object.addProperty("name", getName());
            if (type != null) object.addProperty("type", type);
            if (playerType != null) object.addProperty("playerType", playerType);
            if (!TextUtils.isEmpty(url)) object.addProperty("url", url.trim());
            if (!TextUtils.isEmpty(api)) object.addProperty("api", api.trim());
            if (!TextUtils.isEmpty(ext)) object.addProperty("ext", ext.trim());
            if (!TextUtils.isEmpty(jar)) object.addProperty("jar", jar.trim());
            if (!TextUtils.isEmpty(click)) object.addProperty("click", click.trim());
            if (!TextUtils.isEmpty(logo)) object.addProperty("logo", logo.trim());
            if (!TextUtils.isEmpty(epg)) object.addProperty("epg", epg.trim());
            if (!TextUtils.isEmpty(ua)) object.addProperty("ua", ua.trim());
            if (!TextUtils.isEmpty(origin)) object.addProperty("origin", origin.trim());
            if (!TextUtils.isEmpty(referer)) object.addProperty("referer", referer.trim());
            if (!TextUtils.isEmpty(timeZone)) object.addProperty("timeZone", timeZone.trim());
            if (timeout != null) object.addProperty("timeout", timeout);
            return object;
        }

        private Site siteFromJson() {
            JsonObject object = site.deepCopy();
            sanitizeSiteObject(object);
            if (!TextUtils.isEmpty(key)) object.addProperty("key", key.trim());
            else if (!object.has("key")) object.addProperty("key", getKey());
            if (!TextUtils.isEmpty(name)) object.addProperty("name", name.trim());
            if (!TextUtils.isEmpty(api)) object.addProperty("api", api.trim());
            if (!TextUtils.isEmpty(ext)) object.addProperty("ext", ext.trim());
            if (!TextUtils.isEmpty(jar)) object.addProperty("jar", jar.trim());
            if (!TextUtils.isEmpty(click)) object.addProperty("click", click.trim());
            if (!TextUtils.isEmpty(playUrl)) object.addProperty("playUrl", playUrl.trim());
            if (type != null) object.addProperty("type", type);
            if (hide != null) object.addProperty("hide", hide);
            if (searchable != null) object.addProperty("searchable", searchable);
            if (changeable != null) object.addProperty("changeable", changeable);
            if (quickSearch != null) object.addProperty("quickSearch", quickSearch);
            return Site.objectFrom(object, getJar());
        }

        private void sanitizeSiteObject(JsonObject object) {
            object.remove("kind");
            object.remove("enabled");
            object.remove("live");
            // WebHome 已删除：旧条目 site 里的 homePage/extensions/chrome 字段不带进 Site。
            object.remove("homePage");
            object.remove("home_page");
            object.remove("web_home");
            object.remove("extensions");
            object.remove("chromeMode");
            object.remove("webHomeChrome");
            if (object.has("webHome") && object.get("webHome").isJsonPrimitive() && object.getAsJsonPrimitive("webHome").isBoolean()) object.remove("webHome");
        }

        private String getSiteString(String key) {
            return getString(site, key);
        }

        private String getSiteHomeAlias() {
            if (site == null || !site.has("webHome") || !site.get("webHome").isJsonPrimitive()) return "";
            if (site.getAsJsonPrimitive("webHome").isBoolean()) return "";
            return site.get("webHome").getAsString().trim();
        }

        private String getLiveString(String key) {
            return getString(live, key);
        }

        private boolean isBuiltinApi(String value) {
            return TextUtils.isEmpty(value) || "csp_Builtin".equals(value.trim());
        }

        private String getString(JsonObject object, String key) {
            if (object == null || !object.has(key) || !object.get(key).isJsonPrimitive()) return "";
            return object.get(key).getAsString().trim();
        }

        private int getSiteInt(String key, int fallback) {
            try {
                if (site == null || !site.has(key) || !site.get(key).isJsonPrimitive()) return fallback;
                return site.get(key).getAsInt();
            } catch (Exception e) {
                return fallback;
            }
        }

        private Integer getLiveInt(String key, Integer fallback) {
            try {
                if (live == null || !live.has(key) || !live.get(key).isJsonPrimitive()) return fallback;
                return live.get(key).getAsInt();
            } catch (Exception e) {
                return fallback;
            }
        }

        private boolean hasLiveGroups() {
            return live != null && live.has("groups") && live.get("groups").isJsonArray() && !live.getAsJsonArray("groups").isEmpty();
        }

        private String peekKey() {
            if (!TextUtils.isEmpty(key)) return key.trim();
            if (site == null || !site.has("key") || !site.get("key").isJsonPrimitive()) return "";
            return site.get("key").getAsString().trim();
        }

        private List<Item> splitOther() {
            if (!isOther() || other == null || other.size() <= 1) return Collections.singletonList(this);
            List<Item> items = new ArrayList<>();
            String baseId = TextUtils.isEmpty(id) ? "other_" + Util.md5(App.gson().toJson(other)).substring(0, 8) : id;
            for (String key : other.keySet()) {
                Item item = new Item();
                item.id = baseId + "_" + Util.md5(key).substring(0, 6);
                item.enabled = enabled;
                item.kind = KIND_OTHER;
                item.setOther(key, other.get(key));
                items.add(item.normalize());
            }
            return items;
        }

        private void ensureUniqueKey(Set<String> keys) {
            if (isLive() || isOther()) return;
            String base = getKey();
            String key = base;
            int index = 2;
            while (keys.contains(key)) key = base + "_" + index++;
            setKey(key);
            keys.add(key);
        }

        private boolean shouldUseNameKey(String key) {
            return TextUtils.isEmpty(key) || key.startsWith(PREFIX);
        }

        private String keyFromName(String name, String fallback) {
            String slug = slug(name);
            if (TextUtils.isEmpty(slug)) slug = TextUtils.isEmpty(fallback) ? Util.md5(String.valueOf(System.nanoTime())).substring(0, 8) : fallback;
            return PREFIX + slug;
        }

        private String slug(String text) {
            String value = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            StringBuilder builder = new StringBuilder();
            boolean underscore = false;
            for (int i = 0; i < value.length(); ) {
                int codePoint = value.codePointAt(i);
                if (Character.isLetterOrDigit(codePoint) || codePoint == '-' || codePoint == '.') {
                    builder.appendCodePoint(codePoint);
                    underscore = false;
                } else if (!underscore && builder.length() > 0) {
                    builder.append('_');
                    underscore = true;
                }
                i += Character.charCount(codePoint);
            }
            while (builder.length() > 0 && builder.charAt(builder.length() - 1) == '_') builder.deleteCharAt(builder.length() - 1);
            return builder.toString();
        }

        private void putSite(String key, String value) {
            if (site == null) return;
            if (TextUtils.isEmpty(value) && site.has(key) && !site.get(key).isJsonPrimitive()) return;
            site.addProperty(key, value);
        }

        private void putSite(String key, Integer value) {
            if (site != null && value != null) site.addProperty(key, value);
        }

        private void putSite(String key, JsonElement value) {
            if (site != null && value != null) site.add(key, value.deepCopy());
        }

        private void removeSite(String key) {
            if (site != null) site.remove(key);
        }

        private void putLive(String key, String value) {
            if (live == null) return;
            if (TextUtils.isEmpty(value)) {
                removeLive(key);
                return;
            }
            live.addProperty(key, value);
        }

        private void putLive(String key, Integer value) {
            if (live != null && value != null) live.addProperty(key, value);
        }

        private void removeLive(String key) {
            if (live != null) live.remove(key);
        }
    }
}
