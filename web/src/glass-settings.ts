// Glass & motion intensity: how far the Liquid Glass material goes. Each control scales an effect
// the material already has (0 = flat, 1 = as designed, 2 = twice as deep); no control adds a hue.
export interface GlassIntensity {
  refraction: number
  reflection: number
  motion: number
}

export const GLASS_INTENSITY_KEY = 'hm.glass'

export type GlassPreset = 'calm' | 'glassy' | 'liquid'

export const GLASS_PRESETS: Record<GlassPreset, GlassIntensity> = {
  calm: { refraction: 0.45, reflection: 0.6, motion: 0.5 },
  glassy: { refraction: 1, reflection: 1, motion: 1 },
  liquid: { refraction: 1.55, reflection: 1.5, motion: 1.25 }
}

const clamp = (v: unknown): number => (typeof v === 'number' && Number.isFinite(v) ? Math.min(2, Math.max(0, v)) : 1)

export function normalizeGlassIntensity(v: Partial<GlassIntensity> | null | undefined): GlassIntensity {
  return { refraction: clamp(v?.refraction), reflection: clamp(v?.reflection), motion: clamp(v?.motion) }
}

/** The preset these values are (within the sliders' step), or null when they are custom. */
export function presetOf(v: GlassIntensity): GlassPreset | null {
  const near = (a: number, b: number) => Math.abs(a - b) < 0.001
  return (
    (Object.keys(GLASS_PRESETS) as GlassPreset[]).find(k => {
      const p = GLASS_PRESETS[k]
      return near(v.refraction, p.refraction) && near(v.reflection, p.reflection) && near(v.motion, p.motion)
    }) ?? null
  )
}

/** The phone's reduced-motion setting: motion stays at 1 so effects are never amplified. */
function reducedMotion(): boolean {
  try {
    return typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
  } catch {
    return false
  }
}

/** Writes the three unitless tokens styles.css scales its glass with. Safe without a document (tests). */
export function applyGlassIntensity(v: GlassIntensity): void {
  if (typeof document === 'undefined') return
  const next = normalizeGlassIntensity(v)
  const style = document.documentElement.style
  style.setProperty('--gl-refraction', String(next.refraction))
  style.setProperty('--gl-reflection', String(next.reflection))
  style.setProperty('--gl-motion', String(reducedMotion() ? 1 : next.motion))
}

export function loadGlassIntensity(): GlassIntensity {
  try {
    const raw = typeof localStorage === 'undefined' ? null : localStorage.getItem(GLASS_INTENSITY_KEY)
    return normalizeGlassIntensity(raw ? (JSON.parse(raw) as Partial<GlassIntensity>) : null)
  } catch {
    return normalizeGlassIntensity(null) // bad JSON: the defaults
  }
}

export function saveGlassIntensity(v: GlassIntensity): void {
  try {
    if (typeof localStorage !== 'undefined') localStorage.setItem(GLASS_INTENSITY_KEY, JSON.stringify(normalizeGlassIntensity(v)))
  } catch {
    /* storage full or off: this session still gets the live values */
  }
}
