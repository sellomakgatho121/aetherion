// Hermes's marketplace as data: the skills hub (sources, search, preview, install) and the agent-plugin
// catalog under /api/dashboard/plugins/catalog. Everything here is pure, so parsing a real answer and the
// bounded install polling can be tested without a phone. The dashboard routes are Hermes's own; the app
// only shapes what they return, and every field is optional (a route may leave one out or add one).

/** How often a skills install is checked, and how long the app keeps checking at most (12 checks). */
export const SKILL_POLL_INTERVAL_MS = 10_000
export const SKILL_POLL_LIMIT_MS = 120_000
/** The first check comes quickly (most skills install in seconds); the rest wait a full interval. */
export const SKILL_POLL_FIRST_MS = 1500
/** Plugin rows drawn at a time: the catalog is ~11 MB, so it is filtered and paged here, never re-fetched. */
export const PLUGIN_PAGE_SIZE = 40
/** Typing pauses this long before the skills hub is asked (one request, not one per keystroke). */
export const SEARCH_DEBOUNCE_MS = 450
/** Fewer characters than this in the box and the hub is not asked at all. */
export const SEARCH_MIN_CHARS = 2

export interface HubSource {
  id: string
  label: string
  available: boolean
  rateLimited: boolean
  searchable: boolean
}

export interface HubResult {
  identifier: string
  name: string
  description: string
  source: string
  trustLevel: string
  repo: string
  tags: string[]
  installed: boolean
}

export interface HubSearch {
  results: HubResult[]
  sourceCounts: Record<string, number>
  timedOut: boolean
  installed: string[]
}

export interface HubPreview {
  name: string
  description: string
  source: string
  trustLevel: string
  repo: string
  tags: string[]
  skillMd: string
  files: string[]
}

export interface PluginEntry {
  name: string
  repo: string
  sha: string
  description: string
  category: string
  tier: string
  capabilitySummary: string
  installed: boolean
  installedSha: string
  updateAvailable: boolean
  runtimeStatus: string
  catalogName: string
}

export interface PluginCatalog {
  entries: PluginEntry[]
  removed: string[]
  generatedAt: string
}

export interface InstalledSkill {
  name: string
  description: string
  category: string
  enabled: boolean
}

export interface InstalledPlugin {
  name: string
  version: string
  enabled: boolean
}

export interface PluginInstallResult {
  ok: boolean
  pluginName: string
  enabled: boolean
  activation: string
  restartRequired: boolean
  missingEnv: string[]
  knownIssues: string[]
  warnings: string[]
  consentRequired: boolean
  /** What a widened pin adds; shown to the user instead of retrying with a flag. */
  consentDelta: string[]
}

// ── defensive readers ───────────────────────────────────────

const rec = (v: unknown): Record<string, unknown> =>
  v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : {}

const text = (v: unknown): string =>
  typeof v === 'string' ? v.trim() : typeof v === 'number' && Number.isFinite(v) ? String(v) : ''

const flag = (v: unknown): boolean => v === true || v === 1 || v === 'true' || v === 'yes'

const rows = (v: unknown): unknown[] => (Array.isArray(v) ? v : [])

/** A list of names, from strings or from objects with `name` / `path` / `identifier` / `id`. */
function names(v: unknown): string[] {
  return rows(v)
    .map(x => (typeof x === 'string' ? x : text(rec(x).name) || text(rec(x).path) || text(rec(x).identifier) || text(rec(x).id)))
    .map(s => s.trim())
    .filter(Boolean)
}

const lower = (s: string) => s.trim().toLowerCase()

// ── skills hub ──────────────────────────────────────────────

export function parseSources(raw: unknown): HubSource[] {
  const list = Array.isArray(raw) ? raw : rows(rec(raw).sources)
  return list
    .map(x => {
      const r = rec(x)
      const id = text(r.id) || text(r.name)
      return {
        id,
        label: text(r.label) || text(r.name) || id,
        available: r.available == null ? true : flag(r.available),
        rateLimited: flag(r.rate_limited) || flag(r.rateLimited),
        searchable: r.searchable == null ? true : flag(r.searchable)
      }
    })
    .filter(s => !!s.id)
}

