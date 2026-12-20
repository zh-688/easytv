package com.github.catvod.utils;

import androidx.annotation.Keep;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * JavaScript evaluation for new-style spiders. The actual QuickJS
 * engine lives in the quickjs module (which depends on catvod), so
 * this bridge reaches it reflectively to avoid a module cycle; the
 * app always ships both modules together.
 */
@Keep
public final class Js implements AutoCloseable {

    private final Set<CompletableFuture<String>> pending = new HashSet<>();
    private boolean closed;

    @Keep
    public String eval(String source) throws Exception {
        return eval(source, "{}");
    }

    @Keep
    public String eval(String source, String options) throws Exception {
        CompletableFuture<String> result = evalAsync(source, options);
        try {
            return result.get();
        } catch (InterruptedException error) {
            result.cancel(true);
            Thread.currentThread().interrupt();
            throw error;
        } catch (ExecutionException error) {
            if (error.getCause() instanceof Exception cause) throw cause;
            if (error.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException(error.getCause());
        }
    }

    public synchronized CompletableFuture<String> evalAsync(String source, String options) {
        if (closed) throw new IllegalStateException("Script owner closed");
        CompletableFuture<String> result = CompletableFuture.supplyAsync(() -> {
            try {
                Class<?> host = Class.forName("com.fongmi.quickjs.method.HostJs");
                Method eval = host.getMethod("eval", String.class, String.class);
                return (String) eval.invoke(null, source, options);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                throw new IllegalStateException(cause == null ? e.getMessage() : cause.getMessage(), cause);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Script bridge is unavailable", e);
            }
        });
        pending.add(result);
        result.whenComplete((value, error) -> release(result));
        return result;
    }

    private synchronized void release(CompletableFuture<String> result) {
        pending.remove(result);
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        List<CompletableFuture<String>> active;
        synchronized (this) {
            if (closed) return;
            closed = true;
            active = new ArrayList<>(pending);
            pending.clear();
        }
        for (CompletableFuture<String> result : active) result.cancel(true);
    }
}
