// Linked/off Hermes skin state and the pure mapping of canonical Hermes skin colour
// tokens onto the page's core and --lg-* CSS variables. The four local themes
// (default|oled|light|system) in theme.ts are unchanged and orthogonal: a linked
// skin layers on top of them, and switching a local theme reapplies the linked skin.
//
// Skin ids and colours come from the static curated catalogue
// (web/src/hermes-skins-catalog.json), from the dashboard's /themes route (Hermes's
// built-in skins and the installed pack skins) and from gateway.ready / skin.changed
// payloads. Linked/off state is stored in localStorage `hm.hermesSkin` (absent = off;
// Hermes's own "default" skin means off too). Selection calls RPC
// config.set {key:'skin',value:id}; clearing sets it back to 'default'.
//
// Only plain hex colours are applied: a skin may not put url(), var() or any other
// CSS value into a custom property.

import catalog from './hermes-skins-catalog.json'

export type SkinId = string
export type SkinColors = Record<string, string>

export interface Skin {
  id: string
  name: string
  description?: string
  colors?: SkinColors
  light_colors?: SkinColors
  dark_colors?: SkinColors
  source?: 'builtin' | 'user' | 'catalog'
}

const SKIN_KEY = 'hm.hermesSkin'

/** Colours we accept: plain hex only. */
const HEX_RE = /^#(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})$/i

/** True when `v` is a hex colour that may go into a CSS custom property. */
export function isSafeColor(v: unknown): v is string {
  return typeof v === 'string' && HEX_RE.test(v.trim())
}

/** The hex the Android shell understands (#RRGGBB), or null for anything else. */
export function toNativeHex(v: unknown): string | null {
  if (!isSafeColor(v)) return null
  const h = v.trim().slice(1)
  if (h.length === 3) return '#' + h.split('').map(c => c + c).join('')
  if (h.length === 8) return '#' + h.slice(0, 6) // the shell has no alpha channel
  return '#' + h
}

/** Themes in the catalogue. Every entry has id, name, description, path, colors. */
export const SKINS: Skin[] = (catalog as { themes: Skin[] }).themes.map(t => ({
  id: t.id,
  name: t.name,
  description: t.description,
  source: 'catalog' as const,
  ...(t.colors ? { colors: t.colors } : {})
}))

/** Skins Hermes resolved at runtime (built-ins, installed pack skins, gateway payloads). */
const runtime = new Map<string, Skin>()

/** Remember a skin Hermes resolved, so a local theme switch can put it back. */
export function rememberSkin(skin: Skin): void {
  if (skin && skin.id) runtime.set(skin.id, { ...skin })
}

/** Remember many skins at once (the dashboard's /themes list). */
export function rememberSkins(skins: Skin[]): void {
  for (const s of skins) rememberSkin(s)
}

/** Look a skin up by id (runtime first, then the bundled catalogue). */
export function getSkin(id: SkinId): Skin | undefined {
  return runtime.get(id) || SKINS.find(s => s.id === id)
}

/** All catalogue skins, optionally filtered by a search needle matched against name/description. */
export function listSkins(needle = ''): Skin[] {
  const n = needle.trim().toLowerCase()
  if (!n) return SKINS
  return SKINS.filter(s => `${s.name} ${s.description || ''}`.toLowerCase().includes(n))
}

// ── persistence ──────────────────────────────────────────────────────────

export function savedSkinId(): SkinId | null {
  try {
    const v = localStorage.getItem(SKIN_KEY)
    return v ? v : null
  } catch {
    return null
  }
}

export function saveSkinId(id: SkinId | null): void {
  try {
    if (id) localStorage.setItem(SKIN_KEY, id)
    else localStorage.removeItem(SKIN_KEY)
  } catch {
    /* ignore */
  }
}

export function isSkinLinked(): boolean {
  return savedSkinId() !== null
}

// ── palette selection ────────────────────────────────────────────────────

/** Pick the effective palette for the current local base:
 *  light_colors for a light base, dark_colors for a dark/OLED base, else colors.
 *  Missing overlays fall back to `colors`. */
export function effectiveColors(skin: Partial<Skin>, isDark: boolean): SkinColors {
  // Hermes always sends light_colors/dark_colors, often empty: an empty block is not a palette.
  const base = skin.colors || {}
  const variant = isDark ? skin.dark_colors : skin.light_colors
  return variant && Object.keys(variant).length ? { ...base, ...variant } : base
}

// ── CSS variable mapping ─────────────────────────────────────────────────

