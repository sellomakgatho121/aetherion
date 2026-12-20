package com.omarqaterge.hermesmobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;

/**
 * Liquid-glass design system for Aetherion, rebuilt from QWEA0/Liquid-Glass-Android (MIT) and PrismalAGSL (MIT):
 * one AGSL lens per component with the measured iOS 26 defaults (48px bevel, 160px refraction, falloff 2, 0.10
 * dispersion, 6px rim band, light from the upper-left), adaptive per-pixel tint, Regular/Clear materials, pill
 * buttons, Prismal-style thin sliders with a glass knob, a QWEA0 tab-style segmented droplet, Prismal cards and a
 * composer bar whose Send button pinches off like a water droplet. Text is always composited AFTER the glass.
 * Requires API 33 for AGSL; callers guard older devices.
 */
public final class LiquidComponents {
    /** API 33+ is required for AGSL RuntimeShader; callers must guard on older devices. */
    public static boolean supported() { return Build.VERSION.SDK_INT >= 33; }

    /** Float analogue of java.util.function.DoubleConsumer; the JDK has no primitive FloatConsumer. */
    public interface FloatConsumer { void accept(float value); }

    private static final String AGSL = GlassShader.AGSL;

    /** Reference lens defaults (QWEA0/Liquid-Glass-Android). */
    private static final float BEVEL_PX = 48f;
    private static final float REFRACT_PX = 160f;
    private static final float FALLOFF = 2f;
    private static final float DISPERSION = 0.10f;
    private static final float RIM_BAND_MAX = 6f;
    private static final float ADAPTIVE_REF_DP = 110f;
    private static final float LIGHT_ANGLE = 0.5236f; // light travels 30 degrees below +x (source upper-left)

    private static final int DEFAULT_ACCENT = Color.rgb(10, 132, 255); // iOS blue
    private static final float[] INTENSITY = { 1f, 1f, 1f };
    private static final CopyOnWriteArrayList<View> LAYERS = new CopyOnWriteArrayList<>();
    private static final Matrix MATRIX = new Matrix();

    private static Bitmap backdrop;
    private static float backdropK = 1f;
    private static Bitmap fallback;
    private static float density = 1f;
    private static boolean ready;
    private static boolean reducedMotion;
    private static boolean ticking;
    private static float time;
    private static int accent = DEFAULT_ACCENT;
    private static int surfaceBg = Color.rgb(5, 7, 15);
    private static float accessOpaque = 0f;
    private static float accessContrast = 1f;

    private LiquidComponents() { }

