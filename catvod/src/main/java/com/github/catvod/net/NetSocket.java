package com.github.catvod.net;

import androidx.annotation.Keep;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Live WebSocket handle handed to new-style spiders. Events are
 * delivered to the listener as (metadataJson, content) parts, matching
 * the python adapter's expectation: type message|open|closed|failure,
 * binary flag for message content.
 */
@Keep
public final class NetSocket {

    @Keep
    public interface Listener {
        void accept(NetSocket socket, Object[] event);
    }

    private static final Gson GSON = new Gson();

    private final Listener listener;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile WebSocket socket;

    NetSocket(Listener listener) {
        this.listener = listener;
    }

    WebSocketListener webSocketListener() {
        return new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                socket = webSocket;
                emit("open", false, "");
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                emit("message", false, text);
            }

            @Override
            public void onMessage(WebSocket webSocket, ByteString bytes) {
                emit("message", true, bytes.toByteArray());
            }

            @Override
            public void onClosing(WebSocket webSocket, int code, String reason) {
                webSocket.close(code, reason);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                closed.set(true);
                emit("closed", false, reason == null ? "" : reason);
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable error, Response response) {
                closed.set(true);
                emit("failure", false, error == null ? "" : String.valueOf(error.getMessage()));
            }
        };
    }

    void attach(WebSocket webSocket) {
        socket = webSocket;
    }

    private void emit(String type, boolean binary, Object content) {
        if (listener == null) return;
        JsonObject metadata = new JsonObject();
        metadata.addProperty("type", type);
        metadata.addProperty("binary", binary);
        try {
            listener.accept(this, new Object[]{GSON.toJson(metadata), content});
        } catch (Throwable ignored) {
            // A spider callback failure must not kill the socket reader thread.
        }
    }

    @Keep
    public boolean send(Object data) {
        WebSocket current = socket;
        if (current == null || closed.get()) return false;
        if (data instanceof String text) return current.send(text);
        if (data instanceof byte[] bytes) return current.send(ByteString.of(bytes));
        return false;
    }

    @Keep
    public void close() {
        closed.set(true);
        WebSocket current = socket;
        if (current != null) current.close(1000, null);
    }

    @Keep
    public void cancel() {
        closed.set(true);
        WebSocket current = socket;
        if (current != null) current.cancel();
    }
}
