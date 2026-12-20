package com.omarqaterge.hermesmobile;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.Random;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Native liquid-glass design-system showcase. Every label is drawn ON TOP of the glass and stays sharp; the
 *  AGSL shader bends only the captured backdrop. Per-component lens profiles keep bars calm and keys expressive. */
public class GlassLab extends Activity {
    private static final String PREFS = "hm.glasslab";
    private static final float[] DEF = { 100f, 100f, 100f };
    private static final String[] KEYS = { "refraction", "reflection", "motion" };

    private float[] fx = DEF.clone();
    private GlassView glass;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences p = getSharedPreferences(PREFS, 0);
        for (int i = 0; i < 3; i++) fx[i] = p.getFloat(KEYS[i], DEF[i]);
        setContentView(root());
    }

    private View root() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.rgb(10, 10, 12));
        glass = new GlassView(this, fx);
        col.addView(glass, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(14);
        controls.setPadding(pad, pad, pad, pad);
        controls.setBackgroundColor(Color.rgb(17, 17, 20));
        String[] names = { "REFRACTION", "REFLECTION", "MOTION" };
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this);
            label.setText(names[i]);
            label.setTextColor(Color.rgb(198, 198, 204));
            label.setTextSize(12);
            label.setMinWidth(dp(108));
            SeekBar bar = new SeekBar(this);
            bar.setMax(200);
            bar.setProgress((int) fx[i]);
            bar.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView val = new TextView(this);
            val.setText(Math.round(fx[i]) + "%");
            val.setTextColor(Color.WHITE);
            val.setTextSize(12);
            val.setMinWidth(dp(50));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    fx[k] = v;
                    val.setText(v + "%");
                    glass.update(fx);
                    getSharedPreferences(PREFS, 0).edit().putFloat(KEYS[k], v).apply();
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { }
            });
            row.addView(label);
            row.addView(bar);
            row.addView(val);
            controls.addView(row);
        }
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setPadding(0, dp(6), 0, 0);
        presets.addView(preset("CALM", 40, 40, 30));
        presets.addView(preset("GLASSY", 100, 100, 100));
        presets.addView(preset("LIQUID", 180, 170, 160));
        presets.addView(preset("RESET", DEF[0], DEF[1], DEF[2]));
        controls.addView(presets);
        col.addView(controls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return col;
    }

    private Button preset(String name, final float r, final float s, final float m) {
        Button b = new Button(this);
        b.setText(name);
        b.setTextSize(11);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        b.setOnClickListener(v -> {
            fx = new float[] { r, s, m };
            SharedPreferences.Editor e = getSharedPreferences(PREFS, 0).edit();
            for (int i = 0; i < 3; i++) e.putFloat(KEYS[i], fx[i]);
            e.apply();
            setContentView(root());
        });
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    static class GlassView extends View implements Choreographer.FrameCallback {
        private final RuntimeShader shader;
        private final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap grain;
        private final float[] fx;
        private Bitmap backdrop;
        private float time;
        private boolean animating = true;
        private boolean scheduled;

        GlassView(Activity a, float[] fx) {
            super(a);
            this.fx = fx;
            shader = new RuntimeShader(GlassShader.AGSL);
            glassPaint.setShader(shader);
            text.setColor(Color.rgb(246, 246, 249));
            dim.setColor(Color.rgb(184, 184, 194));
            grain = makeGrain();
            grainPaint.setShader(new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            grainPaint.setAlpha(26);
            shadowPaint.setColor(Color.argb(150, 0, 0, 0));
            shadowPaint.setMaskFilter(new BlurMaskFilter(dp(18), BlurMaskFilter.Blur.NORMAL));
        }

        void update(float[] v) {
            animating = v[2] > 1f;
            if (!animating) { Choreographer.getInstance().removeFrameCallback(this); scheduled = false; }
            else tick();
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            backdrop = makeBackdrop(w, h);
            shader.setInputShader("backdrop", new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            if (backdrop == null) return;
            c.drawBitmap(backdrop, 0, 0, null);
            float m = dp(16);
            float w = getWidth();
            float h = getHeight();
            float bar = dp(64);
            float cardY = dp(86), cardH = dp(214);
            float tileY = cardY + cardH + dp(14), tileH = dp(78);
            float compH = dp(74), compY = h - dp(16) - compH;

            surface(c, w / 2, bar / 2, w, bar, 0f, 0.25f, 0.30f, false);
            surface(c, w / 2, cardY + cardH / 2, w - m * 2, cardH, dp(24), 0.45f, 0.16f, true);
            float tw = (w - m * 4) / 3;
            for (int i = 0; i < 3; i++) surface(c, m + tw * (i + 0.5f) + m * i, tileY + tileH / 2, tw, tileH, dp(18), 0.55f, 0.52f, true);
            surface(c, w / 2, compY + compH / 2, w - m * 2, compH, dp(37), 0.35f, 0.30f, true);
            float key = dp(56);
            surface(c, w - m - dp(12) - key / 2, compY + compH / 2, key, key, key / 2, 0.85f, 0.62f, false);

            // Text and icons are composited AFTER the glass, so refraction never touches them.
            text.setTypeface(Typeface.DEFAULT);
            text.setTextSize(dp(19)); text.setFakeBoldText(true);
            c.drawText("Hermux", m + dp(4), dp(41), text);
            text.setFakeBoldText(false);
            dim.setTextSize(dp(10));
            c.drawText("H E R M U X   /   0 1", m + dp(22), cardY + dp(28), dim);
            text.setTypeface(Typeface.SERIF);
            text.setTextSize(dp(25)); text.setFakeBoldText(true);
            c.drawText("First question", m + dp(22), cardY + dp(70), text);
            text.setFakeBoldText(false);
            text.setTypeface(Typeface.DEFAULT);
            text.setTextSize(dp(15));
            c.drawText("Streams are a sequence of values", m + dp(22), cardY + dp(116), text);
            c.drawText("over time.", m + dp(22), cardY + dp(140), text);
            text.setTextSize(dp(13)); text.setFakeBoldText(true);
            c.drawText("Chat", m + tw / 2 - dp(14), tileY + dp(45), text);
            c.drawText("Views", m + tw * 1.5f + m - dp(19), tileY + dp(45), text);
            c.drawText("Skins", m + tw * 2.5f + m * 2 - dp(17), tileY + dp(45), text);
            text.setFakeBoldText(false);
            dim.setColor(Color.rgb(208, 208, 216));
            dim.setTextSize(dp(15));
            c.drawText("Message Hermux", m + dp(22), compY + dp(46), dim);
            dim.setColor(Color.rgb(184, 184, 194));
            text.setTextSize(dp(24)); text.setFakeBoldText(true);
            c.drawText("↑", w - m - dp(12) - key / 2 - dp(8), compY + compH / 2 + dp(9), text);
            text.setFakeBoldText(false);
        }

        private void surface(Canvas c, float cx, float cy, float w, float h, float r, float profile, float fill, boolean rim) {
            float refl = fx[1] / 100f;
            shader.setFloatUniform("center", cx, cy);
            shader.setFloatUniform("size", w / 2, h / 2);
            shader.setFloatUniform("radius", r);
            shader.setFloatUniform("profile", profile);
            shader.setFloatUniform("fill", fill);
            shader.setFloatUniform("refraction", fx[0] / 100f);
            shader.setFloatUniform("reflection", refl);
            shader.setFloatUniform("time", time);
            shader.setFloatUniform("touch", -9999f, -9999f);
            shader.setFloatUniform("press", 0f);
            shader.setFloatUniform("dispersion", 0.14f);
            shader.setFloatUniform("saturation", Math.max(1f, Math.min(2f, 1f + 0.45f * refl)));
            shader.setFloatUniform("brightness", Math.max(0.8f, Math.min(1.2f, 1f + 0.06f * refl)));
            shader.setFloatUniform("lightAngle", -2.16f);
            Path path = new Path();
            path.addRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, r, r, Path.Direction.CW);
            // Contact shadow first, so the pane is seated rather than floating.
            c.save();
            c.translate(0, dp(5));
            c.drawPath(path, shadowPaint);
            c.restore();
            c.save();
            c.clipPath(path);
            c.drawRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, glassPaint);
            c.drawRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, grainPaint);
            c.restore();
            if (rim) {
                Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
                edge.setStyle(Paint.Style.STROKE);
                edge.setStrokeWidth(1f);
                edge.setColor(Color.argb(52, 255, 255, 255));
                c.drawPath(path, edge);
            }
        }

        private Bitmap makeGrain() {
            Bitmap g = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            Random r = new Random(7);
            int[] px = new int[96 * 96];
            for (int i = 0; i < px.length; i++) px[i] = Color.argb(r.nextInt(26), 255, 255, 255);
            g.setPixels(px, 0, 96, 0, 0, 96, 96);
            return g;
        }

        private Bitmap makeBackdrop(int w, int h) {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, w, h, Color.rgb(20, 20, 25), Color.rgb(15, 15, 19), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // One restrained warm glow, one faint cool key: a single light direction, not three competing blobs.
            p.setShader(new RadialGradient(w * 0.78f, h * 0.76f, w * 0.72f, Color.argb(30, 226, 152, 74), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new RadialGradient(w * 0.18f, h * 0.06f, w * 0.55f, Color.argb(14, 132, 158, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // One broad ribbon: enough structure for the lens to bend, still a single accent.
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(120));
            p.setMaskFilter(new BlurMaskFilter(dp(46), BlurMaskFilter.Blur.NORMAL));
            p.setColor(Color.argb(58, 226, 148, 72));
            Path ribbon = new Path();
            ribbon.moveTo(-w * 0.15f, h * 0.52f);
            ribbon.cubicTo(w * 0.30f, h * 0.20f, w * 0.70f, h * 0.46f, w * 1.15f, h * 0.12f);
            c.drawPath(ribbon, p);
            p.setMaskFilter(null);
            p.setStyle(Paint.Style.FILL);
            return b;
        }

        @Override public void doFrame(long frameTimeNanos) {
            scheduled = false;
            time += 0.016f * fx[2] / 100f;
            invalidate();
            if (animating) tick();
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (animating) tick(); }
        @Override protected void onDetachedFromWindow() { Choreographer.getInstance().removeFrameCallback(this); super.onDetachedFromWindow(); }
        private void tick() { if (!scheduled) { scheduled = true; Choreographer.getInstance().postFrameCallback(this); } }
        private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    }
}
