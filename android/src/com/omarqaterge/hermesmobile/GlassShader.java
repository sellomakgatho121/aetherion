package com.omarqaterge.hermesmobile;

/** AGSL liquid-glass lens, ported from QWEA0/Liquid-Glass-Android (MIT) LENS_AGSL with its measured iOS 26 defaults:
 *  rounded-rect SDF, inverse-power bevel profile (falloff 2), inward refraction (compressed mirror at the rim),
 *  three-channel dispersion along the normal, vibrancy curve, per-pixel adaptive tint, two symmetric specular lobes
 *  (30° / 210°, pow 4.5), lit-side glow, 1px hairline and a touch bump. A second rounded shape can merge through a
 *  smin neck (blendK) for the droplet separation. Text is always composited AFTER the shader. */
final class GlassShader {
    static final String AGSL =
        "uniform shader backdrop;\n" +
        "uniform float2 center;\n" +
        "uniform float2 size;\n" +
        "uniform float radius;\n" +
        "uniform float4 shape2;\n" +
        "uniform float radius2;\n" +
        "uniform float blendK;\n" +
        "uniform float bevel;\n" +
        "uniform float refractAmt;\n" +
        "uniform float falloff;\n" +
        "uniform float dispersion;\n" +
        "uniform float rimBandMax;\n" +
        "uniform float spec;\n" +
        "uniform float2 lightDir;\n" +
        "uniform float saturation;\n" +
        "uniform float press;\n" +
        "uniform float2 touch;\n" +
        "uniform float touchAmp;\n" +
        "uniform float adaptiveTint;\n" +
        "uniform float4 tint;\n" +
        "uniform float dim;\n" +
        "uniform float opaque;\n" +
        "uniform float contrast;\n" +
        "float sdRound(float2 v, float2 hs, float r) {\n" +
        "  float2 q = abs(v) - hs + float2(r, r);\n" +
        "  return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
        "}\n" +
        "float sminPoly(float a, float b, float k) {\n" +
        "  float h = clamp(0.5 + 0.5 * (b - a) / max(k, 1e-4), 0.0, 1.0);\n" +
        "  return mix(b, a, h) - k * h * (1.0 - h);\n" +
        "}\n" +
        "float lensSd(float2 p) {\n" +
        "  float2 hs1 = max(size, float2(1.0, 1.0));\n" +
        "  float r1 = clamp(radius, 0.0, min(hs1.x, hs1.y));\n" +
        "  float d = sdRound(p - center, hs1, r1);\n" +
        "  if (shape2.z > 0.0) {\n" +
        "    float2 hs2 = max(shape2.zw, float2(1.0, 1.0));\n" +
        "    float r2 = clamp(radius2, 0.0, min(hs2.x, hs2.y));\n" +
        "    float d2 = sdRound(p - shape2.xy, hs2, r2);\n" +
        "    d = blendK > 0.0 ? sminPoly(d, d2, blendK) : min(d, d2);\n" +
        "  }\n" +
        "  return d;\n" +
        "}\n" +
        "half4 main(float2 p) {\n" +
        "  float d = lensSd(p);\n" +
        "  float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);\n" +
        "  if (cov <= 0.004) return half4(0.0);\n" +
        "  float2 n = float2(\n" +
        "    lensSd(p + float2(1.0, 0.0)) - lensSd(p - float2(1.0, 0.0)),\n" +
        "    lensSd(p + float2(0.0, 1.0)) - lensSd(p - float2(0.0, 1.0)));\n" +
        "  float nLen = length(n);\n" +
        "  n = nLen > 0.0001 ? n / nLen : float2(0.0, -1.0);\n" +
        "  float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);\n" +
        "  float slope;\n" +
        "  if (falloff > 0.001) {\n" +
        "    float gB = pow(5.0, -falloff);\n" +
        "    slope = (pow(1.0 + 4.0 * t, -falloff) - gB) / max(1.0 - gB, 1e-4);\n" +
        "  } else {\n" +
        "    float e = 1.0 - t;\n" +
        "    slope = e * e;\n" +
        "  }\n" +
        "  float opq = step(0.5, opaque);\n" +
        "  float refr = refractAmt * (1.0 + 0.6 * press) * (1.0 - opq);\n" +
        "  float2 offset = -n * (slope * refr);\n" +
        "  if (touchAmp > 0.001 && opq < 0.5) {\n" +
        "    float2 tp = p - touch;\n" +
        "    float tr = length(tp);\n" +
        "    float sigma = max(max(size.x, size.y), 1.0);\n" +
        "    float bump = touchAmp * exp(-(tr * tr) / (sigma * sigma * 0.30));\n" +
        "    if (tr > 1.0) offset -= (tp / tr) * (bump * refr * 0.5);\n" +
        "  }\n" +
        "  float disp = dispersion * (1.0 - opq);\n" +
        "  float2 cR = p + offset * (1.0 - disp * slope);\n" +
        "  float2 cG = p + offset;\n" +
        "  float2 cB = p + offset * (1.0 + disp * slope);\n" +
        "  float3 col = float3(backdrop.eval(cR).r, backdrop.eval(cG).g, backdrop.eval(cB).b);\n" +
        "  float lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n" +
        "  if (saturation <= 1.0) {\n" +
        "    col = mix(float3(lum), col, saturation);\n" +
        "  } else {\n" +
        "    float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));\n" +
        "    float room = 1.0 - smoothstep(0.2, 0.85, satNow);\n" +
        "    float hl = 1.0 - smoothstep(0.75, 0.98, lum);\n" +
        "    float amount = 1.0 + (saturation - 1.0) * mix(0.3, 1.0, room * hl);\n" +
        "    col = clamp(mix(float3(lum), col, amount), float3(0.0), float3(1.0));\n" +
        "  }\n" +
        "  if (adaptiveTint > 0.5) {\n" +
        "    float lumT = dot(col, float3(0.2126, 0.7152, 0.0722));\n" +
        "    float e = smoothstep(0.35, 0.75, lumT);\n" +
        "    col = mix(col, float3(1.0 - e), 0.14 + 0.08 * e + 0.18 * opq);\n" +
        "  } else {\n" +
        "    col = mix(col, tint.rgb, tint.a);\n" +
        "  }\n" +
        "  col = col * (1.0 - dim);\n" +
        "  col = (col - 0.5) * contrast + 0.5;\n" +
        "  float facing = dot(n, -lightDir);\n" +
        "  float lobeF = pow(max(facing, 0.0), 4.5);\n" +
        "  float lobeB = pow(max(-facing, 0.0), 4.5);\n" +
        "  float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);\n" +
        "  float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);\n" +
        "  float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;\n" +
        "  float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;\n" +
        "  float sp = (hair * 0.70 * (lobeF + lobeB) + glow * 0.10 * lobeF) * spec * (1.0 - 0.35 * press);\n" +
        "  col += float3(sp);\n" +
        "  col = clamp(col, float3(0.0), float3(1.0));\n" +
        "  return half4(half3(col * cov), half(cov));\n" +
        "}\n";
    private GlassShader() { }
}