function counts(v: unknown): Record<string, number> {
  const out: Record<string, number> = {}
  if (Array.isArray(v)) {
    for (const x of v) {
      const r = rec(x)
      const key = text(r.source) || text(r.name)
      const n = Number(r.count ?? r.n)
      if (key && Number.isFinite(n)) out[key] = n
    }
    return out
  }
  for (const [k, n] of Object.entries(rec(v))) {
    const num = typeof n === 'number' ? n : typeof n === 'string' ? Number(n) : NaN
    if (Number.isFinite(num)) out[k] = num
  }
  return out
}

export function parseHubSearch(raw: unknown): HubSearch {
  const r = rec(raw)
  const installed = [...new Set(names(r.installed).map(lower))]
  const results = rows(r.results).map(x => {
    const e = rec(x)
    const name = text(e.name) || text(e.title) || text(e.identifier) || text(e.id)
    const identifier = text(e.identifier) || text(e.id) || text(e.slug) || name
    return {
      identifier,
      name: name || identifier,
      description: text(e.description) || text(e.summary),
      source: text(e.source) || text(e.source_id),
      trustLevel: text(e.trust_level) || text(e.trustLevel) || text(e.trust),
      repo: text(e.repo) || text(e.repository),
      tags: names(e.tags),
      installed: flag(e.installed) || installed.includes(lower(identifier)) || installed.includes(lower(name))
    }
  })
  return {
    results: results.filter(e => !!e.identifier),
    sourceCounts: counts(r.source_counts ?? r.sourceCounts),
    timedOut: flag(r.timed_out) || flag(r.timedOut),
    installed
  }
}

export function parsePreview(raw: unknown): HubPreview {
  const r = rec(raw)
  return {
    name: text(r.name) || text(r.identifier) || text(r.id),
    description: text(r.description) || text(r.summary),
    source: text(r.source),
    trustLevel: text(r.trust_level) || text(r.trustLevel) || text(r.trust),
    repo: text(r.repo) || text(r.repository),
    tags: names(r.tags),
    skillMd: text(r.skill_md) || text(r.skillMd) || text(r.content),
    files: names(r.files)
  }
}

export function parseInstalledSkills(raw: unknown): InstalledSkill[] {
  const list = Array.isArray(raw) ? raw : rows(rec(raw).skills)
  return list
    .map(x => {
      const r = rec(x)
      return {
        name: text(r.name),
        description: text(r.description),
        category: text(r.category) || 'general',
        enabled: r.enabled == null ? true : flag(r.enabled)
      }
    })
    .filter(s => !!s.name)
    .sort((a, b) => a.name.localeCompare(b.name))
}

export const hubSearchPath = (q: string, source = 'all', limit = 20): string =>
  `/api/skills/hub/search?q=${encodeURIComponent(q)}&source=${encodeURIComponent(source)}&limit=${limit}`

export const hubPreviewPath = (identifier: string): string => `/api/skills/hub/preview?identifier=${encodeURIComponent(identifier)}`

/** The install request: the identifier the hub search returned. Installation is asynchronous. */
export const skillInstallBody = (identifier: string): { identifier: string } => ({ identifier })

/** The install request for an agent plugin; `enable` asks for it to be on straight away. */
// Curated catalog entries are installed by catalog_name (pinned SHA); only a Git URL or owner/repo
// goes in identifier. Sending a bare catalog slug as identifier gives "Invalid plugin identifier".
export const pluginInstallBody = (identifier: string): { identifier: string; catalog_name?: string; enable: boolean } =>
  /^[A-Za-z0-9._-]+$/.test(identifier)
    ? { identifier: '', catalog_name: identifier, enable: true }
    : { identifier, enable: true }

/** `/api/dashboard/agent-plugins/<name>` for enable, disable, update and remove. */
export const pluginPath = (name: string, action = ''): string =>
  `/api/dashboard/agent-plugins/${encodeURIComponent(name)}${action ? `/${action}` : ''}`

// ── install polling ─────────────────────────────────────────

export type PollVerdict = 'installed' | 'wait' | 'timeout'

/** Whether an asynchronous install has shown up in the installed list yet, or the wait is over. */
export function pollVerdict(startedAt: number, now: number, installed: string[], target: string): PollVerdict {
  const want = lower(target)
  if (want && installed.some(n => lower(n) === want)) return 'installed'
  if (now - startedAt >= SKILL_POLL_LIMIT_MS) return 'timeout'
  return 'wait'
}

/** The next wait, shortened so the last check never falls past the two-minute bound. */
export function nextPollDelay(startedAt: number, now: number): number {
  return Math.max(0, Math.min(SKILL_POLL_INTERVAL_MS, SKILL_POLL_LIMIT_MS - (now - startedAt)))
}