/** CSS custom property → Hermes colour tokens, in priority order. */
const CORE_MAP: Record<string, string[]> = {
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

/** Liquid Glass custom property → Hermes colour tokens, in priority order. */
const LG_MAP: Record<string, string[]> = {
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

/** GlinUI glass material → Hermes colour tokens, in priority order. The glass tokens in
 *  styles.css are achromatic by default; skin colours tint them here so every glass surface
 *  (chat chrome, sheets, bubbles, OpenUI cards) follows the linked skin, not just light/dark. */
const GL_MAP: Record<string, string[]> = {
  '--gl-floor-1': ['background', 'status_bar_bg'],
  '--gl-floor-2': ['status_bar_bg', 'completion_menu_bg', 'background'],
  '--gl-face-0': ['status_bar_bg', 'completion_menu_bg', 'background'],
  '--gl-face-1': ['selection_bg', 'completion_menu_current_bg', 'voice_status_bg', 'background'],
  '--gl-face-2': ['selection_bg', 'completion_menu_current_bg', 'voice_status_bg', 'background'],
  '--gl-well': ['background', 'status_bar_bg']
}

const SKIN_PROPS = new Set([
  ...Object.keys(CORE_MAP), ...Object.keys(LG_MAP), ...Object.keys(GL_MAP),
  '--lg-tint-primary', '--lg-tint-secondary', '--lg-tint-tertiary',
  '--gl-glass', '--gl-glass-strong', '--gl-glass-border', '--gl-glass-top',
  '--gl-sheen', '--gl-ring'
])

type Native = { setBackground?: (hex: string) => void }
const native = () => window.HermesAndroid as unknown as Native | undefined

/** The first safe colour among `tokens`. */
function pick(colors: SkinColors, tokens: string[]): string | null {
  for (const token of tokens) {
    const v = colors[token]
    if (isSafeColor(v)) return v.trim()
  }
  return null
}

/** The glass tints follow the skin, but only where the browser knows color-mix(). */
const canMix = typeof CSS !== 'undefined' && typeof CSS.supports === 'function'
  ? CSS.supports('background-color', 'color-mix(in srgb, red 10%, transparent)')
  : false

/** Apply a resolved palette as CSS custom properties on <html> and set the Android
 *  background to the effective skin background. Tokens the skin does not define are
 *  removed, so a skin never leaves a previous skin's colour behind. */
export function applySkinOverlay(colors: SkinColors, fallbackBg: string): void {
  const el = document.documentElement
  const set = (prop: string, tokens: string[]) => {
    const v = pick(colors, tokens)
    if (v) el.style.setProperty(prop, v)
    else el.style.removeProperty(prop)
  }
  for (const [prop, tokens] of Object.entries(CORE_MAP)) set(prop, tokens)
  for (const [prop, tokens] of Object.entries(LG_MAP)) set(prop, tokens)
  for (const [prop, tokens] of Object.entries(GL_MAP)) set(prop, tokens)

  const accent = pick(colors, ['ui_accent', 'ui_primary', 'banner_accent'])
  const bg = pick(colors, ['background', 'status_bar_bg'])
  if (canMix && accent) {
    el.style.setProperty('--lg-tint-primary', `color-mix(in srgb, ${accent} 18%, transparent)`)
    el.style.setProperty('--lg-tint-secondary', `color-mix(in srgb, ${accent} 8%, transparent)`)
    // Tint the glass itself, at the same four stops the neutral material uses.
    el.style.setProperty('--gl-glass', `color-mix(in srgb, ${accent} 10%, transparent)`)
    el.style.setProperty('--gl-glass-strong', `color-mix(in srgb, ${accent} 16%, transparent)`)
    el.style.setProperty('--gl-glass-border', `color-mix(in srgb, ${accent} 22%, transparent)`)
    el.style.setProperty('--gl-glass-top', `color-mix(in srgb, ${accent} 34%, transparent)`)
    el.style.setProperty('--gl-sheen', `linear-gradient(180deg, color-mix(in srgb, ${accent} 10%, transparent), transparent)`)
    el.style.setProperty('--gl-ring', `linear-gradient(180deg, color-mix(in srgb, ${accent} 26%, transparent), transparent 45%)`)
  } else {
    el.style.removeProperty('--lg-tint-primary')
    el.style.removeProperty('--lg-tint-secondary')
    for (const prop of ['--gl-glass', '--gl-glass-strong', '--gl-glass-border', '--gl-glass-top', '--gl-sheen', '--gl-ring']) el.style.removeProperty(prop)
  }
  if (canMix && bg) el.style.setProperty('--lg-tint-tertiary', `color-mix(in srgb, ${bg} 54%, transparent)`)
  else el.style.removeProperty('--lg-tint-tertiary')

  const hex = toNativeHex(bg || fallbackBg)
  if (hex) {
    try {
      native()?.setBackground?.(hex)
    } catch {
      /* older shell */
    }
  }
}

/** Remove every CSS custom property the skin overlay set. */
export function clearSkinOverlay(): void {
  const el = document.documentElement
  for (const prop of SKIN_PROPS) el.style.removeProperty(prop)
}

/** Put the Android shell's background back on the local theme's colour. */
export function restoreLocalBackground(bg: string): void {
  const hex = toNativeHex(bg)
  if (!hex) return
  try {
    native()?.setBackground?.(hex)
  } catch {
    /* older shell */
  }
}

/** Clear the skin: no CSS override and the local theme's colour on the Android bars. */
export function clearSkin(bg: string): void {
  clearSkinOverlay()
  restoreLocalBackground(bg)
}

// ── one theme operation at a time (sheet rows, Clear, the page row) ──────

let operationPending = false

/** Claim the single theme-operation slot; false means another operation owns it. */
export function takeOperation(): boolean {
  if (operationPending) return false
  operationPending = true
  return true
}

/** Release the slot (in `finally`, so a rejected RPC cannot wedge the UI). */
export function releaseOperation(): void {
  operationPending = false
}

// ── apply / clear (used by theme.ts and gateway.ts) ──────────────────────

/** Apply the linked skin (if any) on top of the resolved local theme. `bg` is the
 *  local theme's background, used only when the skin has no background of its own.
 *  False means: no skin is linked, or its colours are unknown here. */
export function applyLinkedSkin(bg: string): boolean {
  const id = savedSkinId()
  if (!id) return false
  const skin = getSkin(id)
  if (!skin) return false
  const isDark = document.documentElement.dataset.theme !== 'light'
  applySkinOverlay(effectiveColors(skin, isDark), bg)
  return true
}
