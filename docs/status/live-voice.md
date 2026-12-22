# Live voice: natural, low-latency Live mode

**State** (2026-12-22): Phase 1 slice built: Live mode now speaks each reply clause as
it streams in, says a 450 ms filler while Hermes works, and `Voice.java` supports the stream/append/end speech mode.
Still to do in Phase 1: neural voice engine, pre-rendered phrase bank, voice-mode prompt section, latency marks/HUD.
Next after that is Phase 2 (semantic endpointing, backchannels, interruption classification, microphone open while
Hermes works), then Phase 3 (a GPU relay or a native full-duplex model), which waits for an owner decision. Details
under [Plan](#plan).

**Built in this slice (2026-12-22):** `web/src/livespeech.ts` (`createClauseStream`, `FILLER_DELAY_MS`,
`fillerForTool`, `toolForFiller`); `gateway.ts` hooks `liveBridge.onDelta` and `liveBridge.onTool`; `voice.ts`
`startStreamSpeech` / `appendStreamSpeech` / `endStreamSpeech` with `stream` / `append` / `end` flags on the existing
`speak` bridge call and a browser `speechSynthesis` stream fallback; `live.ts` streaming reply turn, filler timer and
cancellation; `Voice.java` append mode (`streamOpen`, `lastDone`, `appendText`, `closeStream`); unit tests,
`tools/web-e2e/checks/13-player-and-voice.cjs` checks against a `live stream` mock scenario, and spec 3.11 / 4.6 /
2.6. **Verified:** web typecheck, unit tests, browser checks 13 and 12; `Voice.java` compiled with `javac` against
cached jars only, not run on a phone (no phone available; local Android lint SDK and plugin Python deps are missing).

**Needs a real phone:** every latency number here is a target or comes from someone else's benchmark. Measure
first-audio, endpointing and the Piper / Kokoro real-time factor on a phone (Phase 1 latency marks) before choosing
the default voice.

**Links:** spec [3.11 Read-aloud player (and the web side of voice input and Live mode)](../spec/03-11-read-aloud-player.md)
and [4.6 Voice, read-aloud, Live mode, phone assistant](../spec/04-06-voice-read-aloud-live-mode.md); roadmap
[16 Sources under web answers; real-time voice](../roadmap/16-sources-and-voice.md); [on-device speech-to-text](on-device-stt.md);
[improvements: on-device speech-to-text](../improvements.md#on-device-speech-to-text-which-model-2026-11-01).

## Why Live mode feels half-duplex today

From the code, not guesswork:

1. **It speaks only after the turn ends.** `liveBridge.onReply` is called from `gateway.ts` on `message.complete`. A
   turn that uses tools is seconds of silence, then a wall of speech.
2. **A fixed pause before sending.** The send countdown is `hm.live.pause` (2 s by default) plus up to 1.5 s
   `FINAL_WAIT_MS` while a preview settles (`live.ts`). Whether you finished a question or trailed off with "and…"
   makes no difference.
3. **The microphone is closed while Hermes thinks.** `fire()` calls `stopListening()`, and `livestate.ts` has
   `thinking` with the microphone closed. You cannot correct yourself, say "never mind", or answer a follow-up
   while it works.
4. **Any two new words count as an interruption.** `isUserSpeech` in `live.ts` treats two or more words, more than
   half of them not in the reply being read, as you. "Yeah, okay" cuts Aetherion off; there are no backchannels and
   no resuming the sentence.
5. **The voice is the phone's TTS engine.** `Voice.java` speaks through Android `TextToSpeech` in chunks of up to
   250 characters. On phones without a good engine that is a formant voice — the "espeak" sound.

None of the five is a model problem. All five are in the app.

## What Gemini Live does, and the open-source piece for each

| Dimension | What it feels like | How the open-source state of the art does it | Piece for Aetherion |
|---|---|---|---|
| First word | instant | text-streaming TTS and a short first clause | Piper (fast) or Kokoro (natural) through sherpa-onnx `OfflineTts`, whose Java API is already in the pinned jar |
| Endpointing | it knows when you are done | a semantic end-of-turn model; even the best products wait about 1 s at a 5–10 % false-cutoff budget (LiveKit's eot-bench) | SmartTurn v3.2 or ISSEN-EOT (ONNX, runs on a CPU) plus a transcript-completeness check |
| Duplex | listens while talking, says "mm-hm", stops when cut in | audio-to-audio models (Moshi, MiniCPM-o, Haru); research cascades reach much of it with control tokens (DuplexCascade) | AEC and the own-voice filter that already exist, plus a backchannel and interruption policy |
| Voice | 24 kHz neural, with prosody | neural TTS | Piper or Kokoro on the phone; Kyutai TTS 1.6B on a server |
| Brain | knows things, uses tools — and is weak at agentic work | realtime models are poor agents | Hermes: the advantage, not the gap |

So the goal is not a 7B audio model on a phone. It is **sub-second first word, semantic endpointing,
backchannel-aware duplex and a neural voice**, in a cascade that keeps Hermes's tools and memory. On a phone that
gets the feel to most of the way; the last part (true audio-to-audio, emotion, overlapping speech) needs a GPU.

## Three tiers

| Tier | Stack | Voice-to-voice | Voice quality | Privacy | Effort |
|---|---|---|---|---|---|
| **A. On-device cascade** (recommended: build this) | Piper / Kokoro via sherpa-onnx (the engine is already bundled) + Moonshine (the current default; a true streaming model such as Nemotron 560 ms if one is added) + Hermes | ~0.7–1.3 s perceived, with fillers (target) | good (Piper) to very good (Kokoro on fast phones) | nothing leaves the phone | weeks |
| **B. GPU relay cascade** (optional "best voice") | Kyutai STT 1B (semantic VAD, 500 ms delay, "flush trick" to ~125 ms) + Kyutai TTS 1.6B (text-streaming, ~220 ms to first audio) + Hermes — essentially [Unmute](https://github.com/kyutai-labs/unmute) with Hermes as the brain | ~0.8–1.3 s; Hermes's time to first token is the floor | near-Gemini | raw audio leaves the phone → owner decision | 1–2 weeks + a GPU (~8 GB VRAM for the speech models) |
| **C. Native full-duplex** (watch) | Moshi 7B (CC-BY-4.0 weights), PersonaPlex 7B, MiniCPM-o 4.5 (Apache-2.0, about 11 GB at int4), Haru-4B (Apache-2.0) | 200–600 ms, true duplex | best | audio and a second brain leave the phone | research |

The interesting long-term shape is **C as a social layer, Hermes as the tool brain** — a receptionist and a
specialist. Do not start there.

## Design of tier A

```
mic ──AEC / VAD──▶ on-device STT (Moonshine Base, previews while you speak)
                     │ partials, finals
                     ├─▶ end-of-turn model (SmartTurn / ISSEN) ──▶ send / wait / steer
                     └─▶ backchannel policy ──▶ phrase bank (cached PCM)

Hermes (tools, memory) ──message.delta (batched 60 ms)──▶ clause splitter ──▶ TTS queue
                                                                              │  Piper (live) / Kokoro (quality)
speaker ◀── low-latency AudioTrack ◀── PCM chunks ◀───────────────────────────┘
   ▲
   └─ barge-in: own-voice filter ──▶ acknowledgement (duck) or interruption (stop, answer, resume)
```

### A. Speak sooner (Phase 1)

1. **Speak the stream, not the turn.** `gateway.ts` already batches `message.delta` into `flushDeltas` every 60 ms
   (150 ms once a reply is long). Split the speakable text into clauses and send each clause to the voice as soon as
   it is complete. `Voice.java` learns an **append mode**: a Live speech is opened once and later `speak` calls with
   `append: true` add to it (same run id, continuing offsets, `QUEUE_ADD` on the system engine) instead of replacing
   it; pause, seek, speed and `tts-seg` keep working because every chunk still knows where it sits in the reply.
   First audio becomes "time to first token + first clause" instead of "length of the whole turn" — 5–15 s earlier on
   a tool-using turn. Two edges: `message.complete` can replace the streamed text (`fullReply` in `gateway.ts`), so
   the splitter compares what was already spoken with the final text and speaks only the tail; and only committed
   clauses are sent, so a half-streamed sentence is never guessed at.
2. **Fill the gap with a human noise.** Start a 450 ms timer when the prompt is sent. If no clause has been spoken
   when it fires, play one cached filler — "One moment." / "Let me look that up." / "Checking your calendar." — picked
   from the tool Hermes reports (`tool.generating`, `tool.start`). One per turn, rotated, and never claiming an action
   that is not happening. Perceived wait drops to almost nothing, and it is honest.
3. **Pre-render the fixed phrases.** The approval question, "Sorry. Say allow, or deny.", the error lines, "Live mode
   ended: no speech for 5 minutes", stop acknowledgements, backchannels and fillers are already fixed strings in
   `live.ts`. Synthesize each once per engine, voice and rate into the app cache, and warm the bank when Live starts
   (the CPU is idle while listening), so the phrases that must be instant are instant.
4. **A voice-mode prompt for Hermes.** Register a system prompt section in the plugin while Live is on — the way
   `hermes-mobile.canvas` and `hermes-mobile.phone` are registered: answer first; one to three short sentences; no
   lists, markdown, code or URLs; before a slow tool, say one short sentence. Speech-shaped replies arrive sooner and
   sound better. Prompt sections receive `info`, and the page already talks to the plugin over
   `/api/plugins/hermes-mobile/...` (as it does for `prefs`), so a per-chat live flag is a small route; an always-on
   hint for app chats is the fallback if a route is unwanted.

### B. Turn-taking (Phase 2)

5. **Semantic endpointing.** Replace the fixed countdown with: VAD silence of about 250 ms → an end-of-turn model on
   the last ~8 s of audio plus a text-completeness check on the partial (Moonshine punctuates) → a finished question
   is sent after ~150 ms; an unfinished one keeps listening up to a 2.5 s cap, reset by speech. Budget 50–150 ms of
   compute on a phone. The gain is 1–1.5 s per turn and fewer accidental sends. Keep "Pause before sending" as the
   manual control and the fallback when no model is downloaded.
6. **Speculative send.** At a high-confidence end of turn (probability above ~0.85, transcript stable for 250 ms),
   send the partial at once; if the user carries on, steer with the continuation — `sendPrompt` already steers a
   running turn through `session.steer` when the chat is running. That hides the pause behind the model's first
   token. Guard it: never for approval answers, and only when the partial ends in a complete clause.
7. **Backchannels while you talk.** When the user has spoken for more than ~3 s and the end-of-turn probability is
   low, play a quiet "mm-hm" or "right" every 6–8 s, never within 1 s of their last word. DuplexCascade is the
   research proof that this small behaviour carries a lot of the "it is listening" feeling; here it is a timer and a
   cached phrase.
8. **Barge-in that tells an interruption from an acknowledgement.** Keep the AEC path (`VOICE_COMMUNICATION` +
   `AcousticEchoCanceler` + `isUserSpeech`), but classify what came in: a short acknowledgement ("yeah", "okay",
   "mm-hm") does not stop the reading (at most duck a couple of dB); a stop word or new content fades out over
   ~100 ms, stops, and listens. Then **resume**: remember the clause where the reading stopped and offer to carry on
   ("anyway, as I was saying…") after answering the interjection.
9. **Keep the microphone open while Hermes works.** With AEC and the own-voice filter, listen during `thinking`. A
   correction, a follow-up or "never mind" goes out through `sendPrompt` (steer) or cancels the turn, instead of
   being lost until the reply ends. This is the difference between a walkie-talkie and a conversation.

### C. Measure it (starts in Phase 1)

10. **Latency marks and a HUD.** Add marks at: speech end → end of turn → final transcript → prompt sent → first
    delta → first clause → first audio → first word, and interruption → silence. Show them in a debug row in
    Settings → Voice (like the diagnostics pages) and assert the order in a browser check. Once a phone has numbers,
    add "Time to a spoken reply" to [docs/performance-history.md](../performance-history.md) with the same method as
    start-up.

### The neural voice

The pinned `sherpa-onnx` 2.0.1 jar (`tools/sherpa-onnx.sh`) already carries the TTS API — `OfflineTts`,
`OfflineTtsKokoroModelConfig` and the other model configs, `GeneratedAudio` — so no new dependency is needed; only
the model download, the shell code, and a check that the bundled `libsherpa-onnx-jni.so` exports the TTS symbols on a
phone. The engine sits beside `Voice.java` (same `tts-*` events, same notification card), and models are downloaded
on request and checked in a separate process exactly as `LocalStt.java` / `SttProbe` do for speech recognition.

| Engine | On a phone | Voice | Licence | Role |
|---|---|---|---|---|
| Piper (VITS) | faster than real time; among the fastest open-source engines on Android in a 2026 public benchmark (VoicePing, 18 models on Android and iOS) | clear, good | per model | default for the Live loop and the phrase bank |
| Kokoro-82M | slower than real time on that benchmark's 8 GB Android device (RTF 1.13; 2.4 for the int8 multilingual model) | the most natural | Apache-2.0 | quality voice for read-aloud and for Live on phones where it runs at RTF under 1 |

Both use `espeak-ng-data` for text-to-phoneme conversion — the audio is neural, not espeak — and its licence, and
each model's, belong in `THIRD_PARTY.md` before anything is bundled or offered for download, the way the STT models
are listed. Settings → Voice gains the choice (phone voice, or a neural voice); the phone engine stays the fallback
when no model is downloaded.

## Latency budget

| Stage | Today | Tier A target | Tier B target |
|---|---|---|---|
| Speech ends → prompt sent | 2–3.5 s (fixed pause + `FINAL_WAIT_MS`) | 0.45–0.7 s (VAD 250 ms + end-of-turn 50–150 ms + margin) | 0.15–0.4 s |
| Prompt sent → first word | the whole turn, 3–20 s when tools run | Hermes time to first token + first clause + first audio | time to first token + ~0.22 s |
| Perceived wait before Aetherion reacts | the whole turn | ~0.4–0.6 s (filler at 450 ms if nothing is ready) | ~0.4–0.6 s |
| Interruption → silence | 0.3–1 s | ≤ 0.2 s | ≤ 0.2 s |

The floor is **Hermes's time to first token**, not the voice stack. That is why fillers, the voice-mode prompt and
speculative send matter more than a faster TTS.

## Plan

### Phase 1 — Speak the stream (on-device, no privacy change)

Items 1–4, 10, and the neural engine behind a setting. Removes the wall of silence and the robot voice; it does not
change turn-taking yet.

- `android/src/com/omarqaterge/hermesmobile/Voice.java`: append mode for a Live speech; the neural engine path (a new
  class beside it, same events and notification card) and model download/check copied from `LocalStt.java` / `SttProbe`.
- `web/src/voice.ts`: bridge calls for append speech; `liveBridge.onDelta`, `liveBridge.onTool`.
- `web/src/gateway.ts`: call `liveBridge.onDelta` from `flushDeltas` and `liveBridge.onTool` from `tool.generating` /
  `tool.start` while Live is active; `message.complete` flushes the tail instead of re-speaking the reply.
- `web/src/live.ts`, `web/src/livestate.ts` (+ `live.test.ts`, `livestate.test.ts`): clause splitter, speech queue,
  filler timer, phrase bank, barge-in on streamed speech (new state rows in the `livestate.ts` header table).
- `hermes-plugin/hermes-mobile/__init__.py`: the voice-mode prompt section and its route.
- Settings → Voice: neural voice choice, filler switch; keys in `hm.tts` / `hm.live`; spec 3.11, 4.6, 3.15;
  `THIRD_PARTY.md`.

Checks: unit tests for the clause splitter, the filler policy and every new state step; a browser check in
`tools/web-e2e/checks/13-player-and-voice.cjs` (mock shell: deltas and a tool line stream in, first speech starts
before `message.complete`, a filler plays at 450 ms, a cached phrase is reused); `tools/check.sh`.

### Phase 2 — Turn-taking

Items 5–9 and the HUD's phone measurements.

- End-of-turn model: ONNX (SmartTurn v3.2 or ISSEN-EOT; compare on real recordings) run beside STT in the shell,
  in a probe-style process so a bad model cannot take the app down; input the last ~8 s at 16 kHz and the partial
  transcript; output a probability.
- `livestate.ts`: new named states (checking end of turn, thinking with the microphone open, speaking-over split
  into acknowledgement and interruption), each with a test, and the header table updated as the repo does.
- `live.ts`: the fixed countdown only when no end-of-turn model is in use; speculative send; backchannel timer;
  resume-after-interruption.
- Risks to watch on a phone: false cut-offs in noisy rooms and with accents (hold the cutoff budget near 5 %), nearby
  voices cutting in (already true of barge-in, and already a setting), and AEC quality differing by phone.

### Phase 3 — Optional relay (needs an owner decision)

Tier B: Kyutai STT and TTS servers (or an Unmute fork) with Hermes still the brain, behind an off-by-default
setting. Raw audio would leave the phone — the owner decision in
[roadmap 16](../roadmap/16-sources-and-voice.md) — and a new address means `docs/security.md`, `docs/privacy.md` and
the `new-network-call` review item in the same change. Only after that, and only with a GPU to spare, evaluate tier C
(MiniCPM-o 4.5 or Haru-4B) as a duplex social layer that hands tool work to Hermes.

### Not doing

- Kokoro as the Live voice on mid-range phones (it cannot keep up; Piper can).
- Parakeet TDT on a 6 GB phone (its native memory is about 1.6 GB and it gets killed).
- A native audio model as the tool brain: Hermes with its tools and memory is the stronger agent.
- Speaking only after the turn ends — the one change that buys the most.

### Decisions needed

1. **Raw audio leaving the phone** for a relay: owner's call, only if Phase 3 is wanted. Nothing in Phases 1–2 needs it.
2. **Default neural voice:** Piper (speed, works on mid-range phones) or Kokoro (quality, fast phones) — decide after
   the latency marks run on a phone.
3. **Fillers and backchannels on by default in Live mode?** Fillers are near-invisible; backchannels are a matter of
   taste and should have a switch.
4. **Does the neural voice replace the phone engine for read-aloud too?** It can, since both go through `Voice.java`;
   the phone engine stays the fallback when no model is downloaded.
