// @vitest-environment happy-dom
// One skin, one look, on every surface.
//
// The native resolver (android/src/.../SkinPalette.java, run by tools/test_hermes_skin.sh) and the
// WebView resolver (web/src/themes.ts) both resolve the same canonical Hermes skin payload. This
// test runs BOTH and compares them token by token — neither side is re-implemented here, so the
// two cannot drift apart silently.
//
// The Java side prints its answer as JSON on a SKINS_JSON line. The web side applies the skin
// through the REAL applySkinOverlay and reads the COMPUTED custom properties back.

import { execFileSync } from 'child_process'
import { readFileSync } from 'fs'
import { expect, test } from 'vitest'

import { applySkinOverlay, clearSkin, effectiveColors } from './themes'

const REPO = '/data/data/com.termux/files/home/hermes-mobile'
const CSS = readFileSync(`${REPO}/web/src/styles.css`, 'utf8')

/** Real installed skins: a dark one and a light one, as the engine resolves them. */
const SKINS: Record<string, Record<string, string>> = {
  'solar-flare': {
    background: '#002b36',
    ui_text: '#eee8d5',
    ui_accent: '#cb4b16',
    ui_error: '#dc322f',
    ui_ok: '#859900',
    ui_warn: '#b58900',
    status_bar_bg: '#002b36',
    banner_text: '#eee8d5',
    banner_accent: '#cb4b16',
    ui_border: '#586e75'
  },
  'wildflower': {
    background: '#faf6ee',
    ui_text: '#3c3630',
    ui_accent: '#b04068',
    ui_error: '#b83c44',
    ui_ok: '#6a994e',
    ui_warn: '#bc6c25',
    status_bar_bg: '#faf6ee',
    banner_text: '#3c3630',
    banner_accent: '#b04068',
    ui_border: '#e0d8c8'
  }
}

/** The tokens both surfaces must agree on. */
const SHARED = ['--bg', '--surface', '--text', '--dim', '--border', '--accent', '--ok', '--warn', '--err']

/** The native resolver's answer for the same skins. */
function nativeResolve(): Record<string, Record<string, string>> {
  const out = execFileSync('bash', [`${REPO}/tools/test_hermes_skin.sh`], { encoding: 'utf8', timeout: 120_000 })
  const line = out.split('\n').find(l => l.startsWith('SKINS_JSON '))
  expect(line, 'the native resolver did not report its colours').toBeTruthy()
  const raw = JSON.parse(line!.slice('SKINS_JSON '.length))
  const parsed: Record<string, Record<string, string>> = {}
  for (const [name, value] of Object.entries(raw as Record<string, string>)) {
    parsed[name] = JSON.parse(value)
  }
  return parsed
}

/** The WebView resolver's answer: apply the real skin, read the computed properties back. */
function webResolve(colors: Record<string, string>): Record<string, string> {
  const style = document.createElement('style')
  style.textContent = CSS
  document.head.appendChild(style)
  try {
    // The app's own resolver, exactly as gateway.ts calls it on a dark surface.
    applySkinOverlay(effectiveColors({ id: 'x', name: 'x', colors }, true), '#000000')
    const el = document.documentElement
    const out: Record<string, string> = {}
    for (const token of SHARED) {
      const v = getComputedStyle(el).getPropertyValue(token).trim()
      if (v) out[token] = v
    }
    return out
  } finally {
    clearSkin('#000000')
    style.remove()
  }
}

test('the native resolver and the WebView resolver agree on every skin', { timeout: 120_000 }, () => {
  const native = nativeResolve()
  for (const [name, colors] of Object.entries(SKINS)) {
    const n = native[name]
    expect(n, `${name} is missing from the native resolver's answer`).toBeTruthy()
    const w = webResolve(colors)
    // Only the tokens THIS skin defines can be compared: an undefined token keeps each surface's
    // own app colour, and those defaults legitimately differ (the native app has its own palette,
    // the stylesheet has another). Comparing them would test the wrong thing.
    const defined = (n['defined'] ?? '').split(',').map(s => s.trim().replace(/^"|"$/g, '')).filter(Boolean)
    expect(defined.length, `${name}: the native resolver reported no defined tokens`).toBeGreaterThan(0)
    let compared = 0
    for (const token of SHARED) {
      if (!defined.includes(token)) continue
      expect(n[token], `${name}: ${token} is defined but was not resolved`).toBeTruthy()
      expect(w[token], `${name}: ${token} is defined but the WebView left it unset`).toBeTruthy()
      expect(
        n[token]!.toLowerCase(),
        `${name}: ${token} differs between the native and WebView resolvers`
      ).toBe(w[token]!.toLowerCase())
      compared++
    }
    expect(compared, `${name}: nothing was compared`).toBeGreaterThan(3)
  }
})

test('the native resolver refuses a colour that is not plain hex', { timeout: 120_000 }, () => {
  const native = nativeResolve()
  const evil = native['evil']
  expect(evil, 'the malicious skin was not resolved').toBeTruthy()
  // url(), var() and expression() are all rejected, so the app's own colours stand.
  expect(evil['--bg']).toBe('#0A0A0D')
  expect(evil['--accent']).toBe('#E29650')
  for (const token of SHARED) {
    const v = evil[token] ?? ''
    expect(v, `${token} is not a plain hex colour`).toMatch(/^#[0-9A-Fa-f]{6}$/)
    expect(v.toLowerCase()).not.toContain('url')
    expect(v.toLowerCase()).not.toContain('expression')
  }
  // The one token that IS a plain hex still comes through.
  expect(evil['--text']).toBe('#EEEEEE')
})
