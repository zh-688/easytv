package com.fongmi.chaquo;

import com.chaquo.python.PyObject;

import java.io.IOException;
import java.io.InputStream;

/** InputStream pulling chunks from a python _StreamBody via pull(size). */
final class ProxyBody extends InputStream {

    private final Streams owner;
    private final PyObject source;
    private byte[] chunk;
    private int position;
    private boolean eof;
    private boolean closed;

    ProxyBody(Streams owner, PyObject source) {
        this.owner = owner;
        this.source = source;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        if (closed) throw new IOException("Proxy stream closed");
        if (length == 0) return 0;
        if (chunk == null || position >= chunk.length) {
            if (eof) return -1;
            PyObject pulled = source.callAttr("pull", length);
            if (pulled == null) {
                eof = true;
                return -1;
            }
            try {
                chunk = pulled.toJava(byte[].class);
            } finally {
                pulled.close();
            }
            position = 0;
            if (chunk == null || chunk.length == 0) {
                eof = true;
                return -1;
            }
        }
        int count = Math.min(length, chunk.length - position);
        System.arraycopy(chunk, position, bytes, offset, count);
        position += count;
        return count;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            source.callAttr("close");
        } catch (RuntimeException ignored) {
        } finally {
            owner.release(this);
        }
    }
}
