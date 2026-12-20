package com.omarqaterge.hermesmobile;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;

/** Design-system showcase over a known wallpaper: the reference liquid-glass lens, Prismal-style control cards,
 *  thin accent sliders and a glass segmented preset picker. */
public class GlassLab extends Activity {
    private static final String PREFS = "hm.glasslab";
    private static final float[] DEF = { 100f, 100f, 100f };
    private static final String[] KEYS = { "refraction", "reflection", "motion" };
    private static final int[][] PRESETS = { { 45, 60, 50 }, { 100, 100, 100 }, { 155, 150, 125 } };
    private static final String[] PRESET_NAMES = { "Calm", "Glassy", "Liquid" };

    private float[] fx = DEF.clone();
    private FrameLayout root;
    private Ambient ambient;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences p = getSharedPreferences(PREFS, 0);
        for (int i = 0; i < 3; i++) fx[i] = p.getFloat(KEYS[i], DEF[i]);
        getWindow().setStatusBarColor(Color.rgb(5, 7, 15));
        getWindow().setNavigationBarColor(Color.rgb(5, 7, 15));
        LiquidComponents.setIntensities(fx[0] / 100f, fx[1] / 100f, fx[2] / 100f);
        LiquidComponents.syncAccessibility(this);
        build();
    }

    private void build() {
        root = new FrameLayout(this);
        ambient = new Ambient(this);
        root.addView(ambient, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateBackdrop());

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(18), dp(16), dp(24));

        col.addView(LiquidComponents.bar(this, "Liquid Glass"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(14);
        col.addView(LiquidComponents.card(this, "Liquid Glass",
                "Real SDF refraction, chromatic dispersion and adaptive tint over a known wallpaper."), clp);

        String[] labels = { "Refraction", "Reflection", "Motion" };
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(16), dp(12), dp(16), dp(4));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextColor(Color.rgb(250, 250, 252));
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView val = new TextView(this);
            val.setText(Math.round(fx[i]) + "%");
            val.setTextColor(Color.rgb(214, 216, 228));
            val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            row.addView(val);
            body.addView(row);

            View bar = LiquidComponents.slider(this, fx[i] / 200f, v -> {
                fx[k] = Math.round(v * 200f);
                val.setText(Math.round(fx[k]) + "%");
                LiquidComponents.setIntensities(fx[0] / 100f, fx[1] / 100f, fx[2] / 100f);
                SharedPreferences.Editor e = getSharedPreferences(PREFS, 0).edit();
                for (int j = 0; j < 3; j++) e.putFloat(KEYS[j], fx[j]);
                e.apply();
            });
            body.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = dp(12);
            col.addView(LiquidComponents.panel(this, body), plp);
        }

        int sel = 1;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i][0] == fx[0] && PRESETS[i][1] == fx[1] && PRESETS[i][2] == fx[2]) sel = i;
        }
        ViewGroup seg = LiquidComponents.segmented(this, PRESET_NAMES, sel, idx -> {
            for (int i = 0; i < 3; i++) fx[i] = PRESETS[idx][i];
            SharedPreferences.Editor e = getSharedPreferences(PREFS, 0).edit();
            for (int i = 0; i < 3; i++) e.putFloat(KEYS[i], fx[i]);
            e.apply();
            LiquidComponents.setIntensities(fx[0] / 100f, fx[1] / 100f, fx[2] / 100f);
            build();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        slp.topMargin = dp(14);
        col.addView(seg, slp);

        Button done = LiquidComponents.button(this, "Done", true, this::finish);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        dlp.topMargin = dp(12);
        col.addView(done, dlp);

        scroll.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private void updateBackdrop() {
        if (root == null || root.getWidth() == 0 || root.getHeight() == 0) return;
        int w = root.getWidth(), h = root.getHeight();
        Bitmap backdrop = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(backdrop);
        Bitmap wp = null;
        try (InputStream in = getAssets().open("wallpapers/ios26.jpg")) {
            wp = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) {
        }
        if (wp != null) {
            float scale = Math.max(w / (float) wp.getWidth(), h / (float) wp.getHeight());
            float sw = w / scale, sh = h / scale;
            float sx = (wp.getWidth() - sw) / 2f, sy = (wp.getHeight() - sh) / 2f;
            Rect src = new Rect(Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sh));
            Rect dst = new Rect(0, 0, w, h);
            c.drawBitmap(wp, src, dst, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            wp.recycle();
        }
        LiquidComponents.setBackdrop(backdrop, 1f);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
