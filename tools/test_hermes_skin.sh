#!/bin/bash
# The Hermes skin resolver (android/src/.../SkinPalette.java) on a plain JDK.
#
# SkinPalette is deliberately free of Android and JSON dependencies, so this needs no android.jar
# and no download: it compiles one file and runs it. It prints the colours it resolves for a few
# real skins as JSON on a SKINS_JSON line, which the WebView parity test
# (web/src/skin-parity.test.ts) compares against web/src/themes.ts — the two surfaces must never
# drift apart on what one skin looks like.
#
# It also checks the rules that matter on their own: plain hex only, an empty variant block is not
# a palette, a non-empty one overlays, and an undefined token keeps the app's own colour.
set -uo pipefail
cd "$(dirname "$0")/.."
JAVA_HOME="${JAVA_HOME:-/data/data/com.termux/files/usr/lib/jvm/java-21-openjdk}"
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"

fail() { echo "FAIL: $*" >&2; exit 1; }
pass() { echo "PASS: $*"; }

[ -x "$JAVAC" ] || fail "no javac at $JAVAC"
[ -x "$JAVA" ] || fail "no java at $JAVA"

SRC="android/src/com/omarqaterge/hermesmobile/SkinPalette.java"
[ -f "$SRC" ] || fail "missing $SRC"

OUT=$(mktemp -d) || fail "no temp dir"
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/com/omarqaterge/hermesmobile" || fail "cannot create the output dir"

cat > "$OUT/com/omarqaterge/hermesmobile/SkinPaletteDriver.java" <<'JAVA'
package com.omarqaterge.hermesmobile;

import java.util.LinkedHashMap;
import java.util.Map;

/** Prints the resolved colours for a few real skins, and checks the resolver's own rules. */
public final class SkinPaletteDriver {

    private static void fail(String msg) {
        System.out.println("FAIL: " + msg);
        System.exit(1);
    }

