package com.fongmi.android.tv.lab;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;


import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipFile;

public final class LabEnv {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final String ABI_ARM64 = "arm64-v8a";
    private static final String ABI_ARMV7 = "armeabi-v7a";

    private LabEnv() {
    }

    public static File baseRoot(Context context) {
        return new File(context.getFilesDir(), "lab");
    }

    public static File sharedBin(Context context) {
        File dir = new File(baseRoot(context), "bin");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** proot 运行时目录名，见 assets/lab/proot/。 */
    private static final String PROOT_DIR = "proot";

    /**
     * 刚解出来的发行版 rootfs 缺 DNS 配置，apt 会以"Temporary failure resolving"之类
     * 难以定位的方式失败，所以这里补上 resolv.conf / hosts，并预建 proot 要绑定的挂载点。
     */
    private static void prepareRootfs(File rootfs) {
        try {
            File etc = new File(rootfs, "etc");
            etc.mkdirs();
            File resolv = new File(etc, "resolv.conf");
            if (!resolv.exists() || resolv.length() == 0) {
                writeSmall(resolv, "nameserver 8.8.8.8\nnameserver 223.5.5.5\n");
            }
            File hosts = new File(etc, "hosts");
            if (!hosts.exists() || hosts.length() == 0) {
                writeSmall(hosts, "127.0.0.1 localhost\n::1 localhost\n");
            }
            for (String dir : new String[]{"dev", "proc", "sys", "root", "tmp"}) {
                new File(rootfs, dir).mkdirs();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 释放 proot 运行时（proot 本体 + loader + 两个依赖 .so）。
     * 取自 Termux 的 aarch64/arm 包，是动态链接的，所以调用方必须同时把
     * {@link #prootEnv} 里的 LD_LIBRARY_PATH 和 PROOT_LOADER 带上。
     */
    public static File ensureProot(Context context) {
        try {
            File dir = prootRoot(context);
            File marker = new File(dir, "proot.version");
            String expected = appVersionCode(context) + ":" + arch();
            String current = marker.exists() ? readSmall(marker) : "";
            if (!expected.equals(current)) {
                dir.mkdirs();
                for (String name : new String[]{"proot", "loader", "loader32", "libtalloc.so.2", "libandroid-shmem.so"}) {
                    try {
                        copyAsset(context, "lab/" + PROOT_DIR + "/" + name, new File(dir, name));
                    } catch (Exception ignored) {
                        // loader32 只存在于 arm64 包里，armv7 缺它是正常的
                    }
                }
                writeSmall(marker, expected);
            }
            File proot = new File(dir, "proot");
            if (!proot.exists()) return null;
            File[] files = dir.listFiles();
            if (files != null) for (File file : files) file.setExecutable(true, false);
            return proot;
        } catch (Exception e) {
            return null;
        }
    }

    public static File prootRoot(Context context) {
        return new File(sharedBin(context), PROOT_DIR);
    }

    /** proot 运行所需的环境变量，叠加到命令的 environment 上。 */
    public static Map<String, String> prootEnv(Context context) {
        Map<String, String> env = new HashMap<>();
        File dir = prootRoot(context);
        env.put("PROOT_LOADER", new File(dir, "loader").getAbsolutePath());
        File loader32 = new File(dir, "loader32");
        if (loader32.exists()) env.put("PROOT_LOADER_32", loader32.getAbsolutePath());
        env.put("PROOT_TMP_DIR", context.getCacheDir().getAbsolutePath());
        return env;
    }

    private static String readSmall(File file) {
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            return out.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "";
        }
    }

    private static void writeSmall(File file, String text) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void copyAsset(Context context, String assetPath, File target) throws IOException {
        if (target.exists()) target.delete();
        if (target.getParentFile() != null) target.getParentFile().mkdirs();
        InputStream in = null;
        try {
            in = context.getAssets().open(assetPath);
        } catch (IOException missing) {
            // PLUGIN-05: lab bootstrap binaries ship as an external core, not in the APK.
            String abi = arch();
            com.fongmi.android.tv.player.ExternalCoreLoader.ensure(context, "lab", abi);
            java.io.File dir = com.fongmi.android.tv.player.ExternalCoreLoader.installedDir(context, "lab", abi);
            if (dir != null) {
                // assetPath is "lab/<name>" or "lab/proot/<name>"; the external zip
                // stores entries relative to "lab/", so strip that prefix.
                String relative = assetPath.startsWith("lab/") ? assetPath.substring(4) : assetPath;
                java.io.File external = new java.io.File(dir, relative);
                if (external.isFile()) in = new FileInputStream(external);
            }
            if (in == null) throw missing;
        }
        try (InputStream source = in; FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int len;
            while ((len = source.read(buf)) != -1) out.write(buf, 0, len);
        }
    }

    public static File packageRoot(Context context, LabModels.Item item) {
        File dir = new File(baseRoot(context), item.name);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File localRoot() {
        return new File(LabConfig.get().getRoot());
    }

    public static int appVersionCode(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    public static void syncVodPlusAssets(Context context) {
        syncAssets(context, "VodPlus", new File(LabConfig.get().getRoot()), false);
    }

    private static void syncAssets(Context context, String assetPath, File dest, boolean overwrite) {
        try {
            String[] children = context.getAssets().list(assetPath);
            if (children != null && children.length > 0) {
                if (!dest.exists()) dest.mkdirs();
                for (String child : children) {
                    syncAssets(context, assetPath + "/" + child, new File(dest, child), overwrite);
                }
                return;
            }
            if (dest.exists() && !overwrite) return;
            if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
            try (InputStream in = context.getAssets().open(assetPath); FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                int len;
                while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            }
        } catch (Exception ignored) {
        }
    }

    /** 包声明的可执行文件名，裸 gz 解压时用它命名落地文件。 */
    private static String binaryName(LabModels.Item item) {
        String rel = TextUtils.isEmpty(item.binary_path) ? item.cmd_name : item.binary_path;
        return TextUtils.isEmpty(rel) ? item.name : new File(rel).getName();
    }

    public static File binary(Context context, LabModels.Item item) {
        String rel = item.binary_path;
        if (TextUtils.isEmpty(rel)) rel = item.cmd_name;
        if (TextUtils.isEmpty(rel)) return null;
        File packageDir = packageRoot(context, item);
        File[] candidates = {
                new File(packageDir, rel),
                new File(packageDir, "bin/" + new File(rel).getName()),
                new File(packageDir, item.cmd_name == null ? item.name : item.cmd_name),
                new File(sharedBin(context), new File(rel).getName()),
                new File(sharedBin(context), item.cmd_name == null ? item.name : item.cmd_name)
        };
        for (File candidate : candidates) {
            if (candidate.exists()) return candidate;
        }
        File local = new File(localRoot(), rel);
        if (local.exists()) return local;
        return candidates[0];
    }

    /**
     * rootfs 类包（Linux 发行版基底）的压缩包内容是整个根文件系统，要解到 rootfs/ 子目录，
     * 而且判断"已安装"看的是 rootfs 非空而不是某个可执行文件。
     * 名字以 ubuntu 开头即算，这样 ubuntu-php / ubuntu-python3 这类各自独立的包都能命中。
     */
    static boolean isRootfs(LabModels.Item item) {
        if (item == null) return false;
        if (Boolean.TRUE.equals(item.rootfs)) return true;
        String name = item.name == null ? "" : item.name.toLowerCase(Locale.ROOT);
        return name.equals("ubuntu") || name.startsWith("ubuntu-") || name.startsWith("ubuntu_");
    }

    public static boolean installed(Context context, LabModels.Item item) {
        if (isRootfs(item)) {
            return usableRootfs(new File(packageRoot(context, item), "rootfs"));
        }
        File bin = binary(context, item);
        if (bin != null && bin.exists()) return true;
        File packageDir = packageRoot(context, item);
        File binDir = new File(packageDir, "bin");
        File runnerDir = new File(packageDir, "runner");
        return nonEmpty(binDir) || nonEmpty(runnerDir) || nonEmpty(new File(packageDir, "rootfs"));
    }

    private static boolean nonEmpty(File dir) {
        if (!dir.exists() || !dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        return files != null && files.length > 0;
    }

    /**
     * rootfs 类包必须解出可用的系统树才算装好。只看"rootfs 非空"会把卸载删了一半的残骸
     * （哪怕只剩 etc/resolv.conf 这种安装时自己写进去的文件）永久当成已安装：详情页据此
     * 隐藏安装按钮，用户既装不上也用不了。
     */
    static boolean usableRootfs(File rootfs) {
        if (!nonEmpty(rootfs)) return false;
        return nonEmpty(new File(rootfs, "usr")) || nonEmpty(new File(rootfs, "bin"));
    }

    /**
     * 实验室运行时必须与 APK 内实际打包的 native 资产一致。
     *
     * <p>不能只看 {@link Build#SUPPORTED_ABIS}：设备可能同时支持 arm64 和 armv7，
     * 但当前 APK 只携带其中一个 ABI（{@code BuildConfig.FLAVOR}，即 {@code arm64_v8a} /
     * {@code armeabi_v7a}）的 7zz/proot。优先使用 APK 的 ABI，只有它未提供时才回退到
     * 设备 ABI 列表；未知架构返回空串，不能默认伪装成 arm64。
     */
    public static String arch() {
        return resolveArch(BuildConfig.FLAVOR, Build.SUPPORTED_ABIS);
    }

    static String resolveArch(String packagedAbi, String[] supportedAbis) {
        String packaged = normalizeAbi(packagedAbi);
        if (isSupportedArch(packaged)) return packaged;
        if (!TextUtils.isEmpty(packagedAbi)) return "";
        if (supportedAbis != null) {
            for (String abi : supportedAbis) {
                String normalized = normalizeAbi(abi);
                if (isSupportedArch(normalized)) return normalized;
            }
        }
        return "";
    }

    static String normalizeAbi(String abi) {
        if (TextUtils.isEmpty(abi)) return "";
        String normalized = abi.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (ABI_ARM64.equals(normalized) || "arm64".equals(normalized) || "aarch64".equals(normalized)) {
            return ABI_ARM64;
        }
        if (ABI_ARMV7.equals(normalized)
                || "armeabi".equals(normalized)
                || "armv7".equals(normalized)
                || "armv7-a".equals(normalized)
                || "armv7a".equals(normalized)) {
            return ABI_ARMV7;
        }
        return normalized;
    }

    private static boolean isSupportedArch(String arch) {
        return ABI_ARM64.equals(arch) || ABI_ARMV7.equals(arch);
    }

    static LabModels.Download findDownload(LabModels.Item item) {
        return findDownload(item, arch());
    }

    static LabModels.Download findDownload(LabModels.Item item, String selectedArch) {
        if (item == null || item.downloads == null || item.downloads.isEmpty()) return null;
        String normalizedArch = normalizeAbi(selectedArch);
        if (!isSupportedArch(normalizedArch)) return null;
        for (LabModels.Download download : item.downloads) {
            if (download != null && normalizedArch.equals(normalizeAbi(download.arch))) return download;
        }
        return null;
    }

    static String downloadError(LabModels.Item item) {
        if (item == null || item.downloads == null || item.downloads.isEmpty()) {
            return "当前环境没有配置下载包";
        }
        String currentArch = arch();
        return TextUtils.isEmpty(currentArch)
                ? "当前 APK/设备架构不支持实验室环境"
                : "当前环境没有适配 " + currentArch + " 的下载包";
    }

    public interface InstallCallback {
        void onProgress(String message);

        /** 下载精确进度：已下载字节 / 总字节（total<=0 表示服务器未返回长度） */
        default void onDownloadProgress(long done, long total) {
        }

        /** 解压精确进度：已解压字节 / 总解压字节（total<=0 表示无法预估） */
        default void onUnzipProgress(long done, long total) {
        }

        /**
         * 解压已完成、正在做不可量化的收尾（chmod 整目录、创建 symlink、写入 installed version 等）。
         * UI 应把状态文字切到"正在完成安装…"并保持进度条 100% 满格，
         * 直到 {@link #onDone()} 触发时再关闭弹窗/显示安装完成——保证进度与真实状态同步。
         */
        default void onFinalizing() {
        }

        void onDone();

        void onError(String message);
    }

    /** 解压进度回调：done=已写入字节，total=压缩包解压后总字节（<=0 表示未知） */
    public interface ExtractProgress {
        void onExtract(long done, long total);
    }

    public static void install(Context context, LabModels.Item item, InstallCallback callback) {
        install(context, item, null, callback);
    }

    public static void install(Context context, LabModels.Item item, String mirror, InstallCallback callback) {
        EXECUTOR.execute(() -> {
            try {
                LabModels.Download download = findDownload(item);
                if (download == null) throw new IOException(downloadError(item));
                File packageDir = packageRoot(context, item);
                packageDir.mkdirs();
                deleteTree(uninstallResidue(context, item));
                for (String dir : item.mkdirList()) {
                    try {
                        new File(expandPath(dir)).mkdirs();
                    } catch (Exception ignored) {
                    }
                }
                boolean ubuntuRootfs = isRootfs(item);
                File root = ubuntuRootfs ? new File(packageDir, "rootfs") : packageDir;
                // 上次卸载/安装留下的残骸既跑不起来也解不干净，先清掉，保证重装落在干净的目录上。
                if (ubuntuRootfs && !usableRootfs(root)) deleteTree(root);
                root.mkdirs();
                String url = download.getUrlByMirror(mirror);
                File archive = new File(context.getCacheDir(), "lab_" + item.name + "_" + sanitizeFileName(fileName(url)));
                if (!loadArchive(context, url, archive, item, callback)) {
                    throw new IOException("找不到压缩包：" + fileName(url) + "\n已搜索：\n" + searchPaths());
                }
                String archiveName = archive.getName().toLowerCase(Locale.ROOT);
                if (callback != null) App.post(() -> callback.onProgress("解压中 ..."));
                extract(archive, root, binaryName(item), (done, total) -> {
                    if (callback != null) callback.onUnzipProgress(done, total);
                });
                if (!TextUtils.isEmpty(download.liburl)) {
                    File libArchive = new File(context.getCacheDir(), "lab_" + item.name + "_lib_" + sanitizeFileName(fileName(download.liburl)));
                    if (!loadArchive(context, download.liburl, libArchive, item, callback)) {
                        throw new IOException("找不到依赖压缩包：" + fileName(download.liburl) + "\n已搜索：\n" + searchPaths());
                    }
                    if (callback != null) App.post(() -> callback.onProgress("解压依赖组件 ..."));
                    extract(libArchive, root, (done, total) -> {
                        if (callback != null) callback.onUnzipProgress(done, total);
                    });
                    libArchive.delete();
                }
                archive.delete();
                if (callback != null) App.post(callback::onFinalizing);
                if (ubuntuRootfs) {
                    ensureProot(context);
                    prepareRootfs(root);
                }
                chmod(packageDir);
                normalizeBinary(item, packageDir);
                chmod(new File(packageDir, "bin"));
                symlinkShared(context, item, packageDir);
                LabConfig.get().saveInstalledVersion(item.name, displayVersion(item));
                if (callback != null) App.post(callback::onDone);
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (callback != null) App.post(() -> callback.onError(message));
            }
        });
    }

    private static void normalizeBinary(LabModels.Item item, File packageDir) {
        String rel = item.binary_path;
        if (TextUtils.isEmpty(rel)) rel = item.cmd_name;
        if (TextUtils.isEmpty(rel)) return;
        String baseName = new File(rel).getName();
        File target = new File(packageDir, "bin/" + baseName);
        if (target.exists()) return;
        File found = findFile(packageDir, baseName, 0);
        if (found != null && found.isFile()) {
            try {
                target.getParentFile().mkdirs();
                com.github.catvod.utils.Path.copy(found, target);
                chmod(target);
            } catch (Exception ignored) {
            }
        }
    }

    private static File findFile(File dir, String name, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 8) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File file : files) {
            if (file.isFile() && name.equals(file.getName())) return file;
        }
        for (File file : files) {
            if (file.isDirectory() && !"rootfs".equals(file.getName())) {
                File found = findFile(file, name, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void symlinkShared(Context context, LabModels.Item item, File packageDir) {
        File shared = sharedBin(context);
        File binDir = new File(packageDir, "bin");
        if (binDir.exists() && binDir.isDirectory()) {
            File[] files = binDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile()) {
                        link(file, new File(shared, file.getName()));
                    }
                }
            }
        }
        String name = item.cmd_name == null ? item.name : item.cmd_name;
        File binary = binary(context, item);
        if (binary != null && binary.exists() && !new File(shared, name).exists()) {
            link(binary, new File(shared, name));
        }
    }

    private static void link(File target, File link) {
        try {
            if (link.exists()) link.delete();
            Runtime.getRuntime().exec(new String[]{"ln", "-sf", target.getAbsolutePath(), link.getAbsolutePath()}).waitFor();
        } catch (Exception ignored) {
        }
    }

    private static boolean loadArchive(Context context, String url, File target, LabModels.Item item, InstallCallback callback) throws IOException {
        String fileName = fileName(url);
        File local = findLocalArchive(url);
        if (local.exists()) {
            if (callback != null) App.post(() -> callback.onProgress("使用本地文件 " + fileName + " ..."));
            com.github.catvod.utils.Path.copy(local, target);
            return true;
        }
        String expanded = expandUrl(url);
        if (callback != null) App.post(() -> callback.onProgress("下载 " + fileName + " ..."));
        try {
            download(expanded, target, callback, fileName);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String localArchivePath(String url) {
        return LabConfig.get().getRoot() + "/EnvFiles/" + fileName(url);
    }

    private static File findLocalArchive(String url) {
        String name = fileName(url);
        String root = LabConfig.get().getRoot();
        String[] dirs = {
                root + "/EnvFiles",
                root + "/EnvFiles/二进制",
                root + "/EnvFiles/环境市场",
                "/storage/emulated/0/peekpro/EnvFiles",
                "/storage/emulated/0/peekpro/EnvFiles/二进制",
                "/storage/emulated/0/peekpro/EnvFiles/环境市场",
                "/storage/emulated/0/peekpro/scripts",
                "/storage/emulated/0/peekpro/Proxy",
                "/storage/emulated/0/peekpro",
                root + "/Download",
                "/storage/emulated/0/Download",
                root
        };
        List<String> names = new ArrayList<>();
        names.add(name);
        if ("php.zip".equals(name)) {
            names.add("php-arm64.zip");
            names.add("php_arm64.zip");
        }
        for (String dir : dirs) {
            for (String candidate : names) {
                File file = new File(dir, candidate);
                if (file.exists()) return file;
            }
        }
        return new File(localArchivePath(url));
    }

    private static String searchPaths() {
        String root = LabConfig.get().getRoot();
        return root + "/EnvFiles\n"
                + root + "/EnvFiles/二进制\n"
                + root + "/EnvFiles/环境市场\n"
                + "/storage/emulated/0/peekpro/EnvFiles\n"
                + "/storage/emulated/0/peekpro/EnvFiles/二进制\n"
                + "/storage/emulated/0/peekpro/EnvFiles/环境市场\n"
                + "/storage/emulated/0/peekpro/scripts\n"
                + "/storage/emulated/0/peekpro/Proxy\n"
                + "/storage/emulated/0/peekpro\n"
                + root + "/Download\n"
                + "/storage/emulated/0/Download\n"
                + root;
    }

    private static String expandPath(String path) {
        return path.replace("{serverPort}", LabConfig.serverPort())
                .replace("{dataPath}", LabConfig.dataPath())
                .replace("{sdcard}", "/storage/emulated/0");
    }

    /** 卸载残留目录：递归删除失败时把整包挪到这里，让已安装状态立刻消失。 */
    public static File uninstallResidue(Context context, LabModels.Item item) {
        return new File(baseRoot(context), item.name + ".removed");
    }

    /**
     * 卸载必须"删干净，或者明确报告失败"。旧实现忽略 {@link File#delete()} 的返回值，
     * 删不掉的残骸继续被 {@link #installed} 当成已安装：详情页随即隐藏安装按钮，
     * 用户既卸载不掉也装不回来。删除失败时先把整包改名挪开——改名只要求父目录可写，
     * 几乎一定成功，这样已安装状态会立刻消失，用户可以直接重装，残留留给下次清理。
     *
     * @return 包目录是否已经真的不存在
     */
    public static boolean uninstall(Context context, LabModels.Item item) {
        File packageDir = new File(baseRoot(context), item.name);
        File residue = uninstallResidue(context, item);
        deleteTree(residue);
        boolean removed = deleteTree(packageDir);
        if (!removed && packageDir.exists() && packageDir.renameTo(residue)) {
            removed = !packageDir.exists();
            deleteTree(residue);
        }
        removeSharedLinks(context, packageDir);
        if (removed) LabConfig.get().clearInstalledVersion(item.name);
        return removed;
    }

    private static void removeSharedLinks(Context context, File packageDir) {
        File[] links = sharedBin(context).listFiles();
        if (links == null) return;
        String prefix = packageDir.getAbsolutePath();
        for (File link : links) {
            try {
                Process process = Runtime.getRuntime().exec(new String[]{"readlink", link.getAbsolutePath()});
                String target = new String(readAll(process.getInputStream()), StandardCharsets.UTF_8).trim();
                process.waitFor();
                if (target.startsWith(prefix)) link.delete();
            } catch (Exception ignored) {
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
        return out.toByteArray();
    }

    public static String displayVersion(LabModels.Item item) {
        LabModels.Download download = findDownload(item);
        if (download != null && !TextUtils.isEmpty(download.version)) return download.version;
        return item.version == null ? "" : item.version;
    }

    public static int compareVersions(String a, String b) {
        String[] left = (a == null ? "" : a.replaceAll("[^0-9.]", "")).split("\\.");
        String[] right = (b == null ? "" : b.replaceAll("[^0-9.]", "")).split("\\.");
        int max = Math.max(left.length, right.length);
        for (int i = 0; i < max; i++) {
            int l = i < left.length ? parseInt(left[i]) : 0;
            int r = i < right.length ? parseInt(right[i]) : 0;
            if (l > r) return 1;
            if (l < r) return -1;
        }
        return 0;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return 0;
        }
    }

    private static String expandUrl(String url) {
        return url.replace("{serverPort}", LabConfig.serverPort())
                .replace("{dataPath}", LabConfig.dataPath())
                .replace("{sdcard}", "/storage/emulated/0");
    }

    private static String fileName(String url) {
        int idx = url.lastIndexOf('/');
        return idx >= 0 ? url.substring(idx + 1) : url;
    }

    private static String sanitizeFileName(String name) {
        if (name == null) return "archive";
        int query = name.indexOf('?');
        if (query >= 0) name = name.substring(0, query);
        int hash = name.indexOf('#');
        if (hash >= 0) name = name.substring(0, hash);
        String cleaned = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "archive" : cleaned;
    }

    private static void download(String url, File target) throws IOException {
        download(url, target, null, null);
    }

    private static void download(String url, File target, InstallCallback callback, String fileName) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(120000);
        conn.setRequestProperty("User-Agent", "WebHTV-Lab");
        int code = conn.getResponseCode();
        if (code != 200) throw new IOException("下载失败 HTTP " + code);
        long total = conn.getContentLengthLong();
        long downloaded = 0;
        long lastPost = 0;
        try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
                downloaded += len;
                if (downloaded - lastPost >= 102400 || downloaded >= total) {
                    lastPost = downloaded;
                    final long d = downloaded, t = total;
                    if (callback != null) App.post(() -> callback.onDownloadProgress(d, t));
                }
            }
        } finally {
            conn.disconnect();
        }
        final long d = downloaded, t = total;
        if (callback != null) App.post(() -> callback.onDownloadProgress(d, t));
    }

    /** 人类可读的文件大小，用于下载进度文案 */
    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int u = (int) (Math.log(bytes) / Math.log(1024));
        String[] units = {"KB", "MB", "GB", "TB"};
        int idx = Math.min(u - 1, units.length - 1);
        return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024, idx + 1), units[idx]);
    }

    private static void extract(File archive, File root) throws IOException {
        extract(archive, root, null);
    }

    private static void extract(File archive, File root, ExtractProgress cb) throws IOException {
        extract(archive, root, null, cb);
    }

    /**
     * @param singleName 裸 gzip（整个包就是一个压缩过的可执行文件，如 mihomo 官方 release）解压后的落地文件名；
     *                   传 null 时回落到压缩包自身的名字。
     */
    private static void extract(File archive, File root, String singleName, ExtractProgress cb) throws IOException {
        long total = cb != null ? measure(archive) : 0;
        if (tryExtractByMagic(archive, root, singleName, total, cb)) return;
        String name = archive.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".zip")) {
            extractZip(archive, root, total, cb);
        } else if (name.endsWith(".tar.gz") || name.endsWith(".tgz")) {
            try (InputStream in = new GZIPInputStream(new FileInputStream(archive))) {
                extractTar(in, root, total, cb);
            }
        } else if (name.endsWith(".gz")) {
            extractGzip(archive, root, singleName, total, cb);
        } else if (name.endsWith(".deb")) {
            extractDeb(archive, root, total, cb);
        } else {
            throw new IOException("不支持的压缩格式: " + archive.getName());
        }
    }

    private static boolean tryExtractByMagic(File archive, File root, String singleName, long total, ExtractProgress cb) throws IOException {
        byte[] magic = new byte[8];
        int offset = 0;
        try (InputStream in = new FileInputStream(archive)) {
            while (offset < magic.length) {
                int read = in.read(magic, offset, magic.length - offset);
                if (read < 0) break;
                offset += read;
            }
        }
        if (offset >= 2 && magic[0] == 'P' && magic[1] == 'K') {
            extractZip(archive, root, total, cb);
            return true;
        }
        if (offset >= 2 && (magic[0] & 0xFF) == 0x1F && (magic[1] & 0xFF) == 0x8B) {
            extractGzip(archive, root, singleName, total, cb);
            return true;
        }
        if (offset >= 8 && "!<arch>\n".equals(new String(magic, 0, 8, StandardCharsets.US_ASCII))) {
            extractDeb(archive, root, total, cb);
            return true;
        }
        return false;
    }

    /**
     * gzip 包有两种：tar.gz（内层是 tar 归档）和裸 gz（整包就是一个压缩过的可执行文件，
     * 如 mihomo 官方 release）。按内层 tar 标记区分，裸 gz 直接落地成 bin/ 下的单个文件。
     */
    private static void extractGzip(File archive, File root, String singleName, long total, ExtractProgress cb) throws IOException {
        if (gzipHasTar(archive)) {
            try (InputStream in = new GZIPInputStream(new FileInputStream(archive))) {
                extractTar(in, root, total, cb);
            }
            return;
        }
        String name = TextUtils.isEmpty(singleName) ? stripGzSuffix(archive.getName()) : singleName;
        File target = new File(root, "bin/" + name);
        if (target.getParentFile() != null) target.getParentFile().mkdirs();
        Progress p = new Progress(total, cb);
        try (InputStream in = new GZIPInputStream(new FileInputStream(archive)); FileOutputStream out = new FileOutputStream(target)) {
            copyProg(in, out, p);
        }
        if (cb != null) cb.onExtract(total > 0 ? total : p.done, total > 0 ? total : p.done);
    }

    /** tar 头在偏移 257 处有 "ustar" 标记，据此判断 gzip 内层是否为 tar 归档。 */
    private static boolean gzipHasTar(File archive) {
        try (InputStream in = new GZIPInputStream(new FileInputStream(archive))) {
            byte[] header = new byte[265];
            int offset = 0;
            while (offset < header.length) {
                int read = in.read(header, offset, header.length - offset);
                if (read < 0) break;
                offset += read;
            }
            if (offset < header.length) return false;
            return "ustar".equals(new String(header, 257, 5, StandardCharsets.US_ASCII));
        } catch (Exception e) {
            return false;
        }
    }

    private static String stripGzSuffix(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".gz") ? name.substring(0, name.length() - 3) : name;
    }

