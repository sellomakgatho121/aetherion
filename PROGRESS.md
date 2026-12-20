# Aetherion progress

Living status board for the Aetherion project, updated when a workstream moves. GitHub milestones and issues track the
work items; this file is the human-readable snapshot.

- **Native Liquid Glass port:** [docs/status/native-liquid-glass-redesign.md](docs/status/native-liquid-glass-redesign.md)
- **Capability roadmap (draft, not started):** [docs/plans/aetherion-roadmap.md](docs/plans/aetherion-roadmap.md)
- **Issues and milestones:** <https://github.com/sellomakgatho121/aetherion/issues> — milestones P0 (Native chat), P1 (Native pages and Settings), P2 (Native rich content), P3 (Native edges), Release and update pipeline, Retire WebView; 10 tracked issues.

## Now — 2026-12-20

### Native Liquid Glass port

| Phase | State | Notes |
|---|---|---|
| Design system (first pass) | Done | `GlassShader` v3 AGSL lens (Snell bevel, measured 0.03 dispersion, press lift + touch magnifier) + `LiquidComponents`: surface, button, card, bar, segmented, slider, sheet; 44dp targets, reduced-motion guard. |
| P0 — Native chat | In verification | Chat header, bubbles, composer/Send, failed-turn cards, tool rows, streaming events, skin accent and the Glass & motion sheet built and captured on the test phone. Drawer, session search/list and session actions built; drawer opened on device 2026-12-20. Remaining: verify session actions and back/scrim closing, device-check the approval sheet, port the clarify / masked secret / sudo / OTP sheets, mic key, and a live streamed turn. |
| P1 — Native pages and Settings | Not started | Hub, Skills, Memory, Cron, Files, Projects, Marketplace, Gallery, Bots; Settings hub and 10 sub-pages including a native Appearance page with Glass & motion controls. |
| P2 — Native rich content | Not started | Markdown, code, diff, media, OpenUI with legibility-first glass. |
| P3 — Native edges | Not started | AnswerBox, MainActivity dialogs, approval lock, notifications, setup/uninstall. |
| Retire WebView | Blocked on P1–P3 | WebView still ships; the React bundle stays as the frozen reference until every screen passes parity. |

### Capability roadmap

Research and scoring are done (2026-12-18); the roadmap is a draft for the owner and nothing in it is built yet. It
starts with reliability and trust (hello/local-auth handshake, failed-turn recovery, stop that ends the turn, inline
approvals, background survival).

## Shipped so far

- **Aetherion identity:** renamed from Hermes Mobile, full-bleed adaptive icon, internal names and dual-named wire
  protocol (`/aetherion/*` and `/hermux/*`, `X-Aetherion-*` and `X-Hermux-*` both accepted).
- **Native glass:** `GlassShader.java` (v3), `LiquidComponents.java`, `NativeChat.java` (P0), `NativeApi.java`,
  `Gateway.java`, `HermesSkin.java`, `SkinPalette.java`, `GlassLab.java`, `LiquidDemo.java`.
- **This repository:** standalone history started 2026-12-20.

## Next actions

1. Finish and record P0 device verification (drawer actions, approval sheet, back/scrim close).
2. Port the remaining chat request sheets (clarify, masked/secret, sudo, OTP) and the mic key.
3. Build `NativePages`: app pages, Settings hub and sub-pages, native Appearance.
4. Move the release pipeline to this repository (signing secrets + update URL decision) so downloads and in-app updates
   no longer depend on the legacy `omarqaterge/hermes-mobile-app` repo.

## Blocked / open

- **Live model streaming:** a free model turn answered HTTP 429, so a successful end-to-end streamed turn on the test
  phone is still unverified (the failed-turn card showing that error is verified).
- **Release/update channel:** the new repo has no release signing secrets yet; the installed app still checks the legacy
  repository for updates.