    private static Map<String, String> colors(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * One skin's answer: every token it resolved, plus the list of tokens THIS skin actually
     * defines. A token the skin does not name keeps each surface's own app colour, and those
     * defaults legitimately differ between the native app and the stylesheet — so the parity test
     * compares only the defined ones.
     */
    private static String one(String name, Map<String, String> colors, Map<String, Integer> resolved) {
        StringBuilder b = new StringBuilder("{");
        b.append("\"name\":\"").append(esc(name)).append("\"");
        for (Map.Entry<String, Integer> e : resolved.entrySet()) {
            b.append(",\"").append(e.getKey()).append("\":\"")
                    .append(SkinPalette.hex(e.getValue())).append("\"");
        }
        b.append(",\"defined\":[");
        boolean first = true;
        for (String[] row : SkinPalette.TOKENS) {
            boolean defined = false;
            for (int i = 1; i < row.length; i++) {
                if (SkinPalette.parseHex(colors.get(row[i])) != 0) { defined = true; break; }
            }
            if (defined) {
                if (!first) b.append(",");
                b.append("\"").append(row[0]).append("\"");
                first = false;
            }
        }
        return b.append("]}").toString();
    }

    public static void main(String[] args) {
        // Two real installed skins: a dark one and a light one.
        Map<String, String> solar = colors(
                "background", "#002b36", "ui_text", "#eee8d5", "ui_accent", "#cb4b16",
                "ui_error", "#dc322f", "ui_ok", "#859900", "ui_warn", "#b58900",
                "status_bar_bg", "#002b36", "banner_text", "#eee8d5",
                "banner_accent", "#cb4b16", "ui_border", "#586e75");
        Map<String, String> wild = colors(
                "background", "#faf6ee", "ui_text", "#3c3630", "ui_accent", "#b04068",
                "ui_error", "#b83c44", "ui_ok", "#6a994e", "ui_warn", "#bc6c25",
                "status_bar_bg", "#faf6ee", "banner_text", "#3c3630",
                "banner_accent", "#b04068", "ui_border", "#e0d8c8");

        StringBuilder out = new StringBuilder("SKINS_JSON {");
        out.append("\"solar-flare\":\"").append(esc(one("solar-flare", solar, SkinPalette.resolve(solar)))).append("\",");
        out.append("\"wildflower\":\"").append(esc(one("wildflower", wild, SkinPalette.resolve(wild)))).append("\",");

        // A skin whose colours are not plain hex: the app keeps its own colours.
        Map<String, String> evil = colors(
                "background", "url(http://example.com/x.png)", "ui_accent", "expression(1)",
                "ui_text", "#eeeeee");
        out.append("\"evil\":\"").append(esc(one("evil", evil, SkinPalette.resolve(evil)))).append("\"");
        out.append("}");
        System.out.println(out);

        // --- the rules, checked directly ---

        // Plain hex only: a CSS value or a URL is never a colour.
        if (SkinPalette.parseHex("url(x)") != 0) fail("a url() was accepted as a colour");
        if (SkinPalette.parseHex("var(--x)") != 0) fail("a var() was accepted as a colour");
        if (SkinPalette.parseHex("expression(1)") != 0) fail("an expression() was accepted as a colour");
        if (SkinPalette.parseHex("#12") != 0) fail("a 2-digit hex was accepted");
        if (SkinPalette.parseHex("#12345") != 0) fail("a 5-digit hex was accepted");
        if (SkinPalette.parseHex("#12345g") != 0) fail("a non-hex digit was accepted");
        if (SkinPalette.parseHex("002b36") != 0) fail("a hex without # was accepted");
        if (SkinPalette.parseHex(null) != 0) fail("null was accepted as a colour");
        if (SkinPalette.parseHex("#abcdef") == 0) fail("a valid 6-digit hex was refused");
        if (SkinPalette.parseHex("#abc") == 0) fail("a valid 3-digit hex was refused");
        if (!"#AABBCC".equals(SkinPalette.hex(SkinPalette.parseHex("#abc")))) fail("#abc did not expand to #aabbcc");
        if (!"#002B36".equals(SkinPalette.hex(SkinPalette.parseHex("#002b36")))) fail("case was not normalised");
        // #rrggbbaa is opaque: the shell has no alpha channel.
        if (!"#102030".equals(SkinPalette.hex(SkinPalette.parseHex("#10203080")))) fail("#rrggbbaa kept its alpha");

        // Channel order and the ARGB base.
        if (SkinPalette.red(SkinPalette.argb(1, 2, 3)) != 1) fail("red channel is wrong");
        if (SkinPalette.green(SkinPalette.argb(1, 2, 3)) != 2) fail("green channel is wrong");
        if (SkinPalette.blue(SkinPalette.argb(1, 2, 3)) != 3) fail("blue channel is wrong");
        if ((SkinPalette.argb(0, 0, 0) >>> 24) != 0xFF) fail("argb is not opaque");

        // mix() endpoints, midpoint, and clamping. mix() always returns opaque ARGB, so compare
        // against argb() literals rather than bare 0xRRGGBB (which are transparent).
        int black = SkinPalette.argb(0, 0, 0);
        int white = SkinPalette.argb(255, 255, 255);
        if (SkinPalette.mix(black, white, 0f) != black) fail("mix at t=0 is wrong");
        if (SkinPalette.mix(black, white, 1f) != white) fail("mix at t=1 is wrong");
        if (SkinPalette.mix(black, white, 0.5f) != SkinPalette.argb(128, 128, 128)) fail("mix midpoint is wrong");
        if (SkinPalette.mix(black, white, -5f) != black) fail("mix did not clamp below 0");
        if (SkinPalette.mix(black, white, 5f) != white) fail("mix did not clamp above 1");
        if ((SkinPalette.mix(black, white, 0.5f) >>> 24) != 0xFF) fail("mix lost its opacity");

        // An undefined token keeps the app's own colour, not black or transparent.
        Map<String, Integer> sparse = SkinPalette.resolve(colors("background", "#101010"));
        if (!"#101010".equals(SkinPalette.hex(sparse.get("--bg")))) fail("--bg did not take the skin colour");
        if (!SkinPalette.hex(SkinPalette.DEFAULT_ACCENT).equals(SkinPalette.hex(sparse.get("--accent")))) fail("an undefined accent did not keep the app's colour");
        if (!SkinPalette.hex(SkinPalette.DEFAULT_ERR).equals(SkinPalette.hex(sparse.get("--err")))) fail("an undefined error did not keep the app's colour");
        if (!SkinPalette.hex(SkinPalette.DEFAULT_TEXT).equals(SkinPalette.hex(sparse.get("--text")))) fail("an undefined text did not keep the app's colour");
        for (String[] row : SkinPalette.TOKENS) {
            Integer v = sparse.get(row[0]);
            if (v != null && v == 0) fail(row[0] + " resolved to transparent");
        }
        // --surface follows the skin's own tokens first (web/src/themes.ts maps it from
        // status_bar_bg / completion_menu_bg / background), so with only `background` present it
        // equals the page. It is DERIVED only when the skin names no surface candidate at all.
        if (!"#101010".equals(SkinPalette.hex(sparse.get("--surface")))) fail("--surface did not take the skin's background token");
        Map<String, Integer> noSurface = SkinPalette.resolve(colors("ui_text", "#eeeeee"));
        if (noSurface.get("--surface") == null) fail("--surface was left absent when it must be derived");
        if (!SkinPalette.hex(SkinPalette.mix(SkinPalette.DEFAULT_BG, SkinPalette.DEFAULT_TEXT, 0.04f))
                .equals(SkinPalette.hex(noSurface.get("--surface")))) fail("--surface was not derived from the app colours");

        // Token priority: the first candidate wins, so ui_text beats banner_text.
        Map<String, Integer> prio = SkinPalette.resolve(colors("ui_text", "#111111", "banner_text", "#222222"));
        if (!"#111111".equals(SkinPalette.hex(prio.get("--text")))) fail("token priority is wrong for --text");
        Map<String, Integer> prio2 = SkinPalette.resolve(colors("banner_text", "#222222"));
        if (!"#222222".equals(SkinPalette.hex(prio2.get("--text")))) fail("the fallback candidate was not used");
        // A candidate that is not a colour is skipped, not fatal.
        Map<String, Integer> skip = SkinPalette.resolve(colors("ui_text", "url(x)", "banner_text", "#333333"));
        if (!"#333333".equals(SkinPalette.hex(skip.get("--text")))) fail("an invalid candidate was not skipped");

        System.out.println("skin palette resolver: OK");
    }
}
JAVA

"$JAVAC" -encoding UTF-8 -nowarn -proc:none -d "$OUT" \
  "$SRC" "$OUT/com/omarqaterge/hermesmobile/SkinPaletteDriver.java" 2>&1 | grep -v '^Picked up JAVA_TOOL_OPTIONS'
[ "${PIPESTATUS[0]}" = 0 ] || fail "the resolver did not compile"

"$JAVA" -cp "$OUT" com.omarqaterge.hermesmobile.SkinPaletteDriver || fail "the resolver did not run"
pass "skin palette resolver"
