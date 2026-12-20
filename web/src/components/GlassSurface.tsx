// The Liquid Glass compatibility layer: iOS 26's GlassContainer / GlassSurface patterns in CSS.
// A container owns one stacking context so its pieces can share a backdrop; a surface is one pane of glass.
// Every value comes from the --lg-* tokens in styles.css (neutral by default), so themes and the tinted mode
// only swap variables.
import { createElement, type CSSProperties, type HTMLAttributes, type ReactNode } from 'react'

export type GlassVariant = 'regular' | 'prominent'
export type GlassShape = 'capsule' | 'rect' | 'circle'
export type GlassTint = 'primary' | 'secondary' | 'tertiary'

export type GlassMode = 'default' | 'tinted'

export type GlassContainerProps = HTMLAttributes<HTMLElement> & {
  /** Distance between sibling surfaces. It reaches the CSS as --lg-spacing; smaller values read as one merged pane. */
  spacing?: number
  as?: 'div' | 'section' | 'header' | 'footer' | 'main'
  children?: ReactNode
}

export function GlassContainer({ spacing = 8, as = 'div', className = '', style, children, ...rest }: GlassContainerProps) {
  const s: CSSProperties = { ...style }
  ;(s as Record<string, unknown>)['--lg-spacing'] = `${spacing}px`
  return createElement(
    as,
    { ...rest, className: `glass-container${className ? ` ${className}` : ''}`, style: s, 'data-glass-container': '' },
    children
  )
}

export type GlassSurfaceProps = HTMLAttributes<HTMLElement> & {
  as?: 'div' | 'button' | 'span' | 'section' | 'header' | 'footer' | 'form'
  variant?: GlassVariant
  tint?: GlassTint
  shape?: GlassShape
  /** Corner radius in px; it reaches the CSS as --lg-radius. Omit to keep the element's own radius. */
  radius?: number
  interactive?: boolean
  /** Sibling surfaces with the same unionId and namespace morph into each other through a view transition when the
   *  browser supports it; elsewhere they simply cross-fade (the transform/opacity fallback). */
  unionId?: string
  namespace?: string
  children?: ReactNode
}

export function GlassSurface({
  as = 'div',
  variant = 'regular',
  tint,
  shape,
  radius,
  interactive,
  unionId,
  namespace = 'glass',
  className = '',
  style,
  children,
  ...rest
}: GlassSurfaceProps) {
  const cls = [
    'glass-surface',
    `glass-${variant}`,
    shape ? `glass-shape-${shape}` : '',
    interactive ? 'glass-interactive' : '',
    className
  ]
    .filter(Boolean)
    .join(' ')
  const s: CSSProperties = { ...style }
  if (radius != null) (s as Record<string, unknown>)['--lg-radius'] = `${radius}px`
  if (unionId) (s as Record<string, unknown>).viewTransitionName = `${namespace}-${unionId}`
  return createElement(
    as,
    {
      ...rest,
      className: cls,
      style: s,
      'data-glass-variant': variant,
      ...(tint ? { 'data-tint': tint } : {}),
      ...(shape ? { 'data-glass-shape': shape } : {}),
      ...(interactive ? { 'data-glass-interactive': '' } : {}),
      ...(unionId ? { 'data-union-id': unionId, 'data-glass-namespace': namespace } : {})
    },
    children
  )
}

/** Switch the tinted glass mode on the app root. Both modes follow the root tokens (and any linked skin). */
export function setGlassMode(mode: GlassMode): void {
  const root = document.querySelector('.app') || document.documentElement
  root.setAttribute('data-glass-mode', mode)
}
