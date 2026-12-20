package com.omarqaterge.hermesmobile;

import java.util.Map;

/**
 * The pure Hermes skin → colour arithmetic: no Android classes, no JSON.
 *
 * <p>A skin is Hermes's own theme unit (a YAML file in {@code $HERMES_HOME/skins/} or a built-in),
 * resolved by Hermes's skin engine and pushed to every surface over JSON-RPC as
 * {@code gateway.ready.skin} and {@code skin.changed}. Both the WebView app
 * (web/src/themes.ts → CSS custom properties) and the native screens
 * (android/src/.../HermesSkin.java → real Android views) resolve that same payload, and they must
 * agree — so the token priorities and the light/dark rule live here once, with no framework
 * dependency, and {@code tools/test_hermes_skin.sh} can check them on a plain JDK.
 *
 * <p>The rules, identical to web/src/themes.ts:
 * <ul>
 *   <li>base palette = the skin's {@code colors}; {@code light_colors} / {@code dark_colors}
 *       overlay it only when that block is non-empty (Hermes sends empty blocks for skins
 *       without variants, and an empty block is not a palette);</li>
 *   <li>each token is the first of its candidates that is a plain hex colour;</li>
 *   <li>a token the skin does not define keeps the app's own colour.</li>
 * </ul>
 *
 * <p>Only plain hex is accepted: a skin may not put {@code url()}, {@code var()} or any other
 * value into a colour. Colours are plain ARGB ints so this class runs anywhere.
 */
public final class SkinPalette {

    /** The app's own colours, used for every token a skin does not define. */
    public static final int DEFAULT_BG = argb(10, 10, 13);
    public static final int DEFAULT_TEXT = argb(246, 246, 249);
    public static final int DEFAULT_DIM = argb(158, 158, 172);
    public static final int DEFAULT_BORDER = argb(38, 44, 72);
    public static final int DEFAULT_ACCENT = argb(226, 150, 80);
    public static final int DEFAULT_ERR = argb(226, 120, 120);
    public static final int DEFAULT_OK = argb(110, 231, 183);
    public static final int DEFAULT_WARN = argb(252, 211, 77);

    /**
     * Token priorities, in the same order as web/src/themes.ts. Each entry is
     * {@code cssVariable → candidate tokens}, most specific first.
     */
    public static final String[][] TOKENS = {
            {"--bg", "background", "status_bar_bg"},
            {"--surface", "status_bar_bg", "completion_menu_bg", "background"},
            {"--surface-2", "selection_bg", "completion_menu_current_bg", "voice_status_bg", "background"},
            {"--code-bg", "completion_menu_bg", "background"},
            {"--text", "ui_text", "banner_text"},
            {"--dim", "ui_label", "banner_dim"},
            {"--border", "ui_border", "session_border"},
            {"--accent", "ui_accent", "ui_primary", "banner_accent"},
            {"--accent-2", "banner_title", "ui_primary"},
            {"--ok", "ui_ok"},
            {"--warn", "ui_warn"},
            {"--err", "ui_error"},
            {"--user-border", "session_border", "ui_border"},
    };

    private SkinPalette() { }

