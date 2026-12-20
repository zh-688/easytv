package com.fongmi.chaquo;

import androidx.annotation.Keep;

import com.github.catvod.net.Net;
import com.google.gson.Gson;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Chunked reader over a net stream, exposed to python adapters. */
@Keep
public final class StreamReader extends InputStream {

    private static final Gson GSON = new Gson();

    private final Net.StreamResult response;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile boolean eof;
    private volatile Runnable closeHook;

    StreamReader(Net.StreamResult response) {
        this.response = response;
    }

    void setCloseHook(Runnable hook) {
        closeHook = hook;
    }

    @Keep
    public String metadata() {
        return GSON.toJson(Map.of("code", response.code, "headers", response.headers, "contentType", response.contentType));
    }

    @Keep
    public byte[] readChunk(int size) throws IOException {
        if (size < 1 || size > 1048576) throw new IllegalArgumentException("Chunk size must be 1..1048576 bytes");
        if (eof) return null;
        byte[] chunk = new byte[size];
        int count = read(chunk, 0, size);
        return count == -1 ? null : Arrays.copyOf(chunk, count);
    }

    @Override
    public int read() throws IOException {
        byte[] bytes = new byte[1];
        return read(bytes, 0, 1) == -1 ? -1 : bytes[0] & 255;
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        if (closed.get()) throw new IOException("Stream reader closed");
        int count = response.read(bytes, offset, length);
        if (count == -1) {
            eof = true;
            close();
        }
        return count;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        Runnable hook = closeHook;
        closeHook = null;
        if (hook != null) hook.run();
        try {
            response.close();
        } catch (IOException ignored) {
        }
    }
}
