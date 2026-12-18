package com.fongmi.android.tv.utils;

import android.Manifest;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.impl.PermissionCallback;
import com.fongmi.android.tv.core.AppContext;
import com.github.catvod.crawler.SpiderDebug;
import com.permissionx.guolindev.PermissionX;

import java.util.function.Consumer;

public class PermissionUtil {

    /** Storage-permission facts owned by {@code setting}; injected so utils does not import it. */
    public static volatile java.util.function.BooleanSupplier fileManagerIn = () -> false;
    public static volatile java.util.function.BooleanSupplier fileAccessIn = () -> false;

    public static void requestAudio(FragmentActivity activity, Consumer<Boolean> callback) {
        PermissionX.init(activity).permissions(Manifest.permission.RECORD_AUDIO).request(new PermissionCallback(callback));
    }

    public static void requestFile(FragmentActivity activity, Consumer<Boolean> callback) {
        if (hasFileAccess(callback)) return;
        boolean fileManager = shouldRequestFileManager();
        SpiderDebug.log("permission", "request file access managerRequired=%s", fileManager);
        if (fileManager) PermissionX.init(activity).permissions().requestManageExternalStoragePermissionNow(new PermissionCallback(result -> finishFileRequest(callback, result)));
        else requestLegacyFile(activity, callback);
    }

    public static void requestFile(Fragment fragment, Consumer<Boolean> callback) {
        if (hasFileAccess(callback)) return;
        boolean fileManager = shouldRequestFileManager();
        SpiderDebug.log("permission", "request file access managerRequired=%s", fileManager);
        if (fileManager) PermissionX.init(fragment).permissions().requestManageExternalStoragePermissionNow(new PermissionCallback(result -> finishFileRequest(callback, result)));
        else requestLegacyFile(fragment, callback);
    }

    private static void requestLegacyFile(FragmentActivity activity, Consumer<Boolean> callback) {
        PermissionX.init(activity).permissions(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE).request(new PermissionCallback(result -> finishFileRequest(callback, result)));
    }

    private static void requestLegacyFile(Fragment fragment, Consumer<Boolean> callback) {
        PermissionX.init(fragment).permissions(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE).request(new PermissionCallback(result -> finishFileRequest(callback, result)));
    }

    private static boolean shouldRequestFileManager() {
        return fileManagerIn.getAsBoolean() && AppContext.current().context().getApplicationInfo().targetSdkVersion >= Build.VERSION_CODES.R;
    }

    private static boolean hasFileAccess(Consumer<Boolean> callback) {
        if (!fileAccessIn.getAsBoolean()) return false;
        SpiderDebug.log("permission", "file access already granted");
        if (callback != null) callback.accept(true);
        return true;
    }

    private static void finishFileRequest(Consumer<Boolean> callback, boolean result) {
        boolean granted = fileAccessIn.getAsBoolean();
        SpiderDebug.log("permission", "file access request result callback=%s granted=%s", result, granted);
        if (callback != null) callback.accept(granted);
    }

    /** 通知权限请求延迟：启动时紧跟存储权限连环弹两个系统框很扰人，先让首页站稳。 */
    private static final long NOTIFY_REQUEST_DELAY_MS = 3000;
    private static boolean notifyRequestPending;

    public static void requestNotify(FragmentActivity activity) {
        if (activity == null || notifyRequestPending) return;
        if (androidx.core.content.ContextCompat.checkSelfPermission(activity,
                Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        notifyRequestPending = true;
        activity.getWindow().getDecorView().postDelayed(() -> {
            notifyRequestPending = false;
            if (activity.isFinishing() || activity.isDestroyed()) return;
            PermissionX.init(activity).permissions(PermissionX.permission.POST_NOTIFICATIONS).request(new PermissionCallback());
        }, NOTIFY_REQUEST_DELAY_MS);
    }
}
