package com.omarqaterge.hermesmobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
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
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;

/** Reusable AGSL liquid-glass components for Hermux. One light from above, thin directional rim, caller-supplied
 *  accent (achromatic default). Content is always drawn ON TOP of the glass so glyphs stay sharp. Requires API 33. */
public final class LiquidComponents {
    /** API 33+ is required for AGSL RuntimeShader; callers must guard on older devices. */
    public static boolean supported() { return Build.VERSION.SDK_INT >= 33; }

    /** Float analogue of java.util.function.DoubleConsumer; the JDK has no primitive FloatConsumer. */
    public interface FloatConsumer { void accept(float value); }

    /** One recipe with GlassLab; never a second copy of the shader. */
    private static final String AGSL = GlassShader.AGSL;

    private static final int ACHROMATIC_ACCENT = Color.rgb(236, 236, 242);
    private static final float[] INTENSITY = { 1f, 1f, 1f };
    private static final CopyOnWriteArrayList<View> LAYERS = new CopyOnWriteArrayList<>();
    private static final Matrix MATRIX = new Matrix();
    /** Fixed upper-left light and the measured device-matched dispersion (0.018 regular to 0.030 clear). */
    private static final float LIGHT_ANGLE = -2.16f;
    private static final float DISPERSION = 0.03f;

    private static Bitmap backdrop;
    private static float backdropK = 1f;
    private static Bitmap fallback;
    private static float density = 1f;
    private static boolean ready;
    private static boolean reducedMotion;
    private static boolean ticking;
    private static float time;
    private static int accent = ACHROMATIC_ACCENT;

    private LiquidComponents() { }

