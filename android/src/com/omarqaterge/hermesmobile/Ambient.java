package com.omarqaterge.hermesmobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

import java.io.InputStream;

/**
 * A known visual wallpaper behind the glass (the lens needs real structure to bend), recoloured to the active
 * Hermux skin's exact colour scheme: the wallpaper's luminance is mapped onto a gradient built from the skin's
 * background and accent, so changing the skin changes the wallpaper with it. With no skin linked the app's own
 * default palette (deep navy + iOS blue) is used. Wallpaper sources: QWEA0/Liquid-Glass-Android (MIT) and
 * 0kzh/glisse (MIT); see THIRD_PARTY.md.
 */
public final class Ambient extends View {
    private static final int DEFAULT_BG = Color.rgb(5, 7, 15);
    private static final int DEFAULT_ACCENT = Color.rgb(10, 132, 255);
    private static final int DEFAULT_TEXT = Color.rgb(246, 246, 249);
    private static final int DEFAULT_DIM = Color.rgb(214, 216, 232);

    /** The bundled known-wallpaper library (reference sets: QWEA0, Glasmio, Kyant0, PrismalAGSL, glisse). */
    static final String[] WALLPAPERS = {
            "ios26.jpg", "ios27-dark.webp", "ios27-light.webp",
            "sky.webp", "ipad.webp", "sonoma.webp", "ventura.webp", "kyant.webp",
            "prismal.jpg", "prismal-light.jpg", "applepark.jpg", "architecture.jpg",
            "pond.jpg", "rainbow.jpg", "clarus.jpg"
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final Rect dst = new Rect();
    private final int[] lut = new int[256];

    private Bitmap source;
    private Bitmap wallpaper;
    private String sourceName = "ios26.jpg";
    private int textColor = DEFAULT_TEXT;
    private int dimColor = DEFAULT_DIM;
    private int shadeColor = DEFAULT_BG;

    public Ambient(Context c) {
        super(c);
        setAppearance(DEFAULT_BG, DEFAULT_ACCENT, DEFAULT_TEXT, DEFAULT_DIM, null);
    }

    public int textColor() { return textColor; }
    public int dimColor() { return dimColor; }

    static String[] wallpaperNames() { return WALLPAPERS; }

    /** One appearance pipeline for dark/light mode, skins and themes: palette colours plus a known wallpaper that is
     *  recoloured to that exact palette. {@code wallpaperName} null picks a structure from the accent hue. */
    public void setAppearance(int bg, int accent, int text, int dim, String wallpaperName) {
        textColor = text;
        dimColor = dim;
        shadeColor = bg;
        String pick = (wallpaperName != null && !wallpaperName.isEmpty()) ? wallpaperName : autoWallpaper(accent);
        sourceName = pick;
        buildLut(bg, accent);
        if (source != null) {
            source.recycle();
            source = null;
        }
        if (wallpaper != null) {
            wallpaper.recycle();
            wallpaper = null;
        }
        loadSource();
        applyLut();
        invalidate();
    }

    private static String autoWallpaper(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        float hue = hsv[0];
        if (hue < 45f || hue >= 330f) return "ventura.webp";
        if (hue < 165f) return "sonoma.webp";
        return "ios26.jpg";
    }

    private void buildLut(int bg, int accent) {
        int dark = darken(bg, 0.55f);
        int mid = mix(bg, accent, 0.60f);
        int bright = lighten(accent, 0.35f);
        for (int i = 0; i < 256; i++) {
            float t = i / 255f;
            int c;
            if (t < 0.35f) c = mix(dark, bg, t / 0.35f);
            else if (t < 0.70f) c = mix(bg, mid, (t - 0.35f) / 0.35f);
            else if (t < 0.90f) c = mix(mid, accent, (t - 0.70f) / 0.20f);
            else c = mix(accent, bright, (t - 0.90f) / 0.10f);
            lut[i] = c;
        }
    }

    private void loadSource() {
        if (source != null) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        try (InputStream in = getContext().getAssets().open("wallpapers/" + sourceName)) {
            source = BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            source = null;
        }
        if (source == null) {
            try (InputStream in = getContext().getAssets().open("wallpapers/ios26.jpg")) {
                source = BitmapFactory.decodeStream(in, null, o);
            } catch (Exception e) {
                source = null;
            }
        }
    }

    /** Maps the source wallpaper's luminance through the skin LUT, keeping its curves and structure. */
    private void applyLut() {
        if (source == null) return;
        int w = source.getWidth(), h = source.getHeight();
        int[] px = new int[w * h];
        source.getPixels(px, 0, w, 0, 0, w, h);
        int min = 255, max = 0;
        int[] lum = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            int l = (((p >> 16) & 0xff) * 77 + ((p >> 8) & 0xff) * 150 + (p & 0xff) * 29) >> 8;
            lum[i] = l;
            if (l < min) min = l;
            if (l > max) max = l;
        }
        int span = Math.max(1, max - min);
        for (int i = 0; i < px.length; i++) {
            int idx = ((lum[i] - min) * 255) / span;
            px[i] = 0xff000000 | lut[Math.max(0, Math.min(255, idx))];
        }
        wallpaper = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        wallpaper.setPixels(px, 0, w, 0, 0, w, h);
    }

