package com.omarqaterge.hermesmobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal JSON-RPC client for the Hermes dashboard's gateway socket, for the native screens.
 *
 * Wire format (web/vendor/hermes-shared/json-rpc-channel.ts):
 *   request   {"jsonrpc":"2.0","id":"c1","method":"session.list","params":{...}}
 *   response  {"jsonrpc":"2.0","id":"c1","result":{...}} or {"...","error":{code,message}}
 *   event     {"jsonrpc":"2.0","method":"event","params":{"type":"message.delta","session_id":"…","payload":{…}}}
 *   server→client request {"jsonrpc":"2.0","id":"…","method":"approval","params":{…}}; answer with {"id","result"}
 *
 * The token is the dashboard session token (MainActivity.dashboardToken, fetched and verified natively).
 * Every listener call is posted on the main thread.
 */
public final class Gateway {
    private static final String TAG = "HermesGateway";
    private static final int PORT = LocalDashboard.PORT;
    private static final long REQUEST_TIMEOUT_MS = 120_000;

    public interface Listener {
        void onGatewayState(boolean open, String detail);

        void onGatewayEvent(JSONObject event);

        /** A server→client request; it stays open until {@link #respond} or {@link #respondError}. */
        void onGatewayRequest(String id, String method, JSONObject params);
    }

    public interface Reply {
        void done(JSONObject result, String error);
    }

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Reply> pending = new HashMap<>();
    private WebSocketClient socket;
    private int gen;
    private long nextId;
    private int attempt;
    private boolean stopped;

    public Gateway(Context context, Listener listener) {
        this.app = context.getApplicationContext();
        this.listener = listener;
    }

    public void start() {
        stopped = false;
        attempt = 0;
        open();
    }

    public synchronized void stop() {
        stopped = true;
        gen++;
        if (socket != null) {
            try {
                socket.close();
            } catch (RuntimeException ignored) {
            }
            socket = null;
        }
        failAll("stopped");
    }

    /** Sends one request; the reply (or error) arrives on the main thread. */
    public void request(String method, JSONObject params, final Reply cb) {
        final String id;
        final WebSocketClient s;
        synchronized (this) {
            s = socket;
            if (s == null || !s.isOpen()) {
                if (cb != null) cb.done(null, "not connected");
                return;
            }
            id = "c" + (++nextId);
            pending.put(id, cb);
        }
        try {
            s.send(frame(id, method, params));
        } catch (Exception e) {
            synchronized (this) {
                pending.remove(id);
            }
            if (cb != null) cb.done(null, String.valueOf(e.getMessage()));
            return;
        }
        main.postDelayed(() -> {
            Reply r;
            synchronized (Gateway.this) {
                r = pending.remove(id);
            }
            if (r != null) r.done(null, "timeout");
        }, REQUEST_TIMEOUT_MS);
    }

    /** Answers a server→client request. */
    public void respond(String id, JSONObject result) {
        WebSocketClient s;
        synchronized (this) {
            s = socket;
        }
        if (s == null || !s.isOpen()) return;
        try {
            JSONObject f = new JSONObject();
            f.put("jsonrpc", "2.0");
            f.put("id", id);
            f.put("result", result == null ? new JSONObject() : result);
            s.send(f.toString());
        } catch (Exception e) {
            Log.w(TAG, "respond failed", e);
        }
    }

    /** Refuses a server→client request so the backend stops waiting on it. */
    public void respondError(String id, int code, String message) {
        WebSocketClient s;
        synchronized (this) {
            s = socket;
        }
        if (s == null || !s.isOpen()) return;
        try {
            JSONObject err = new JSONObject();
            err.put("code", code);
            err.put("message", message);
            JSONObject f = new JSONObject();
            f.put("jsonrpc", "2.0");
            f.put("id", id);
            f.put("error", err);
            s.send(f.toString());
        } catch (Exception e) {
            Log.w(TAG, "respondError failed", e);
        }
    }

    private static String frame(String id, String method, JSONObject params) throws Exception {
        JSONObject f = new JSONObject();
        f.put("jsonrpc", "2.0");
        f.put("id", id);
        f.put("method", method);
        f.put("params", params == null ? new JSONObject() : params);
        return f.toString();
    }

