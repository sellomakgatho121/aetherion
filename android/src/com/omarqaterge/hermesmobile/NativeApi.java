package com.omarqaterge.hermesmobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.net.URLEncoder;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * REST and gateway-RPC access for the native screens.
 *
 * <p>Every call goes through the same verified connection the WebView used ({@link MainActivity#rawHttp}): one hello
 * plus a session token, the answer proving the local dashboard sent it. Profile-scoped endpoints get
 * {@code ?profile=<current>} appended unless they are global ({@code /api/files*} and the canvas gallery), matching
 * the web client's {@code ?profile=} rule. A 401/403 drops every cached token once and retries the call.
 */
final class NativeApi {
    private static final String TAG = "HermesNative";
    private static final String PROFILE_PREFS = "hm.profile";
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final LocalDashboard.Tokens TOKENS = new LocalDashboard.Tokens();
    private static final Map<String, String> MEM = new ConcurrentHashMap<>();
    private static final Map<String, Long> MEM_AT = new ConcurrentHashMap<>();

    interface Cb {
        /** {@code body} is a JSONObject/JSONArray (or raw string); {@code err} is null on a 2xx answer. */
        void on(Object body, String err);
    }

    interface Done<T> {
        void on(T value, String err);
    }

    interface Rpc {
        /** {@code res} is the JSON-RPC result object; {@code err} is null when the call succeeded. */
        void on(JSONObject res, String err);
    }

    private NativeApi() {
    }

    // ── profile ─────────────────────────────────────────────

    static String profile(Context c) {
        String v = c.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE).getString("profile", "default");
        return v == null || v.isEmpty() ? "default" : v;
    }

    static void setProfile(Context c, String name) {
        String v = name == null || name.trim().isEmpty() ? "default" : name.trim();
        c.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE).edit().putString("profile", v).apply();
    }

    /** True for endpoints that are not scoped to the selected profile. */
    static boolean global(String path) {
        String p = path;
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        return p.startsWith("/api/files") || p.equals("/api/plugins/hermes-mobile/gallery");
    }

    /** Adds {@code profile=<current>} to a profile-scoped path unless it already names one. */
    static String scoped(Context c, String path) {
        if (global(path) || path.contains("profile=")) return path;
        String enc;
        try {
            enc = URLEncoder.encode(profile(c), "UTF-8");
        } catch (Exception e) {
            enc = "default";
        }
        return path + (path.indexOf('?') >= 0 ? "&" : "?") + "profile=" + enc;
    }

    // ── REST ────────────────────────────────────────────────

    static void get(Context c, String path, Cb cb) {
        call(c, "GET", path, null, cb);
    }

    static void post(Context c, String path, JSONObject body, Cb cb) {
        call(c, "POST", path, body, cb);
    }

    static void put(Context c, String path, JSONObject body, Cb cb) {
        call(c, "PUT", path, body, cb);
    }

    static void patch(Context c, String path, JSONObject body, Cb cb) {
        call(c, "PATCH", path, body, cb);
    }

    static void delete(Context c, String path, Cb cb) {
        call(c, "DELETE", path, null, cb);
    }

    /** Runs a REST call on the IO pool and hands the answer back on the main thread. */
    static void call(final Context ctx, final String method, final String path, final JSONObject body, final Cb cb) {
        final Context app = ctx.getApplicationContext();
        IO.execute(() -> {
            Object out = null;
            String err = null;
            try {
                out = callSync(app, method, path, body);
            } catch (Exception e) {
                err = msg(e);
            }
            final Object fo = out;
            final String fe = err;
            UI.post(() -> {
                if (cb != null) cb.on(fo, fe);
            });
        });
    }

    /** Blocking REST call; call from a background thread, never the main thread. */
    static Object callSync(Context c, String method, String path, JSONObject body) throws Exception {
        if (!MainActivity.safeRequest(method, path)) throw new Exception("blocked request");
        String full = scoped(c, path);
        String data = body == null ? null : body.toString();
        String tok = token(c, false);
        if (tok.isEmpty()) throw new Exception("Not connected to Hermes");
        String[] r = MainActivity.rawHttp(c, method, full, tok, data);
        if ("401".equals(r[0]) || "403".equals(r[0])) {
            LocalDashboard.Tokens.dropAll();
            tok = token(c, true);
            if (tok.isEmpty()) throw new Exception("Not connected to Hermes");
            r = MainActivity.rawHttp(c, method, full, tok, data);
        }
        int status = 0;
        try {
            status = Integer.parseInt(r[0]);
        } catch (Exception ignored) {
        }
        Object parsed = parse(r.length > 1 ? r[1] : "");
        if (status < 200 || status >= 300) {
            throw new Exception(httpError(status, parsed));
        }
        return parsed;
    }

    private static String token(Context c, boolean refresh) {
        return TOKENS.get(refresh, () -> MainActivity.dashboardToken(c));
    }

    private static String httpError(int status, Object parsed) {
        String detail = "";
        if (parsed instanceof JSONObject) {
            JSONObject jo = (JSONObject) parsed;
            detail = jo.optString("error", jo.optString("detail", jo.optString("message", "")));
            if (detail.isEmpty()) {
                Object d = jo.opt("detail");
                if (d != null) detail = String.valueOf(d);
            }
        } else if (parsed instanceof String) {
            detail = (String) parsed;
        }
        if (detail.length() > 200) detail = detail.substring(0, 200);
        return detail.isEmpty() ? "HTTP " + status : detail;
    }

    static Object parse(String s) {
        if (s == null || s.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONTokener(s).nextValue();
        } catch (Exception e) {
            return s;
        }
    }

    static String msg(Throwable t) {
        if (t == null) return "Unknown error";
        String m = t.getMessage();
        if (m == null || m.isEmpty()) return t.getClass().getSimpleName();
        return m;
    }

    static JSONObject obj(Object o) {
        return o instanceof JSONObject ? (JSONObject) o : new JSONObject();
    }

    static JSONArray arr(Object o) {
        if (o instanceof JSONArray) return (JSONArray) o;
        if (o instanceof JSONObject) {
            JSONObject jo = (JSONObject) o;
            for (String k : new String[] {"jobs", "items", "entries", "skills", "profiles", "sessions", "plugins", "results", "data"}) {
                JSONArray a = jo.optJSONArray(k);
                if (a != null) return a;
            }
        }
        return new JSONArray();
    }

    /** A JSONObject's array field, or an empty array. */
    static JSONArray arr(JSONObject o, String key) {
        JSONArray a = o == null ? null : o.optJSONArray(key);
        return a == null ? new JSONArray() : a;
    }

    // ── gateway JSON-RPC ────────────────────────────────────

    /** Sends a gateway RPC with the current profile and hands the result back on the main thread. */
    static void rpc(Context c, Gateway gateway, String method, JSONObject params, Rpc cb) {
        if (gateway == null) {
            if (cb != null) cb.on(null, "Offline");
            return;
        }
        JSONObject p = params == null ? new JSONObject() : params;
        try {
            if (!p.has("profile")) p.put("profile", profile(c));
        } catch (Exception ignored) {
        }
        gateway.request(method, p, (res, err) -> {
            if (cb != null) cb.on(res == null ? new JSONObject() : res, err);
        });
    }

    // ── in-memory cache for page data (cleared on profile switch) ──

    static Object cached(String key) {
        if (!MEM.containsKey(key)) return null;
        Long at = MEM_AT.get(key);
        if (at == null || System.currentTimeMillis() - at > 20_000) return null;
        return parse(MEM.get(key));
    }

    static void remember(String key, Object value) {
        if (value == null) return;
        MEM.put(key, value.toString());
        MEM_AT.put(key, System.currentTimeMillis());
    }

    static void clearCache() {
        MEM.clear();
        MEM_AT.clear();
    }
}