    /** Small recoloured preview of a wallpaper for the Appearances picker. */
    static Bitmap preview(Context c, String name, int bg, int accent, int w, int h) {
        try (InputStream in = c.getApplicationContext().getAssets().open("wallpapers/" + name)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            Bitmap srcBmp = BitmapFactory.decodeStream(in, null, o);
            if (srcBmp == null) return null;
            int[] lut = new int[256];
            int dark = darken(bg, 0.55f), mid = mix(bg, accent, 0.60f), bright = lighten(accent, 0.35f);
            for (int i = 0; i < 256; i++) {
                float t = i / 255f;
                lut[i] = t < 0.35f ? mix(dark, bg, t / 0.35f)
                        : t < 0.70f ? mix(bg, mid, (t - 0.35f) / 0.35f)
                        : t < 0.90f ? mix(mid, accent, (t - 0.70f) / 0.20f)
                        : mix(accent, bright, (t - 0.90f) / 0.10f);
            }
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            float scale = Math.max(w / (float) srcBmp.getWidth(), h / (float) srcBmp.getHeight());
            float sw = w / scale, sh = h / scale;
            float sx = (srcBmp.getWidth() - sw) / 2f, sy = (srcBmp.getHeight() - sh) / 2f;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int px = srcBmp.getPixel(
                            Math.min(srcBmp.getWidth() - 1, Math.round(sx + x / scale)),
                            Math.min(srcBmp.getHeight() - 1, Math.round(sy + y / scale)));
                    int l = (((px >> 16) & 0xff) * 77 + ((px >> 8) & 0xff) * 150 + (px & 0xff) * 29) >> 8;
                    out.setPixel(x, y, 0xff000000 | lut[l]);
                }
            }
            srcBmp.recycle();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static int mix(int a, int b, float t) {
        float f = Math.max(0f, Math.min(1f, t));
        return Color.argb(255,
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    private static int darken(int c, float f) {
        return Color.argb(255, Math.round(Color.red(c) * f), Math.round(Color.green(c) * f),
                Math.round(Color.blue(c) * f));
    }

    private static int lighten(int c, float f) {
        return Color.argb(255,
                Math.round(Color.red(c) + (255 - Color.red(c)) * f),
                Math.round(Color.green(c) + (255 - Color.green(c)) * f),
                Math.round(Color.blue(c) + (255 - Color.blue(c)) * f));
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (wallpaper == null) {
            loadSource();
            applyLut();
        }
        if (wallpaper != null) {
            // Center-crop the wallpaper to fill the view.
            float vw = w, vh = h, bw = wallpaper.getWidth(), bh = wallpaper.getHeight();
            float scale = Math.max(vw / bw, vh / bh);
            float sw = vw / scale, sh = vh / scale;
            float sx = (bw - sw) / 2f, sy = (bh - sh) / 2f;
            src.set(Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sh));
            dst.set(0, 0, w, h);
            c.drawBitmap(wallpaper, src, dst, paint);
            // Palette-coloured shade: keeps the wallpaper vivid but protects text legibility on bright areas.
            int sr = Color.red(shadeColor), sg = Color.green(shadeColor), sb = Color.blue(shadeColor);
            paint.setShader(new LinearGradient(0, 0, 0, h, new int[] {
                    Color.argb(72, sr, sg, sb), Color.argb(26, sr, sg, sb), Color.argb(96, sr, sg, sb) },
                    new float[] { 0f, 0.45f, 1f }, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        } else {
            paint.setShader(new LinearGradient(0, 0, w * 0.3f, h, DEFAULT_ACCENT, DEFAULT_BG, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        invalidate();
    }
}
