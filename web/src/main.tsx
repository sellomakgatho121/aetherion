import './secure-bridge' // first: takes the native bridge key before anything else can use the bridge
import { createRoot } from 'react-dom/client'
import { App } from './App'
import './share'
import './notif-answer'
import './styles.css'
import { applyTheme, savedTheme } from './theme'
import { applyGlassIntensity, loadGlassIntensity } from './glass-settings'
import { bootMark } from './boot'
import { openFirstRun } from './components/Setup'
import { startStats } from './stats'
import { startAppLog } from './applog'
import { startRemoteBlock } from './phone-data-taint'

bootMark('script')
startAppLog()

// Direction hint for the neutral card morph (Goat-style capsule edges). One passive listener,
// cleared shortly after scrolling stops: no loop, no wake lock, no colour change.
let scrollY = 0
let scrollClear: ReturnType<typeof setTimeout> | null = null
document.addEventListener('scroll', event => {
  const target = event.target as HTMLElement | Document | null
  const y = target === document ? window.scrollY : (target as HTMLElement)?.scrollTop ?? 0
  if (y === scrollY) return
  const el = document.documentElement
  el.dataset.scrollDir = y > scrollY ? 'down' : 'up'
  scrollY = y
  if (scrollClear) clearTimeout(scrollClear)
  scrollClear = setTimeout(() => { delete el.dataset.scrollDir }, 160)
}, { passive: true, capture: true })
startRemoteBlock() // tell the shell whether the chat on screen has read phone data (it starts every page load blocked)

applyTheme(savedTheme())
applyGlassIntensity(loadGlassIntensity()) // a cold start must honour the saved Glass & motion, not CSS defaults until Appearance is opened
openFirstRun() // a fresh install starts in the setup flow, not in a chat waiting for a Hermes that isn't installed

createRoot(document.getElementById('root')!).render(<App />)
startStats()
;(window as unknown as { __hmRan?: boolean }).__hmRan = true // index.html shows an "update WebView" note without it
