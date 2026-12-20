package com.omarqaterge.hermesmobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;

/**
 * The app's active palette, resolved once from whichever source wins: Material You colours, a skin/theme, or the
 * app's own dark/light palette. Every native screen (chat, shell bars, dialogs) paints from this, so they agree.
 */
public final class Palette {
    /** iOS blue, the reference accent. */
    public static final int ACCENT = Color.rgb(10, 132, 255);

    public final boolean dark;
    public final int bg, accent, text, dim, ok, warn, err;

    private Palette(boolean dark, int bg, int accent, int text, int dim, int ok, int warn, int err) {
        this.dark = dark;
        this.bg = bg;
        this.accent = accent;
        this.text = text;
        this.dim = dim;
        this.ok = ok;
        this.warn = warn;
        this.err = err;
    }

    /** True when the app draws dark: the saved mode, or the phone's own mode for "system". */
    public static boolean isNight(Context c, String mode) {
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        int mask = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The palette saved in SharedPreferences {@code hm.appearance} (the Appearances screen's own preferences). */
    public static Palette fromPrefs(Context c) {
        SharedPreferences p = c.getSharedPreferences("hm.appearance", Context.MODE_PRIVATE);
        String skinId = p.getString("skin", null);
        HermesSkin skin = null;
        if (skinId != null) {
            Appearances.Theme t = Appearances.find(c, skinId);
            if (t != null) skin = t.skin;
        }
        return resolve(c, p.getString("mode", "dark"), skin, p.getBoolean("monet", false), ACCENT);
    }

    /** Resolves the colours once, from the winning source: skin/theme, Monet, or the app default mode. */
    public static Palette resolve(Context c, String mode, HermesSkin skin, boolean monet, int fallbackAccent) {
        boolean dark = isNight(c, mode);
        if (monet && skin == null) {
            return new Palette(dark,
                    dark ? c.getColor(android.R.color.system_neutral1_900) : c.getColor(android.R.color.system_neutral1_50),
                    boostSaturation(c.getColor(android.R.color.system_accent1_400)),
                    dark ? c.getColor(android.R.color.system_neutral1_50) : c.getColor(android.R.color.system_neutral1_900),
                    dark ? c.getColor(android.R.color.system_neutral1_200) : c.getColor(android.R.color.system_neutral1_700),
                    c.getColor(android.R.color.system_accent3_300),
                    c.getColor(android.R.color.system_accent2_300),
                    c.getColor(android.R.color.system_error_400));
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
            return new Palette(dark, bg, accent, text, ensureDim(dim, text), skin.ok, skin.warn, skin.err);
        }
        if (dark) {
            return new Palette(true, Color.rgb(5, 7, 15), fallbackAccent, Color.rgb(246, 246, 249),
                    Color.rgb(169, 173, 191), Color.rgb(110, 231, 183), Color.rgb(252, 211, 77), Color.rgb(226, 120, 120));
        }
        return new Palette(false, Color.rgb(238, 242, 250), fallbackAccent, Color.rgb(14, 18, 32),
                Color.rgb(86, 92, 110), Color.rgb(14, 159, 110), Color.rgb(180, 83, 9), Color.rgb(217, 63, 63));
    }

    private static int boostSaturation(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        if (hsv[1] < 0.62f) hsv[1] = 0.62f;
        if (hsv[2] < 0.78f) hsv[2] = 0.78f;
        return Color.HSVToColor(hsv);
    }

    static int mixColor(int a, int b, float t) {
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
}
