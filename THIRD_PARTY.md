# Third-party code

- `web/vendor/hermes-shared/`: client code copied from NousResearch/hermes-agent (`apps/shared`), pinned in `.hermes-commit`.
  Licensed MIT, Copyright (c) Nous Research. Source: https://github.com/NousResearch/hermes-agent
- `web/vendor/desktop-slash-registry.json`: derived from Hermes Desktop's slash command registry (same project, MIT).
- OpenUI (`@openuidev/react-lang`, `@openuidev/lang-core`, `@openuidev/react-ui`, `@openuidev/react-headless`), which draws the
  cards in replies: MIT, Copyright (c) Thesys Inc. Source: https://github.com/thesysdev/openui. It and the parts it uses of
  these libraries are built into the app's lazy OpenUI bundle: Radix UI primitives, Floating UI, TanStack Table, react-day-picker,
  date-fns, d3 (scale, selection, shape), lodash-es, react-markdown with remark/rehype plugins and KaTeX,
  react-syntax-highlighter with refractor/Prism and lowlight, zod, zustand, its own copy of React and `@ag-ui/core` (all
  MIT), lucide-react icons (ISC), highlight.js (BSD-3-Clause), tslib (0BSD) and highlightjs-vue (CC0-1.0).
- npm dependencies (React, KaTeX, Mermaid, highlight.js, rehype/remark plugins, Vite, vitest) keep their own licenses, see `web/package.json` and `web/package-lock.json`.
- sherpa-onnx (`tools/sherpa-onnx.sh` fetches the pinned release; its Java API is compiled into the APK and its native
  library `libsherpa-onnx-jni.so`, with ONNX Runtime linked in, ships in it), the on-device speech-to-text engine:
  Apache-2.0, Copyright (c) Xiaomi Corporation and the k2-fsa authors. Source: https://github.com/k2-fsa/sherpa-onnx.
  ONNX Runtime: MIT, Copyright (c) Microsoft Corporation. Source: https://github.com/microsoft/onnxruntime
- `android/stt/sample.wav` (the recording on-device speech models are checked with): an utterance of LibriSpeech
  test-clean (as in sherpa-onnx's model test files), CC BY 4.0, by Vassil Panayotov, Guoguo Chen, Daniel Povey and Sanjeev Khudanpur, from
  LibriVox public-domain audiobooks. Source: https://www.openslr.org/12
- Speech models the app downloads when you ask (not in the APK), each under its own licence, shown on its card:
  Moonshine Base and Tiny (English): MIT, Copyright (c) Useful Sensors, Inc. (Moonshine AI); NeMo FastConformer
  streaming (English): CC BY 4.0, NVIDIA; Zipformer streaming (English): Apache-2.0, k2-fsa; Silero VAD: MIT, Silero Team.
- Liquid-glass optic recipes in `android/src/com/omarqaterge/hermesmobile/GlassShader.java` (superellipse bevel with
  Snell refraction, measured dispersion strength, press luminance lift and touch magnifier) adapted from
  shayann07/liquidglass: Apache-2.0. Source: https://github.com/shayann07/liquidglass
- The shader's two-lobe specular, rim glint and dispersion layout reference skydoves/Cloudy: Apache-2.0.
  Source: https://github.com/skydoves/Cloudy

- The rebuilt AGSL liquid-glass lens in `android/src/com/omarqaterge/hermesmobile/GlassShader.java` (inverse-power bevel
  refraction, 3-channel dispersion, adaptive tint, two-lobe specular/rim, touch bump and two-shape `sminPoly` merge) is
  ported from QWEA0/Liquid-Glass-Android (`LENS_AGSL`, LiquidGlassV2): MIT, Copyright (c) Kyant0. Source:
  https://github.com/QWEA0/Liquid-Glass-Android
- Liquid-glass component/slider/segmented recipes in `android/src/com/omarqaterge/hermesmobile/LiquidComponents.java`
  reference PrismalAGSL (slider/segmented look) and Cloudy glass recipes: PrismalAGSL MIT, Copyright (c) Kyant0
  (https://github.com/Kyant0/PrismalAGSL); Cloudy Apache-2.0 (https://github.com/skydoves/Cloudy).
- Droplet separation / water-neck merge (`sminPoly`, `DropletBar`) was informed by glisse (MIT, Copyright (c) 2026
  Nekogel, https://github.com/creativoma/glisse) and the liquid-glass-react merge concept (MIT, rdev,
  https://github.com/rdev/liquid-glass-react).
- Bundled wallpaper references in `android/assets/wallpapers/` are used as visual backdrops recoloured at runtime by the
  app palette (not redistributed as standalone wallpaper products): iOS 26 / iOS 27 / macOS Sonoma / macOS Ventura /
  Apple Park / architecture / pond / rainbow / Clarus stills are Apple reference imagery; `kyant.webp` is from
  Kyant0/AndroidLiquidGlass wallpaper assets (Apache-2.0, https://github.com/Kyant0/AndroidLiquidGlass);
  `prismal*.jpg` reference Prismal (MIT, https://github.com/Kyant0/Prismal). Remove/replace any asset if its licence
  requires it for your distribution.
- Hermux skin/theme catalogue bundled as `android/assets/hermes-skins-catalog.json` is derived from
  bchop-studio/hermes-skins-pack (`themes.json`): MIT, Copyright (c) 2026 bchop-studio. Source:
  https://github.com/bchop-studio/hermes-skins-pack