    private static void ensure(Context c) {
        if (ready) return;
        Context app = c.getApplicationContext();
        density = app.getResources().getDisplayMetrics().density;
        reducedMotion = Settings.Global.getFloat(app.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0.01f;
        ready = true;
    }

    private static int dp(float v) { return Math.round(v * density); }

    private static float clamp(float v) { return Math.max(0f, Math.min(2f, v)); }

    private static Bitmap fallback() {
        if (fallback == null) {
            fallback = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            fallback.setPixel(0, 0, Color.rgb(20, 20, 20));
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

    /** Live 0..2 scales for refraction, reflection and motion; motion > 0 drives the ambient sweep. */
    public static void setIntensities(float refraction, float reflection, float motion) {
        INTENSITY[0] = clamp(refraction);
        INTENSITY[1] = clamp(reflection);
        INTENSITY[2] = clamp(motion);
        if (INTENSITY[2] > 0f && !reducedMotion) tick(); else stopTick();
        invalidateAll();
    }

    /** Single accent colour for the whole set; defaults to achromatic. */
    public static void setAccent(int argb) {
        accent = argb;
        invalidateAll();
    }

    private static void invalidateAll() {
        for (View v : LAYERS) v.invalidate();
    }

    private static final Choreographer.FrameCallback FRAME = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            time += 0.016f * INTENSITY[2];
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

    /** A view's touch state: 0..1 press strength and where the finger landed, fed to the shader's touch magnifier. */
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

    /** Draws the shared AGSL surface plus an achromatic contact shadow, readable scrim and top-lit hairline rim. */
    private static final class GlassPainter {
        private final RuntimeShader shader = new RuntimeShader(AGSL);
        private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint flat = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grain = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint accentLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private Bitmap lastBitmap;
        private BitmapShader input;
        private float rimTop = Float.NaN;
        private float rimBottom = Float.NaN;

        GlassPainter() {
            glass.setShader(shader);
            Bitmap g = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            int[] px = new int[64 * 64];
            Random r = new Random(7);
            for (int i = 0; i < px.length; i++) px[i] = Color.argb(r.nextInt(18), 255, 255, 255);
            g.setPixels(px, 0, 64, 0, 0, 64, 64);
            grain.setShader(new BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            grain.setAlpha(22);
            shadow.setStyle(Paint.Style.STROKE);
            shadow.setStrokeCap(Paint.Cap.ROUND);
            shadow.setStrokeJoin(Paint.Join.ROUND);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1f);
        }

        private void syncBackdrop() {
            Bitmap b = backdrop != null ? backdrop : fallback();
            if (b != lastBitmap) {
                lastBitmap = b;
                input = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            }
        }

        void draw(Canvas c, RectF r, float radiusPx, float profile, float fill, float scrimAlpha,
                  boolean rimOn, int[] screenLoc, PressFx fx) {
            syncBackdrop();
            float refl = INTENSITY[1];
            shader.setFloatUniform("center", r.centerX(), r.centerY());
            shader.setFloatUniform("size", r.width() / 2f, r.height() / 2f);
            shader.setFloatUniform("radius", radiusPx);
            shader.setFloatUniform("profile", profile);
            shader.setFloatUniform("fill", fill);
            shader.setFloatUniform("refraction", INTENSITY[0]);
            shader.setFloatUniform("reflection", refl);
            shader.setFloatUniform("time", time);
            shader.setFloatUniform("touch", fx == null ? -9999f : fx.touchX, fx == null ? -9999f : fx.touchY);
            shader.setFloatUniform("press", fx == null ? 0f : fx.press);
            shader.setFloatUniform("dispersion", DISPERSION);
            shader.setFloatUniform("saturation", Math.max(1f, Math.min(2f, 1f + 0.45f * refl)));
            shader.setFloatUniform("brightness", Math.max(0.8f, Math.min(1.2f, 1f + 0.06f * refl)));
            shader.setFloatUniform("lightAngle", LIGHT_ANGLE);
            MATRIX.reset();
            MATRIX.setScale(backdropK, backdropK);
            MATRIX.postTranslate(-screenLoc[0], -screenLoc[1]);
            input.setLocalMatrix(MATRIX);
            shader.setInputShader("backdrop", input);

            path.reset();
            path.addRoundRect(r, radiusPx, radiusPx, Path.Direction.CW);

            // Contact shadow as achromatic concentric strokes: survives hardware acceleration (mask filters do not).
            for (int i = 4; i >= 1; i--) {
                shadow.setStrokeWidth(dp(i * 3));
                shadow.setColor(Color.argb(10 * (5 - i), 0, 0, 0));
                c.save();
                c.translate(0, dp(2));
                c.drawPath(path, shadow);
                c.restore();
            }

            c.save();
            c.clipPath(path);
            if (c.isHardwareAccelerated()) {
                c.drawRect(r, glass);
            } else {
                // Software canvas (the backdrop capture, or a screenshot): RuntimeShader cannot run, so draw its average.
                flat.setColor(Color.argb(Math.round(255 * Math.min(0.92f, 0.12f + fill * 0.6f)), 255, 255, 253));
                c.drawRect(r, flat);
            }
            c.drawRect(r, grain);
            if (scrimAlpha > 0f) {
                scrim.setColor(Color.argb(Math.round(255 * scrimAlpha), 8, 8, 8));
                c.drawRect(r, scrim);
            }
            c.restore();

            if (rimOn) {
                if (rimTop != r.top || rimBottom != r.bottom) {
                    rimTop = r.top;
                    rimBottom = r.bottom;
                    rim.setShader(new LinearGradient(r.left, r.top, r.left, r.bottom,
                            Color.argb(70, 255, 255, 255), Color.argb(14, 255, 255, 255), Shader.TileMode.CLAMP));
                }
                c.drawPath(path, rim);
            }
        }

        void drawAccentUnderline(Canvas c, float left, float right, float y, float h) {
            accentLine.setColor(accent);
            c.drawRect(left, y, right, y + h, accentLine);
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
            this.scrim = scrim;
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

        GlassButton(Context c) {
            super(c);
            setWillNotDraw(false);
            setBackground(null);
            setStateListAnimator(null);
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
            painter.draw(c, new RectF(0, 0, getWidth(), h), Math.min(h / 2f, dp(14)),
                    primary ? 0.85f : 0.55f, primary ? 0.34f : 0.16f, 0f, true, loc, fx);
            if (primary && accent != ACHROMATIC_ACCENT) {
                painter.drawAccentUnderline(c, dp(10), getWidth() - dp(10), h - dp(2), dp(1));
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

        GlassKey(Context c, String label, boolean chosen) {
            super(c);
            this.label = label == null ? "" : label;
            this.chosen = chosen;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(dp(14));
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            setMinimumHeight(dp(44));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            Paint.FontMetrics fm = text.getFontMetrics();
            float y = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            text.setColor(chosen ? Color.rgb(250, 250, 252) : Color.rgb(188, 188, 196));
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
            radiusOuter = dp(20);
            radiusKey = dp(16);
            setWillNotDraw(false);
            setMinimumHeight(dp(48) + dp(12));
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
            well.draw(c, new RectF(0, 0, getWidth(), getHeight()), radiusOuter, 0.55f, 0.30f, 0.18f, true, loc, null);
            if (selected >= 0 && animWidth > 0f) {
                RectF k = new RectF(animLeft + inset, inset, animLeft + animWidth - inset, getHeight() - inset);
                capsule.draw(c, k, radiusKey, 0.85f, 0.52f, 0f, true, loc, null);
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
            if (slide != null) slide.cancel();
            super.onDetachedFromWindow();
        }
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** A glass frame that sizes to its content and paints its own bounds; no MATCH_PARENT surface child. */
    private static final class GlassFrame extends FrameLayout {
        private final GlassPainter painter = new GlassPainter();
        private final float radiusPx, profile, fill, scrim;
        private boolean enter;

        GlassFrame(Context c, float radiusPx, float profile, float fill, float scrim) {
            super(c);
            this.radiusPx = radiusPx;
            this.profile = profile;
            this.fill = fill;
            this.scrim = scrim;
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            painter.draw(c, new RectF(0, 0, getWidth(), getHeight()), radiusPx, profile, fill, scrim, true, loc, null);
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
        private final float radiusPx, profile, fill;

        GlassBubble(Context c, float radiusPx, float profile, float fill) {
            super(c);
            this.radiusPx = radiusPx;
            this.profile = profile;
            this.fill = fill;
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas c) {
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            painter.draw(c, new RectF(0, 0, getWidth(), getHeight()), radiusPx, profile, fill, 0f, true, loc, null);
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

    /** 44dp minimum; press grows 3% and illuminates from the touch point, release springs back. */
    public static Button button(Context c, String label, boolean primary, Runnable onClick) {
        ensure(c);
        GlassButton b = new GlassButton(c);
        b.primary = primary;
        b.setText(label == null ? "" : label);
        b.setAllCaps(false);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14);
        b.setTextColor(Color.rgb(246, 246, 249));
        b.setTypeface(Typeface.DEFAULT, primary ? Typeface.BOLD : Typeface.NORMAL);
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        b.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return b;
    }

    /** glass-3 card, 24dp radius, readable floor and contact shadow. Title is a serif heading, body is secondary. */
    public static ViewGroup card(Context c, String title, String body) {
        GlassFrame root = new GlassFrame(c, dp(24), 0.45f, 0.22f, 0.26f);
        root.enter = true;
        root.setPadding(dp(4), dp(4), dp(4), dp(8));
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, dp(18), pad, dp(20));

        TextView t = new TextView(c);
        t.setText(title == null ? "" : title);
        t.setTextColor(Color.rgb(248, 248, 251));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 25);
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        content.addView(t);

        TextView b = new TextView(c);
        b.setText(body == null ? "" : body);
        b.setTextColor(Color.rgb(216, 216, 224));
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15);
        b.setPadding(0, dp(14), 0, 0);
        content.addView(b);

        root.addView(content, match());
        root.setMinimumHeight(dp(120) + dp(12));
        return root;
    }

    /** 64dp subtle lens (profile 0.25) with a crisp title composited on top. */
    public static ViewGroup bar(Context c, String title) {
        FrameLayout root = glassFrame(c, 0f, 0.25f, 0.30f, 0.22f);
        TextView t = new TextView(c);
        t.setText(title == null ? "" : title);
        t.setTextColor(Color.rgb(246, 246, 249));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 19);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(16), 0);
        root.addView(t, match());
        root.setMinimumHeight(dp(64) + dp(12));
        return root;
    }

    /** Recessed well with one morphing glass key; each segment has a 44dp touch target. */
    public static ViewGroup segmented(Context c, String[] labels, int selected, IntConsumer onSelect) {
        ensure(c);
        return new Segmented(c, labels, selected, onSelect);
    }

    /** Liquid slider: a glass track, an accent fill and a 1.5x glass knob that squashes with drag velocity. */
    private static final class GlassSlider extends View {
        private final GlassPainter well = new GlassPainter();
        private final GlassPainter knob = new GlassPainter();
        private final PressFx fx = new PressFx(this);
        private final FloatConsumer onChange;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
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
            trackH = dp(12);
            knobR = dp(11);
            pad = dp(15);
            setMinimumHeight(dp(44));
            track.setColor(Color.argb(120, 8, 8, 8));
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1f);
            rim.setColor(Color.argb(30, 255, 255, 255));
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

            well.draw(c, new RectF(left, cy - trR, right, cy + trR), trR, 0.35f, 0.22f, 0f, false, loc, null);

            int a = Color.alpha(accent);
            int cr = Color.red(accent), cg = Color.green(accent), cb = Color.blue(accent);
            fill.setColor(Color.argb(a == 0 ? 150 : Math.max(130, Math.min(190, a)), cr, cg, cb));
            c.drawRoundRect(new RectF(left, cy - trR, Math.max(left + trR, x), cy + trR), trR, trR, fill);
            c.drawRoundRect(new RectF(left, cy - trR, right, cy + trR), trR, trR, rim);

            float sc = 1f + 0.5f * fx.press;
            float rx = knobR * sc * (1f + 0.2f * squash);
            float ry = knobR * sc * (1f - 0.14f * squash);
            // Glow as three stepped discs: mask filters do not survive the hardware canvas.
            if (fx.press > 0.04f) {
                halo.setColor(Color.argb(Math.round(40 * fx.press), cr, cg, cb));
                c.drawCircle(x, cy, Math.max(rx, ry) * 1.85f, halo);
                halo.setColor(Color.argb(Math.round(26 * fx.press), cr, cg, cb));
                c.drawCircle(x, cy, Math.max(rx, ry) * 1.45f, halo);
                halo.setColor(Color.argb(Math.round(14 * fx.press), cr, cg, cb));
                c.drawCircle(x, cy, Math.max(rx, ry) * 1.12f, halo);
            }
            fx.touchX = x;
            fx.touchY = cy;
            knob.draw(c, new RectF(x - rx, cy - ry, x + rx, cy + ry), Math.min(rx, ry), 0.85f, 0.42f, 0f, true, loc, fx);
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

    /** Liquid slider, normalised 0..1; the knob is real glass and reports every change while dragging. */
    public static View slider(Context c, float value, FloatConsumer onChange) {
        ensure(c);
        GlassSlider s = new GlassSlider(c, value, onChange);
        s.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        return s;
    }

    /** Bottom-sheet glass with a top-lit edge and a settle-in spring. The caller's view is composited on top. */
    public static ViewGroup sheet(Context c, View content) {
        ensure(c);
        GlassFrame root = new GlassFrame(c, dp(28), 0.35f, 0.30f, 0.16f);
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
}
