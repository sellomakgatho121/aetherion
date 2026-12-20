package com.omarqaterge.hermesmobile;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * The first native screen: a real chat over the dashboard gateway, drawn with the liquid-glass components.
 *
 * Glass chrome (bar, keys, composer) samples the chat content actually behind it: the message list is drawn into a
 * half-resolution bitmap and handed to LiquidComponents.setBackdrop, so the shader refracts real pixels, not a
 * wallpaper. Labels are native text composited after the shader and stay sharp.
 */
public class NativeChat extends Activity implements Gateway.Listener {
    private static final String TAG = "HermesNative";
    private static final int ACCENT = Color.rgb(226, 150, 80);
    private static final float CAPTURE_SCALE = 0.5f;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Gateway gateway;

    private FrameLayout root;
    private ScrollView scroll;
    private LinearLayout list;
    private Ambient ambient;
    private TextView titleView;
    private EditText input;
    private TextView connView;
    private TextView emptyView;

    /** The drawer or sheet on top of the stage; null when the chat is fully visible. */
    private FrameLayout overlay;
    private LinearLayout sessionRows;
    private EditText sessionSearch;
    private LinearLayout profileRows;
    private boolean profilesOpen;

    private String runtimeId;
    private String pendingSay;
    private String debugResume;
    private String storedId;
    private String chatTitle;
    private TextView streamView;
    private final StringBuilder streamBuf = new StringBuilder();
    private final Map<String, TextView> toolRows = new HashMap<>();

    private Bitmap capture;
    private Bitmap frosted;
    private long lastCapture;
    private final Runnable captureTask = this::capture;

    private int prefRefraction = 100, prefReflection = 100, prefMotion = 100;