/** The typed name matches exactly (the confirmation before a skill or plugin install runs code). */
export const typedNameOk = (typed: string, name: string): boolean => !!name.trim() && typed.trim() === name

// ── agent-plugin catalog ────────────────────────────────────

export function parseCatalog(raw: unknown): PluginCatalog {
  const r = rec(raw)
  const entries = rows(r.entries).map(e => {
    const row = rec(e)
    return {
      name: text(row.name),
      repo: text(row.repo),
      sha: text(row.sha),
      description: text(row.description),
      category: text(row.category),
      tier: text(row.tier),
      capabilitySummary: text(row.capability_summary) || text(row.capabilitySummary),
      installed: flag(row.installed),
      installedSha: text(row.installed_sha) || text(row.installedSha),
      updateAvailable: flag(row.update_available) || flag(row.updateAvailable),
      runtimeStatus: text(row.runtime_status) || text(row.runtimeStatus),
      catalogName: text(row.catalog_name) || text(row.catalogName)
    }
  })
  return {
    entries: entries.filter(e => !!e.name),
    removed: names(r.removed),
    generatedAt: text(r.generated_at) || text(r.generatedAt)
  }
}

export function parseInstalledPlugins(raw: unknown): InstalledPlugin[] {
  const list = Array.isArray(raw) ? raw : rows(rec(raw).plugins)
  return list
    .map(x => {
      if (typeof x === 'string') return { name: x, version: '', enabled: true }
      const r = rec(x)
      return { name: text(r.name) || text(r.key), version: text(r.version), enabled: r.enabled == null ? true : flag(r.enabled) }
    })
    .filter(p => !!p.name)
    .sort((a, b) => a.name.localeCompare(b.name))
}

function activationText(v: unknown): string {
  if (typeof v === 'string') return v.trim()
  if (v && typeof v === 'object' && !Array.isArray(v)) {
    return Object.entries(v as Record<string, unknown>)
      .map(([k, x]) => `${k}: ${Array.isArray(x) ? x.map(String).join(', ') : String(x)}`.trim())
      .filter(s => !s.endsWith(':'))
      .join(' · ')
  }
  return ''
}

function deltaLines(v: unknown): string[] {
  if (Array.isArray(v)) return names(v)
  return Object.entries(rec(v))
    .map(([k, x]) => `${k}: ${Array.isArray(x) ? x.map(String).join(', ') : String(x)}`)
    .filter(s => !s.endsWith(': undefined'))
}

export function parsePluginInstall(raw: unknown): PluginInstallResult {
  const r = rec(raw)
  const consentRequired = flag(r.consent_required) || flag(r.consentRequired) || text(r.status) === 'consent_required'
  const delta = [...deltaLines(r.delta), ...names(r.delta_lines), ...names(r.deltaLines)]
  return {
    ok: flag(r.ok),
    pluginName: text(r.plugin_name) || text(r.pluginName) || text(r.name),
    enabled: flag(r.enabled),
    activation: activationText(r.activation),
    restartRequired: flag(r.restart_required) || flag(r.restartRequired),
    missingEnv: names(r.missing_env),
    knownIssues: names(r.known_issues),
    warnings: names(r.warnings),
    consentRequired,
    consentDelta: [...new Set(delta)]
  }
}

/** How a catalog entry reads when the user has not installed it yet. */
export function pluginValue(e: PluginEntry): string {
  if (e.installed) return e.updateAvailable ? 'Update' : 'Installed'
  return e.tier || e.category || ''
}

export function pluginCategories(entries: PluginEntry[]): string[] {
  return [...new Set(entries.map(e => e.category).filter(Boolean))].sort((a, b) => a.localeCompare(b))
}

export function filterPlugins(entries: PluginEntry[], q: string, category: string, onlyInstalled: boolean): PluginEntry[] {
  const needle = q.trim().toLowerCase()
  return entries.filter(e => {
    if (onlyInstalled && !e.installed) return false
    if (category && e.category !== category) return false
    if (!needle) return true
    return [e.name, e.repo, e.description, e.capabilitySummary, e.category].some(v => v.toLowerCase().includes(needle))
  })
}

/** The catalogue sliced for display; the full list stays in memory, so "Show more" is instant. */
export const pageOf = <T,>(list: T[], shown: number): T[] => list.slice(0, Math.max(0, shown))

export const shortSha = (sha: string): string => sha.trim().slice(0, 10)