    /** Opaque ARGB from channels. */
    public static int argb(int r, int g, int b) {
        return (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static int red(int c) { return (c >> 16) & 0xFF; }

    public static int green(int c) { return (c >> 8) & 0xFF; }

    public static int blue(int c) { return c & 0xFF; }

    /** {@code #rrggbb} for an ARGB int, upper case, without the alpha channel. */
    public static String hex(int c) {
        return String.format("#%02X%02X%02X", red(c), green(c), blue(c));
    }

    /**
     * Parse a plain hex colour ({@code #rgb}, {@code #rrggbb}, {@code #rrggbbaa}) into ARGB, or
     * 0 when it is not one. A skin may not smuggle a CSS value or a URL into a colour.
     */
    public static int parseHex(String raw) {
        if (raw == null) return 0;
        String v = raw.trim();
        if (v.length() != 4 && v.length() != 7 && v.length() != 9) return 0;
        if (v.charAt(0) != '#') return 0;
        for (int i = 1; i < v.length(); i++) {
            char c = v.charAt(i);
            boolean isHex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!isHex) return 0;
        }
        try {
            if (v.length() == 4) {
                // #rgb expands each digit twice: #abc == #aabbcc.
                return argb(
                        Integer.parseInt(v.substring(1, 2), 16) * 17,
                        Integer.parseInt(v.substring(2, 3), 16) * 17,
                        Integer.parseInt(v.substring(3, 4), 16) * 17);
            }
            if (v.length() == 7) {
                return argb(
                        Integer.parseInt(v.substring(1, 3), 16),
                        Integer.parseInt(v.substring(3, 5), 16),
                        Integer.parseInt(v.substring(5, 7), 16));
            }
            // #rrggbbaa: the shell has no alpha channel, so the colour is opaque.
            return argb(
                    Integer.parseInt(v.substring(1, 3), 16),
                    Integer.parseInt(v.substring(3, 5), 16),
                    Integer.parseInt(v.substring(5, 7), 16));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The first candidate token that is a plain hex colour; {@code fallback} otherwise. */
    public static int pick(Map<String, String> colors, String fallback, String... tokens) {
        for (String token : tokens) {
            String raw = colors.get(token);
            int parsed = parseHex(raw);
            if (parsed != 0) return parsed;
        }
        return parseHex(fallback);
    }

    /** An sRGB lerp between two colours (t=0 → a, t=1 → b). */
    public static int mix(int a, int b, float t) {
        float f = Math.max(0f, Math.min(1f, t));
        return argb(
                Math.round(red(a) + (red(b) - red(a)) * f),
                Math.round(green(a) + (green(b) - green(a)) * f),
                Math.round(blue(a) + (blue(b) - blue(a)) * f));
    }

    /**
     * Resolve every token the app paints with, from a flat skin palette.
     *
     * @param colors the skin's colours, already overlaid with the active polarity variant
     * @return css variable → resolved ARGB colour; every variable is always present
     */
    public static java.util.LinkedHashMap<String, Integer> resolve(Map<String, String> colors) {
        java.util.LinkedHashMap<String, Integer> out = new java.util.LinkedHashMap<>();
        for (String[] row : TOKENS) {
            String css = row[0];
            String fallback;
            switch (css) {
                case "--bg": fallback = hex(DEFAULT_BG); break;
                case "--text": fallback = hex(DEFAULT_TEXT); break;
                case "--dim": fallback = hex(DEFAULT_DIM); break;
                case "--border": fallback = hex(DEFAULT_BORDER); break;
                case "--accent": fallback = hex(DEFAULT_ACCENT); break;
                case "--err": fallback = hex(DEFAULT_ERR); break;
                case "--ok": fallback = hex(DEFAULT_OK); break;
                case "--warn": fallback = hex(DEFAULT_WARN); break;
                case "--surface": fallback = null; break; // derived only when the skin names none
                default: fallback = null;
            }
            // pick() returns the first candidate that is a plain hex, else the app's fallback.
            // 0 means neither the skin nor the app has a colour for it: leave it out, so a
            // derived variable (--surface) can be filled in below and nothing resolves to
            // transparent by accident.
            int picked = pick(colors, fallback == null ? "" : fallback,
                    java.util.Arrays.copyOfRange(row, 1, row.length));
            if (picked == 0) continue;
            out.put(css, picked);
        }
        // The raised plane above the page. When the skin names a surface token, both surfaces use
        // it (web/src/themes.ts maps --surface from status_bar_bg / completion_menu_bg / background);
        // only when the skin names none do we derive one by lifting the page toward its text.
        if (!out.containsKey("--surface")) {
            Integer bg = out.get("--bg");
            Integer text = out.get("--text");
            out.put("--surface", bg != null && text != null ? mix(bg, text, 0.04f) : DEFAULT_BG);
        }
        return out;
    }
}
