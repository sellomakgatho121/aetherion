# Aetherion feature roadmap — 2026-12-18

Status: draft for the owner. This is a **capability** roadmap, separate from the ongoing native Liquid Glass port
(`docs/status/native-liquid-glass-redesign.md`). The rename and logo are already shipped; nothing below is built yet.

## Direction (the hill)

Aetherion is a private, on-device client for a self-hosted agent. The hill is **trustworthy agent control from your
phone**: the user can see what the agent is doing, stop it, grant narrowly, and get work done when the network, the
model or the agent is misbehaving. Beauty is the surface of that trust, not the goal. A feature that makes the glass
more beautiful but does not move this hill is out of scope for this plan.

## 1. Evidence base (all fetched 2026-12-18)

| Source | What it proves |
|---|---|
| [Open WebUI releases v0.13.1 → v0.14.2](https://github.com/open-webui/open-webui/releases) | Live tool activity with labels and success/failure; collapsible intermediate steps; background work/sub-agent status in chat; queued messages steer a running reply; tool loops stop after two identical failures; tool permissions with an `Auto` review mode; chat context breakdown; scheduled automations with next-run and expiry; project memories; per-model token usage; mobile inbox badge; PDF citation paragraphs; home widgets. |
| [OpenClaw docs](https://docs.openclaw.ai/) | Self-hosted gateway as the single source of truth for sessions/routing; mobile nodes pairing camera/screen/voice; skills loaded on demand; cron + webhooks; multi-agent routing with isolated sessions; ClawHub plugin marketplace; trusted gateway / untrusted execution split; browser control UI. |
| [Jan releases v0.8.0 → v0.8.8](https://github.com/janhq/jan/releases) | Shell tool switch in chat; built-in explore/research/review/debug sub-agents; **Stop ends the whole turn**; regenerate on failed message; pause/resume model downloads; health-check auto-restart for crashed models; sessions heal from poisoned tool-call history; tool-output caps; queued messages during streaming; trusted hosts for the local API; security hardening of paths and grants. |
| [Chatbox releases v1.23.x → v1.25.1](https://github.com/chatboxai/chatbox/releases) | Conversation-history search; token usage per model/provider; on-device voice input with transcript correction; swipe own message right to edit; message branching with delete-following option; recovery from a damaged local conversation DB; a cut-off reply says **why and how to continue**; confirmation before deleting older messages or resetting context; persistent memory; queued/immediate messages; MCP tools loaded on demand. |
| Owner's device report, 2026-12-18 | Repeated `Your request was not processed` turns; `Starting Hermux… 28s · taking long`; `local unverified … why=no_hello`; `rpc slow` 10–31 s; `api fail … status=0`; crashes in `Gateway$1` and `LiquidComponents$GlassPainter.draw`; `low_memory` exits; some sessions "This turn did not complete". |
| [Community demand sweep](https://github.com/openclaw/openclaw/issues/6615) (GitHub Issues API sorted by reactions, HN Algolia, PullPush Reddit archive; fetched 2026-12-18) | 22 ranked asks with URLs, dates and reaction/comment counts. Highest intensity: inline phone approvals with durable allow/deny policy (OpenClaw rebuilds approvals in ≥6 PRs, 2026-11→12); cron that actually fires with run history (6 high-reaction bug items, 2026-01→06); private cross-device sync/backup (Chatbox #1210 33★, #1563 26★); phone→own-server endpoint/QR pairing; session-aware notifications that dedupe; hands-free voice with barge-in; background survival; inspectable memory. Gaps: Reddit 2026 archive coverage sparse (directional only), Discord/Matrix unreachable, LibreChat mobile demand UNVERIFIED, no telemetry — all intensity calls are judgments on reaction/comment volume. |

The glass research from earlier this session (Apple WWDC25/HIG, Material 3 Expressive tokens, Kyant0/QWEA0 shader
source) is **design evidence**, not capability evidence; it is already applied in the native UI and is not scored here.

## 2. Candidate brainstorm (the full pool)

Tags: `[OW]` Open WebUI · `[OC]` OpenClaw · `[JA]` Jan · `[CB]` Chatbox · `[DV]` owner's device evidence · `[N]` new idea · `[CS]` community demand sweep.

### Trust and recovery
1. Hello handshake reliability: auto-retry and a one-tap "Check connection" with the actual failure reason `[DV]`
2. Start-up health check with staged status (agent → gateway → local auth → model) `[DV][JA]`
3. Failed turn as a real action card: retry, copy error, report, not a dead notice `[DV][JA]`
4. "This turn did not complete" recovery: resume from the last checkpoint instead of restarting `[DV][JA]`
5. Stop that ends the whole turn, including running tools `[JA]`
6. Tool-call audit log: what ran, with what arguments, result and duration `[OW][OC]`
7. Per-tool grants: once / session / always, with a visible revoke list `[OW][JA]`
8. Auto-approval review mode with a safe default and explicit opt-in `[OW]`
9. Health-check auto-restart for crashed local agents/models `[JA]`
10. Diagnostic report with redaction, preview and explicit consent `[DV]`
11. Poisoned tool-call history heals instead of failing every later turn `[JA]`
12. Approval deep-link: a notification opens the exact approval, not the app home `[OW][OC]`

### Agent visibility and conversation control
13. Live tool activity: labelled steps with success/failure as they run `[OW]`
14. Collapsible reasoning and tool steps in a finished answer `[OW][JA]`
15. Background work status: sub-agents/commands still running + next timer `[OW][JA]`
16. Context window meter with compact-now control `[OW][JA]`
17. Cut-off replies explain why and offer "continue" `[CB]`
18. Queue a message while a reply is streaming; it is answered at the next step `[OW][JA][CB]`
19. Edit and resend an earlier message with a branch, keeping both paths `[CB][JA]`
20. Regenerate on failed or interrupted replies `[JA][CB]`
21. Conversation search, including tool results `[CB][OW]`
22. Token and cost usage per model/provider, session and month `[CB][OW]`
23. Message timestamps and local timezone `[JA]`
24. Tool-output caps so one huge result cannot eat the context `[JA][OW]`
25. Conversation-history compaction with a custom prompt and visible trigger `[CB][OW]`

### Memory, skills and custom bots
26. Memory browser: view, edit, pin and delete what the agent remembers `[CB][OW]`
27. Project memories scoped to a folder/session, with "folder only" mode `[OW]`
28. Skills list with on/off, last used, and resource cost; no auto-run of untrusted code `[OC][OW]`
29. **Custom bots**: saved agent profiles — name, avatar, instructions, model, allowed tools, memory scope, starter prompts `[OC][N]`
30. Bot marketplace/import with signed manifests and a trust review `[OC]`
31. Built-in sub-agent roles (explore / research / review / debug) selectable per turn `[JA]`
32. Per-bot quick tile, home-screen shortcut and share target `[OC][N]`
33. Bot-to-bot delegation with a visible thread and global stop `[OW][OC]`

### Automation and proactive work
34. Cron/automation editor: next run, history, pause, expiry, timezone `[OW][OC]`
35. "Create an automation in chat" with a preview before saving `[OW]`
36. Proactive notification with inline actions (approve / snooze / dismiss) `[OW][OC]`
37. Automation runs visible in the chat timeline, not only in a settings list `[OW]`
38. Webhook/form triggers with a scoped secret and a run log `[OW][OC]`

### Voice and phone surface
39. Hands-free voice with a clear listening state, live transcript and a hard stop `[OC][CB]`
40. On-device transcription with optional correction, offline fallback `[CB]`
41. Read-aloud with playback controls that survive the screen closing `[DV]`
42. Swipe-to-edit on own messages; long-press batch actions `[CB]`
43. Share any text/file into a chosen bot from any app `[OC]`
44. Home-screen widgets: next automation, approvals waiting, last run `[OW]`
45. Quick Settings tile: agent status and Stop `[N]`

### Rich content and portability
46. Markdown/code/diff rendering with streaming syntax highlighting `[CB][OW]`
47. Clickable citations to the exact paragraph/page `[OW]`
48. Media attachments with size limits and progress `[CB][JA]`
49. Export/import a single conversation, with a reload-safe local store `[CB][JA]`
50. Full backup/restore with an explicit, testable round-trip `[CB]`
51. Model download manager with pause/resume and storage gauge `[JA][CB]`
52. Local model discovery (Ollama / LM Studio) on the same network `[CB][JA]`

### From the community demand sweep (added after the first ranking)
53. Durable allow/deny policy: "allow all except X", survives upgrades and restarts `[CS]`
54. Private cross-device sync of chats, settings and memory; explicit "in my own place" `[CS]`
55. Phone → own server: remote endpoint, QR pairing, remote model list `[CS]`
56. Session-aware notifications: finishes/approvals wake the phone, deduped across devices `[CS]`
57. Background survival: generation and jobs continue across app switches and screen-off `[CS]`
58. Voice with barge-in, per-agent voices, no cut-off first words, offline ASR `[CS]`
59. Attention routing: unrelated turns stay out of idle chats; provenance at the gate `[CS]`
60. Version/update safety: gateway/client protocol mismatch surfaces a prompt, not a silent wedge `[CS]`

## 3. Selection process (how the shortlist was chosen)

1. **Pool**: 60 candidates from six evidence sources above. Cosmetic work (glass, motion, icon) is excluded —
   it is already shipped and is not a capability improvement. The first 52 were ranked before the community sweep
   arrived; candidates 53–60 and the revised scores below are the second pass.
2. **Hard gates** (a candidate is dropped if any fails):
   - serves the private on-device ideal state (no cloud-only dependency, no sending chats off-device);
   - never executes untrusted custom CSS/plugins or auto-grants a dangerous tool;
   - has an existing seam in this repo (gateway RPC, `hm.*` prefs, native/WebView screen, Hermes plugin route) or a
     clearly bounded new one;
   - at least one shipped implementation or a device-log failure backs it.
3. **Scoring** (my judgment, 1–5 each; weights in parentheses):
   **pain** (0.30, device evidence weighted highest), **demand** (0.20, how many products ship it),
   **fit** (0.20, fit with a private agent client), **feasibility** (0.20, existing seams),
   **safety** (0.10, inverse risk). `score = .30·pain + .20·demand + .20·fit + .20·feasibility + .10·safety`.
4. **Rank** and take the top eight as P0/P1; park the rest with a reason. Conflicts are resolved in favour of
   reliability and explicit grants over automation reach.

## 4. Ranked shortlist (scored)

| # | Candidate | Pain | Demand | Fit | Feas. | Safety | Score | Tier |
|---|---|---|---|---|---|---|---|---|
| 1 | Hello handshake + one-tap connection check with real reason (1, 2, 9) | 5 | 4 | 5 | 5 | 5 | **4.8** | P0 |
| 2 | Failed-turn retry card + resume incomplete turn (3, 4, 20) | 5 | 5 | 5 | 4 | 5 | **4.8** | P0 |
| 3 | Stop ends the whole turn; queued messages steer it (5, 18) | 5 | 5 | 5 | 4 | 4 | **4.6** | P0 |
| 4 | Live tool activity + collapsible steps + audit log (6, 13, 14) | 4 | 5 | 5 | 4 | 4 | **4.4** | P1 |
| 5 | Start-up health check with staged status (2, 10) | 5 | 4 | 5 | 4 | 4 | **4.4** | P0 |
| 6 | Per-tool grants + visible revoke list (7, 8) | 4 | 5 | 5 | 3 | 5 | **4.4** | P1 |
| 7 | Custom bots: saved agent profiles with scoped tools/memory (29, 32) | 4 | 4 | 5 | 4 | 4 | **4.2** | P2 |
| 8 | Context meter + compact-now + tool output caps (16, 24, 25) | 4 | 5 | 5 | 3 | 4 | **4.2** | P1 |
| 9 | Automation editor with next run/history + inline actions (34–37) | 3 | 5 | 5 | 3 | 4 | **4.0** | P3 |
| 10 | Memory browser with edit/pin/delete (26, 27) | 3 | 5 | 5 | 3 | 4 | **4.0** | P2 |
| 11 | Cut-off replies explain why and offer continue (17) | 4 | 4 | 5 | 4 | 5 | **4.2** | P1 |
| 12 | Hands-free voice with listening state + hard stop (39, 40) | 3 | 5 | 4 | 3 | 4 | **3.8** | P4 |
| 13 | Conversation search + history export/import (21, 49) | 3 | 5 | 5 | 3 | 5 | **4.0** | P2 |
| 14 | Background work/sub-agent status with global stop (15, 33) | 3 | 5 | 5 | 3 | 4 | **4.0** | P2 |
| 15 | Token/cost usage per model and session (22) | 3 | 5 | 4 | 4 | 5 | **4.1** | P2 |
| 16 | Model download manager + local discovery (51, 52) | 2 | 5 | 4 | 3 | 5 | **3.7** | P4 |
| 17 | Bot marketplace with signed manifests (30) | 2 | 4 | 4 | 2 | 2 | **2.8** | parked |
| 18 | Webhook/form triggers (38) | 2 | 4 | 4 | 2 | 3 | **3.0** | parked |
| 19 | Home widgets + Quick Settings tile (44, 45) | 2 | 4 | 4 | 3 | 5 | **3.4** | P4 |
| 20 | Auto-approval review mode (8) | 2 | 4 | 3 | 2 | 2 | **2.6** | parked |

Parked candidates are kept in the pool above; they are not rejected on value, only on current evidence/feasibility.

**Revision after the community sweep.** The sweep added intensity evidence for five items that the shipped-product
pass had under-rated. Revised scores (same formula, my judgment on the demand column):

| Candidate | Was | Now | Change |
|---|---|---|---|
| Inline phone approvals + durable allow/deny policy (1, 7, 53) | 4.4 | **4.8** | P1 → **P0**: approvals are the gateway's scarcest resource; OpenClaw keeps rebuilding them |
| Cron that fires + visible run history (34) | 4.0 | **4.3** | P3, raised: six high-reaction failure items in one cluster; reliability gate in P3's exit |
| Private cross-device sync + export/backup (49, 50, 54) | 4.0 | **4.2** | stays P2, raised: top reaction counts in the whole sweep |
| Background survival across app switches (57) | not scored | **4.3** | **P0**: device log shows `low_memory` and dropped turns |
| Session-aware, deduped notifications (36, 56) | 4.0 | **4.2** | P3, raised; must be session-aware, not a global toggle |

**Conflicts and rulings.** More automation vs approval friction → grants, durable policy and a global Stop ship first.
Notifications are demanded both louder and quieter → session-aware delivery with dedupe, never a global on/off.
Voice convenience vs privacy → no always-listening path; a visible listening state and a hard stop are mandatory, and
offline ASR is preferred. Security vs usefulness (HN demands sandbox-by-default, users resist friction) → durable
denylists plus one-tap grants; never auto-approve a dangerous tool. Rich content vs legibility → glass stays in the
control layer; content surfaces stay readable (Apple HIG rule already in the native spec). "Custom bots" vs one
shared agent → **settled in §8 as saved profiles**. PWA vs native → we are already building the native companion;
the 53★ Open WebUI ask validates the direction, it does not change it.

## 5. The plan

Each phase ends with a device check on the Galaxy S25 FE plus the repo's own checks
(`tools/check.sh`, `tools/check_spec.py`, web e2e), and a `Verified:` commit line. No phase claims parity with the
WebView until its screens are individually verified.

### P0 — Reliability and trust (first; roughly days)
**Outcome:** the app never leaves a user staring at a dead turn or an unexplained "offline".
- Fix the hello/local-auth path: bounded retries, exact failure reason in the UI, one-tap re-handshake.
- Start-up staging: agent → gateway → local auth → model, each with a state and a retry action.
- Failed-turn card: `Retry`, `Copy error`, `Report a problem`; preserve the draft. Resume an incomplete turn from
  its last checkpoint instead of restarting.
- `Stop` that cancels the turn and any running tool; a message sent while streaming is queued and answered next.
- Inline approve/deny from the phone with allow-once / allow-always and a durable deny list; a grant survives restart,
  a revoked grant wins, and a gateway/client version mismatch produces a prompt instead of a silent wedge.
- Background survival: an in-flight reply survives an app switch or screen-off and resumes on return, with no
  double-send; unrelated turns stay out of idle chats.
- Wire the existing diagnostic log into a precise report with preview and redaction; fix the recurring
  `LiquidComponents$GlassPainter.draw` software-canvas crash from the device log (root cause first).
- **Exit:** 20 consecutive starts show no `why=no_hello`; a forced failed turn recovers in one tap; Stop ends a
  tool run within one second; a grant survives restart and a revoked grant is refused; an in-flight reply survives
  20 app switches; no new crash rows in the diagnostic log over a full day of normal use.

### P1 — Agent visibility and control (next; roughly weeks)
**Outcome:** the user can see, understand and bound everything the agent did.
- Live tool activity: labelled steps with success/failure, then collapsible into one row on completion.
- Background work status with sub-agent/command counts, next timer and a global stop.
- Context meter with compact-now; cap tool output; custom compaction prompt with a visible trigger.
- Per-tool grants (once/session/always), a revoke list, and approval notifications that open the exact request.
- Cut-off replies explain why and offer Continue.
- **Exit:** a 3-tool turn is fully reconstructable from the timeline; a revoked tool is refused on the next turn;
  an interrupted reply resumes without losing earlier messages.

### P2 — Custom bots, memory and sub-agents
**Outcome:** the user can shape *who* the agent is per job, not just what it says.
- Custom bot profiles (definition settled in §8): name, avatar, instructions, model, allowed tools, memory scope,
  starter prompts; saved in a typed store, switchable per chat, with a share target and app shortcut for one bot.
- Built-in roles (explore/research/review/debug) selectable for a turn; delegation appears as a linked thread with
  a global stop.
- Memory browser: view/edit/pin/delete; project-scoped memories with a "folder only" toggle.
- Conversation search plus single-thread export/import with a round-trip test; private cross-device sync of chats,
  settings and memory (opt-in, own endpoint) and a full backup/restore with a tested round-trip.
- Phone → own server: remote endpoint and QR pairing with a remote model list, so a client on the phone can talk to
  the user's own gateway without cloud relay.
- **Exit:** a bot created in the UI survives restart, cannot access a tool it was not granted, and its memory stays
  inside its scope; export→import reproduces the thread.

### P3 — Automation and proactive work
**Outcome:** scheduled work is visible, predictable and stoppable from the phone.
- Automation editor with next run, history, pause and expiry; create-in-chat with a preview before save. Automated
  jobs must actually fire: a missed run is a bug with a visible reason, not silence. Runs appear in the chat timeline.
- Proactive notifications carry Approve / Snooze / Dismiss actions, are deduped across devices, and are suppressed
  for sessions the user is already reading.
- **Exit:** a daily automation fires at the right local time across a DST change, a missed run is explainable, and
  its notification opens the run.

### P4 — Voice, phone surface and rich content
**Outcome:** hands-free and media work without breaking privacy or legibility.
- Voice: listening state, live transcript, hard stop and barge-in; on-device transcription with correction and
  offline fallback; no cut-off first words; per-agent voice is a bot field (§8), not a global setting.
- Swipe-to-edit, share-into-a-bot, Quick Settings status/Stop tile, home widgets for approvals/next run.
- Markdown/code/diff with streaming highlighting, paragraph citations, media with size limits and progress.
- Model download manager with pause/resume and a storage gauge; local model discovery.
- **Exit:** a voice turn works with the network off; a shared PDF arrives in the chosen bot; code stays readable at
  phone width under the glass bar.

### P5 — Native parity, then retire the WebView
Only after each screen passes its own criteria: drawer/sessions, all Settings pages, the rich surfaces, dialogs and
setup. Keep the React bundle as a frozen reference until then. This is the same gate as the existing native status doc.

## 6. Explicitly not building

- Glass in the content layer or glass on glass (Apple HIG); decorative controls that do not change a uniform.
- Always-on microphone, cloud-only features, auto-approved dangerous tools, untrusted custom CSS/plugins.
- A second ownership system for bots/skills/settings: each lands in the component that already owns that job.
- A "bot marketplace" before per-bot grants, scopes and a signed manifest format exist.
- More shaders while P0 reliability is open.

## 7. Metrics to watch

| Failure seen | Metric | First target |
|---|---|---|
| In-app approvals / durable grants | inline approvals / start | 100 % of tool asks resolved in-app; no grant lost on restart |
| Background survival | replies lost on app switch / `low_memory` | 0 lost in 20 app-switch tests |
| `why=no_hello`, `status=0` | successful local handshakes / starts | 100 % over 20 starts |
| `Your request was not processed` | failed turns / submitted turns | < 2 % in a day of normal use |
| "taking long", `rpc slow` 10–31 s | median time-to-first-token | under 5 s on the local gateway |
| "turn did not complete" | turns recoverable without retyping | 100 % |
| `GlassPainter.draw` crash | crash rows / day | 0 |
| Opaque agent steps | turns with a complete tool timeline | 100 % of tool-using turns |

## 8. Decision: what a "bot" is (owner delegated the choice, 2026-12-18)

A bot is a **saved agent profile**, not a separate agent instance or an external agent. It configures the agent we
already talk to through the gateway; it does not spawn a new runtime or grant itself powers.

- **Fields**: `id`, `name`, `avatar`, `instructions`, `model` preference, `allowedTools` (a narrowing of the global
  grants, never a widening), `memoryScope` (`shared` / `private` / `workspace`), `starterPrompts`, `createdAt`.
- **Storage**: a typed store keyed `hm.bots`, mirroring `hm.glass`; a built-in "Main profile" bot represents today's
  behaviour so existing chats need no migration. Web and native read the same shape from their own stores.
- **Behaviour**: switchable per chat; the active bot's instructions are applied to the session and its model
  preference is used when the gateway offers a choice; one bot can be promoted to a share target and app shortcut.
- **Safety**: a bot cannot grant itself tools; dangerous tools require a one-time confirmation even when the bot is
  active; a revoked global grant wins over a bot's allowlist. This is the same grant model as P1, not a second one.
- **Rationale**: it reuses the gateway, sessions and grant UI we already have (no new execution surface), matches
  OpenClaw's on-demand skills, Jan's role sub-agents and Chatbox's persistent Copilots, and delivers the owner's
  "few custom bots" with the smallest complete change. Marketplace/import stays parked until signed manifests exist.