    private static void ensure(Context c) {
        if (ready) return;
        Context app = c.getApplicationContext();
        density = app.getResources().getDisplayMetrics().density;
        reducedMotion = Settings.Global.getFloat(app.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0.01f;
        int hc = Settings.Secure.getInt(app.getContentResolver(), "high_text_contrast_enabled", 0);
        if (hc != 0) { accessOpaque = 1f; accessContrast = 1.15f; }
        ready = true;
    }

    private static int dp(float v) { return Math.round(v * density); }

    private static float clamp(float v) { return Math.max(0f, Math.min(2f, v)); }

    private static Bitmap fallback() {
        if (fallback == null) {
            fallback = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            fallback.setPixel(0, 0, Color.rgb(20, 30, 70));
        }
        return fallback;
    }

    /** Supplies the captured screen backdrop shared by every component; null restores the neutral fallback. */
    public static void setBackdrop(Bitmap bitmap) {
        setBackdrop(bitmap, 1f);
    }

    /** Same, for a backdrop captured at {@code scale} times screen pixels (0.5 = half resolution); maps samples back. */
    public static void setBackdrop(Bitmap bitmap, float scale) {
        backdrop = bitmap;
        backdropK = scale <= 0f ? 1f : 1f / scale;
        invalidateAll();
    }

    /** The bitmap currently backing the glass (null = the neutral fallback), for a dialog that restores it. */
    public static Bitmap backdrop() { return backdrop; }

    /** The capture scale the current backdrop was set with (1 = screen pixels). */
    public static float backdropScale() { return backdropK <= 0f ? 1f : 1f / backdropK; }

    /**
     * Blurs {@code src} into {@code dst} (same size) with one separable box pass.
     * Frosted backdrop is what makes a sheet read as glass instead of a window.
     */
    public static void frost(Bitmap src, Bitmap dst, int radius) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= 0 || h <= 0 || dst.getWidth() != w || dst.getHeight() != h) return;
        int[] a = new int[w * h];
        int[] b = new int[w * h];
        src.getPixels(a, 0, w, 0, 0, w, h);
        int r = Math.max(1, radius);
        int span = 2 * r + 1;

        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = a[row + Math.max(0, Math.min(w - 1, i))];
                sa += p >>> 24; sr += (p >> 16) & 0xff; sg += (p >> 8) & 0xff; sb += p & 0xff;
            }
            for (int x = 0; x < w; x++) {
                b[row + x] = (sa / span << 24) | (sr / span << 16) | (sg / span << 8) | (sb / span);
                int add = a[row + Math.min(w - 1, x + r + 1)];
                int sub = a[row + Math.max(0, x - r)];
                sa += (add >>> 24) - (sub >>> 24);
                sr += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                sg += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                sb += (add & 0xff) - (sub & 0xff);
            }
        }

        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = b[Math.max(0, Math.min(h - 1, i)) * w + x];
                sa += p >>> 24; sr += (p >> 16) & 0xff; sg += (p >> 8) & 0xff; sb += p & 0xff;
            }
            for (int y = 0; y < h; y++) {
                a[y * w + x] = (sa / span << 24) | (sr / span << 16) | (sg / span << 8) | (sb / span);
                int add = b[Math.min(h - 1, y + r + 1) * w + x];
                int sub = b[Math.max(0, y - r) * w + x];
                sa += (add >>> 24) - (sub >>> 24);
                sr += ((add >> 16) & 0xff) - ((sub >> 16) & 0xff);
                sg += ((add >> 8) & 0xff) - ((sub >> 8) & 0xff);
                sb += (add & 0xff) - (sub & 0xff);
            }
        }

        dst.setPixels(a, 0, w, 0, 0, w, h);
    }

    /** Reduce Transparency keeps the glass opaque without lensing; Increase Contrast sharpens the tone curve. */
    public static void setAccessibility(boolean reduceTransparency, boolean increaseContrast) {
        accessOpaque = reduceTransparency ? 1f : 0f;
        accessContrast = increaseContrast ? 1.15f : 1f;
        invalidateAll();
    }

    /** Reads the phone's accessibility setting for the glass and applies it. Reduce Transparency has no public Android
     *  setting (it is an iOS control), so the one public signal, Increase Contrast, also makes the glass opaque. */
    public static void syncAccessibility(Context c) {
        boolean hc = Settings.Secure.getInt(c.getApplicationContext().getContentResolver(),
                "high_text_contrast_enabled", 0) != 0;
        setAccessibility(hc, hc);
    }

    /** Live 0..2 scales for refraction, reflection and motion; motion > 0 drives the ambient light drift. */
    public static void setIntensities(float refraction, float reflection, float motion) {
        INTENSITY[0] = clamp(refraction);
        INTENSITY[1] = clamp(reflection);
        INTENSITY[2] = clamp(motion);
        if (INTENSITY[2] > 0f && !reducedMotion) tick(); else stopTick();
        invalidateAll();
    }

    /** Single accent colour for the whole set; defaults to iOS blue. */
    public static void setAccent(int argb) {
        accent = argb;
        invalidateAll();
    }

    public static int accent() { return accent; }

    /** Palette background used for the frosted scrim over text-bearing glass (dark/light mode and skins). */
    public static void setSurfaceTint(int argb) {
        surfaceBg = argb;
        invalidateAll();
    }

    private static void invalidateAll() {
        for (View v : LAYERS) v.invalidate();
    }

    private static final Choreographer.FrameCallback FRAME = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            time += 0.016f * Math.max(0.2f, INTENSITY[2]);
            for (View v : LAYERS) v.invalidate();
            if (INTENSITY[2] > 0f && !reducedMotion && !LAYERS.isEmpty()) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                ticking = false;
            }
        }
    };

    private static void tick() {
        if (ticking || reducedMotion || INTENSITY[2] <= 0f || LAYERS.isEmpty()) return;
        ticking = true;
        Choreographer.getInstance().postFrameCallback(FRAME);
    }

    private static void stopTick() {
        ticking = false;
        Choreographer.getInstance().removeFrameCallback(FRAME);
    }

    /** A view's touch state: 0..1 press strength and where the finger landed, fed to the shader's touch bump. */
    private static final class PressFx {
        private final View owner;
        private float press;
        private float touchX = -9999f, touchY = -9999f;
        private ValueAnimator anim;

        PressFx(View owner) { this.owner = owner; }

        void down(float x, float y) {
            touchX = x;
            touchY = y;
            animateTo(1f, 130, new DecelerateInterpolator());
        }

        void up() {
            animateTo(0f, 380, new DecelerateInterpolator(1.6f));
        }

        private void animateTo(float target, long ms, Interpolator i) {
            if (anim != null) anim.cancel();
            if (reducedMotion) { press = target; owner.invalidate(); return; }
            anim = ValueAnimator.ofFloat(press, target);
            anim.setDuration(ms);
            anim.setInterpolator(i);
            anim.addUpdateListener(a -> { press = (float) a.getAnimatedValue(); owner.invalidate(); });
            anim.start();
        }
    }

    /** Press = grow + measured 0.06 luminance lift, never shrink: glass lifts toward the finger and springs back. */
    private static void pressScale(View v, boolean down, float grow) {
        if (reducedMotion) return;
        v.animate().cancel();
        if (down) {
            v.animate().scaleX(grow).scaleY(grow).setDuration(150)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            v.animate().scaleX(1f).scaleY(1f).setDuration(420)
                    .setInterpolator(new OvershootInterpolator(1.1f)).start();
        }
    }

    /** Entrance: materialize from below with a gentle overshoot, so sheets and cards settle like poured glass. */
    private static void animateIn(View v, float dyDp, float fromScale, long ms, Interpolator i) {
        if (reducedMotion) return;
        v.setAlpha(0f);
        v.setTranslationY(dp(dyDp));
        v.setScaleX(fromScale);
        v.setScaleY(fromScale);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(ms).setInterpolator(i).start();
    }

    /** Draws the reference AGSL lens: adaptive bevel/refraction by short side, Regular adaptive tint, subtle shadow,
     *  thin 1px rim; no grain or muddy overlay. */
    private static final class GlassPainter {
        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint flat = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private Bitmap lastBitmap;
        private BitmapShader input;

        GlassPainter() {
            glass.setShader(shader);
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setStrokeCap(Paint.Cap.ROUND);
            shadow.setStrokeJoin(Paint.Join.ROUND);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1f);
            rim.setColor(Color.argb(46, 255, 255, 255));
        }

        private void syncBackdrop() {
            Bitmap b = backdrop != null ? backdrop : fallback();
            if (b != lastBitmap) {
                lastBitmap = b;
                input = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
        }

        /** Average backdrop luminance under a component, so text can switch dark/light like QWEA0's adaptive text. */
        boolean overLight(RectF r, int[] screenLoc) {
            Bitmap b = backdrop != null ? backdrop : fallback();
            int bw = b.getWidth(), bh = b.getHeight();
            float scale = 1f / backdropK;
            float cx = (r.centerX() + screenLoc[0]) * scale;
            float cy = (r.centerY() + screenLoc[1]) * scale;
            float dx = Math.max(1f, bw * 0.06f);
            float dy = Math.max(1f, bh * 0.015f);
            int[] pts = {
                    (int) cx, (int) cy,
                    (int) (cx - dx), (int) cy, (int) (cx + dx), (int) cy,
                    (int) cx, (int) (cy - dy), (int) cx, (int) (cy + dy)
            };
            float sum = 0f;
            for (int i = 0; i < pts.length; i += 2) {
                int x = Math.max(0, Math.min(bw - 1, pts[i]));
                int y = Math.max(0, Math.min(bh - 1, pts[i + 1]));
                int p = b.getPixel(x, y);
                sum += 0.2126f * Color.red(p) + 0.7152f * Color.green(p) + 0.0722f * Color.blue(p);
            }
            return (sum / 5f) > 158f;
        }

        void draw(Canvas c, RectF r, float radiusPx, float profile, float fill, float scrimAlpha,
                  boolean rimOn, int[] screenLoc, PressFx fx) {
            render(c, r, radiusPx, null, 0f, 0f, profile, fill, scrimAlpha, rimOn, screenLoc, fx, 0, 0f);
        }

        /** Accent-tinted glass for primary buttons (Clear-style fixed tint, no adaptive flip). */
        void drawTinted(Canvas c, RectF r, float radiusPx, float profile, float fill, int tintColor, float tintAlpha,
                        float scrimAlpha, int[] screenLoc, PressFx fx) {
            render(c, r, radiusPx, null, 0f, 0f, profile, fill, scrimAlpha, true, screenLoc, fx, tintColor, tintAlpha);
        }

        /** Pool + droplet in one SDF pass; blendK > 0 grows a smooth neck (sminPoly), 0 keeps them separate. */
        void drawMerged(Canvas c, RectF pool, float poolRadius, RectF drop, float dropRadius, float blendK,
                        float profile, float fill, float scrimAlpha, boolean rimOn, int[] screenLoc, PressFx fx) {
            render(c, pool, poolRadius, drop, dropRadius, blendK, profile, fill, scrimAlpha, rimOn, screenLoc, fx, 0, 0f);
        }

        private void render(Canvas c, RectF r, float radiusPx, RectF r2, float radius2Px, float blendK,
                            float profile, float fill, float scrimAlpha, boolean rimOn, int[] screenLoc,
                            PressFx fx, int tintColor, float tintAlpha) {
            syncBackdrop();
            float minDim = Math.min(r.width(), r.height());
            if (r2 != null) minDim = Math.min(minDim, Math.min(r2.width(), r2.height()));
            minDim = Math.max(1f, minDim);
            float refPx = ADAPTIVE_REF_DP * density;
            float refractCap = 0.7f * minDim * Math.min(1f, minDim / refPx);
            float bevelEff = Math.max(2f, Math.min(BEVEL_PX, minDim * 0.3f));
            float refractEff = Math.min(REFRACT_PX, refractCap);
            float rimBandMax = Math.max(2f, Math.min(RIM_BAND_MAX, minDim * 0.05f));
            float refr = refractEff * INTENSITY[0] * (0.72f + 0.55f * profile);
            float spec = INTENSITY[1];
            float la = LIGHT_ANGLE + (float) Math.sin(time * 0.5f) * 0.10f * Math.min(1f, INTENSITY[2]);

            shader.setFloatUniform("center", r.centerX(), r.centerY());
            shader.setFloatUniform("size", r.width() / 2f, r.height() / 2f);
            shader.setFloatUniform("radius", radiusPx);
            if (r2 != null) {
                shader.setFloatUniform("shape2", r2.centerX(), r2.centerY(), r2.width() / 2f, r2.height() / 2f);
                shader.setFloatUniform("radius2", radius2Px);
                shader.setFloatUniform("blendK", blendK);
            } else {
                shader.setFloatUniform("shape2", 0f, 0f, 0f, 0f);
                shader.setFloatUniform("radius2", 0f);
                shader.setFloatUniform("blendK", 0f);
            }
            shader.setFloatUniform("bevel", bevelEff);
            shader.setFloatUniform("refractAmt", refr);
            shader.setFloatUniform("falloff", FALLOFF);
            shader.setFloatUniform("dispersion", DISPERSION);
            shader.setFloatUniform("rimBandMax", rimBandMax);
            shader.setFloatUniform("spec", spec);
            shader.setFloatUniform("lightDir", (float) Math.cos(la), (float) Math.sin(la));
            shader.setFloatUniform("saturation", 1.25f);
            shader.setFloatUniform("press", fx == null ? 0f : fx.press);
            shader.setFloatUniform("touch", fx == null ? -9999f : fx.touchX, fx == null ? -9999f : fx.touchY);
            shader.setFloatUniform("touchAmp", fx == null ? 0f : fx.press);
            boolean tinted = tintAlpha > 0f;
            shader.setFloatUniform("adaptiveTint", tinted ? 0f : 1f);
            if (tinted) {
                shader.setFloatUniform("tint", Color.red(tintColor) / 255f, Color.green(tintColor) / 255f,
                        Color.blue(tintColor) / 255f, tintAlpha);
            } else {
                shader.setFloatUniform("tint", 0f, 0f, 0f, 0f);
            }
            shader.setFloatUniform("dim", tinted ? 0f : Math.min(0.22f, fill * 0.20f));
            shader.setFloatUniform("opaque", accessOpaque);
            shader.setFloatUniform("contrast", accessContrast);
            MATRIX.reset();
            MATRIX.setScale(backdropK, backdropK);
            MATRIX.postTranslate(-screenLoc[0], -screenLoc[1]);
            input.setLocalMatrix(MATRIX);
            shader.setInputShader("backdrop", input);

            path.reset();
            path.addRoundRect(r, radiusPx, radiusPx, Path.Direction.CW);
            if (r2 != null) path.addRoundRect(r2, radius2Px, radius2Px, Path.Direction.CW);
            RectF glassRect = new RectF(r);
            if (r2 != null) {
                glassRect.union(r2);
                glassRect.inset(-(Math.max(blendK, 0f) + 2f), -(Math.max(blendK, 0f) + 2f));
            }

            // Soft achromatic contact shadow: three low-alpha strokes (mask filters do not survive hardware canvas).
            for (int i = 3; i >= 1; i--) {
                shadow.setStrokeWidth(dp(i * 2));
                shadow.setColor(Color.argb(i == 1 ? 22 : i == 2 ? 12 : 6, 0, 0, 0));
                c.save();
                c.translate(0, dp(1.5f));
                c.drawPath(path, shadow);
                c.restore();
            }

            if (c.isHardwareAccelerated()) {
                c.drawRect(glassRect, glass);
            } else {
                // Software canvas (the backdrop capture, or a screenshot): RuntimeShader cannot run, so draw its average.
                c.save();
                c.clipPath(path);
                flat.setColor(Color.argb(Math.round(255 * Math.min(0.92f, 0.30f + fill * 0.4f)), 90, 130, 200));
                c.drawRect(glassRect, flat);
                c.restore();
            }
            if (scrimAlpha > 0f) {
                c.save();
                c.clipPath(path);
                scrim.setColor(Color.argb(Math.round(255 * Math.min(1f, scrimAlpha)),
                        Color.red(surfaceBg), Color.green(surfaceBg), Color.blue(surfaceBg)));
                c.drawRect(glassRect, scrim);
                c.restore();
            }

            if (rimOn) c.drawPath(path, rim);
        }

        void drawAccentUnderline(Canvas c, float left, float right, float y, float h) {
            accentLine.setColor(accent);
            c.drawRect(left, y, right, y + h, accentLine);
        }
    }

    /** Flips bright neutral text to dark when a glass panel sits over a bright part of the backdrop (QWEA0 adaptive text). */
    private static final class TextAdapt {
        private final java.util.HashMap<TextView, Integer> orig = new java.util.HashMap<>();
        private boolean adapted;

        void apply(ViewGroup root, boolean overLight) {
            if (overLight == adapted) return;
            adapted = overLight;
            walk(root);
        }

        private void walk(View v) {
            if (v instanceof TextView) {
                TextView t = (TextView) v;
                if (adapted) {
                    int c = t.getCurrentTextColor();
                    if (!orig.containsKey(t)) orig.put(t, c);
                    int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                    int spread = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
                    if (spread < 40 && r > 150 && g > 150 && b > 150) {
                        int lum = (r * 77 + g * 150 + b * 29) >> 8;
                        t.setTextColor(lum > 225 ? Color.rgb(16, 18, 28) : Color.rgb(62, 66, 82));
                    }
                } else {
                    Integer o = orig.remove(t);
                    if (o != null) t.setTextColor(o);
                }
            } else if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i));
            }
        }
    }

    private static final class GlassSurfaceView extends View {
        private final GlassPainter painter = new GlassPainter();
        private final float radiusPx, profile, fill, scrim;
        private final boolean rim;

        GlassSurfaceView(Context c, float radiusPx, float profile, float fill, float scrim, boolean rim) {
            super(c);
            this.radiusPx = radiusPx;
            this.profile = profile;
            this.fill = fill;
            this.scrim = scrim > 0f ? scrim : Math.min(0.38f, Math.max(0.06f, fill * 1.1f));
            this.rim = rim;
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            painter.draw(c, new RectF(0, 0, getWidth(), getHeight()), radiusPx, profile, fill, scrim, rim, loc, null);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            super.onDetachedFromWindow();
        }
    }

    private static final class GlassButton extends Button {
        private final GlassPainter painter = new GlassPainter();
        private final PressFx fx = new PressFx(this);
        boolean primary;
        private boolean lastOverLight;

        GlassButton(Context c) {
            super(c);
            setWillNotDraw(false);
            setBackground(null);
            setStateListAnimator(null);
            setAllCaps(false);
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setGravity(Gravity.CENTER);
            setMinimumHeight(dp(44));
            setPadding(dp(20), dp(10), dp(20), dp(10));
            setTextColor(Color.WHITE);
            setOnTouchListener((v, e) -> {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) { fx.down(e.getX(), e.getY()); pressScale(v, true, 1.03f); }
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { fx.up(); pressScale(v, false, 1.03f); }
                return false;
            });
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            float h = getHeight();
            RectF r = new RectF(0, 0, getWidth(), h);
            float rad = Math.min(h / 2f, dp(26));
            if (primary) {
                painter.drawTinted(c, r, rad, 0.60f, 0.10f, accent, 0.52f, 0f, loc, fx);
                if (!lastOverLight) { lastOverLight = true; setTextColor(Color.WHITE); }
            } else {
                painter.draw(c, r, rad, 0.55f, 0.10f, 0f, true, loc, fx);
                boolean overLight = painter.overLight(r, loc);
                if (overLight != lastOverLight) {
                    lastOverLight = overLight;
                    setTextColor(overLight ? Color.rgb(20, 20, 26) : Color.WHITE);
                }
            }
            super.onDraw(c);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            super.onDetachedFromWindow();
        }
    }

    /** One segment of a segmented control: text only; the morphing glass capsule belongs to the container. */
    private static final class GlassKey extends View {
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private boolean chosen;
        private boolean overLight;

        GlassKey(Context c, String label, boolean chosen) {
            super(c);
            this.label = label == null ? "" : label;
            this.chosen = chosen;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(dp(14));
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setMinimumHeight(dp(44));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            invalidate();
        }

        void setOverLight(boolean overLight) {
            if (this.overLight == overLight) return;
            this.overLight = overLight;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            Paint.FontMetrics fm = text.getFontMetrics();
            float y = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            if (overLight) {
                text.setColor(chosen ? Color.rgb(16, 18, 28) : Color.argb(150, 16, 18, 28));
            } else {
                text.setColor(chosen ? Color.WHITE : Color.argb(170, 255, 255, 255));
            }
            c.drawText(label, getWidth() / 2f, y, text);
        }
    }

    /** Recessed well plus one glass capsule that slides, stretches and settles between segments. */
    private static final class Segmented extends FrameLayout {
        private final GlassPainter well = new GlassPainter();
        private final GlassPainter capsule = new GlassPainter();
        private final GlassKey[] keys;
        private final IntConsumer onSelect;
        private final int inset, radiusOuter, radiusKey;
        private int selected;
        private boolean laid;
        private float animLeft, animWidth, fromLeft, toLeft, fromWidth, toWidth;
        private ValueAnimator slide;

        Segmented(Context c, String[] labels, int selected, IntConsumer onSelect) {
            super(c);
            this.onSelect = onSelect;
            int n = labels == null ? 0 : labels.length;
            this.selected = n == 0 ? -1 : Math.max(0, Math.min(selected, n - 1));
            inset = dp(4);
            radiusOuter = dp(24);
            radiusKey = dp(20);
            setWillNotDraw(false);
            setMinimumHeight(dp(48) + dp(8));
            keys = new GlassKey[n];
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < n; i++) {
                final int idx = i;
                GlassKey k = new GlassKey(c, labels[i], i == this.selected);
                k.setOnClickListener(v -> select(idx));
                keys[i] = k;
                row.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        void select(int idx) {
            if (idx < 0 || idx >= keys.length || idx == selected) return;
            selected = idx;
            for (int i = 0; i < keys.length; i++) keys[i].setChosen(i == idx);
            if (onSelect != null) onSelect.accept(idx);
            slideTo(idx);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (keys.length == 0 || selected < 0) return;
            View k = keys[selected];
            if (!laid) {
                laid = true;
                fromLeft = animLeft = toLeft = k.getLeft();
                fromWidth = animWidth = toWidth = k.getWidth();
                invalidate();
            } else if (slide == null || !slide.isRunning()) {
                animLeft = k.getLeft();
                animWidth = k.getWidth();
                invalidate();
            }
        }

        private void slideTo(int idx) {
            View k = keys[idx];
            fromLeft = animLeft;
            fromWidth = animWidth;
            toLeft = k.getLeft();
            toWidth = k.getWidth();
            if (reducedMotion || getWidth() == 0) {
                animLeft = toLeft;
                animWidth = toWidth;
                invalidate();
                return;
            }
            if (slide != null) slide.cancel();
            final float stretch = Math.min(dp(16), Math.abs(toLeft - fromLeft) * 0.45f);
            slide = ValueAnimator.ofFloat(0f, 1f);
            slide.setDuration(420);
            slide.setInterpolator(new OvershootInterpolator(0.8f));
            slide.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                float tc = Math.max(0f, Math.min(1f, t));
                animLeft = fromLeft + (toLeft - fromLeft) * t;
                animWidth = fromWidth + (toWidth - fromWidth) * tc
                        + (float) Math.sin(Math.PI * tc) * stretch;
                invalidate();
            });
            slide.start();
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            RectF whole = new RectF(0, 0, getWidth(), getHeight());
            well.draw(c, whole, radiusOuter, 0.35f, 0.30f, 0f, true, loc, null);
            boolean overLight = well.overLight(whole, loc);
            for (GlassKey k : keys) k.setOverLight(overLight);
            if (selected >= 0 && animWidth > 0f) {
                RectF k = new RectF(animLeft + inset, inset, animLeft + animWidth - inset, getHeight() - inset);
                capsule.draw(c, k, radiusKey, 0.85f, 0.12f, 0f, true, loc, null);
            }
            super.onDraw(c);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            super.onDetachedFromWindow();
            if (slide != null) slide.cancel();
        }
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** A glass frame that sizes to its content and paints its own bounds; no MATCH_PARENT surface child. */
    private static final class GlassFrame extends FrameLayout {
        private final GlassPainter painter = new GlassPainter();
        private final TextAdapt adapt = new TextAdapt();
        private final float radiusPx, profile, fill, scrim;
        private boolean enter;

        GlassFrame(Context c, float radiusPx, float profile, float fill, float scrim) {
            super(c);
            this.radiusPx = radiusPx;
            this.profile = profile;
            this.fill = fill;
            this.scrim = scrim > 0f ? scrim : Math.min(0.38f, Math.max(0.06f, fill * 1.1f));
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            RectF r = new RectF(0, 0, getWidth(), getHeight());
            painter.draw(c, r, radiusPx, profile, fill, scrim, true, loc, null);
            adapt.apply(this, painter.overLight(r, loc));
            super.onDraw(c);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
            if (enter) animateIn(this, 26f, 0.97f, 420, new OvershootInterpolator(0.7f));
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            super.onDetachedFromWindow();
        }
    }

    private static FrameLayout glassFrame(Context c, float radiusPx, float profile, float fill, float scrim) {
        ensure(c);
        GlassFrame f = new GlassFrame(c, radiusPx, profile, fill, scrim);
        int side = dp(4);
        f.setPadding(side, side, side, dp(8));
        return f;
    }

    /** A glass bubble that sizes to its text like any wrap-content FrameLayout; the shader paints its own bounds. */
    public static FrameLayout bubble(Context c, int radiusDp, float profile, float fill) {
        ensure(c);
        return new GlassBubble(c, dp(radiusDp), profile, fill);
    }

    /** A bubble that materializes in (blur-to-sharp is the shader's job; here: rise, settle, stay). */
    private static final class GlassBubble extends FrameLayout {
        private final GlassPainter painter = new GlassPainter();
        private final TextAdapt adapt = new TextAdapt();
        private final float radiusPx, profile, fill;

        GlassBubble(Context c, float radiusPx, float profile, float fill) {
            super(c);
            this.radiusPx = radiusPx;
            this.profile = profile;
            this.fill = fill;
            setWillNotDraw(false);
        }

        private float autoScrim() { return Math.min(0.38f, Math.max(0.06f, fill * 1.1f)); }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            RectF r = new RectF(0, 0, getWidth(), getHeight());
            painter.draw(c, r, radiusPx, profile, fill, autoScrim(), true, loc, null);
            adapt.apply(this, painter.overLight(r, loc));
            super.onDraw(c);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
            animateIn(this, 10f, 0.96f, 260, new DecelerateInterpolator(1.8f));
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            super.onDetachedFromWindow();
        }
    }

    /** Pure glass pane. Callers draw text and icons ON TOP in their own overlay; the shader never samples glyphs.
     *  A size of 0 or less means MATCH_PARENT in that axis (for overlays sized by their parent). */
    public static View surface(Context c, int wPx, int hPx, int radiusDp, float profile, float fill) {
        ensure(c);
        GlassSurfaceView v = new GlassSurfaceView(c, dp(radiusDp), profile, fill, 0f, true);
        v.setLayoutParams(new ViewGroup.LayoutParams(
                wPx <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : wPx,
                hPx <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : hPx));
        return v;
    }

    /** 44dp minimum; pill capsule; press grows 3% and illuminates from the touch point, release springs back. */
    public static Button button(Context c, String label, boolean primary, Runnable onClick) {
        ensure(c);
        GlassButton b = new GlassButton(c);
        b.primary = primary;
        b.setText(label == null ? "" : label);
        b.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return b;
    }

    /** Prismal-style glass card, 24dp radius: sans title, secondary body. */
    public static ViewGroup card(Context c, String title, String body) {
        GlassFrame root = new GlassFrame(c, dp(24), 0.45f, 0.12f, 0f);
        root.enter = true;
        root.setPadding(dp(4), dp(4), dp(4), dp(8));
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, dp(18), pad, dp(20));

        TextView t = new TextView(c);
        t.setText(title == null ? "" : title);
        t.setTextColor(Color.rgb(250, 250, 252));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        content.addView(t);

        TextView b = new TextView(c);
        b.setText(body == null ? "" : body);
        b.setTextColor(Color.rgb(220, 220, 232));
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        b.setPadding(0, dp(12), 0, 0);
        content.addView(b);

        root.addView(content, match());
        root.setMinimumHeight(dp(120) + dp(12));
        return root;
    }

    /** Pill bar with a crisp sans title composited on top. */
    public static ViewGroup bar(Context c, String title) {
        FrameLayout root = glassFrame(c, dp(32), 0.30f, 0.10f, 0f);
        TextView t = new TextView(c);
        t.setText(title == null ? "" : title);
        t.setTextColor(Color.rgb(250, 250, 252));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(18), 0, dp(18), 0);
        root.addView(t, match());
        root.setMinimumHeight(dp(64) + dp(12));
        return root;
    }

    /** Recessed pill with one morphing glass key; each segment has a 44dp touch target. */
    public static ViewGroup segmented(Context c, String[] labels, int selected, IntConsumer onSelect) {
        ensure(c);
        return new Segmented(c, labels, selected, onSelect);
    }

    /** Prismal-style slider: a 4dp track, an accent fill and a 26dp glass knob that squashes with drag velocity. */
    private static final class GlassSlider extends View {
        private final GlassPainter knob = new GlassPainter();
        private final PressFx fx = new PressFx(this);
        private final FloatConsumer onChange;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int trackH, knobR, pad;
        private float value;
        private float squash;
        private float lastX, lastT, smoothVel;
        private boolean dragging;
        private ValueAnimator pressAnim, squashAnim;

        GlassSlider(Context c, float value, FloatConsumer onChange) {
            super(c);
            this.value = Math.max(0f, Math.min(1f, value));
            this.onChange = onChange;
            trackH = dp(4);
            knobR = dp(13);
            pad = dp(16);
            setMinimumHeight(dp(44));
            track.setColor(Color.argb(56, 255, 255, 255));
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = Math.max(resolveSize(dp(220), wSpec), dp(120));
            setMeasuredDimension(w, resolveSize(dp(44), hSpec));
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float cy = h / 2f;
            float left = pad, right = w - pad;
            if (right <= left) return;
            float x = left + (right - left) * value;
            float trR = trackH / 2f;
            int[] loc = new int[2];
            getLocationOnScreen(loc);

            c.drawRoundRect(new RectF(left, cy - trR, right, cy + trR), trR, trR, track);
            int a = Color.alpha(accent);
            int cr = Color.red(accent), cg = Color.green(accent), cb = Color.blue(accent);
            fill.setColor(Color.argb(a == 0 ? 255 : Math.max(200, a), cr, cg, cb));
            c.drawRoundRect(new RectF(left, cy - trR, Math.max(left + trR, x), cy + trR), trR, trR, fill);

            float sc = 1f + 0.16f * fx.press;
            float rx = knobR * sc * (1f + 0.16f * squash);
            float ry = knobR * sc * (1f - 0.12f * squash);
            if (fx.press > 0.04f) {
                halo.setColor(Color.argb(Math.round(34 * fx.press), cr, cg, cb));
                c.drawCircle(x, cy, Math.max(rx, ry) * 1.9f, halo);
            }
            fx.touchX = x;
            fx.touchY = cy;
            knob.draw(c, new RectF(x - rx, cy - ry, x + rx, cy + ry), Math.min(rx, ry), 0.90f, 0.10f, 0f, true, loc, fx);
        }

        private void setFromX(float x) {
            float left = pad, right = Math.max(left + 1f, getWidth() - pad);
            float v = Math.max(0f, Math.min(1f, (x - left) / (right - left)));
            if (v != value) {
                value = v;
                if (onChange != null) onChange.accept(v);
            }
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                smoothVel = 0f;
                lastX = e.getX();
                lastT = SystemClock.uptimeMillis();
                animatePress(1f);
                setFromX(lastX);
                return true;
            }
            if (a == MotionEvent.ACTION_MOVE) {
                long now = SystemClock.uptimeMillis();
                float dt = Math.max(1f, (float) (now - lastT)) / 1000f;
                smoothVel = smoothVel * 0.6f + ((e.getX() - lastX) / dt) * 0.4f;
                lastX = e.getX();
                lastT = now;
                float span = Math.max(1f, getWidth() - 2f * pad);
                setSquash(Math.max(-0.2f, Math.min(0.2f, smoothVel / span * 0.9f)));
                setFromX(lastX);
                return true;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                dragging = false;
                animatePress(0f);
                releaseSquash();
                performClick();
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override public boolean performClick() { return super.performClick(); }

        private void animatePress(float target) {
            if (pressAnim != null) pressAnim.cancel();
            if (reducedMotion) { fx.press = target; invalidate(); return; }
            pressAnim = ValueAnimator.ofFloat(fx.press, target);
            pressAnim.setDuration(target > fx.press ? 140 : 300);
            pressAnim.setInterpolator(new DecelerateInterpolator(target > fx.press ? 1f : 1.5f));
            pressAnim.addUpdateListener(a -> { fx.press = (float) a.getAnimatedValue(); invalidate(); });
            pressAnim.start();
        }

        private void setSquash(float v) {
            if (squashAnim != null) { squashAnim.cancel(); squashAnim = null; }
            squash = v;
            invalidate();
        }

        private void releaseSquash() {
            if (squashAnim != null) squashAnim.cancel();
            if (reducedMotion || squash == 0f) { squash = 0f; return; }
            squashAnim = ValueAnimator.ofFloat(squash, 0f);
            squashAnim.setDuration(260);
            squashAnim.setInterpolator(new OvershootInterpolator(0.9f));
            squashAnim.addUpdateListener(a -> { squash = (float) a.getAnimatedValue(); invalidate(); });
            squashAnim.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (pressAnim != null) pressAnim.cancel();
            if (squashAnim != null) squashAnim.cancel();
            super.onDetachedFromWindow();
        }
    }

    /** Prismal-style slider, normalised 0..1; the knob is real glass and reports every change while dragging. */
    public static View slider(Context c, float value, FloatConsumer onChange) {
        ensure(c);
        GlassSlider s = new GlassSlider(c, value, onChange);
        s.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        return s;
    }

    /** Prismal-style frosted panel that wraps caller content (settings rows, controls). */
    public static ViewGroup panel(Context c, View content) {
        ensure(c);
        GlassFrame root = new GlassFrame(c, dp(22), 0.45f, 0.12f, 0f);
        root.setPadding(dp(4), dp(4), dp(4), dp(8));
        if (content != null) root.addView(content, match());
        return root;
    }

    /** Bottom-sheet glass with a top-lit edge and a settle-in spring. The caller's view is composited on top. */
    public static ViewGroup sheet(Context c, View content) {
        ensure(c);
        GlassFrame root = new GlassFrame(c, dp(28), 0.35f, 0.12f, 0f);
        root.enter = true;
        root.setPadding(dp(4), dp(4), dp(4), dp(8));
        LinearLayout inner = new LinearLayout(c);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(16), dp(14), dp(16), dp(16));
        if (content != null) {
            inner.addView(content, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        root.addView(inner, match());
        root.setMinimumHeight(dp(160) + dp(12));
        return root;
    }

    /** Material 3 Expressive default spatial spring (damping 0.8, stiffness 380) used by the droplet. */
    private static final float SPRING_STIFFNESS = 380f;
    private static final float SPRING_DAMPING = 2f * 0.8f * (float) Math.sqrt(SPRING_STIFFNESS);

    /** Composer-style glass pool with a button droplet that pinches off like water when lifted (text present) and
     *  merges back when it returns. The droplet moves with a spring so the neck thins, snaps and settles with a wobble. */
    public static final class DropletBar extends FrameLayout {
        private final GlassPainter painter = new GlassPainter();
        private final RectF pool = new RectF();
        private final RectF drop = new RectF();
        private final TextView label;
        private final int barH, travel, dropW, dropH, dropMargin;
        private final float radius, profile, fill;
        private float rise, vel, target;
        private long lastNanos;
        private boolean springing;
        private boolean separated;
        private boolean lastOverLight;
        private Runnable onDropClick;

        private final Choreographer.FrameCallback stepper = new Choreographer.FrameCallback() {
            @Override public void doFrame(long nanos) {
                float dt = lastNanos == 0 ? 0.016f : Math.min(0.032f, (nanos - lastNanos) / 1e9f);
                lastNanos = nanos;
                vel += (-SPRING_STIFFNESS * (rise - target) - SPRING_DAMPING * vel) * dt;
                rise += vel * dt;
                if (Math.abs(rise - target) < 0.5f && Math.abs(vel) < 4f) {
                    rise = target;
                    vel = 0f;
                    springing = false;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
                applyRise();
                invalidate();
            }
        };

        DropletBar(Context c, int barHDp, int travelDp, float radiusDp, float profile, float fill,
                   int dropWDp, int dropHDp, int dropMarginDp) {
            super(c);
            ensure(c);
            barH = dp(barHDp);
            travel = dp(travelDp);
            radius = dp(radiusDp);
            this.profile = profile;
            this.fill = fill;
            dropW = dp(dropWDp);
            dropH = dp(dropHDp);
            dropMargin = dp(dropMarginDp);
            setWillNotDraw(false);
            label = new TextView(c);
            label.setText("Send");
            label.setTextColor(Color.WHITE);
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setGravity(Gravity.CENTER);
            label.setClickable(true);
            label.setOnClickListener(v -> { if (onDropClick != null) onDropClick.run(); });
            addView(label, new FrameLayout.LayoutParams(dropW, dropH));
        }

        public void setOnDropClick(Runnable r) { onDropClick = r; }

        /** Keeps the droplet label above content added later (the composer's EditText). */
        public void bringDropToFront() { label.bringToFront(); }

        public void setSeparated(boolean sep) {
            if (separated == sep) return;
            separated = sep;
            target = sep ? travel : 0f;
            if (reducedMotion) {
                rise = target;
                vel = 0f;
                applyRise();
                invalidate();
                return;
            }
            lastNanos = 0;
            if (!springing) {
                springing = true;
                Choreographer.getInstance().postFrameCallback(stepper);
            }
        }

        public boolean isSeparated() { return separated; }

        /** Test hook: freeze the rise at a 0..1 fraction so a screenshot can capture the neck mid-pinch. */
        public void setRiseForTest(float fraction) {
            springing = false;
            Choreographer.getInstance().removeFrameCallback(stepper);
            rise = Math.max(0f, Math.min(1f, fraction)) * travel;
            vel = 0f;
            separated = fraction > 0f;
            applyRise();
            invalidate();
        }

        private void applyRise() {
            label.setTranslationY(-rise);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            int w = getWidth();
            if (w <= 0) return;
            int left = w - dropMargin - dropW;
            int top = travel + (barH - dropH) / 2;
            label.layout(left, top, left + dropW, top + dropH);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            pool.set(0, travel, w, h);
            float cy = pool.centerY() - rise;
            drop.set(w - dropMargin - dropW, cy - dropH / 2f, w - dropMargin, cy + dropH / 2f);
            float pinchGap = dp(10);
            float gap = pool.top - drop.bottom;
            float blendK;
            if (gap <= 0f) {
                blendK = dp(10);
            } else if (gap < pinchGap) {
                float f = 1f - gap / pinchGap;
                blendK = 2f * gap + dp(10) * f * f;
            } else {
                blendK = 0f;
            }
            float stretch = Math.max(0f, Math.min(1f, Math.max(0f, gap) / pinchGap));
            float wob = Math.max(0f, Math.min(1f, Math.abs(vel) / (dp(1) * 600f)));
            float sx = 1f + 0.10f * stretch - 0.08f * wob;
            float sy = 1f - 0.06f * stretch + 0.12f * wob;
            RectF shape = new RectF(drop.centerX() - dropW * 0.5f * sx, drop.centerY() - dropH * 0.5f * sy,
                    drop.centerX() + dropW * 0.5f * sx, drop.centerY() + dropH * 0.5f * sy);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            painter.drawMerged(c, pool, radius, shape, Math.min(dropW, dropH) / 2f, blendK,
                    profile, fill, 0f, true, loc, null);
            boolean overLight = painter.overLight(drop, loc);
            if (overLight != lastOverLight) {
                lastOverLight = overLight;
                label.setTextColor(overLight ? Color.rgb(20, 20, 26) : Color.WHITE);
            }
            super.onDraw(c);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            LAYERS.add(this);
            tick();
        }

        @Override protected void onDetachedFromWindow() {
            LAYERS.remove(this);
            Choreographer.getInstance().removeFrameCallback(stepper);
            springing = false;
            super.onDetachedFromWindow();
        }
    }

    /** Glass pool + detachable droplet button. Height is barHeight + travel; add content into the bar area with a
     *  top margin of {@code travelDp}. */
    public static DropletBar dropletBar(Context c, int barHeightDp, int travelDp, float radiusDp, float profile,
                                        float fill, int dropWidthDp, int dropHeightDp, int dropMarginDp) {
        return new DropletBar(c, barHeightDp, travelDp, radiusDp, profile, fill, dropWidthDp, dropHeightDp, dropMarginDp);
    }
}