    private static void extractDeb(File archive, File root, long total, ExtractProgress cb) throws IOException {
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(archive))) {
            byte[] magic = new byte[8];
            readFully(in, magic);
            if (!"!<arch>\n".equals(new String(magic, StandardCharsets.US_ASCII))) {
                throw new IOException("无效的 deb 包");
            }
            while (true) {
                byte[] header = new byte[60];
                if (!readFully(in, header)) break;
                String name = new String(header, 0, 16, StandardCharsets.US_ASCII).trim();
                String sizeText = new String(header, 48, 10, StandardCharsets.US_ASCII).trim();
                long size = Long.parseLong(sizeText);
                if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
                if ("data.tar.xz".equals(name)) {
                    throw new IOException("不支持 xz 压缩的 deb 包");
                }
                if ("data.tar.gz".equals(name)) {
                    byte[] data = new byte[(int) size];
                    readFully(in, data);
                    try (InputStream decomp = new GZIPInputStream(new ByteArrayInputStream(data))) {
                        extractTar(decomp, root, total, cb);
                    }
                    return;
                }
                skipFully(in, size);
                if ((size & 1L) == 1L) in.read();
            }
        }
    }

    private static boolean readFully(InputStream in, byte[] buf) throws IOException {
        int offset = 0;
        while (offset < buf.length) {
            int len = in.read(buf, offset, buf.length - offset);
            if (len < 0) return offset == 0 ? false : true;
            offset += len;
        }
        return true;
    }

    private static void skipFully(InputStream in, long size) throws IOException {
        long remaining = size;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() == -1) throw new IOException("deb 数据截断");
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private static void extractZip(File archive, File root, long total, ExtractProgress cb) throws IOException {
        Progress p = new Progress(total, cb);
        try (ZipFile zip = new ZipFile(archive, StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry entry = en.nextElement();
                File target = safeTarget(root, entry.getName());
                if (entry.isDirectory()) {
                    target.mkdirs();
                    continue;
                }
                target.getParentFile().mkdirs();
                try (InputStream in = zip.getInputStream(entry); FileOutputStream out = new FileOutputStream(target)) {
                    copyProg(in, out, p);
                }
                if (cb != null) cb.onExtract(p.done, total);
            }
        }
        if (cb != null) cb.onExtract(total, total);
    }

    private static void extractTar(InputStream in, File root, long total, ExtractProgress cb) throws IOException {
        Progress p = new Progress(total, cb);
        TarReader tar = new TarReader(in);
        TarReader.Entry entry;
        while ((entry = tar.next()) != null) {
            File target = safeTarget(root, entry.name);
            if (entry.isDirectory()) {
                target.mkdirs();
                continue;
            }
            if (target.getParentFile() != null) target.getParentFile().mkdirs();
            // 发行版 rootfs 里 /bin /lib /sbin 都是指向 usr/* 的符号链接，
            // 当成普通空文件写下去会让动态加载器和所有命令都找不到，rootfs 直接不可用。
            if (entry.isSymbolicLink()) {
                makeSymlink(target, entry.linkName);
                continue;
            }
            if (entry.isLink()) {
                makeHardlink(root, target, entry.linkName);
                continue;
            }
            if (!entry.isRegular()) continue;
            try (FileOutputStream out = new FileOutputStream(target)) {
                copyProg(tar, out, p);
            }
            if ((entry.mode & 0111) != 0) target.setExecutable(true, false);
            if (cb != null) cb.onExtract(p.done, total);
        }
        if (cb != null) cb.onExtract(total, total);
    }

    /**
     * 最小 tar 读取器（ustar + GNU 长名/长链接 + pax path/linkpath/size），
     * 顶替 commons-compress 的 TarArchiveInputStream：Lab 只需要顺序读条目、
     * 区分目录/普通文件/符号链接/硬链接并拿到 mode，不需要随机访问。
     * read() 只读当前条目的数据，next() 自动跳过未读完的条目与 512 对齐填充。
     */
    private static final class TarReader extends InputStream {

        static final class Entry {
            String name;
            String linkName;
            long size;
            int mode;
            char type;

            boolean isDirectory() {
                return type == '5' || name.endsWith("/");
            }

            boolean isSymbolicLink() {
                return type == '2';
            }

            boolean isLink() {
                return type == '1';
            }

            boolean isRegular() {
                return type == 0 || type == '0' || type == '7';
            }
        }

        private final InputStream in;
        private long remaining;
        private long padding;

        TarReader(InputStream in) {
            this.in = in;
        }

        Entry next() throws IOException {
            skipFully(remaining + padding);
            remaining = 0;
            padding = 0;
            String longName = null;
            String longLink = null;
            java.util.Map<String, String> pax = null;
            while (true) {
                byte[] header = new byte[512];
                if (!readFully(header)) return null;
                if (isZero(header)) return null;
                Entry entry = new Entry();
                entry.name = text(header, 0, 100);
                entry.mode = (int) number(header, 100, 8);
                entry.size = number(header, 124, 12);
                entry.type = (char) header[156];
                entry.linkName = text(header, 157, 100);
                String prefix = text(header, 345, 155);
                if (!prefix.isEmpty()) entry.name = prefix + "/" + entry.name;
                remaining = entry.size;
                padding = (512 - (entry.size % 512)) % 512;
                if (entry.type == 'L' || entry.type == 'K') {
                    String value = readEntryText();
                    if (entry.type == 'L') longName = value;
                    else longLink = value;
                    continue;
                }
                if (entry.type == 'x' || entry.type == 'g') {
                    if (entry.type == 'x') pax = parsePax(readEntryText());
                    else skipEntry();
                    continue;
                }
                if (longName != null) entry.name = longName;
                if (longLink != null) entry.linkName = longLink;
                if (pax != null) {
                    if (pax.containsKey("path")) entry.name = pax.get("path");
                    if (pax.containsKey("linkpath")) entry.linkName = pax.get("linkpath");
                    if (pax.containsKey("size")) {
                        // pax size 覆盖头里的 size（大文件）；数据长度以它为准
                        long size = Long.parseLong(pax.get("size"));
                        remaining = size;
                        padding = (512 - (size % 512)) % 512;
                        entry.size = size;
                    }
                }
                return entry;
            }
        }

        private String readEntryText() throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int len;
            while ((len = read(buf)) != -1) out.write(buf, 0, len);
            skipFully(padding);
            padding = 0;
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            int nul = text.indexOf('\0');
            return nul >= 0 ? text.substring(0, nul) : text;
        }

        private void skipEntry() throws IOException {
            skipFully(remaining + padding);
            remaining = 0;
            padding = 0;
        }

        private java.util.Map<String, String> parsePax(String text) {
            java.util.Map<String, String> map = new HashMap<>();
            int pos = 0;
            while (pos < text.length()) {
                int space = text.indexOf(' ', pos);
                if (space < 0) break;
                int length;
                try {
                    length = Integer.parseInt(text.substring(pos, space));
                } catch (NumberFormatException e) {
                    break;
                }
                if (length <= 0 || pos + length > text.length()) break;
                String record = text.substring(space + 1, pos + length).trim();
                int eq = record.indexOf('=');
                if (eq > 0) map.put(record.substring(0, eq), record.substring(eq + 1));
                pos += length;
            }
            return map;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int value = in.read();
            if (value >= 0) remaining--;
            return value;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            if (remaining <= 0) return -1;
            int read = in.read(buf, off, (int) Math.min(len, remaining));
            if (read > 0) remaining -= read;
            return read;
        }

        private boolean readFully(byte[] buf) throws IOException {
            int offset = 0;
            while (offset < buf.length) {
                int len = in.read(buf, offset, buf.length - offset);
                if (len < 0) return offset > 0 && isZero(buf);
                offset += len;
            }
            return true;
        }

        private void skipFully(long size) throws IOException {
            long left = size;
            while (left > 0) {
                long skipped = in.skip(left);
                if (skipped <= 0) {
                    if (in.read() == -1) return;
                    left--;
                } else {
                    left -= skipped;
                }
            }
        }

        private static boolean isZero(byte[] buf) {
            for (byte b : buf) if (b != 0) return false;
            return true;
        }

        private static String text(byte[] buf, int off, int len) {
            int end = off;
            while (end < off + len && buf[end] != 0) end++;
            return new String(buf, off, end - off, StandardCharsets.UTF_8).trim();
        }

        /** tar 数值字段：八进制 ASCII，或 GNU base-256（首字节高位置 1）。 */
        private static long number(byte[] buf, int off, int len) {
            if ((buf[off] & 0x80) != 0) {
                long value = buf[off] & 0x7F;
                for (int i = off + 1; i < off + len; i++) value = (value << 8) | (buf[i] & 0xFFL);
                return value;
            }
            long value = 0;
            for (int i = off; i < off + len; i++) {
                byte b = buf[i];
                if (b >= '0' && b <= '7') value = value * 8 + (b - '0');
                else if (value > 0) break;
            }
            return value;
        }
    }

    /** 按归档里声明的原样建符号链接（相对/绝对都保留），失败再退回 ln -s。 */
    private static void makeSymlink(File target, String linkName) {
        if (TextUtils.isEmpty(linkName)) return;
        try {
            deleteQuietly(target);
            java.nio.file.Files.createSymbolicLink(target.toPath(), new File(linkName).toPath());
        } catch (Throwable e) {
            try {
                Runtime.getRuntime().exec(new String[]{"ln", "-sfn", linkName, target.getAbsolutePath()}).waitFor();
            } catch (Exception ignored) {
            }
        }
    }

    /** 硬链接指向归档中较早出现的条目；建不了就退化成复制。 */
    private static void makeHardlink(File root, File target, String linkName) {
        if (TextUtils.isEmpty(linkName)) return;
        try {
            File source = safeTarget(root, linkName);
            if (!source.exists()) return;
            deleteQuietly(target);
            try {
                java.nio.file.Files.createLink(target.toPath(), source.toPath());
            } catch (Throwable e) {
                com.github.catvod.utils.Path.copy(source, target);
                if (source.canExecute()) target.setExecutable(true, false);
            }
        } catch (Exception ignored) {
        }
    }

    private static File safeTarget(File root, String name) throws IOException {
        File target = new File(root, name);
        String rootPath = root.getCanonicalPath();
        String targetPath = target.getCanonicalPath();
        if (!targetPath.startsWith(rootPath + File.separator) && !targetPath.equals(rootPath)) {
            throw new IOException("非法路径: " + name);
        }
        return target;
    }

    private static void copy(InputStream in, FileOutputStream out) throws IOException {
        byte[] buf = new byte[16384];
        int len;
        while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
    }

    private static final class Progress {
        long done;
        final long total;
        final ExtractProgress cb;

        Progress(long total, ExtractProgress cb) {
            this.total = total;
            this.cb = cb;
        }
    }

    /** 带进度累加的拷贝：每写入约 256KB 回调一次，结束再补一次 100% */
    private static void copyProg(InputStream in, OutputStream out, Progress p) throws IOException {
        byte[] buf = new byte[16384];
        int len;
        long since = 0;
        while ((len = in.read(buf)) != -1) {
            out.write(buf, 0, len);
            if (p != null) {
                p.done += len;
                since += len;
                if (since >= 262144) {
                    since = 0;
                    if (p.cb != null) p.cb.onExtract(p.done, p.total);
                }
            }
        }
        if (p != null && p.cb != null) p.cb.onExtract(p.done, p.total);
    }

    /** 预估压缩包解压后的总字节数；无法预估时返回 0（UI 退化为不确定进度） */
    private static long measure(File archive) {
        try {
            String lower = archive.getName().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".zip")) return measureZip(archive);
            if (lower.endsWith(".tar.gz") || lower.endsWith(".tgz")) {
                try (InputStream in = new GZIPInputStream(new FileInputStream(archive))) {
                    return measureTarStream(in);
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private static long measureZip(File archive) throws IOException {
        long total = 0;
        try (ZipFile zip = new ZipFile(archive, StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory()) total += e.getSize();
            }
        }
        return total;
    }

    private static long measureTarStream(InputStream in) throws IOException {
        long total = 0;
        TarReader tar = new TarReader(in);
        TarReader.Entry e;
        while ((e = tar.next()) != null) {
            if (!e.isDirectory()) total += e.size;
        }
        return total;
    }

    private static void chmod(File root) {
        if (root == null || !root.exists()) return;
        // 一次性递归 chmod 整目录：nodejs 静态版解压后有几万文件，
        // 逐文件 exec("chmod 755") 会产生几万次进程 fork + waitFor，是"解压 100% 后仍卡几秒"的真正元凶。
        // 改用一条 chmod -R 让内核在 C 层递归，耗时从"秒级"降到"毫秒级"，
        // 从而保证「解压 100% → 收尾 → 关闭弹窗/提示安装完成」三者几乎瞬时同步。
        try {
            Runtime.getRuntime().exec(new String[]{"chmod", "-R", "755", root.getAbsolutePath()}).waitFor();
            return;
        } catch (Exception ignored) {
        }
        // 回退：保持旧行为（逐文件），仅在上面的递归命令不可用时走这里
        if (!root.isDirectory()) return;
        File[] files = root.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                chmod(file);
            } else if (!file.canExecute() && isBinary(file.getName())) {
                try {
                    Runtime.getRuntime().exec(new String[]{"chmod", "755", file.getAbsolutePath()}).waitFor();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static boolean isBinary(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains(".") && !lower.endsWith(".so")) return false;
        return true;
    }

    private static void deleteQuietly(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) for (File f : files) deleteQuietly(f);
        }
        file.delete();
    }

    private static final int MAX_DELETE_DEPTH = 64;

    /**
     * 递归删除，返回这条路径是否真的消失了。
     *
     * <p>和 {@link #deleteQuietly} 的两点差别都是为"删干净"：解压出来的 rootfs 与 apt 装出来的
     * 目录里到处都是符号链接，其中指向宿主机绝对路径（/usr/bin/...、/proc/...）的那些在
     * Android 沙箱里是悬空的。悬空链接 {@code exists()} 为 false，旧实现直接跳过不删，
     * 父目录随之删不掉，残骸就永久留在 rootfs 里。这里按路径本身判断并逐个 unlink；
     * 同时链接只删链接本身，不跟进目标目录，避免顺着绝对链接误删宿主目录，
     * 深度上限则兜住链接成环的情况。
     */
    static boolean deleteTree(File file) {
        return deleteTree(file, 0);
    }

    private static boolean deleteTree(File file, int depth) {
        if (file == null || depth > MAX_DELETE_DEPTH) return false;
        boolean link = isLink(file);
        if (!link && !file.exists()) return true;
        boolean directory = !link && file.isDirectory();
        if (directory) {
            File[] files = file.listFiles();
            if (files != null) for (File child : files) deleteTree(child, depth + 1);
        }
        if (!file.delete() && directory) {
            unlockTree(file, depth);
            File[] files = file.listFiles();
            if (files != null) for (File child : files) deleteTree(child, depth + 1);
            file.delete();
        }
        return !file.exists() && !isLink(file);
    }

    /** 解压时带回的只读目录/文件是删除失败最常见的原因，重试前先把整棵树放开。 */
    private static void unlockTree(File file, int depth) {
        if (file == null || depth > MAX_DELETE_DEPTH) return;
        file.setWritable(true);
        file.setReadable(true);
        file.setExecutable(true);
        if (isLink(file) || !file.isDirectory()) return;
        File[] files = file.listFiles();
        if (files != null) for (File child : files) unlockTree(child, depth + 1);
    }

    /** 只判断这条路径本身是不是符号链接：JVM 单元测试走 nio，Android 低版本退回 lstat。 */
    private static boolean isLink(File file) {
        try {
            return java.nio.file.Files.isSymbolicLink(file.toPath());
        } catch (Throwable ignored) {
        }
        try {
            return android.system.OsConstants.S_ISLNK(android.system.Os.lstat(file.getAbsolutePath()).st_mode);
        } catch (Throwable ignored) {
        }
        return false;
    }

    public interface ProgressCallback {
        void onProgress(String message);
    }

    public static String dependencyCheckPath(LabModels.CommandDownload dep) {
        if (dep == null || TextUtils.isEmpty(dep.check_file)) return null;
        if (dep.check_file.startsWith("/")) return dep.check_file;
        return new File(LabConfig.get().getRoot(), dep.check_file).getAbsolutePath();
    }

    public static String dependencySavePath(LabModels.CommandDownload dep) {
        if (dep == null || TextUtils.isEmpty(dep.save_to)) return null;
        String path = expandPath(dep.save_to);
        if (path.startsWith("/")) return path;
        return new File(LabConfig.get().getRoot(), path).getAbsolutePath();
    }

    public static String dependencyExtractPath(LabModels.CommandDownload dep) {
        if (dep == null || TextUtils.isEmpty(dep.extract_to)) return LabConfig.get().getRoot();
        String path = expandPath(dep.extract_to);
        if (path.startsWith("/")) return path;
        return new File(LabConfig.get().getRoot(), path).getAbsolutePath();
    }

    public static boolean dependencyNeeded(LabModels.CommandDownload dep) {
        if (dep == null || TextUtils.isEmpty(dep.url)) return false;
        String save = dependencySavePath(dep);
        if (save != null) return !new File(save).exists();
        String check = dependencyCheckPath(dep);
        if (check != null) return !new File(check).exists();
        return !new File(dependencyExtractPath(dep), depMarker(dep)).exists();
    }

    private static String depMarker(LabModels.CommandDownload dep) {
        String url = dep.url == null ? "" : dep.url;
        return ".lab_dep_ok_" + Integer.toHexString(url.hashCode());
    }

    public static void prepareDependency(Context context, LabModels.CommandDownload dep, ProgressCallback callback) throws IOException {
        if (dep == null) return;
        if (!dependencyNeeded(dep)) return;
        String rawUrl = dep.url;
        if (TextUtils.isEmpty(rawUrl)) {
            if (dep.required) throw new IOException("缺少依赖下载地址");
            return;
        }
        String url = expandUrl(rawUrl);
        String name = fileName(url);
        File target = new File(context.getCacheDir(), "lab_dep_" + name);
        File local = findLocalArchive(url);
        if (local.exists()) {
            if (callback != null) App.post(() -> callback.onProgress("使用本地文件 " + name + " ..."));
            com.github.catvod.utils.Path.copy(local, target);
        } else {
            if (callback != null) App.post(() -> callback.onProgress("下载 " + name + " ..."));
            download(url, target);
        }
        String save = dependencySavePath(dep);
        if (save != null) {
            File saveFile = new File(save);
            saveFile.getParentFile().mkdirs();
            if (callback != null) App.post(() -> callback.onProgress("保存到 " + saveFile.getAbsolutePath() + " ..."));
            com.github.catvod.utils.Path.copy(target, saveFile);
            target.delete();
            return;
        }
        File extractRoot = new File(dependencyExtractPath(dep));
        extractRoot.mkdirs();
        File staging = new File(context.getCacheDir(), "lab_extract_" + System.currentTimeMillis());
        staging.mkdirs();
        if (callback != null) App.post(() -> callback.onProgress("解压到 " + extractRoot.getAbsolutePath() + " ..."));
        extract(target, staging);
        chmod(staging);
        File[] top = staging.listFiles();
        File source = staging;
        if (top != null) {
            if (top.length == 1 && top[0].isDirectory()) {
                source = top[0];
            } else {
                String targetName = extractRoot.getName();
                for (File entry : top) {
                    if (entry.isDirectory() && entry.getName().equals(targetName)) {
                        source = entry;
                        break;
                    }
                }
            }
        }
        mergeTree(source, extractRoot);
        deleteQuietly(staging);
        target.delete();
        String check = dependencyCheckPath(dep);
        if (check != null) {
            File checkFile = new File(check);
            if (!checkFile.exists()) {
                File found = findFile(extractRoot, checkFile.getName(), 8);
                if (found != null && found.isFile()) {
                    try {
                        checkFile.getParentFile().mkdirs();
                        com.github.catvod.utils.Path.copy(found, checkFile);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        try {
            new File(extractRoot, depMarker(dep)).createNewFile();
        } catch (Exception ignored) {
        }
    }

    private static void mergeTree(File src, File dst) throws IOException {
        mergeTree(src, dst, 0);
    }

    private static void mergeTree(File src, File dst, int depth) throws IOException {
        if (depth > 40) return; // 防御性护栏：防止畸形压缩包（如符号链接环/异常嵌套）导致无限递归、栈溢出
        if (src == null || !src.exists()) return;
        if (src.isDirectory()) {
            if (!dst.exists()) dst.mkdirs();
            File[] children = src.listFiles();
            if (children == null) return;
            for (File child : children) mergeTree(child, new File(dst, child.getName()), depth + 1);
        } else {
            if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
            com.github.catvod.utils.Path.copy(src, dst);
        }
    }

}
