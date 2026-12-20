// @vitest-environment happy-dom
// Focused tests for the Hermes skin theme module: light-vs-dark palette selection,
// missing-colour fallback, colour validation and the CSS/native overlay.
import { afterEach, describe, expect, test } from 'vitest'
import { applySkinOverlay, clearSkin, effectiveColors, getSkin, isSafeColor, listSkins, rememberSkin, releaseOperation, SKINS, takeOperation, toNativeHex } from './themes'

const nativeCalls: string[] = []
;(window as unknown as { HermesAndroid: unknown }).HermesAndroid = {
  setBackground: (hex: string) => {
    nativeCalls.push(hex)
  }
}

afterEach(() => {
  nativeCalls.length = 0
  document.documentElement.removeAttribute('style')
})

describe('effectiveColors', () => {
  const darkAuthored = {
    id: 'dark-authored',
    name: 'Dark authored',
    colors: { background: '#081620', ui_text: '#d4e6ee', ui_accent: '#46c2c9' },
    dark_colors: { background: '#040b10', ui_text: '#d4e6ee', ui_accent: '#46c2c9' },
    light_colors: { background: '#f0f0f0', ui_text: '#111111', ui_accent: '#4444ff' },
  }

  test('picks dark_colors on a dark base', () => {
    const out = effectiveColors(darkAuthored, true)
    expect(out.background).toBe('#040b10')
    expect(out.ui_accent).toBe('#46c2c9')
    expect(out.ui_text).toBe('#d4e6ee')
  })

  test('picks light_colors on a light base', () => {
    const out = effectiveColors(darkAuthored, false)
    expect(out.background).toBe('#f0f0f0')
    expect(out.ui_accent).toBe('#4444ff')
    expect(out.ui_text).toBe('#111111')
  })

  test('falls back to colors when no overlay matches the base', () => {
    const noOverlay = {
      id: 'no-overlay',
      name: 'No overlay',
      colors: { background: '#000000', ui_text: '#ffffff', ui_accent: '#ff0000' },
    }
    const out = effectiveColors(noOverlay, true)
    expect(out.background).toBe('#000000')
    expect(out.ui_text).toBe('#ffffff')
    expect(out.ui_accent).toBe('#ff0000')
  })

  test('falls back to colors when dark base but only light overlay exists', () => {
    const lightOnly = {
      id: 'light-only',
      name: 'Light only',
      colors: { background: '#ffffff', ui_text: '#000000' },
      light_colors: { background: '#f5f5f5', ui_text: '#111111' },
    }
    const out = effectiveColors(lightOnly, true)
    expect(out.background).toBe('#ffffff')
    expect(out.ui_text).toBe('#000000')
  })

  test('an empty Hermes light/dark block falls back to colors', () => {
    const out = effectiveColors({
      id: 'x', name: 'x',
      colors: { background: '#fdfdfa', ui_accent: '#3858b0' },
      light_colors: {}, dark_colors: {}
    }, true)
    expect(out).toEqual({ background: '#fdfdfa', ui_accent: '#3858b0' })
  })

  test('returns empty for a skin with no colours at all', () => {
    const out = effectiveColors({}, true)
    expect(out).toEqual({})
  })
})

describe('catalogue', () => {
  test('has 101 themes', () => {
    expect(SKINS).toHaveLength(101)
  })

  test('every theme has id, name and colors', () => {
    for (const s of SKINS) {
      expect(typeof s.id).toBe('string')
      expect(s.id.length).toBeGreaterThan(0)
      expect(typeof s.name).toBe('string')
      expect(s.name.length).toBeGreaterThan(0)
      expect(s.colors).toBeTruthy()
      expect(typeof s.colors!.background).toBe('string')
    }
  })

  test('getSkin finds by id and misses unknown ids', () => {
    expect(getSkin('abyssal-plain')?.id).toBe('abyssal-plain')
    expect(getSkin('does-not-exist')).toBeUndefined()
  })

  test('listSkins filters by name or description (case-insensitive)', () => {
    const hits = listSkins('abyss')
    expect(hits.length).toBeGreaterThan(0)
    expect(hits.every(s => `${s.name} ${s.description || ''}`.toLowerCase().includes('abyss'))).toBe(true)
    expect(listSkins('zzz-no-match')).toHaveLength(0)
    expect(listSkins('')).toHaveLength(101)
  })

  test('a skin Hermes resolved at runtime is found by id', () => {
    rememberSkin({ id: 'ares', name: 'ares', colors: { background: '#2A1212' }, source: 'builtin' })
    expect(getSkin('ares')?.colors?.background).toBe('#2A1212')
  })
})