    private void open() {
        final int myGen;
        synchronized (this) {
            if (stopped) return;
            myGen = ++gen;
        }
        main.post(() -> listener.onGatewayState(false, attempt == 0 ? "Connecting…" : "Reconnecting…"));
        new Thread(() -> {
            String token = MainActivity.dashboardToken(app);
            if (token == null || token.isEmpty()) {
                retryLater(myGen, "Hermux is not running yet");
                return;
            }
            URI uri;
            try {
                uri = new URI("ws://127.0.0.1:" + PORT + "/api/ws?token=" + URLEncoder.encode(token, "UTF-8"));
            } catch (Exception e) {
                retryLater(myGen, "bad url");
                return;
            }
            WebSocketClient s = new WebSocketClient(uri) {
                @Override public void onOpen(ServerHandshake handshake) {
                    synchronized (Gateway.this) {
                        if (myGen != gen) return;
                        attempt = 0;
                    }
                    main.post(() -> listener.onGatewayState(true, ""));
                }

                @Override public void onMessage(String text) {
                    synchronized (Gateway.this) {
                        if (myGen != gen) return;
                    }
                    dispatch(text);
                }

                @Override public void onClose(int code, String reason, boolean remote) {
                    synchronized (Gateway.this) {
                        if (myGen != gen) return;
                        socket = null;
                    }
                    failAll("connection closed");
                    retryLater(myGen, reason == null || reason.isEmpty() ? "closed" : reason);
                }

                @Override public void onError(Exception ex) {
                    Log.w(TAG, "socket error", ex);
                    synchronized (Gateway.this) {
                        if (myGen != gen) return;
                    }
                    retryLater(myGen, ex.getMessage() == null ? "network error" : ex.getMessage());
                }
            };
            s.setConnectionLostTimeout(20); // WebSocket ping/pong is the liveness check
            synchronized (Gateway.this) {
                if (myGen != gen) return;
                socket = s;
            }
            try {
                s.connectBlocking();
            } catch (Exception e) {
                synchronized (Gateway.this) {
                    if (socket == s) socket = null;
                }
                retryLater(myGen, "connect failed");
            }
        }, "hermes-gateway").start();
    }

    private void retryLater(int myGen, String detail) {
        int wait;
        synchronized (this) {
            if (stopped || myGen != gen) return;
            wait = Math.min(15, 1 << Math.min(attempt, 4));
            attempt++;
        }
        main.post(() -> listener.onGatewayState(false, detail));
        main.postDelayed(() -> {
            synchronized (Gateway.this) {
                if (stopped || myGen != gen) return;
            }
            open();
        }, wait * 1000L);
    }

    private void dispatch(String text) {
        JSONObject f;
        try {
            f = new JSONObject(text);
        } catch (Exception e) {
            return;
        }
        String method = f.optString("method", null);
        if ("event".equals(method)) {
            JSONObject ev = f.optJSONObject("params");
            if (ev != null) main.post(() -> listener.onGatewayEvent(ev));
            return;
        }
        if (method != null) {
            String id = f.opt("id") == null ? null : String.valueOf(f.opt("id"));
            JSONObject params = f.optJSONObject("params");
            if (id != null) main.post(() -> listener.onGatewayRequest(id, method, params == null ? new JSONObject() : params));
            return;
        }
        Object rawId = f.opt("id");
        if (rawId == null) return;
        String id = String.valueOf(rawId);
        Reply cb;
        synchronized (this) {
            cb = pending.remove(id);
        }
        if (cb == null) return;
        // Callers touch views: a reply always lands on the main thread, like events do.
        final JSONObject error = f.optJSONObject("error");
        final JSONObject result = f.optJSONObject("result");
        final String err = error == null ? null : error.optString("message", "request failed");
        main.post(() -> cb.done(result, err));
    }

    private synchronized void failAll(String why) {
        Map<String, Reply> copy = new HashMap<>(pending);
        pending.clear();
        for (Reply r : copy.values()) r.done(null, why);
    }
}
