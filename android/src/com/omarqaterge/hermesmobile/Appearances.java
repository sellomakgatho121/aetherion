package com.omarqaterge.hermesmobile;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** The bundled Hermux skin catalogue (web/src/hermes-skins-catalog.json) resolved into native palettes for the
 *  Appearances section. Every theme's colours go through the same {@link HermesSkin} / {@link SkinPalette} path as a
 *  skin pushed by Hermes, so themes, skins, wallpapers and dark/light mode all apply through one pipeline. */
final class Appearances {
    static final class Theme {
        final String id;
        final String name;
        final String description;
        final HermesSkin skin;

        Theme(String id, String name, String description, HermesSkin skin) {
            this.id = id;
            this.name = name;
            this.description = description == null ? "" : description;
            this.skin = skin;
        }
    }

    private static ArrayList<Theme> cache;

    private Appearances() { }

    static synchronized ArrayList<Theme> catalog(Context c) {
        if (cache != null) return cache;
        ArrayList<Theme> out = new ArrayList<>();
        try (InputStream in = c.getApplicationContext().getAssets().open("hermes-skins-catalog.json")) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            JSONObject root = new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8));
            JSONArray themes = root.optJSONArray("themes");
            if (themes != null) {
                for (int i = 0; i < themes.length(); i++) {
                    JSONObject t = themes.optJSONObject(i);
                    if (t == null) continue;
                    String id = t.optString("id", "");
                    if (id.isEmpty()) continue;
                    Map<String, String> colors = new HashMap<>();
                    JSONObject cj = t.optJSONObject("colors");
                    if (cj != null) {
                        java.util.Iterator<String> keys = cj.keys();
                        while (keys.hasNext()) {
                            String k = keys.next();
                            String v = cj.optString(k, "");
                            if (!v.isEmpty()) colors.put(k, v);
                        }
                    }
                    HermesSkin skin = HermesSkin.fromTokens(t.optString("name", id), colors);
                    out.add(new Theme(id, t.optString("name", id), t.optString("description", ""), skin));
                }
            }
        } catch (Exception ignored) {
        }
        cache = out;
        return out;
    }

    static Theme find(Context c, String id) {
        if (id == null || id.isEmpty()) return null;
        for (Theme t : catalog(c)) if (id.equals(t.id)) return t;
        return null;
    }
}
