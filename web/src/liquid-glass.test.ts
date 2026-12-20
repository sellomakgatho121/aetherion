// The Liquid Glass layer: a neutral, achromatic palette in every theme (a linked skin is the only
// source of colour), the ported motion, and the web compatibility components keep their tokens.
import { readFileSync } from 'fs'
import { expect, test } from 'vitest'

const css = readFileSync(new URL('./styles.css', import.meta.url), 'utf8')
const surface = readFileSync(new URL('./components/GlassSurface.tsx', import.meta.url), 'utf8')

const TOKENS = [
  '--lg-bg',
  '--lg-surface',
  '--lg-surface-2',
  '--lg-primary',
  '--lg-primary-container',
  '--lg-on-primary',
  '--lg-on-primary-fixed',
  '--lg-secondary',
  '--lg-tertiary',
  '--lg-tertiary-container',
  '--lg-on-background',
  '--lg-on-surface',
  '--lg-on-surface-variant',
  '--lg-outline',
  '--lg-outline-variant',
  '--lg-error',
  '--lg-success',
  '--lg-tint-primary',
  '--lg-tint-secondary',
  '--lg-tint-tertiary'
]

function block(selector: string): string {
  const m = new RegExp(`${selector.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\s*\\{([^}]*)\\}`).exec(css)
  expect(m, `${selector} block is missing`).not.toBeNull()
  return m?.[1] ?? ''
}

test('the neutral glass palette is the default theme', () => {
  const root = block(':root')
  for (const [name, value] of [
    ['--lg-bg', '#0b0b0b'],
    ['--lg-surface', '#141414'],
    ['--lg-primary', '#ededed'],
    ['--lg-primary-container', '#b9b9b9'],
    ['--lg-on-primary', '#0b0b0b'],
    ['--lg-secondary', '#c9c9c9'],
    ['--lg-tertiary', '#a8a8a8'],
    ['--lg-tertiary-container', '#8a8a8a'],
    ['--lg-on-background', '#f5f5f5'],
    ['--lg-on-surface', '#f5f5f5'],
    ['--lg-on-surface-variant', '#b8b8b8'],
    ['--lg-error', '#fda4af'],
    ['--lg-success', '#6ee7b7']
  ]) {
    expect(root, `${name} should be ${value}`).toContain(`${name}: ${value}`)
  }
  expect(root).toContain('--lg-outline: rgba(255, 255, 255, 0.24)')
  expect(root).toContain('--lg-outline-variant: rgba(255, 255, 255, 0.12)')
  expect(root).not.toMatch(/#c4b5fd|#a78bfa|#7c3aed/)
})

test('every glass token exists, and the light theme defines every one of them', () => {
  for (const token of TOKENS) expect(css, `missing ${token}`).toContain(token)
  const light = block(':root[data-theme=\'light\']')
  for (const token of TOKENS) expect(light, `light theme is missing ${token}`).toContain(`${token}:`)
})

test('OLED keeps its own black glass tokens', () => {
  const oled = block(':root[data-oled]')
  expect(oled).toContain('--lg-bg: #000')
  expect(oled).toContain('--lg-surface:')
  expect(oled).toContain('--lg-outline:')
})

test('the GlinUI material and motion are ported', () => {
  for (const token of [
    '--gl-floor-1',
    '--gl-face-1',
    '--gl-well',
    '--gl-ring',
    '--gl-glass',
    '--gl-glass-strong',
    '--key-top',
    '--key-solid-top'
  ]) {
    expect(css, `missing ${token}`).toContain(token)
  }
  for (const cls of [
    '.liquid-glass',
    '.liquid-glass-chrome',
    '.liquid-pill',
    '.liquid-bubble-user',
    '.liquid-gold-btn',
    '.ambient-stage',
    '.glass-grain'
  ]) {
    expect(css, `missing ${cls}`).toContain(cls)
  }
  for (const frames of [
    'm3-expressive-enter',
    'm3-chip-pop',
    'm3-beam-flow',
    'status-breathe',
    'm3-ripple-expand'
  ]) {
    expect(css, `missing @keyframes ${frames}`).toContain(`@keyframes ${frames}`)
  }
  expect(css).toContain('--m3-spring-expressive: cubic-bezier(0.34, 1.56, 0.64, 1)')
  // The four materials are applied, not just declared.
  expect(css).toContain('@media (prefers-reduced-transparency: reduce)')
  expect(css).toContain('var(--gl-ring) border-box')
  expect(css).toContain('var(--gl-glass-shadow)')
  expect(css).toContain('scale: 0.98;')
})

test('the compatibility layer has its container, surface, shapes and tinted mode', () => {
  for (const cls of [
    '.glass-container',
    '.glass-surface',
    '.glass-prominent',
    '.glass-shape-capsule',
    '.glass-shape-rect',
    '.glass-shape-circle',
    '.glass-interactive'
  ]) {
    expect(css, `missing ${cls}`).toContain(cls)
  }
  expect(css).toContain("[data-glass-mode='tinted']")
  expect(css).toContain('transform calc(340ms * var(--gl-motion, 1)) var(--m3-spring-expressive)')
  for (const part of ['GlassContainer', 'GlassSurface', 'unionId', 'viewTransitionName', 'setGlassMode']) {
    expect(surface, `GlassSurface.tsx is missing ${part}`).toContain(part)
  }
})

test('reduced motion and the scroll edge effects are defined', () => {
  expect(css).toContain('@media (prefers-reduced-motion: reduce)')
  expect(css).toContain('animation-duration: 0.01ms !important')
  // Scrims, not a mask: a masked scroll container is a backdrop root and would cut the glass off from the stage.
  expect(css).toContain('.chat-edge-top')
  expect(css).toContain('.chat-edge-bottom')
  expect(css).not.toContain('mask-image: linear-gradient(\n    to bottom,\n    transparent 0,')
})
