package com.omarqaterge.hermesmobile;

/** AGSL liquid glass v2: a rounded-rectangle lens with a real signed-distance field, inward rim refraction, normal-
 *  aligned RGB dispersion, linear-ish vibrancy and adaptive tint, plus directional two-lobe specular highlights,
 *  a hairline rim and a touch bulge. Text is composited AFTER the shader, so it stays sharp; the shader only bends
 *  the captured backdrop. `profile` scales the lens per component: bars 0.25, cards 0.45, tiles 0.55, keys 0.85. */
final class GlassShader {
    static final String AGSL =
        "uniform shader backdrop;\n" +
        "uniform float2 center;\n" +
        "uniform float2 size;\n" +
        "uniform float radius;\n" +
        "uniform float refraction;\n" +
        "uniform float reflection;\n" +
        "uniform float profile;\n" +
        "uniform float fill;\n" +
        "uniform float time;\n" +
        "uniform float2 touch;\n" +
        "uniform float press;\n" +
        "uniform float dispersion;\n" +
        "uniform float saturation;\n" +
        "uniform float brightness;\n" +
        "uniform float lightAngle;\n" +
        "half4 main(float2 p) {\n" +
        "  float2 c = p - center;\n" +
        "  float2 hs = max(size, float2(1.0, 1.0));\n" +
        "  float r = clamp(radius, 0.0, min(hs.x, hs.y));\n" +
        "  float2 q = abs(c) - (hs - float2(r, r));\n" +
        "  float sd = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
        "  float cov = clamp(0.5 - sd / 1.5, 0.0, 1.0);\n" +
        "  if (cov <= 0.0) return half4(0.0, 0.0, 0.0, 0.0);\n" +
        "  float band = clamp(profile * 120.0 * (0.55 + 0.45 * refraction), 14.0, min(hs.x, hs.y) * 0.92);\n" +
        "  float t = clamp(-sd / band, 0.0, 1.0);\n" +
        "  float x = 1.0 - t;\n" +
        "  float2 s = float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);\n" +
        "  float2 g;\n" +
        "  if (q.x > 0.0 && q.y > 0.0) g = normalize(q + float2(1e-5, 1e-5)) * s;\n" +
        "  else if (q.x > q.y) g = float2(s.x, 0.0);\n" +
        "  else g = float2(0.0, s.y);\n" +
        "  float2 dir = normalize(c + float2(1e-5, 1e-5));\n" +
        "  float la = lightAngle + sin(time * 0.42) * 0.09 * reflection;\n" +
        "  float3 L = normalize(float3(cos(la) * 0.78, sin(la) * 0.78, 0.62));\n" +
        "  float2 drift = -L.xy * (7.0 * profile * refraction);\n" +
        "  float2 base = p + drift;\n" +
        "  float2 tp = p - touch;\n" +
        "  float tr2 = dot(tp, tp);\n" +
        "  float sigma = 0.32 * min(hs.x, hs.y) + 24.0;\n" +
        "  float3 col = float3(0.0, 0.0, 0.0);\n" +
        "  if (t >= 1.0) {\n" +
        "    col = float3(backdrop.eval(base).rgb);\n" +
        "  } else {\n" +
        "    float lens = 1.0 - sqrt(max(0.0, 1.0 - x * x));\n" +
        "    float amp = profile * 96.0 * refraction * (1.0 + 0.55 * press);\n" +
        "    float2 gd = normalize(g + dir * 0.18 + float2(1e-5, 1e-5));\n" +
        "    float2 off = -gd * (lens * min(amp, min(hs.x, hs.y) * 0.5));\n" +
        "    float bump = exp(-tr2 / (2.0 * sigma * sigma)) * press;\n" +
        "    off += normalize(tp + float2(1e-4, 1e-4)) * (bump * 26.0 * refraction * (0.35 + profile));\n" +
        "    float dsp = dispersion * (0.4 + 0.6 * x);\n" +
        "    float3 cr = float3(backdrop.eval(base + off * (1.0 - dsp)).rgb);\n" +
        "    float3 cg = float3(backdrop.eval(base + off).rgb);\n" +
        "    float3 cb = float3(backdrop.eval(base + off * (1.0 + dsp)).rgb);\n" +
        "    col = float3(cr.r, cg.g, cb.b);\n" +
        "    float2 nxy = gd * (x * x * 0.95 + 0.08);\n" +
        "    float3 n = normalize(float3(nxy, 1.0));\n" +
        "    float ca = cos(0.06);\n" +
        "    float sa = sin(0.06);\n" +
        "    float3 Lr = normalize(float3(L.x * ca - L.y * sa, L.x * sa + L.y * ca, L.z));\n" +
        "    float3 Lb = normalize(float3(L.x * ca + L.y * sa, -L.x * sa + L.y * ca, L.z));\n" +
        "    float fr = pow(max(dot(n, Lr), 0.0), 4.5);\n" +
        "    float fg = pow(max(dot(n, L), 0.0), 4.5);\n" +
        "    float fb = pow(max(dot(n, Lb), 0.0), 4.5);\n" +
        "    float back = pow(max(-dot(n, L), 0.0), 4.5);\n" +
        "    float edgePx = -sd;\n" +
        "    float hair = clamp(1.0 - abs(edgePx - 1.8) / 1.8, 0.0, 1.0);\n" +
        "    float glowW = clamp(band * 0.24, 4.0, 14.0);\n" +
        "    float glow = clamp(1.0 - edgePx / glowW, 0.0, 1.0);\n" +
        "    glow = glow * glow;\n" +
        "    float specK = reflection * (1.0 - 0.30 * press);\n" +
        "    float3 specCol = float3(0.92 + 0.30 * (fr - fg), 0.94, 0.95 + 0.34 * (fb - fg));\n" +
        "    col += specCol * specK * (hair * 0.78 + glow * 0.50) * (fg + 0.30 * back + 0.05);\n" +
        "    float2 ld2 = normalize(L.xy + float2(1e-4, 1e-4));\n" +
        "    float shade = smoothstep(0.55, 1.0, dot(dir, -ld2));\n" +
        "    col *= 1.0 - 0.22 * shade * x * x;\n" +
        "  }\n" +
        "  col = mix(col, float3(0.075, 0.082, 0.105), fill * 0.60);\n" +
        "  float lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n" +
        "  float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));\n" +
        "  float room = 1.0 - smoothstep(0.20, 0.85, satNow);\n" +
        "  float hl = 1.0 - smoothstep(0.72, 0.98, lum);\n" +
        "  float amt = 1.0 + (saturation - 1.0) * mix(0.22, 1.0, room * hl);\n" +
        "  col = mix(float3(lum, lum, lum), col, amt);\n" +
        "  float e = smoothstep(0.35, 0.75, lum);\n" +
        "  col = mix(col, float3(1.0 - e, 1.0 - e, 1.0 - e), 0.08 + 0.12 * e * reflection);\n" +
        "  col = col * brightness;\n" +
        "  float tg = exp(-tr2 / (2.0 * (sigma * 1.6) * (sigma * 1.6))) * press;\n" +
        "  col += tg * 0.14 * reflection * float3(1.0, 0.95, 0.88);\n" +
        "  col = clamp(col, 0.0, 1.0);\n" +
        "  return half4(half3(col * cov), half(cov));\n" +
        "}\n";
    private GlassShader() { }
}
