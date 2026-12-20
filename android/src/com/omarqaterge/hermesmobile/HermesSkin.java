package com.omarqaterge.hermesmobile;

import android.graphics.Color;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Hermes skin, resolved into the colours the native screens paint with.
 *
 * <p>A skin is Hermes's own theme unit: a YAML file in {@code $HERMES_HOME/skins/} (or a built-in),
 * resolved by Hermes's skin engine and pushed to every surface over JSON-RPC as
 * {@code gateway.ready.skin} and {@code skin.changed}. The WebView app maps that payload onto CSS
 * custom properties ({@code web/src/themes.ts}); this class is the same map for the NATIVE screens,
 * which draw with real Android views and cannot use CSS.
 *
 * <p>Both surfaces must agree, so none of the arithmetic lives here: {@link SkinPalette} holds the
 * token priorities, the light/dark overlay rule and the colour math, with no Android or JSON
 * dependency, and {@code tools/test_hermes_skin.sh} checks it on a plain JDK. This class is only the
 * adapter that turns a gateway payload into a flat token map and hands it over.
 *
 * <p>Rules, identical to {@code web/src/themes.ts}:
 * <ul>
 *   <li>base palette = {@code colors}; {@code light_colors} / {@code dark_colors} overlay it only
 *       when that block is non-empty (Hermes sends empty blocks for skins without variants, and an
 *       empty block is not a palette);</li>
 *   <li>each token is the first of its candidates that is a plain hex colour;</li>
 *   <li>a token the skin does not define keeps the app's own colour;</li>
 *   <li>Hermes's own {@code default} skin means no skin is linked.</li>
 * </ul>
 */
public final class HermesSkin {

    /** The app's own colours, used for every token a skin does not define. */
    public static final int DEFAULT_BG = SkinPalette.DEFAULT_BG;
    public static final int DEFAULT_TEXT = SkinPalette.DEFAULT_TEXT;
    public static final int DEFAULT_DIM = SkinPalette.DEFAULT_DIM;
    public static final int DEFAULT_BORDER = SkinPalette.DEFAULT_BORDER;
    public static final int DEFAULT_ACCENT = SkinPalette.DEFAULT_ACCENT;
    public static final int DEFAULT_ERR = SkinPalette.DEFAULT_ERR;

    public final String name;
    public final int bg;
    public final int surface;
    public final int text;
    public final int dim;
    public final int border;
    public final int accent;
    public final int err;
    public final int ok;
    public final int warn;

    private HermesSkin(String name, Map<String, Integer> resolved) {
        this.name = name;
        this.bg = resolved.get("--bg");
        this.surface = resolved.get("--surface");
        this.text = resolved.get("--text");
        this.dim = resolved.get("--dim");
        this.border = resolved.get("--border");
        this.accent = resolved.get("--accent");
        this.err = resolved.get("--err");
        this.ok = resolved.get("--ok");
        this.warn = resolved.get("--warn");
    }

    /** A skin that paints nothing: every colour is the app's own. */
    public static HermesSkin none() {
        return fromTokens("", new HashMap<>());
    }

    /** True when a payload names no skin the app should paint (null, or Hermes's own "default"). */
    public static boolean isDefault(JSONObject payload) {
        if (payload == null) return true;
        String name = payload.optString("name", "");
        return name.isEmpty() || "default".equals(name);
    }

    /**
     * Resolve a canonical Hermes skin payload.
     *
     * @param payload the {@code gateway.ready.skin} or {@code skin.changed} payload
     * @param dark    true when the host draws on a dark surface (the native app is dark)
     * @return the resolved colours; never null
     */
    public static HermesSkin from(JSONObject payload, boolean dark) {
        if (isDefault(payload)) return none();
        JSONObject colors = payload.optJSONObject("colors");
        if (colors == null) return none();
        Map<String, String> tokens = new LinkedHashMap<>();
        try {
            Iterator<String> keys = colors.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                String value = colors.optString(key, "");
                if (!value.isEmpty()) tokens.put(key, value);
            }
            // A non-empty variant overlays the base palette; an empty one is not a palette.
            JSONObject variant = payload.optJSONObject(dark ? "dark_colors" : "light_colors");
            if (variant != null && variant.length() > 0) {
                Iterator<String> vkeys = variant.keys();
                while (vkeys.hasNext()) {
                    String key = vkeys.next();
                    String value = variant.optString(key, "");
                    if (!value.isEmpty()) tokens.put(key, value);
                }
            }
        } catch (Exception e) {
            // A malformed palette keeps the base colours rather than failing the whole skin.
            return none();
        }
        return fromTokens(payload.optString("name", ""), tokens);
    }

    /** Resolve a flat token map — the same shape {@link SkinPalette#resolve} takes. */
    public static HermesSkin fromTokens(String name, Map<String, String> colors) {
        return new HermesSkin(name, SkinPalette.resolve(colors == null ? new HashMap<>() : colors));
    }

    /** {@code #rrggbb} for one of the resolved colours, for logs and tests. */
    public static String hex(int argb) {
        return SkinPalette.hex(argb);
    }
}
