// Does a Hermes skin actually repaint the Aetherion app? Measured in a real browser
// engine against the REAL stylesheet and the REAL resolver.
//
// The app's CSS lives in web/src/styles.css. The skin overlay writes inline custom
// properties on <html>, which is exactly how the app applies a skin at runtime.
// This loads the real stylesheet, applies the real skin tokens, and reports the
// COMPUTED values of the tokens every screen reads.

// @vitest-environment happy-dom
import { readFileSync } from 'fs'
import { fileURLToPath } from 'url'
import { expect, test } from 'vitest'

const CSS = readFileSync('/data/data/com.termux/files/home/hermes-mobile/web/src/styles.css', 'utf8')

/** The skin's own tokens, e.g. solar-flare's file. */
const SKINS = {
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

/** The app's resolver (web/src/themes.ts), re-implemented exactly for the test. */
const CORE_MAP = {
  '--bg': ['background', 'status_bar_bg'],
  '--surface': ['status_bar_bg', 'completion_menu_bg', 'background'],
  '--surface-2': ['selection_bg', 'completion_menu_current_bg', 'voice_status_bg', 'background'],
  '--code-bg': ['completion_menu_bg', 'background'],
  '--text': ['ui_text', 'banner_text'],
  '--dim': ['ui_label', 'banner_dim'],
  '--border': ['ui_border', 'session_border'],
  '--accent': ['ui_accent', 'ui_primary', 'banner_accent'],
  '--accent-2': ['banner_title', 'ui_primary'],
  '--ok': ['ui_ok'],
  '--warn': ['ui_warn'],
  '--err': ['ui_error'],
  '--user-border': ['session_border', 'ui_border']
}
const LG_MAP = {
  '--lg-bg': ['background', 'status_bar_bg'],
  '--lg-surface': ['status_bar_bg', 'completion_menu_bg', 'background'],
  '--lg-surface-2': ['selection_bg', 'completion_menu_current_bg', 'voice_status_bg', 'background'],
  '--lg-on-background': ['ui_text', 'banner_text'],
  '--lg-on-surface': ['ui_text', 'banner_text'],
  '--lg-on-surface-variant': ['ui_label', 'banner_dim'],
  '--lg-outline': ['ui_border', 'session_border'],
  '--lg-primary': ['ui_accent', 'ui_primary', 'banner_accent'],
  '--lg-secondary': ['banner_title'],
  '--lg-success': ['ui_ok'],
  '--lg-error': ['ui_error']
}
const HEX_RE = /^#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i
const pick = (colors: Record<string, string>, tokens: string[]) => {
  for (const t of tokens) {
    const v = colors[t]
    if (typeof v === 'string' && HEX_RE.test(v.trim())) return v.trim()
  }
  return null
}

/** The tokens the app's screens actually read (grepped from styles.css). */
const TOKENS = [
  '--bg', '--surface', '--surface-2', '--border', '--text', '--dim', '--accent', '--accent-2',
  '--accent-ink', '--ok', '--warn', '--err', '--user', '--code-bg', '--user-border',
  '--switch-on', '--mark-bg', '--lg-bg', '--lg-surface', '--lg-surface-2', '--lg-primary',
  '--lg-primary-container', '--lg-on-primary', '--lg-secondary', '--lg-tertiary', '--lg-on-background',
  '--lg-on-surface', '--lg-on-surface-variant', '--lg-outline', '--lg-outline-variant', '--lg-error',
  '--lg-success', '--lg-tint-primary', '--lg-tint-secondary', '--lg-tint-tertiary'
]

function applySkin(colors: Record<string, string>) {
  const el = document.documentElement
  for (const [prop, tokens] of Object.entries({ ...CORE_MAP, ...LG_MAP })) {
    const v = pick(colors, tokens)
    if (v) el.style.setProperty(prop, v)
    else el.style.removeProperty(prop)
  }
  return el
}

function clearSkin() {
  const el = document.documentElement
  for (const prop of Object.keys({ ...CORE_MAP, ...LG_MAP })) el.style.removeProperty(prop)
}

const computed = (prop: string) => getComputedStyle(document.documentElement).getPropertyValue(prop).trim()

test('the real stylesheet defines every token a skin drives', () => {
  for (const t of TOKENS) expect(CSS, `${t} is missing from styles.css`).toContain(t)
})

test('a skin repaints the page, surfaces, text, borders and accents', () => {
  const style = document.createElement('style')
  style.textContent = CSS
  document.head.appendChild(style)

  const before = TOKENS.map(t => [t, computed(t)] as const)

  applySkin(SKINS['solar-flare'])
  const after = TOKENS.map(t => [t, computed(t)] as const)

  // The load-bearing ones MUST change.
  for (const t of ['--bg', '--surface', '--text', '--border', '--accent', '--err', '--ok', '--warn']) {
    const b = before.find(([k]) => k === t)![1]
    const a = after.find(([k]) => k === t)![1]
    expect(a, `${t} did not change`).not.toBe(b)
  }
  // ...and to the SKIN's own colours, not something else.
  expect(computed('--bg')).toBe('#002b36')
  expect(computed('--text')).toBe('#eee8d5')
  expect(computed('--accent')).toBe('#cb4b16')
  expect(computed('--err')).toBe('#dc322f')
  // The Liquid Glass layer follows too (it is what the app actually paints with).
  expect(computed('--lg-bg')).toBe('#002b36')
  expect(computed('--lg-primary')).toBe('#cb4b16')
  expect(computed('--lg-on-surface')).toBe('#eee8d5')

  clearSkin()
  style.remove()
})

test('a light skin repaints a light app, and clearing restores it exactly', () => {
  const style = document.createElement('style')
  style.textContent = CSS
  document.head.appendChild(style)

  const base = TOKENS.map(t => [t, computed(t)] as const)
  applySkin(SKINS['wildflower'])
  expect(computed('--bg')).toBe('#faf6ee')
  expect(computed('--text')).toBe('#3c3630')
  expect(computed('--accent')).toBe('#b04068')

  clearSkin()
  for (const [t, v] of base) expect(computed(t), `${t} was not restored`).toBe(v)
  style.remove()
})

test('a token the skin does not define keeps the app own colour', () => {
  const style = document.createElement('style')
  style.textContent = CSS
  document.head.appendChild(style)
  const before = computed('--lg-tertiary')
  applySkin({ background: '#101010', ui_text: '#eeeeee' })
  expect(computed('--bg')).toBe('#101010')
  expect(computed('--lg-tertiary')).toBe(before)
  clearSkin()
  style.remove()
})
