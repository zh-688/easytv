package com.github.catvod;

import android.app.Activity;
import android.content.Context;

import java.lang.ref.WeakReference;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Host hooks for the new-style spider runtime (FongMi upstream parity).
 * The app installs context/activity/toast/dialog handlers at startup;
 * catvod/chaquo/quickjs spiders reach them through here without
 * depending on the app module.
 */
public final class Runtime {

    private static final Runtime INSTANCE = new Runtime();

    private WeakReference<Context> context;
    private volatile Supplier<Activity> activity;
    private volatile Consumer<String> toast;
    private volatile BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> dialog;

    private Runtime() {
    }

    public static void set(Context context) {
        INSTANCE.context = new WeakReference<>(context);
        Init.set(context);
    }

    public static Context context() {
        Context value = INSTANCE.context == null ? null : INSTANCE.context.get();
        return value != null ? value : Init.context();
    }

    public static void setActivity(Supplier<Activity> activity) {
        INSTANCE.activity = activity;
    }

    public static Activity activity() {
        Supplier<Activity> supplier = INSTANCE.activity;
        Activity activity = supplier == null ? null : supplier.get();
        return activity == null || activity.isFinishing() || activity.isDestroyed() ? null : activity;
    }

    public static void setToast(Consumer<String> toast) {
        INSTANCE.toast = toast;
    }

    public static void toast(String text) {
        Consumer<String> consumer = INSTANCE.toast;
        if (consumer != null) consumer.accept(text);
    }

    public static void setDialog(BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> dialog) {
        INSTANCE.dialog = dialog;
    }

    public static CompletableFuture<String> dialog(String options, Function<String, CompletableFuture<String>> callback) {
        BiFunction<String, Function<String, CompletableFuture<String>>, CompletableFuture<String>> handler = INSTANCE.dialog;
        if (handler == null) {
            CompletableFuture<String> failed = new CompletableFuture<>();
            failed.completeExceptionally(new UnsupportedOperationException("Dialog requires a compatible App"));
            return failed;
        }
        return handler.apply(options, callback);
    }
}
