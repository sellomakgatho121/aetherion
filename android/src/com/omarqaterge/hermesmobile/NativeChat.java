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
import android.graphics.drawable.GradientDrawable;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
    private static final int ACCENT = Color.rgb(10, 132, 255); // iOS blue, the reference accent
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

    // Unified appearance: dark/light mode, Hermux skins/themes, Monet and wallpapers all run through applyAppearance().
    private String appearanceMode = "dark"; // system | light | dark
    private String appearanceWallpaper = null; // null = auto from the accent hue
    private String appearanceSkinId = null;
    private HermesSkin appearanceSkin;
    private boolean appearanceMonet = false;
    private int palBg = Color.rgb(5, 7, 15), palAccent = ACCENT, palText = Color.rgb(246, 246, 249),
            palDim = Color.rgb(169, 173, 191), palOk = Color.rgb(110, 231, 183), palWarn = Color.rgb(252, 211, 77),
            palErr = Color.rgb(226, 120, 120);
    private JSONArray lastMessages;

    // Top-bar scroll morph: expanded full-width pill -> compact floating pill, spring driven (M3 Expressive spatial).
    private FrameLayout topBar;
    private FrameLayout.LayoutParams topBarLp;
    private float barMorph, barMorphTarget, barMorphVel;
    private boolean barMorphing;
    private long barMorphLast;
    private float barTitleSp = 17f;
    private static final float BAR_STIFFNESS = 380f;
    private static final float BAR_DAMPING = 2f * 0.8f * (float) Math.sqrt(BAR_STIFFNESS);
    private LiquidComponents.DropletBar composerBar;

    // ── lifecycle ────────────────────────────────────────────

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(5, 7, 15));
        getWindow().setNavigationBarColor(Color.rgb(5, 7, 15));
        loadPrefs();
        loadAppearancePrefs();
        computePalette();
        LiquidComponents.setAccent(palAccent);
        LiquidComponents.setIntensities(prefRefraction / 100f, prefReflection / 100f, prefMotion / 100f);
        buildUi();
        applyAppearance();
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
        String draft = it.getStringExtra("draft");
        if (draft != null && input != null) input.setText(draft);
        String dbgMode = it.getStringExtra("mode");
        String dbgWallpaper = it.getStringExtra("wallpaper");
        String dbgSkin = it.getStringExtra("skin");
        boolean dbgAppearance = dbgMode != null || dbgWallpaper != null || dbgSkin != null || it.hasExtra("monet");
        if (dbgMode != null) appearanceMode = dbgMode;
        if (dbgWallpaper != null) appearanceWallpaper = dbgWallpaper.isEmpty() ? null : dbgWallpaper;
        if (dbgSkin != null) {
            appearanceSkinId = dbgSkin.isEmpty() || "default".equals(dbgSkin) ? null : dbgSkin;
            Appearances.Theme t = appearanceSkinId == null ? null : Appearances.find(this, appearanceSkinId);
            appearanceSkin = t == null ? null : t.skin;
        }
        if (it.hasExtra("monet")) appearanceMonet = it.getBooleanExtra("monet", false);
        if (dbgAppearance) { saveAppearancePrefs(); applyAppearance(); }
        int rise = it.getIntExtra("rise", -1);
        if (rise >= 0) ui.postDelayed(() -> { if (composerBar != null) composerBar.setRiseForTest(rise / 100f); }, 60);
        int morph = it.getIntExtra("morph", -1);
        if (morph >= 0) ui.postDelayed(() -> setBarMorphForTest(morph / 100f), 60);
        int scrollTo = it.getIntExtra("scroll", -1);
        if (scrollTo >= 0) ui.postDelayed(() -> { if (scroll != null) scroll.scrollTo(0, dp(scrollTo)); }, 650);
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
            if ("appearance".equals(open)) openAppearances();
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
        root.setBackgroundColor(Color.rgb(5, 7, 15));

        ambient = new Ambient(this);
        root.addView(ambient, match());

        // Message list: full height behind the glass bar and composer, padded so text clears them.
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(92), dp(18), dp(152));
        scroll.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            scheduleCapture();
            updateBarMorph(y);
        });
        root.addView(scroll, match());

        topBar = (FrameLayout) bar();
        topBarLp = topBarParams();
        root.addView(topBar, topBarLp);
        root.addView(composer(), composerParams());

        emptyView = new TextView(this);
        emptyView.setText("No messages yet.");
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tintText(emptyView, palText);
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
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(122));
        lp.gravity = Gravity.BOTTOM;
        lp.setMargins(dp(10), 0, dp(10), dp(12));
        return lp;
    }

    private View bar() {
        FrameLayout bar = new FrameLayout(this);
        bar.addView(LiquidComponents.surface(this, 0, 0, 32, 0.25f, 0.10f), match());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        Button menu = LiquidComponents.button(this, "☰", false, this::openDrawer);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        mlp.leftMargin = dp(8);
        row.addView(menu, mlp);

        titleView = new TextView(this);
        titleView.setText("Aetherion");
        titleView.setTextColor(palText);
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
        LiquidComponents.DropletBar box = LiquidComponents.dropletBar(this, 60, 62, 30, 0.50f, 0.10f, 64, 44, 8);
        composerBar = box;

        input = new EditText(this);
        input.setBackground(null);
        input.setHint("Message");
        input.setHintTextColor(palDim);
        input.setTextColor(palText);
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
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        ilp.topMargin = dp(62);
        box.addView(input, ilp);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                box.setSeparated(s.toString().trim().length() > 0);
            }
        });
        box.setOnDropClick(this::send);
        box.bringDropToFront();
        return box;
    }

    // ── scroll-driven top-bar morph ─────────────────────────

    private boolean animOff() {
        return Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0.01f;
    }

    private void updateBarMorph(int y) {
        float target = Math.max(0f, Math.min(1f, y / (float) dp(90)));
        if (Math.abs(target - barMorphTarget) < 0.002f) return;
        barMorphTarget = target;
        if (animOff()) {
            barMorph = target;
            barMorphVel = 0f;
            applyBarMorph();
            return;
        }
        if (!barMorphing) {
            barMorphing = true;
            barMorphLast = 0;
            Choreographer.getInstance().postFrameCallback(barStepper);
        }
    }

    private final Choreographer.FrameCallback barStepper = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            float dt = barMorphLast == 0 ? 0.016f : Math.min(0.032f, (nanos - barMorphLast) / 1e9f);
            barMorphLast = nanos;
            barMorphVel += (-BAR_STIFFNESS * (barMorph - barMorphTarget) - BAR_DAMPING * barMorphVel) * dt;
            barMorph += barMorphVel * dt;
            if (Math.abs(barMorph - barMorphTarget) < 0.002f && Math.abs(barMorphVel) < 0.05f) {
                barMorph = barMorphTarget;
                barMorphVel = 0f;
                barMorphing = false;
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
            applyBarMorph();
        }
    };

    /** Shortens and lifts the top pill as the list scrolls, then lengthens back at the top (Material 3 Expressive). */
    private void applyBarMorph() {
        if (topBar == null || topBarLp == null) return;
        float m = Math.max(0f, Math.min(1f, barMorph));
        int side = Math.round(dp(10) + (dp(44) - dp(10)) * m);
        int top = Math.round(dp(10) + (dp(6) - dp(10)) * m);
        int h = Math.round(dp(64) + (dp(50) - dp(64)) * m);
        if (topBarLp.leftMargin != side || topBarLp.rightMargin != side
                || topBarLp.topMargin != top || topBarLp.height != h) {
            topBarLp.setMargins(side, top, side, 0);
            topBarLp.height = h;
            topBar.setLayoutParams(topBarLp);
        }
        float sp = 17f - 2f * m;
        if (titleView != null && Math.abs(sp - barTitleSp) > 0.01f) {
            barTitleSp = sp;
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        }
    }

    private void setBarMorphForTest(float f) {
        barMorphing = false;
        Choreographer.getInstance().removeFrameCallback(barStepper);
        barMorph = barMorphTarget = Math.max(0f, Math.min(1f, f));
        barMorphVel = 0f;
        applyBarMorph();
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

    // ── unified appearance: dark/light mode, skins/themes, Monet, wallpapers ──

    private boolean isNight() {
        if ("dark".equals(appearanceMode)) return true;
        if ("light".equals(appearanceMode)) return false;
        int mask = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mask == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private static boolean isDarkColor(int c) {
        int lum = (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) >> 8;
        return lum < 150;
    }

    private void tintText(TextView t, int color) {
        if (t == null) return;
        t.setTextColor(color);
        if (isDarkColor(color)) t.setShadowLayer(0f, 0f, 0f, 0);
        else t.setShadowLayer(4f, 0f, 1f, 0x66000000);
    }

    private void loadAppearancePrefs() {
        SharedPreferences p = getSharedPreferences("hm.appearance", MODE_PRIVATE);
        appearanceMode = p.getString("mode", "dark");
        appearanceWallpaper = p.getString("wallpaper", null);
        appearanceSkinId = p.getString("skin", null);
        appearanceMonet = p.getBoolean("monet", false);
        if (appearanceSkinId != null) {
            Appearances.Theme t = Appearances.find(this, appearanceSkinId);
            if (t != null) appearanceSkin = t.skin;
        }
    }

    private void saveAppearancePrefs() {
        getSharedPreferences("hm.appearance", MODE_PRIVATE).edit()
                .putString("mode", appearanceMode)
                .putString("wallpaper", appearanceWallpaper)
                .putString("skin", appearanceSkinId)
                .putBoolean("monet", appearanceMonet)
                .apply();
    }

    private static int boostSaturation(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        if (hsv[1] < 0.62f) hsv[1] = 0.62f;
        if (hsv[2] < 0.78f) hsv[2] = 0.78f;
        return Color.HSVToColor(hsv);
    }

    /** Resolves the active palette once, from whichever source wins: skin/theme, Monet, or the app default mode. */
    private static int mixColor(int a, int b, float t) {
        float f = Math.max(0f, Math.min(1f, t));
        return Color.rgb(
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    private static int lum(int c) {
        return (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) >> 8;
    }

    /** Keeps secondary text readable: a skin's own dim token can be too close to its background. */
    private static int ensureDim(int dim, int text) {
        int lt = lum(text), ld = lum(dim);
        if (lt > 150 && ld < 175) return Color.rgb(
                Math.round(Color.red(dim) + (Color.red(text) - Color.red(dim)) * 0.62f),
                Math.round(Color.green(dim) + (Color.green(text) - Color.green(dim)) * 0.62f),
                Math.round(Color.blue(dim) + (Color.blue(text) - Color.blue(dim)) * 0.62f));
        if (lt < 110 && ld > 130) return Color.rgb(
                Math.round(Color.red(dim) + (Color.red(text) - Color.red(dim)) * 0.55f),
                Math.round(Color.green(dim) + (Color.green(text) - Color.green(dim)) * 0.55f),
                Math.round(Color.blue(dim) + (Color.blue(text) - Color.blue(dim)) * 0.55f));
        return dim;
    }

    private void computePalette() {
        boolean dark = isNight();
        HermesSkin skin = appearanceSkin;
        if (appearanceMonet && skin == null) {
            int a = boostSaturation(getColor(android.R.color.system_accent1_400));
            palBg = dark ? getColor(android.R.color.system_neutral1_900) : getColor(android.R.color.system_neutral1_50);
            palAccent = a;
            palText = dark ? getColor(android.R.color.system_neutral1_50) : getColor(android.R.color.system_neutral1_900);
            palDim = dark ? getColor(android.R.color.system_neutral1_200) : getColor(android.R.color.system_neutral1_700);
            palOk = getColor(android.R.color.system_accent3_300);
            palWarn = getColor(android.R.color.system_accent2_300);
            palErr = getColor(android.R.color.system_error_400);
            return;
        }
        if (skin != null) {
            int bg = skin.bg, accent = skin.accent, text = skin.text, dim = skin.dim;
            boolean skinDark = lum(bg) < 128;
            if (skinDark != dark) {
                // Mode still applies with a single-palette theme: derive its light/dark counterpart in the same pipeline.
                if (dark) {
                    bg = mixColor(skin.bg, Color.BLACK, 0.78f);
                    text = mixColor(skin.text, Color.WHITE, 0.80f);
                    dim = ensureDim(mixColor(skin.dim, Color.WHITE, 0.55f), text);
                } else {
                    bg = mixColor(skin.bg, Color.WHITE, 0.86f);
                    text = mixColor(skin.text, Color.BLACK, 0.82f);
                    dim = ensureDim(mixColor(skin.dim, Color.BLACK, 0.55f), text);
                    accent = mixColor(skin.accent, Color.BLACK, 0.12f);
                }
            }
            palBg = bg;
            palAccent = accent;
            palText = text;
            palDim = ensureDim(dim, text);
            palOk = skin.ok;
            palWarn = skin.warn;
            palErr = skin.err;
        } else if (dark) {
            palBg = Color.rgb(5, 7, 15);
            palAccent = ACCENT;
            palText = Color.rgb(246, 246, 249);
            palDim = Color.rgb(169, 173, 191);
            palOk = Color.rgb(110, 231, 183);
            palWarn = Color.rgb(252, 211, 77);
            palErr = Color.rgb(226, 120, 120);
        } else {
            palBg = Color.rgb(238, 242, 250);
            palAccent = ACCENT;
            palText = Color.rgb(14, 18, 32);
            palDim = Color.rgb(86, 92, 110);
            palOk = Color.rgb(14, 159, 110);
            palWarn = Color.rgb(180, 83, 9);
            palErr = Color.rgb(217, 63, 63);
        }
    }

    /** One apply path for dark/light mode, skins, themes, Monet and wallpapers. */
    private void applyAppearance() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ui.post(this::applyAppearance);
            return;
        }
        computePalette();
        if (root != null) root.setBackgroundColor(palBg);
        getWindow().setStatusBarColor(palBg);
        getWindow().setNavigationBarColor(palBg);
        LiquidComponents.setAccent(palAccent);
        LiquidComponents.setSurfaceTint(palBg);
        if (ambient != null) ambient.setAppearance(palBg, palAccent, palText, palDim, appearanceWallpaper);
        tintText(titleView, palText);
        if (input != null) {
            tintText(input, palText);
            input.setHintTextColor(palDim);
        }
        if (emptyView != null) tintText(emptyView, palText);
        if (connView != null) connView.setTextColor(palAccent);
        for (TextView row : toolRows.values()) row.setTextColor(palDim);
        if (sessionSearch != null) {
            tintText(sessionSearch, palText);
            sessionSearch.setHintTextColor(palDim);
        }
        if (lastMessages != null) render(lastMessages);
        scheduleCapture();
    }

    /** Hermes's canonical skin payload (gateway.ready.skin / skin.changed) feeds the same appearance pipeline. */
    private void applySkin(JSONObject payload) {
        if (payload == null || HermesSkin.isDefault(payload)) {
            if (appearanceSkinId == null) {
                appearanceSkin = null;
                applyAppearance();
            }
            return;
        }
        String name = payload.optString("name", "");
        if (name.isEmpty()) return;
        appearanceSkinId = name;
        appearanceMonet = false;
        appearanceSkin = HermesSkin.from(payload, isNight());
        saveAppearancePrefs();
        applyAppearance();
    }

    /** Selects a skin/theme from the Appearances list (null = no skin) and syncs it to Hermes. */
    private void selectSkin(String id) {
        appearanceSkinId = id;
        appearanceMonet = false;
        Appearances.Theme t = id == null ? null : Appearances.find(this, id);
        appearanceSkin = t == null ? null : t.skin;
        saveAppearancePrefs();
        applyAppearance();
        NativeApi.rpc(this, gateway, "config.set", jo("key", "skin", "value", id == null ? "default" : id),
                (res, err) -> { });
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
        lastMessages = messages;
        list.removeAllViews();
        toolRows.clear();
        streamView = null;
        streamBuf.setLength(0);
        if (messages == null || messages.length() == 0) {
            emptyView = new TextView(this);
            emptyView.setText("A new chat. Say something.");
            emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            tintText(emptyView, palText);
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
        FrameLayout bubble = LiquidComponents.bubble(this, 24, 0.55f, 0.10f);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setLineSpacing(dp(3), 1f);
        tintText(t, palText);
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
        FrameLayout bubble = LiquidComponents.bubble(this, 22, 0.45f, 0.10f);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setLineSpacing(dp(5), 1f);
        tintText(t, palText);
        t.setTextIsSelectable(true);
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        bubble.addView(t, match());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        list.addView(bubble, lp);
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

        FrameLayout card = LiquidComponents.bubble(this, 22, 0.45f, 0.12f);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView head = new TextView(this);
        head.setText("TURN FAILED");
        head.setTextColor(palWarn);
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        head.setLetterSpacing(0.08f);
        head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(head);

        TextView msg = new TextView(this);
        msg.setText(notice);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        msg.setLineSpacing(dp(3), 1f);
        tintText(msg, palText);
        msg.setPadding(0, dp(6), 0, 0);
        body.addView(msg);

        if (!err.isEmpty()) {
            TextView detail = new TextView(this);
            detail.setText(err);
            tintText(detail, palDim);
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
        t.setTextColor(palDim);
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

        Button appearanceBtn = LiquidComponents.button(this, "Appearance", false, this::openAppearances);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        alp.topMargin = dp(8);
        panel.addView(appearanceBtn, alp);

        sessionSearch = new EditText(this);
        sessionSearch.setBackground(null);
        sessionSearch.setHint("Search chats");
        sessionSearch.setHintTextColor(palDim);
        sessionSearch.setTextColor(palText);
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
        t.setTextColor(active ? palText : palDim);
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
        head.setTextColor(palText);
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
        head.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        head.setPadding(dp(4), 0, 0, dp(12));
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
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(16), dp(12), dp(16), dp(4));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextColor(palText);
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView value = new TextView(this);
            value.setText(vals[i] + "%");
            value.setTextColor(palDim);
            value.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            row.addView(value);
            body.addView(row);

            View bar = LiquidComponents.slider(this, vals[i] / 200f, v -> {
                vals[index] = Math.round(v * 200f);
                value.setText(vals[index] + "%");
                push.run();
            });
            body.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
            ViewGroup card = LiquidComponents.panel(this, body);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(10);
            content.addView(card, clp);
        }

        // Preset chips: segmented glass capsule, selected from the current values.
        int[][] presets = {{45, 60, 50}, {100, 100, 100}, {155, 150, 125}};
        int sel = 1;
        for (int i = 0; i < presets.length; i++) {
            if (presets[i][0] == prefRefraction && presets[i][1] == prefReflection && presets[i][2] == prefMotion) sel = i;
        }
        ViewGroup seg = LiquidComponents.segmented(this, new String[] {"Calm", "Glassy", "Liquid"}, sel, idx -> {
            setPreset(idx);
            openGlassSheet();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        slp.topMargin = dp(2);
        content.addView(seg, slp);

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

    private void setPreset(int idx) {
        int[][] presets = {{45, 60, 50}, {100, 100, 100}, {155, 150, 125}};
        int i = Math.max(0, Math.min(presets.length - 1, idx));
        prefRefraction = presets[i][0];
        prefReflection = presets[i][1];
        prefMotion = presets[i][2];
        LiquidComponents.setIntensities(prefRefraction / 100f, prefReflection / 100f, prefMotion / 100f);
        savePrefs(prefRefraction, prefReflection, prefMotion);
        captureSoon();
    }

    // ── appearances: mode, wallpapers, skins/themes, Monet ──

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(palDim);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        t.setLetterSpacing(0.12f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setPadding(dp(4), dp(16), 0, dp(6));
        return t;
    }

    private FrameLayout wallpaperThumb(String name, boolean selected) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(Color.argb(46, 0, 0, 0));
        if (selected) g.setStroke(dp(3), palAccent);
        f.setBackground(g);
        f.setClipToOutline(true);
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap preview = Ambient.preview(this, name, palBg, palAccent, 120, 190);
        if (preview != null) iv.setImageBitmap(preview);
        f.addView(iv, match());
        return f;
    }

    private void openAppearances() {
        FrameLayout host = scrim(true);
        FrameLayout card = new FrameLayout(this);
        card.setOnClickListener(v -> { });
        card.addView(LiquidComponents.surface(this, 0, 0, 28, 0.45f, 0.16f), match());

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setClipToPadding(false);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Appearance");
        title.setTextColor(palText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button done = LiquidComponents.button(this, "Done", true, this::closeOverlay);
        header.addView(done, new LinearLayout.LayoutParams(dp(88), dp(42)));
        panel.addView(header);

        panel.addView(sectionLabel("MODE"));
        String[] modes = {"System", "Light", "Dark"};
        int selMode = "system".equals(appearanceMode) ? 0 : "light".equals(appearanceMode) ? 1 : 2;
        ViewGroup modeSeg = LiquidComponents.segmented(this, modes, selMode, idx -> {
            appearanceMode = idx == 0 ? "system" : idx == 1 ? "light" : "dark";
            saveAppearancePrefs();
            applyAppearance();
            openAppearances();
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        mlp.bottomMargin = dp(6);
        panel.addView(modeSeg, mlp);

        panel.addView(sectionLabel("WALLPAPER"));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout wpRow = new LinearLayout(this);
        wpRow.setOrientation(LinearLayout.HORIZONTAL);
        Button auto = LiquidComponents.button(this, "Auto", appearanceWallpaper == null, () -> {
            appearanceWallpaper = null;
            saveAppearancePrefs();
            applyAppearance();
            openAppearances();
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(72), dp(112));
        alp.rightMargin = dp(8);
        wpRow.addView(auto, alp);
        for (final String name : Ambient.wallpaperNames()) {
            FrameLayout thumb = wallpaperThumb(name, name.equals(appearanceWallpaper));
            thumb.setOnClickListener(v -> {
                appearanceWallpaper = name;
                saveAppearancePrefs();
                applyAppearance();
                openAppearances();
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(72), dp(112));
            tlp.rightMargin = dp(8);
            wpRow.addView(thumb, tlp);
        }
        hs.addView(wpRow, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(hs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        panel.addView(sectionLabel("COLOURS"));
        Button monet = LiquidComponents.button(this, (appearanceMonet ? "● " : "") + "System colours (Material You)",
                appearanceMonet, () -> {
                    appearanceMonet = !appearanceMonet;
                    if (appearanceMonet) {
                        appearanceSkinId = null;
                        appearanceSkin = null;
                    }
                    saveAppearancePrefs();
                    applyAppearance();
                    openAppearances();
                });
        panel.addView(monet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        panel.addView(sectionLabel("SKINS"));
        TextView none = skinRow("Default (no skin)", appearanceSkinId == null && !appearanceMonet, () -> {
            selectSkin(null);
            openAppearances();
        });
        panel.addView(none, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        for (final Appearances.Theme t : Appearances.catalog(this)) {
            boolean on = t.id.equals(appearanceSkinId);
            TextView row = skinRow(t.name, on, () -> {
                selectSkin(t.id);
                openAppearances();
            });
            panel.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        sc.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(sc, match());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(dp(8), dp(8), dp(8), dp(8));
        host.addView(card, lp);
    }

    private TextView skinRow(String name, boolean selected, Runnable onClick) {
        TextView row = new TextView(this);
        row.setText((selected ? "●  " : "     ") + name);
        row.setTextColor(selected ? palAccent : palText);
        row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        row.setPadding(dp(12), dp(11), dp(12), dp(11));
        row.setOnClickListener(v -> onClick.run());
        return row;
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

}