    // ── lifecycle ────────────────────────────────────────────

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(10, 10, 13));
        getWindow().setNavigationBarColor(Color.rgb(10, 10, 13));
        loadPrefs();
        LiquidComponents.setAccent(ACCENT);
        LiquidComponents.setIntensities(prefRefraction / 100f, prefReflection / 100f, prefMotion / 100f);
        buildUi();
        gateway = new Gateway(this, this);
        gateway.start();
        Intent it = getIntent();
        Log.i(TAG, "onCreate extras=" + (it == null ? "null" : String.valueOf(it.getExtras())));
        if (it != null && it.getBooleanExtra("snap", false)) snapLater();
        if (it != null) openFrom(it);
    }

    /** Debug route: `am start … --es open glass` opens a surface without touching the screen. */
    private void openFrom(Intent it) {
        String open = it.getStringExtra("open");
        String say = it.getStringExtra("say");
        String resume = it.getStringExtra("resume");
        Log.i(TAG, "openFrom open=" + open + " say=" + say + " resume=" + resume);
        if (say != null) pendingSay = say;
        if (resume != null && !resume.isEmpty()) debugResume = resume;
        int r = it.getIntExtra("refraction", -1);
        int f = it.getIntExtra("reflection", -1);
        int m = it.getIntExtra("motion", -1);
        if (r >= 0 || f >= 0 || m >= 0) {
            savePrefs(r >= 0 ? clampPct(r) : prefRefraction,
                    f >= 0 ? clampPct(f) : prefReflection,
                    m >= 0 ? clampPct(m) : prefMotion);
            LiquidComponents.setIntensities(prefRefraction / 100f, prefReflection / 100f, prefMotion / 100f);
            captureSoon();
        }
        boolean drawer = it.getBooleanExtra("drawer", false);
        if (open == null && say == null && !drawer) return;
        ui.postDelayed(() -> {
            if ("glass".equals(open)) openGlassSheet();
            if (drawer) openDrawer();
            trySay();
        }, 400);
    }

    /** Debug capture: `am start … --ez snap true` writes the composited window to a PNG, shader output included. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent == null) return;
        if (intent.getBooleanExtra("snap", false)) snapLater();
        openFrom(intent);
    }

    private void snapLater() {
        // Two shots: the first catches the sheet, the second the content once the gateway is up.
        snapIn(900);
        snapIn(6000);
    }

    private void snapIn(long delay) {
        ui.postDelayed(() -> {
            View v = getWindow().getDecorView();
            if (v.getWidth() == 0 || v.getHeight() == 0) return;
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            PixelCopy.request(getWindow(), b, result -> {
                try (FileOutputStream out = new FileOutputStream(new File(getExternalFilesDir(null), "snap.png"))) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, out);
                } catch (Exception ignored) {
                }
            }, ui);
        }, delay);
    }

    @Override protected void onDestroy() {
        if (gateway != null) gateway.stop();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(10, 10, 13));

        ambient = new Ambient(this);
        root.addView(ambient, match());

        // Message list: full height behind the glass bar and composer, padded so text clears them.
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(92), dp(18), dp(132));
        scroll.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> scheduleCapture());
        root.addView(scroll, match());

        root.addView(bar(), topBarParams());
        root.addView(composer(), composerParams());

        emptyView = new TextView(this);
        emptyView.setText("No messages yet.");
        emptyView.setTextColor(Color.rgb(150, 150, 162));
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        emptyView.setPadding(0, dp(12), 0, 0);
        list.addView(emptyView);

        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> scheduleCapture());
        setContentView(root);
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private FrameLayout.LayoutParams topBarParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        lp.setMargins(dp(10), dp(10), dp(10), 0);
        return lp;
    }

    private FrameLayout.LayoutParams composerParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(12));
        return lp;
    }

    private View bar() {
        FrameLayout bar = new FrameLayout(this);
        bar.addView(LiquidComponents.surface(this, 0, 0, 20, 0.25f, 0.18f), match());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        Button menu = LiquidComponents.button(this, "☰", false, this::openDrawer);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        mlp.leftMargin = dp(8);
        row.addView(menu, mlp);

        titleView = new TextView(this);
        titleView.setText("Aetherion");
        titleView.setTextColor(Color.rgb(246, 246, 249));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        titleView.setPadding(dp(18), 0, dp(10), 0);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        row.addView(titleView, tlp);

        Button glass = LiquidComponents.button(this, "Glass", false, this::openGlassSheet);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        glp.leftMargin = dp(6);
        row.addView(glass, glp);

        Button fresh = LiquidComponents.button(this, "New", false, this::newChat);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        nlp.leftMargin = dp(6);
        nlp.rightMargin = dp(8);
        row.addView(fresh, nlp);

        bar.addView(row, match());
        return bar;
    }

    private View composer() {
        FrameLayout box = new FrameLayout(this);
        box.addView(LiquidComponents.surface(this, 0, 0, 26, 0.35f, 0.20f), match());

        input = new EditText(this);
        input.setBackground(null);
        input.setHint("Message");
        input.setHintTextColor(Color.rgb(150, 150, 162));
        input.setTextColor(Color.rgb(240, 240, 245));
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(20), 0, dp(86), 0);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) {
                send();
                return true;
            }
            return false;
        });
        box.addView(input, match());

        Button send = LiquidComponents.button(this, "Send", true, this::send);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.rightMargin = dp(8);
        box.addView(send, lp);
        return box;
    }

    // ── backdrop capture ────────────────────────────────────

    private void scheduleCapture() {
        ui.removeCallbacks(captureTask);
        ui.postDelayed(captureTask, 80);
    }

    /** Draws the message list into a half-resolution screen-sized bitmap: the glass samples the real content. */
    private void capture() {
        if (root == null || root.getWidth() == 0 || scroll == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastCapture < 60) return;
        lastCapture = now;
        int w = Math.max(1, Math.round(root.getWidth() * CAPTURE_SCALE));
        int h = Math.max(1, Math.round(root.getHeight() * CAPTURE_SCALE));
        if (capture == null || capture.getWidth() != w || capture.getHeight() != h) {
            capture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            frosted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        capture.eraseColor(Color.rgb(10, 10, 13));
        Canvas c = new Canvas(capture);
        c.scale(CAPTURE_SCALE, CAPTURE_SCALE);
        int[] rootLoc = new int[2];
        root.getLocationOnScreen(rootLoc);
        c.translate(rootLoc[0], rootLoc[1]);
        // The ambient gradient is part of the backdrop: the shader needs something varied to bend.
        if (ambient != null) ambient.draw(c);
        c.translate(scroll.getLeft(), scroll.getTop());
        scroll.draw(c);
        // Frost the snapshot so a sheet reads as glass, not as a window onto legible text.
        LiquidComponents.frost(capture, frosted, 6);
        LiquidComponents.setBackdrop(frosted, CAPTURE_SCALE);
    }

    // ── the Hermes skin ─────────────────────────────────────

    /** The skin currently painted; null means the app's own colours. */
    private HermesSkin skin;

    /**
     * Paint a Hermes skin over the whole native screen: the page, the system bars, the
     * text, the glass accent and the ambient light. The payload is Hermes's canonical skin
     * (gateway.ready.skin or a skin.changed event); a null payload or Hermes's own
     * "default" skin means the app's own colours.
     */
    private void applySkin(JSONObject payload) {
        if (payload == null) {
            skin = HermesSkin.none();
        } else {
            String name = payload.optString("name", "");
            // Hermes's "default" skin means no skin is linked.
            skin = name.isEmpty() || "default".equals(name) ? HermesSkin.none() : HermesSkin.from(payload, true);
        }
        repaintSkin();
    }

    /** Re-read the skin's colours onto the views that are already on screen. */
    private void repaintSkin() {
        if (skin == null) return;
        ui.post(() -> {
            if (root != null) root.setBackgroundColor(skin.bg);
            getWindow().setStatusBarColor(skin.bg);
            getWindow().setNavigationBarColor(skin.bg);
            LiquidComponents.setAccent(skin.accent);
            if (titleView != null) titleView.setTextColor(skin.text);
            if (emptyView != null) emptyView.setTextColor(skin.dim);
            if (input != null) {
                input.setTextColor(skin.text);
                input.setHintTextColor(skin.dim);
            }
            if (connView != null) connView.setTextColor(skin.accent);
            for (TextView row : toolRows.values()) row.setTextColor(skin.dim);
            // The message rows keep their own hierarchy, but the dim ones follow the skin.
            if (list != null) {
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i);
                    if (child instanceof TextView) {
                        TextView t = (TextView) child;
                        if (t.getCurrentTextColor() != HermesSkin.DEFAULT_TEXT) t.setTextColor(skin.dim);
                    }
                }
            }
            if (ambient != null) ambient.setTint(skin.bg, skin.accent);
            scheduleCapture();
        });
    }

    // ── gateway ─────────────────────────────────────────────

    @Override public void onGatewayState(boolean open, String detail) {
        Log.i(TAG, "gateway open=" + open + " detail=" + detail + " debugResume=" + debugResume);
        setConn(open ? null : "Reconnecting…");
        if (!open) return;
        if (debugResume != null) {
            String id = debugResume;
            debugResume = null;
            resume(id);
        } else {
            loadLatest();
        }
    }

    private void setConn(String note) {
        if (note == null) {
            if (connView != null) {
                list.removeView(connView);
                connView = null;
            }
            return;
        }
        if (connView == null) {
            connView = new TextView(this);
            connView.setTextColor(Color.rgb(226, 150, 80));
            connView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            connView.setPadding(0, 0, 0, dp(10));
            list.addView(connView, 0);
        }
        connView.setText("● " + note);
    }

    private void loadLatest() {
        JSONObject p = new JSONObject();
        try {
            p.put("limit", 30);
        } catch (Exception ignored) {
        }
        NativeApi.rpc(this, gateway, "session.list", p, (res, err) -> {
            if (err != null || res == null) {
                setConn("Offline: " + (err == null ? "no answer" : err));
                return;
            }
            JSONArray rows = res.optJSONArray("sessions");
            if (rows == null || rows.length() == 0) {
                newChat();
                return;
            }
            JSONObject row = rows.optJSONObject(0);
            if (row == null) {
                newChat();
                return;
            }
            chatTitle = row.optString("title", "");
            Log.i(TAG, "loadLatest picks id=" + row.optString("id") + " title=" + chatTitle);
            resume(row.optString("id"));
        });
    }

    private void resume(String stored) {
        JSONObject p = new JSONObject();
        try {
            p.put("session_id", stored);
            p.put("cols", 60);
        } catch (Exception ignored) {
        }
        NativeApi.rpc(this, gateway, "session.resume", p, (res, err) -> {
            if (err != null || res == null) {
                setConn("Could not open the chat: " + (err == null ? "no answer" : err));
                return;
            }
            runtimeId = res.optString("session_id", "");
            storedId = res.optString("stored_session_id", stored);
            JSONObject info = res.optJSONObject("info");
            if (info != null) {
                String t = info.optString("title", "");
                if (!t.isEmpty()) chatTitle = t;
            }
            JSONArray msgs = res.optJSONArray("messages");
            Log.i(TAG, "resume done sid=" + runtimeId + " stored=" + storedId + " msgs=" + (msgs == null ? -1 : msgs.length()));
            render(msgs);
            trySay();
        });
    }

    private void newChat() {
        JSONObject p = new JSONObject();
        try {
            p.put("cols", 60);
        } catch (Exception ignored) {
        }
        NativeApi.rpc(this, gateway, "session.create", p, (res, err) -> {
            if (err != null || res == null) {
                setConn("Could not start a chat: " + (err == null ? "no answer" : err));
                return;
            }
            runtimeId = res.optString("session_id", "");
            storedId = res.optString("stored_session_id", "");
            chatTitle = null;
            render(null);
            input.requestFocus();
            trySay();
        });
    }

    // ── rendering ───────────────────────────────────────────

    private void render(JSONArray messages) {
        list.removeAllViews();
        toolRows.clear();
        streamView = null;
        streamBuf.setLength(0);
        if (messages == null || messages.length() == 0) {
            emptyView = new TextView(this);
            emptyView.setText("A new chat. Say something.");
            emptyView.setTextColor(Color.rgb(150, 150, 162));
            emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            emptyView.setPadding(0, dp(12), 0, 0);
            list.addView(emptyView);
        } else {
            for (int i = 0; i < messages.length(); i++) {
                JSONObject m = messages.optJSONObject(i);
                if (m == null) continue;
                String kind = m.optString("display_kind", "");
                if ("hidden".equals(kind)) continue;
                String role = m.optString("role", "");
                if ("user".equals(role)) addUser(textOf(m));
                else if ("assistant".equals(role)) {
                    if ("failed_turn".equals(kind)) addFailedTurn(m);
                    else {
                        String text = textOf(m);
                        if (!text.trim().isEmpty()) addAssistant(text);
                    }
                } else if ("tool".equals(role)) addTool(m.optString("name", "tool"), null);
            }
        }
        updateTitle();
        scrollToEnd(true);
        setConn(null);
        scheduleCapture();
    }

    private String textOf(JSONObject m) {
        String t = m.optString("text", "");
        if (!t.isEmpty()) return t;
        Object content = m.opt("content");
        if (content instanceof String) return (String) content;
        if (content instanceof JSONArray) {
            JSONArray arr = (JSONArray) content;
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                Object part = arr.opt(i);
                if (part instanceof JSONObject) {
                    String tx = ((JSONObject) part).optString("text", "");
                    if (!tx.isEmpty()) b.append(tx);
                }
            }
            return b.toString();
        }
        return "";
    }

    private void addUser(String text) {
        if (TextUtils.isEmpty(text)) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        FrameLayout bubble = LiquidComponents.bubble(this, 18, 0.62f, 0.26f);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.rgb(248, 248, 250));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setLineSpacing(dp(3), 1f);
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        t.setMaxWidth(dp(320));
        bubble.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(40);
        lp.bottomMargin = dp(12);
        row.addView(bubble, lp);
        list.addView(row);
        scrollToEnd(false);
        scheduleCapture();
    }

    private TextView addAssistant(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.rgb(236, 236, 242));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setLineSpacing(dp(5), 1f);
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        list.addView(t, lp);
        if (emptyView != null && emptyView.getParent() == list) {
            list.removeView(emptyView);
            emptyView = null;
        }
        return t;
    }

    /** A failed turn is a transcript boundary, not an answer: a warm glass card with the notice and provider detail. */
    private void addFailedTurn(JSONObject m) {
        String notice = textOf(m);
        if (notice.trim().isEmpty()) {
            notice = "Your request was not processed. Send it again if you still want me to carry it out.";
        }
        String err = "";
        JSONObject meta = m.optJSONObject("display_metadata");
        if (meta != null) {
            err = meta.optString("error", "");
            JSONObject surf = meta.optJSONObject("error_surface");
            if (surf != null) {
                String title = surf.optString("title", "");
                if (!title.isEmpty()) err = title + (err.isEmpty() ? "" : " — " + err);
            }
        }

        FrameLayout card = LiquidComponents.bubble(this, 20, 0.35f, 0.24f);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView head = new TextView(this);
        head.setText("TURN FAILED");
        head.setTextColor(Color.rgb(232, 164, 96));
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        head.setLetterSpacing(0.08f);
        head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(head);

        TextView msg = new TextView(this);
        msg.setText(notice);
        msg.setTextColor(Color.rgb(236, 232, 228));
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        msg.setLineSpacing(dp(3), 1f);
        msg.setPadding(0, dp(6), 0, 0);
        body.addView(msg);

        if (!err.isEmpty()) {
            TextView detail = new TextView(this);
            detail.setText(err);
            detail.setTextColor(Color.rgb(172, 164, 160));
            detail.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            detail.setPadding(0, dp(8), 0, 0);
            detail.setMaxLines(4);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            body.addView(detail);
        }

        card.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        list.addView(card, lp);
        emptyClear();
        scrollToEnd(false);
        scheduleCapture();
    }

    private void addTool(String name, String id) {
        TextView t = new TextView(this);
        t.setText("⚙ " + (TextUtils.isEmpty(name) ? "tool" : name));
        t.setTextColor(Color.rgb(158, 158, 172));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        t.setPadding(0, 0, 0, dp(6));
        list.addView(t);
        if (id != null && !id.isEmpty()) toolRows.put(id, t);
        closeStream();
        scrollToEnd(false);
        scheduleCapture();
    }

    private void beginStream() {
        closeStream();
        streamView = addAssistant("");
        emptyClear();
    }

    private void emptyClear() {
        if (emptyView != null && emptyView.getParent() == list) {
            list.removeView(emptyView);
            emptyView = null;
        }
    }

    private void appendDelta(String text) {
        if (TextUtils.isEmpty(text)) return;
        if (streamView == null) beginStream();
        streamBuf.append(text);
        streamView.setText(streamBuf.toString());
        scrollToEnd(false);
        scheduleCapture();
    }

    private void completeStream(String text) {
        if (streamView == null && !TextUtils.isEmpty(text)) {
            addAssistant(text);
        } else if (streamView != null) {
            if (!TextUtils.isEmpty(text)) streamView.setText(text);
            else streamView.setText(streamBuf.toString());
        }
        closeStream();
        scheduleCapture();
    }

    private void closeStream() {
        streamView = null;
        streamBuf.setLength(0);
    }

    private void scrollToEnd(boolean force) {
        boolean atBottom = scroll == null
                || scroll.getScrollY() + scroll.getHeight() >= list.getHeight() - dp(160);
        if (!force && !atBottom) return;
        if (scroll != null) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void updateTitle() {
        String t = TextUtils.isEmpty(chatTitle) ? "Aetherion" : chatTitle;
        if (titleView != null) titleView.setText(t);
    }

    // ── events and requests ────────────────────────────────

    @Override public void onGatewayEvent(JSONObject ev) {
        String type = ev.optString("type", "");
        String sid = ev.optString("session_id", "");
        if (!sid.isEmpty() && runtimeId != null && !sid.equals(runtimeId)) return;
        JSONObject p = ev.optJSONObject("payload");
        if (p == null) return;
        switch (type) {
            // The Hermes skin: gateway.ready carries it in payload.skin, skin.changed IS the skin.
            case "gateway.ready":
                applySkin(p.optJSONObject("skin"));
                break;
            case "skin.changed":
                applySkin(p);
                break;
            case "message.start":
                beginStream();
                break;
            case "message.delta":
                appendDelta(p.optString("text", ""));
                break;
            case "message.complete":
                completeStream(p.optString("text", ""));
                break;
            case "tool.start":
                addTool(p.optString("name", "tool"), p.optString("tool_id", ""));
                break;
            case "tool.complete": {
                TextView row = toolRows.remove(p.optString("tool_id", ""));
                if (row != null) row.append(" ✓");
                break;
            }
            case "session.title": {
                String t = p.optString("title", "");
                if (!t.isEmpty()) {
                    chatTitle = t;
                    updateTitle();
                }
                break;
            }
            default:
                break;
        }
    }

    @Override public void onGatewayRequest(String id, String method, JSONObject params) {
        if ("approval".equals(method)) {
            showApproval(id, params);
            return;
        }
        // clarify / secret / sudo / otp are not ported yet: refuse at once so the turn is not wedged.
        gateway.respondError(id, -32000, "not supported by the native screen yet");
    }

    private void showApproval(String id, JSONObject params) {
        String sid = params.optString("session_id", "");
        if (runtimeId != null && !sid.isEmpty() && !sid.equals(runtimeId)) {
            gateway.respondError(id, -32000, "not shown here");
            return;
        }
        FrameLayout host = scrim(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView head = new TextView(this);
        head.setText("Approval needed");
        head.setTextColor(Color.rgb(248, 248, 251));
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        head.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        content.addView(head);
        TextView body = new TextView(this);
        String what = params.optString("description", "");
        String cmd = params.optString("command", "");
        body.setText(!cmd.isEmpty() ? cmd : (what.isEmpty() ? "Hermes is asking to run a command." : what));
        body.setTextColor(Color.rgb(216, 216, 224));
        body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        body.setPadding(0, dp(12), 0, dp(18));
        content.addView(body);

        LinearLayout keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.HORIZONTAL);
        Button deny = LiquidComponents.button(this, "Deny", false, () -> {
            gateway.respond(id, choice("deny"));
            closeOverlay();
        });
        Button allow = LiquidComponents.button(this, "Allow once", true, () -> {
            gateway.respond(id, choice("once"));
            closeOverlay();
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(44), 1f);
        half.rightMargin = dp(6);
        keys.addView(deny, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, dp(44), 1f);
        half2.leftMargin = dp(6);
        keys.addView(allow, half2);
        content.addView(keys);

        View sheet = LiquidComponents.sheet(this, content);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(10));
        host.addView(sheet, lp);
    }

    private JSONObject choice(String value) {
        JSONObject o = new JSONObject();
        try {
            o.put("choice", value);
        } catch (Exception ignored) {
        }
        return o;
    }

    // ── drawer: bots, chats, navigation ─────────────────────

    /** Adds an overlay layer above the chat; back and a tap outside close it unless it must be answered. */
    private FrameLayout scrim(boolean tapCloses) {
        closeOverlay();
        FrameLayout host = new FrameLayout(this);
        host.setBackgroundColor(Color.argb(150, 0, 0, 0));
        host.setOnClickListener(v -> {
            if (tapCloses) closeOverlay();
        });
        root.addView(host, match());
        overlay = host;
        return host;
    }

    private void closeOverlay() {
        if (overlay != null && overlay.getParent() == root) root.removeView(overlay);
        overlay = null;
    }

    @Override public void onBackPressed() {
        if (overlay != null) {
            closeOverlay();
            return;
        }
        super.onBackPressed();
    }

    private void openDrawer() {
        FrameLayout host = scrim(true);

        FrameLayout card = new FrameLayout(this);
        card.setOnClickListener(v -> { });
        card.addView(LiquidComponents.surface(this, 0, 0, 26, 0.55f, 0.30f), match());

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(16), dp(14), dp(12));

        Button prof = LiquidComponents.button(this, "Bot · " + NativeApi.profile(this) + "   ▾", false, this::toggleProfiles);
        panel.addView(prof, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        profileRows = new LinearLayout(this);
        profileRows.setOrientation(LinearLayout.VERTICAL);
        profileRows.setVisibility(View.GONE);
        panel.addView(profileRows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Button fresh = LiquidComponents.button(this, "＋  New chat", true, () -> {
            closeOverlay();
            newChat();
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        flp.topMargin = dp(10);
        panel.addView(fresh, flp);

        sessionSearch = new EditText(this);
        sessionSearch.setBackground(null);
        sessionSearch.setHint("Search chats");
        sessionSearch.setHintTextColor(Color.rgb(150, 150, 162));
        sessionSearch.setTextColor(Color.rgb(240, 240, 245));
        sessionSearch.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        sessionSearch.setSingleLine(true);
        sessionSearch.setInputType(InputType.TYPE_CLASS_TEXT);
        sessionSearch.setPadding(dp(12), dp(10), dp(12), dp(10));
        sessionSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                sessionQuery = e == null ? "" : e.toString().trim().toLowerCase();
                fillSessions();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        slp.topMargin = dp(10);
        panel.addView(sessionSearch, slp);

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sessionRows = new LinearLayout(this);
        sessionRows.setOrientation(LinearLayout.VERTICAL);
        sc.addView(sessionRows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rlp.topMargin = dp(6);
        panel.addView(sc, rlp);

        card.addView(panel, match());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.min(dp(330), Math.round(getResources().getDisplayMetrics().widthPixels * 0.86f)),
                ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(10), dp(10), 0, dp(10));
        host.addView(card, lp);
        loadSessions();
    }

    private JSONArray sessionData = new JSONArray();
    private String sessionQuery = "";

    private void loadSessions() {
        NativeApi.rpc(this, gateway, "session.list", jo("limit", 60), (res, err) -> {
            if (err != null) {
                if (sessionRows != null) sessionRows.removeAllViews();
                if (sessionRows != null) sessionRows.addView(note("Offline: " + err));
                return;
            }
            JSONArray rows = NativeApi.arr(NativeApi.obj(res), "sessions");
            sessionData = rows;
            fillSessions();
        });
    }

    /** Draws the drawer's chat list from the last session.list answer, filtered by the search box. */
    private void fillSessions() {
        if (sessionRows == null) return;
        sessionRows.removeAllViews();
        int shown = 0;
        for (int i = 0; i < sessionData.length(); i++) {
            JSONObject s = sessionData.optJSONObject(i);
            if (s == null) continue;
            String title = s.optString("title", "");
            if (title.isEmpty()) title = "Untitled";
            if (!sessionQuery.isEmpty() && !title.toLowerCase().contains(sessionQuery)) continue;
            sessionRows.addView(sessionRow(s, title));
            shown++;
        }
        if (shown == 0) sessionRows.addView(note(sessionQuery.isEmpty() ? "No chats yet." : "No chats match."));
    }

    private View sessionRow(JSONObject s, String title) {
        String id = s.optString("id", "");
        boolean active = id.equals(storedId);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(4), dp(8));
        row.setBackgroundColor(active ? Color.argb(36, 255, 255, 255) : Color.TRANSPARENT);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(active ? Color.rgb(255, 255, 255) : Color.rgb(226, 226, 234));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button more = LiquidComponents.button(this, "⋯", false, () -> sessionActions(id, title));
        row.addView(more, new LinearLayout.LayoutParams(dp(40), dp(40)));
        row.setOnClickListener(v -> openSession(id, title));
        row.setOnLongClickListener(v -> {
            sessionActions(id, title);
            return true;
        });
        return row;
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.rgb(150, 150, 162));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        t.setPadding(dp(12), dp(12), dp(12), dp(12));
        return t;
    }

    private void openSession(String id, String title) {
        closeOverlay();
        chatTitle = title;
        updateTitle();
        resume(id);
    }

    private void sessionActions(String id, String title) {
        FrameLayout host = scrim(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView head = new TextView(this);
        head.setText(title);
        head.setTextColor(Color.rgb(248, 248, 251));
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.setSingleLine(true);
        head.setEllipsize(TextUtils.TruncateAt.END);
        content.addView(head);

        Button rename = LiquidComponents.button(this, "Rename", false, () -> {
            closeOverlay();
            renameSheet(id, title);
        });
        Button archive = LiquidComponents.button(this, "Archive", false, () -> {
            closeOverlay();
            archiveSession(id);
        });
        Button delete = LiquidComponents.button(this, "Delete", false, () -> {
            closeOverlay();
            deleteSession(id);
        });
        Button cancel = LiquidComponents.button(this, "Cancel", true, this::closeOverlay);
        for (Button b : new Button[] { rename, archive, delete, cancel }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            lp.topMargin = dp(8);
            content.addView(b, lp);
        }

        View sheet = LiquidComponents.sheet(this, content);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(10));
        host.addView(sheet, lp);
    }

    private void renameSheet(String id, String title) {
        FrameLayout host = scrim(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView head = new TextView(this);
        head.setText("Rename chat");
        head.setTextColor(Color.rgb(248, 248, 251));
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        head.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        content.addView(head);

        EditText field = new EditText(this);
        field.setBackground(null);
        field.setText(title);
        field.setTextColor(Color.rgb(240, 240, 245));
        field.setHintTextColor(Color.rgb(150, 150, 162));
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        field.setSingleLine(true);
        field.setPadding(dp(4), dp(12), dp(4), dp(12));
        content.addView(field, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        Button save = LiquidComponents.button(this, "Save", true, () -> {
            String next = field.getText().toString().trim();
            if (next.isEmpty()) return;
            closeOverlay();
            renameSession(id, next);
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        slp.topMargin = dp(6);
        content.addView(save, slp);

        View sheet = LiquidComponents.sheet(this, content);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(10));
        host.addView(sheet, lp);
        field.requestFocus();
    }

    private void renameSession(String id, String title) {
        String enc;
        try {
            enc = java.net.URLEncoder.encode(id, "UTF-8");
        } catch (Exception e) {
            enc = id;
        }
        NativeApi.patch(this, "/api/sessions/" + enc, jo("title", title), (body, err) -> {
            if (err != null) {
                setConn("Rename failed: " + err);
                return;
            }
            if (id.equals(storedId)) {
                chatTitle = title;
                updateTitle();
            }
            loadSessions();
        });
    }

    private void archiveSession(String id) {
        NativeApi.rpc(this, gateway, "session.set_hidden", jo("session_id", id, "hidden", true), (res, err) -> {
            if (err != null) setConn("Archive failed: " + err);
            loadSessions();
        });
    }

    private void deleteSession(String id) {
        JSONObject p = jo("session_id", id);
        if (id.equals(storedId) && runtimeId != null) {
            NativeApi.rpc(this, gateway, "session.close", jo("session_id", runtimeId), (r, e) -> { });
        }
        NativeApi.rpc(this, gateway, "session.delete", p, (res, err) -> {
            if (err != null) {
                setConn("Delete failed: " + err);
                return;
            }
            if (id.equals(storedId)) {
                storedId = null;
                runtimeId = null;
                newChat();
            }
            loadSessions();
        });
    }

    // ── bots (profiles) ────────────────────────────────────

    private JSONArray profileData = new JSONArray();

    private void toggleProfiles() {
        if (profileRows == null) return;
        profilesOpen = !profilesOpen;
        profileRows.setVisibility(profilesOpen ? View.VISIBLE : View.GONE);
        if (profilesOpen) loadProfiles();
    }

    private void loadProfiles() {
        NativeApi.rpc(this, gateway, "profiles.list", new JSONObject(), (res, err) -> {
            if (err != null) {
                setConn("Could not list bots: " + err);
                return;
            }
            profileData = NativeApi.arr(NativeApi.obj(res), "profiles");
            fillProfiles();
        });
    }

    private void fillProfiles() {
        if (profileRows == null) return;
        profileRows.removeAllViews();
        String current = NativeApi.profile(this);
        for (int i = 0; i < profileData.length(); i++) {
            JSONObject p = profileData.optJSONObject(i);
            if (p == null) continue;
            String name = p.optString("name", "");
            if (name.isEmpty()) continue;
            String label = p.optString("display_name", name);
            String model = p.optString("model", "");
            boolean on = name.equals(current);
            Button row = LiquidComponents.button(this, (on ? "● " : "") + label + (model.isEmpty() ? "" : " · " + model),
                    false, () -> switchProfile(name));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
            lp.topMargin = dp(4);
            profileRows.addView(row, lp);
        }
    }

    private void switchProfile(String name) {
        if (name.equals(NativeApi.profile(this))) {
            closeOverlay();
            return;
        }
        NativeApi.setProfile(this, name);
        NativeApi.clearCache();
        closeOverlay();
        chatTitle = null;
        runtimeId = null;
        storedId = null;
        updateTitle();
        render(null);
        loadLatest();
    }

    private static JSONObject jo(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            try {
                o.put(String.valueOf(kv[i]), kv[i + 1]);
            } catch (Exception ignored) {
            }
        }
        return o;
    }

    // ── glass intensity sheet ───────────────────────────────

    private void openGlassSheet() {
        FrameLayout host = scrim(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        TextView head = new TextView(this);
        head.setText("Glass & motion");
        head.setTextColor(Color.rgb(248, 248, 251));
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        head.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        content.addView(head);

        final int[] vals = {prefRefraction, prefReflection, prefMotion};
        String[] labels = {"Refraction", "Reflection", "Motion"};
        Runnable push = () -> {
            LiquidComponents.setIntensities(vals[0] / 100f, vals[1] / 100f, vals[2] / 100f);
            savePrefs(vals[0], vals[1], vals[2]);
            captureSoon();
        };
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView label = new TextView(this);
            label.setText(labels[i] + " · " + vals[i] + "%");
            label.setTextColor(Color.rgb(226, 226, 234));
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            label.setPadding(0, dp(14), 0, 0);
            content.addView(label);
            View bar = LiquidComponents.slider(this, vals[i] / 200f, v -> {
                vals[index] = Math.round(v * 200f);
                label.setText(labels[index] + " · " + vals[index] + "%");
                push.run();
            });
            content.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        }

        // Applying a preset rebuilds the sheet so its sliders and labels show the new values.
        Button presets = LiquidComponents.button(this, "Calm · Glassy · Liquid", false, () -> {
            cyclePreset();
            openGlassSheet();
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        plp.topMargin = dp(12);
        content.addView(presets, plp);
        Button done = LiquidComponents.button(this, "Done", true, this::closeOverlay);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        dlp.topMargin = dp(10);
        content.addView(done, dlp);

        View sheet = LiquidComponents.sheet(this, content);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(10));
        host.addView(sheet, lp);
    }

    private void cyclePreset() {
        int[][] presets = {{45, 60, 50}, {100, 100, 100}, {155, 150, 125}};
        int next = 1;
        for (int i = 0; i < presets.length; i++) {
            if (presets[i][0] == prefRefraction && presets[i][1] == prefReflection && presets[i][2] == prefMotion) {
                next = (i + 1) % presets.length;
                break;
            }
        }
        prefRefraction = presets[next][0];
        prefReflection = presets[next][1];
        prefMotion = presets[next][2];
        LiquidComponents.setIntensities(prefRefraction / 100f, prefReflection / 100f, prefMotion / 100f);
        savePrefs(prefRefraction, prefReflection, prefMotion);
        captureSoon();
    }

    private void captureSoon() {
        ui.removeCallbacks(captureTask);
        ui.postDelayed(captureTask, 30);
    }

    private void loadPrefs() {
        SharedPreferences p = getSharedPreferences("hm.glass", MODE_PRIVATE);
        prefRefraction = clampPct(p.getInt("refraction", 100));
        prefReflection = clampPct(p.getInt("reflection", 100));
        prefMotion = clampPct(p.getInt("motion", 100));
    }

    private static int clampPct(int v) {
        return Math.max(0, Math.min(200, v));
    }

    private void savePrefs(int r, int f, int m) {
        prefRefraction = r;
        prefReflection = f;
        prefMotion = m;
        getSharedPreferences("hm.glass", MODE_PRIVATE).edit()
                .putInt("refraction", r).putInt("reflection", f).putInt("motion", m).apply();
    }

    // ── send ────────────────────────────────────────────────

    /** Debug sends wait for the chat to open: `--es say` may arrive before the socket does. */
    private void trySay() {
        if (pendingSay == null || runtimeId == null || runtimeId.isEmpty()) return;
        String text = pendingSay;
        pendingSay = null;
        input.setText(text);
        send();
    }

    private void send() {
        if (input == null) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (runtimeId == null || runtimeId.isEmpty()) {
            setConn("Not connected yet");
            return;
        }
        input.setText("");
        addUser(text);
        JSONObject p = new JSONObject();
        try {
            p.put("session_id", runtimeId);
            p.put("text", text);
            p.put("surface", "mobile");
        } catch (Exception ignored) {
        }
        NativeApi.rpc(this, gateway, "prompt.submit", p, (res, err) -> {
            if (err != null) {
                TextView t = addAssistant("Send failed: " + err);
                t.setTextColor(Color.rgb(226, 120, 120));
            }
        });
    }

    /** Deep, soft colour field for the glass to refract; static, so the backdrop capture stays cheap. */
    private static final class Ambient extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] palette = {
                Color.rgb(10, 11, 18),    // near-black base
                Color.rgb(34, 44, 86),    // lifted top
                Color.rgb(76, 62, 158),   // indigo bloom
                Color.rgb(16, 112, 128),  // teal bloom
                Color.rgb(156, 84, 42),   // warm ember
                Color.rgb(168, 188, 224), // cool key light
                Color.rgb(128, 80, 180),  // violet fill
        };

        /** The skin's own light: the base becomes the page colour, the blooms take the accent. */
        void setTint(int bg, int accent) {
            palette[0] = bg;
            palette[1] = mix(bg, accent, 0.22f);
            palette[2] = mix(accent, bg, 0.55f);
            palette[3] = mix(accent, bg, 0.30f);
            palette[4] = mix(accent, bg, 0.72f);
            palette[5] = mix(bg, accent, 0.12f);
            palette[6] = mix(accent, bg, 0.82f);
            invalidate();
        }

        private static int mix(int a, int b, float t) {
            float f = Math.max(0f, Math.min(1f, t));
            return Color.argb(255,
                    Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                    Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                    Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
        }

        Ambient(Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            paint.setShader(new LinearGradient(0, 0, 0, h, palette[1], palette[0], Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            // Five blooms: indigo, teal, ember, violet, plus a cool key light at the top edge.
            glow(c, w * 0.16f, h * 0.06f, w * 1.15f, palette[2], 225);
            glow(c, w * 0.90f, h * 0.42f, w * 0.90f, palette[3], 195);
            glow(c, w * 0.44f, h * 0.95f, w * 1.05f, palette[4], 190);
            glow(c, w * 0.72f, h * 0.66f, w * 0.65f, palette[6], 130);
            glow(c, w * 0.84f, h * 0.02f, w * 0.60f, palette[5], 95);
            // Two narrow diagonal light bands give the lens a crisp edge to bend.
            band(c, -18f, h * 0.30f, 44);
            band(c, -18f, h * 0.72f, 28);
        }

        /** A rotated soft band: refraction is only visible where the backdrop has an edge. */
        private void band(Canvas c, float degrees, float y, int alpha) {
            int w = getWidth(), h = getHeight();
            c.save();
            c.rotate(degrees, w / 2f, h / 2f);
            paint.setShader(new LinearGradient(0, y - dp(40), 0, y + dp(40), new int[] {
                    Color.argb(0, 210, 220, 255), Color.argb(alpha, 210, 220, 255), Color.argb(0, 210, 220, 255) },
                    new float[] { 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
            c.drawRect(0, y - dp(40), w, y + dp(40), paint);
            c.restore();
        }

        private int dp(int v) {
            return Math.round(v * getResources().getDisplayMetrics().density);
        }

        private void glow(Canvas c, float x, float y, float r, int color, int alpha) {
            paint.setShader(new RadialGradient(x, y, r,
                    Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)),
                    Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
                    Shader.TileMode.CLAMP));
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            invalidate();
        }
    }
}