describe('colour safety', () => {
  test('only plain hex colours are accepted', () => {
    expect(isSafeColor('#fff')).toBe(true)
    expect(isSafeColor('#AABBCC')).toBe(true)
    expect(isSafeColor('url(http://example.com/x)')).toBe(false)
    expect(isSafeColor('var(--x)')).toBe(false)
    expect(isSafeColor('red')).toBe(false)
    expect(isSafeColor(42)).toBe(false)
    expect(isSafeColor(null)).toBe(false)
  })

  test('the Android shell only gets #RRGGBB', () => {
    expect(toNativeHex('#abc')).toBe('#aabbcc')
    expect(toNativeHex('#AABBCC')).toBe('#AABBCC')
    expect(toNativeHex('#AABBCCDD')).toBe('#AABBCC')
    expect(toNativeHex('url(x)')).toBeNull()
  })
})

describe('one operation at a time', () => {
  test('a second operation is refused until the first is released', () => {
    expect(takeOperation()).toBe(true)
    expect(takeOperation()).toBe(false)
    releaseOperation()
    expect(takeOperation()).toBe(true)
    releaseOperation()
  })
})

describe('applySkinOverlay', () => {
  test('sets the core and glass variables and the native background', () => {
    applySkinOverlay({ background: '#101820', ui_text: '#eeeeee', ui_accent: '#ff8800' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--bg')).toBe('#101820')
    expect(style.getPropertyValue('--text')).toBe('#eeeeee')
    expect(style.getPropertyValue('--accent')).toBe('#ff8800')
    expect(style.getPropertyValue('--lg-primary')).toBe('#ff8800')
    expect(nativeCalls).toEqual(['#101820'])
  })

  test('refuses a colour that is not hex', () => {
    applySkinOverlay({ background: 'url(http://example.com/x)', ui_accent: 'expression(1)' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--bg')).toBe('')
    expect(style.getPropertyValue('--accent')).toBe('')
    // no skin colour: the Android bars keep the local theme's background
    expect(nativeCalls).toEqual(['#000000'])
  })

  test('a second skin does not keep the first skin’s colours', () => {
    applySkinOverlay({ background: '#101820', ui_text: '#eeeeee', ui_accent: '#ff8800' }, '#000000')
    applySkinOverlay({ background: '#202020' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--bg')).toBe('#202020')
    expect(style.getPropertyValue('--text')).toBe('')
    expect(style.getPropertyValue('--accent')).toBe('')
  })

  test('the app accent is ui_accent, not the banner accent', () => {
    applySkinOverlay({ ui_accent: '#8be9fd', banner_accent: '#bd93f9' }, '#000000')
    expect(document.documentElement.style.getPropertyValue('--accent')).toBe('#8be9fd')
  })

  test('a built-in skin without a background uses status_bar_bg', () => {
    applySkinOverlay({ status_bar_bg: '#2A1212', ui_accent: '#DD4A3A' }, '#000000')
    expect(document.documentElement.style.getPropertyValue('--bg')).toBe('#2A1212')
    expect(nativeCalls).toEqual(['#2A1212'])
  })

  test('a light skin paints the surfaces, not just the page background', () => {
    applySkinOverlay({ background: '#fdfdfa', status_bar_bg: '#f0f0e8', selection_bg: '#e0e0d8', ui_text: '#1a1a1a' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--bg')).toBe('#fdfdfa')
    expect(style.getPropertyValue('--surface')).toBe('#f0f0e8')
    expect(style.getPropertyValue('--surface-2')).toBe('#e0e0d8')
    expect(style.getPropertyValue('--lg-surface')).toBe('#f0f0e8')
  })

  test('the glass material follows the skin, not just light/dark', () => {
    applySkinOverlay({ background: '#101820', status_bar_bg: '#0b1118', selection_bg: '#1c2731', ui_text: '#eeeeee', ui_accent: '#ff8800' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--gl-floor-1')).toBe('#101820')
    // floor-2 backs the drawer and canvas panel; it must follow the skin too, not stay neutral.
    expect(style.getPropertyValue('--gl-floor-2')).toBe('#0b1118')
    expect(style.getPropertyValue('--gl-face-0')).toBe('#0b1118')
    expect(style.getPropertyValue('--gl-face-1')).toBe('#1c2731')
  })

  test('a second skin does not keep the first skin’s glass colours', () => {
    applySkinOverlay({ background: '#101820', selection_bg: '#1c2731' }, '#000000')
    applySkinOverlay({ background: '#202020' }, '#000000')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--gl-floor-1')).toBe('#202020')
    // face-1 falls back to background when the skin has no selection_bg, so it tracks the new skin, not the old one.
    expect(style.getPropertyValue('--gl-face-1')).toBe('#202020')
  })

  test('clearSkin removes the variables and restores the local background', () => {
    applySkinOverlay({ background: '#101820', ui_accent: '#ff8800' }, '#000000')
    clearSkin('#0B0B0B')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--bg')).toBe('')
    expect(style.getPropertyValue('--accent')).toBe('')
    expect(style.getPropertyValue('--gl-floor-1')).toBe('')
    expect(nativeCalls).toEqual(['#101820', '#0B0B0B'])
  })
})
