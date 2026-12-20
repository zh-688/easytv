package com.fongmi.chaquo;

import androidx.annotation.Keep;

import com.chaquo.python.PyObject;
import com.github.catvod.net.Net;
import com.github.catvod.net.NetOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Stream bridge for new-style spiders: open() starts a net request
 * whose body python reads in chunks; body() wraps a python byte
 * iterable as a Java InputStream for proxy responses.
 */
@Keep
public final class Streams implements AutoCloseable {

    private final Set<ProxyBody> bodies = new HashSet<>();
    private final Set<StreamReader> readers = new HashSet<>();
    private boolean closed;

    @Keep
    public StreamReader open(Net net, String url, String options) throws IOException {
        synchronized (bodies) {
            if (closed) throw new IOException("Stream owner closed");
        }
        StreamReader reader = new StreamReader(net.openStream(url, NetOptions.from(options)));
        synchronized (bodies) {
            if (closed) {
                reader.close();
                throw new IOException("Stream owner closed");
            }
            readers.add(reader);
        }
        reader.setCloseHook(() -> {
            synchronized (bodies) {
                readers.remove(reader);
            }
        });
        return reader;
    }

    @Keep
    public InputStream body(PyObject source) {
        synchronized (bodies) {
            if (closed) throw new IllegalStateException("Stream owner closed");
            ProxyBody body = new ProxyBody(this, source);
            bodies.add(body);
            return body;
        }
    }

    boolean isClosed() {
        synchronized (bodies) {
            return closed;
        }
    }

    void release(ProxyBody body) {
        synchronized (bodies) {
            bodies.remove(body);
        }
    }

    @Override
    public void close() {
        ArrayList<ProxyBody> pending;
        ArrayList<StreamReader> open;
        synchronized (bodies) {
            if (closed) return;
            closed = true;
            pending = new ArrayList<>(bodies);
            bodies.clear();
            open = new ArrayList<>(readers);
            readers.clear();
        }
        for (StreamReader reader : open) {
            try {
                reader.close();
            } catch (RuntimeException | Error ignored) {
            }
        }
        for (ProxyBody body : pending) {
            try {
                body.close();
            } catch (RuntimeException | Error ignored) {
            }
        }
    }
}
