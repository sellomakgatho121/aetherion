// @vitest-environment happy-dom
// Glass & motion: the three factors clamp to 0..2, the presets round-trip, the tokens are written,
// reduced motion is never amplified, and storage tolerates bad JSON.
import { afterEach, expect, test, vi } from 'vitest'
import { GLASS_INTENSITY_KEY, GLASS_PRESETS, applyGlassIntensity, loadGlassIntensity, normalizeGlassIntensity, presetOf, saveGlassIntensity } from './glass-settings'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  localStorage.clear()
  document.documentElement.removeAttribute('style')
})

test('defaults are 1/1/1 and every factor is clamped to 0..2', () => {
  expect(loadGlassIntensity()).toEqual({ refraction: 1, reflection: 1, motion: 1 })
  expect(normalizeGlassIntensity({ refraction: 5, reflection: -3, motion: Number.NaN })).toEqual({ refraction: 2, reflection: 0, motion: 1 })
  expect(normalizeGlassIntensity(null)).toEqual({ refraction: 1, reflection: 1, motion: 1 })
})

test('each preset names itself and nothing else', () => {
  for (const name of ['calm', 'glassy', 'liquid'] as const) expect(presetOf(GLASS_PRESETS[name])).toBe(name)
  expect(presetOf({ refraction: 1.2, reflection: 1, motion: 1 })).toBeNull()
})

test('applyGlassIntensity writes the three tokens', () => {
  applyGlassIntensity(GLASS_PRESETS.liquid)
  const style = document.documentElement.style
  expect(style.getPropertyValue('--gl-refraction')).toBe('1.55')
  expect(style.getPropertyValue('--gl-reflection')).toBe('1.5')
  expect(style.getPropertyValue('--gl-motion')).toBe('1.25')
  applyGlassIntensity({ refraction: 9, reflection: 9, motion: 9 }) // clamped before it reaches CSS
  expect(style.getPropertyValue('--gl-refraction')).toBe('2')
})

test('reduced motion pins the motion token to 1 and keeps the other two', () => {
  vi.spyOn(window, 'matchMedia').mockReturnValue({ matches: true } as MediaQueryList)
  applyGlassIntensity({ refraction: 1.5, reflection: 1.4, motion: 2 })
  const style = document.documentElement.style
  expect(style.getPropertyValue('--gl-motion')).toBe('1')
  expect(style.getPropertyValue('--gl-refraction')).toBe('1.5')
  expect(style.getPropertyValue('--gl-reflection')).toBe('1.4')
})

test('applyGlassIntensity is safe with no document', () => {
  vi.stubGlobal('document', undefined)
  expect(() => applyGlassIntensity(GLASS_PRESETS.calm)).not.toThrow()
})

test('saving stores the clamped values and bad JSON loads the defaults', () => {
  saveGlassIntensity({ refraction: 1.4, reflection: 0.8, motion: 1.2 })
  expect(JSON.parse(localStorage.getItem(GLASS_INTENSITY_KEY) || '')).toEqual({ refraction: 1.4, reflection: 0.8, motion: 1.2 })
  expect(loadGlassIntensity()).toEqual({ refraction: 1.4, reflection: 0.8, motion: 1.2 })
  localStorage.setItem(GLASS_INTENSITY_KEY, '{bad')
  expect(loadGlassIntensity()).toEqual({ refraction: 1, reflection: 1, motion: 1 })
})
