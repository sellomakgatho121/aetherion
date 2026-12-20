// Marketplace: Hermes's skills hub (search, preview, install) and its agent-plugin catalog, in one screen.
// Everything goes through the dashboard's own routes with the shared `api()` helper: `/api/skills/hub/*`,
// `/api/dashboard/plugins/catalog` and `/api/dashboard/agent-plugins/*`. The catalog is fetched once per open
// and filtered and paged here; installing a skill is asynchronous, so it is checked after 1.5 s and then
// every 10 s for two minutes at most.
import { useEffect, useMemo, useRef, useState } from 'react'
import { api } from '../api'
import { haptic } from '../bridge'
import { confirmDialog, promptDialog } from '../dialog'
import { errText } from '../gateway'
import { setState, toast, useStore } from '../store'
import {
  PLUGIN_PAGE_SIZE,
  SEARCH_DEBOUNCE_MS,
  SEARCH_MIN_CHARS,
  SKILL_POLL_FIRST_MS,
  filterPlugins,
  hubPreviewPath,
  hubSearchPath,
  nextPollDelay,
  pageOf,
  parseCatalog,
  parseHubSearch,
  parseInstalledPlugins,
  parseInstalledSkills,
  parsePluginInstall,
  parsePreview,
  parseSources,
  pluginCategories,
  pluginInstallBody,
  pluginPath,
  pluginValue,
  pollVerdict,
  shortSha,
  skillInstallBody,
  typedNameOk,
  type HubResult,
  type PluginEntry,
  type PluginInstallResult
} from '../marketplace'
import { ScreenShell, Sheet, Status, useLoader } from './Screens'
import { Markdown } from './Markdown'
import { Row, Section, Segmented, SelectRow, ToggleRow } from './ui'

type Tab = 'skills' | 'plugins' | 'connectors'

export function MarketplaceScreen() {
  const [tab, setTab] = useState<Tab>('skills')
  // A tab stays mounted once it has been opened: the plugin catalog is 11 MB and must not be fetched again
  // just because the user looked at the skills first.
  const [seen, setSeen] = useState<Record<Tab, boolean>>({ skills: true, plugins: false, connectors: false })
  useEffect(() => {
    setSeen(s => (s[tab] ? s : { ...s, [tab]: true }))
  }, [tab])
  const pane = (t: Tab) => ({ display: tab === t ? undefined : 'none' })
  return (
    <ScreenShell title="Marketplace">
      <Segmented
        options={[
          { value: 'skills', label: 'Skills' },
          { value: 'plugins', label: 'Plugins' },
          { value: 'connectors', label: 'Connectors' }
        ]}
        value={tab}
        onChange={setTab}
      />
      {seen.skills && (
        <div style={pane('skills')}>
          <SkillsTab />
        </div>
      )}
      {seen.plugins && (
        <div style={pane('plugins')}>
          <PluginsTab />
        </div>
      )}
      {seen.connectors && (
        <div style={pane('connectors')}>
          <ConnectorsPointer />
        </div>
      )}
    </ScreenShell>
  )
}

// ── skills ──────────────────────────────────────────────────

function SkillsTab() {
  const profile = useStore(s => s.profile)
  const [q, setQ] = useState('')
  const [term, setTerm] = useState('')
  const [source, setSource] = useState('all')
  const [preview, setPreview] = useState<HubResult | null>(null)
  const [installedRev, setInstalledRev] = useState(0)

  // One request per pause in typing, not one per keystroke.
  useEffect(() => {
    const timer = setTimeout(() => setTerm(q.trim()), SEARCH_DEBOUNCE_MS)
    return () => clearTimeout(timer)
  }, [q])

  const sources = useLoader(() => api<unknown>('GET', '/api/skills/hub/sources').then(parseSources), [profile])
  const search = useLoader(
    () => (term.length >= SEARCH_MIN_CHARS ? api<unknown>('GET', hubSearchPath(term, source)).then(parseHubSearch) : Promise.resolve(null)),
    [term, source, profile]
  )
  const installed = useLoader(() => api<unknown>('GET', '/api/skills').then(parseInstalledSkills), [profile, installedRev])

  const sourceOptions = useMemo(
    () => [
      { value: 'all', label: 'All sources', sub: 'Every source Hermes can search' },
      ...(sources.data || []).map(s => ({
        value: s.id,
        label: s.label,
        sub: !s.available ? 'Not available right now' : s.rateLimited ? 'Rate limited' : s.searchable ? undefined : 'Not searchable'
      }))
    ],
    [sources.data]
  )
  const listed = useMemo(() => {
    const needle = term.toLowerCase()
    return (installed.data || []).filter(s => !needle || s.name.toLowerCase().includes(needle) || s.description.toLowerCase().includes(needle))
  }, [installed.data, term])
  const results = search.data?.results || []
  const waiting = term.length >= SEARCH_MIN_CHARS && search.loading

  return (
    <>
      <label className="set-search">
        <span aria-hidden="true">🔍</span>
        <input placeholder="Search skills (e.g. pdf, git)" value={q} onChange={e => setQ(e.target.value)} autoCapitalize="none" autoCorrect="off" spellCheck={false} />
        {q !== '' && (
          <button className="set-search-clear" aria-label="Clear" onClick={() => setQ('')}>
            ✕
          </button>
        )}
      </label>
      <Section title="Sources" footer="Where Hermes looks. A source that is rate limited or off is skipped.">
        <SelectRow title="Search in" icon="🗂" tone="blue" options={sourceOptions} value={source} onChange={setSource} />
        {sources.error && <div className="notice notice-error">{sources.error}</div>}
        {!sources.error && (sources.data || []).some(s => !s.available || s.rateLimited) && (
          <div className="dim small pad">Some sources are unavailable right now; results come from the rest.</div>
        )}
      </Section>
      <Section title="Results" footer="Tap a skill to read what it does before installing it.">
        <Status
          loading={waiting}
          error={search.error}
          empty={!search.error && results.length === 0}
          emptyText={term.length < SEARCH_MIN_CHARS ? 'Type at least two characters to search.' : `Nothing matches “${term}”.`}
          onRetry={search.reload}
        />
        {search.data?.timedOut && <div className="notice notice-warn">A source took too long, so results may be missing some skills.</div>}
        {results.map(r => (
          <Row
            key={r.identifier}
            icon="✦"
            tone={r.installed ? 'green' : 'gold'}
            title={r.name}
            sub={r.description || r.repo || 'No description'}
            value={r.installed ? 'Installed' : r.source}
            chevron
            onClick={() => setPreview(r)}
          />
        ))}
      </Section>
      <Section title="Installed on this phone" footer="A skill Hermes has on this phone. Manage it under Aetherion → Skills.">
        <Status loading={installed.loading} error={installed.error} empty={!installed.loading && !installed.error && listed.length === 0} emptyText="No skills installed yet." onRetry={installed.reload} />
        {listed.slice(0, 40).map(s => (
          <Row key={s.name} icon="✦" tone="gray" title={s.name} sub={s.description || s.category} value={s.enabled ? undefined : 'Off'} />
        ))}
        {listed.length > 40 && <div className="dim small pad">{`${listed.length - 40} more; narrow the search to see them.`}</div>}
      </Section>
      {preview && <SkillPreviewSheet item={preview} onClose={() => setPreview(null)} onInstalled={() => setInstalledRev(n => n + 1)} />}
    </>
  )
}

type InstallPhase =
  | { state: 'idle' }
  | { state: 'installing'; text: string }
  | { state: 'done'; text: string }
  | { state: 'timeout'; text: string }
  | { state: 'error'; text: string }

function SkillPreviewSheet({ item, onClose, onInstalled }: { item: HubResult; onClose: () => void; onInstalled: () => void }) {
  const profile = useStore(s => s.profile)
  const view = useLoader(() => api<unknown>('GET', hubPreviewPath(item.identifier)).then(parsePreview), [item.identifier, profile])
  const name = view.data?.name || item.name
  const [phase, setPhase] = useState<InstallPhase>({ state: 'idle' })
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  const cancelled = useRef(false)

  // Closing the sheet (or leaving the screen) stops the checks; nothing keeps running in the background.
  useEffect(() => {
    cancelled.current = false
    return () => {
      cancelled.current = true
      clearTimeout(timer.current)
    }
  }, [])

  /** Asks every 10 s for up to two minutes whether the skill has appeared in the installed list. */
  const check = (target: string, startedAt: number) => {
    const tick = async () => {
      if (cancelled.current) return
      let list: string[] = []
      try {
        list = parseInstalledSkills(await api<unknown>('GET', '/api/skills')).map(s => s.name)
      } catch {
        /* Hermes busy: the next check asks again, still inside the two minutes */
      }
      if (cancelled.current) return
      const verdict = pollVerdict(startedAt, Date.now(), list, target)
      if (verdict === 'installed') {
        setPhase({ state: 'done', text: `${target} is installed.` })
        toast(`${target} installed`)
        onInstalled()
        return
      }
      if (verdict === 'timeout') {
        setPhase({ state: 'timeout', text: 'That is taking longer than two minutes. Aetherion may still finish; check Installed in a moment.' })
        onInstalled()
        return
      }
      timer.current = setTimeout(tick, nextPollDelay(startedAt, Date.now()))
    }
    timer.current = setTimeout(tick, SKILL_POLL_FIRST_MS)
  }

  const install = async () => {
    const typed = await promptDialog({
      title: `Install ${name}?`,
      message: 'A skill can run commands on this phone. Type its name to confirm.',
      placeholder: name,
      match: name,
      confirmLabel: 'Install',
      icon: '✦'
    })
    if (typed == null || !typedNameOk(typed, name)) return
    haptic()
    setPhase({ state: 'installing', text: 'Aetherion is installing it on the phone…' })
    let target = name
    try {
      const r = await api<{ ok?: boolean; name?: string; detail?: string }>('POST', '/api/skills/hub/install', skillInstallBody(item.identifier))
      if (r?.ok === false) throw new Error(r.detail || 'Aetherion refused the install.')
      if (r?.name) target = r.name
    } catch (e) {
      setPhase({ state: 'error', text: errText(e) })
      return
    }
    check(target, Date.now())
  }

  const busy = phase.state === 'installing'
  return (
    <Sheet title={name} onClose={onClose}>
      <div className="sheet-scroll">
        <div className="dim small pad">{view.data?.description || item.description || 'No description'}</div>
        <Section>
          <Row title="Source" value={view.data?.source || item.source || '—'} />
          {(view.data?.trustLevel || item.trustLevel) && <Row title="Trust" value={view.data?.trustLevel || item.trustLevel} />}
          {(view.data?.repo || item.repo) && <Row title="Repository" sub={<span className="mono small">{view.data?.repo || item.repo}</span>} />}
          {(view.data?.tags.length || 0) > 0 && <Row title="Tags" sub={view.data!.tags.join(' · ')} />}
        </Section>
        <Status loading={view.loading} error={view.error} empty={!view.loading && !view.error && !view.data?.skillMd} emptyText="This skill has no description saved." onRetry={view.reload} />
        {view.data?.files.length ? (
          <Section title="Files">
            {view.data.files.slice(0, 30).map(f => (
              <Row key={f} title={<span className="mono small">{f}</span>} />
            ))}
          </Section>
        ) : null}
        {view.data?.skillMd ? (
          <div className="canvas-md">
            <Markdown text={view.data.skillMd} />
          </div>
        ) : null}
        {phase.state !== 'idle' && (
          <div className={`notice${phase.state === 'error' ? ' notice-error' : phase.state === 'timeout' ? ' notice-warn' : ''}`}>{phase.text}</div>
        )}
        {item.installed && phase.state === 'idle' && <div className="notice">Already installed on this phone.</div>}
      </div>
      <div className="sheet-actions">
        <button className="btn" disabled={busy} onClick={onClose}>
          Close
        </button>
        {!item.installed && phase.state !== 'done' && (
          <button className="btn primary" disabled={busy || !name} onClick={install}>
            {phase.state === 'error' || phase.state === 'timeout' ? 'Try again' : 'Install'}
          </button>
        )}
      </div>
    </Sheet>
  )
}

// ── plugins ─────────────────────────────────────────────────

function PluginsTab() {
  const profile = useStore(s => s.profile)
  const [q, setQ] = useState('')
  const [category, setCategory] = useState('')
  const [onlyInstalled, setOnlyInstalled] = useState(false)
  const [shown, setShown] = useState(PLUGIN_PAGE_SIZE)
  const [pick, setPick] = useState<PluginEntry | null>(null)
  const [patched, setPatched] = useState<Record<string, Partial<PluginEntry>>>({})
  const [rev, setRev] = useState(0)

  // The catalog answer is ~11 MB: one request per screen open, then everything is filtered here.
  const catalog = useLoader(() => api<unknown>('GET', '/api/dashboard/plugins/catalog', undefined, { profile: false }).then(parseCatalog), [profile])
  const installed = useLoader(() => api<unknown>('GET', '/api/dashboard/plugins', undefined, { profile: false }).then(parseInstalledPlugins), [profile, rev])
  const entries = useMemo(() => {
    const base = catalog.data?.entries || []
    return base.map(e => (patched[e.name] ? { ...e, ...patched[e.name] } : e))
  }, [catalog.data, patched])
  const categories = useMemo(() => pluginCategories(entries), [entries])
  const list = useMemo(() => filterPlugins(entries, q, category, onlyInstalled), [entries, q, category, onlyInstalled])
  const enabledOf = (name: string): boolean | null => installed.data?.find(p => p.name === name)?.enabled ?? null

  useEffect(() => setShown(PLUGIN_PAGE_SIZE), [q, category, onlyInstalled])

  const categoryOptions = useMemo(
    () => [{ value: '', label: 'All categories' }, ...categories.map(c => ({ value: c, label: c }))],
    [categories]
  )
  const changed = (name: string, patch: Partial<PluginEntry>) => {
    setPatched(p => ({ ...p, [name]: { ...p[name], ...patch } }))
    setRev(n => n + 1)
  }

  return (
    <>
      <label className="set-search">
        <span aria-hidden="true">🔍</span>
        <input placeholder="Search plugins (e.g. kanban, memory)" value={q} onChange={e => setQ(e.target.value)} autoCapitalize="none" autoCorrect="off" spellCheck={false} />
        {q !== '' && (
          <button className="set-search-clear" aria-label="Clear" onClick={() => setQ('')}>
            ✕
          </button>
        )}
      </label>
      <Section>
        <SelectRow title="Category" icon="🗂" tone="blue" options={categoryOptions} value={category} onChange={setCategory} placeholder="All categories" />
        <ToggleRow title="Installed only" sub="Hide everything this phone does not have" on={onlyInstalled} onChange={setOnlyInstalled} />
      </Section>
      {(installed.data?.length || 0) > 0 && (
        <Section title="Installed agent plugins">
          {installed.data!.map(p => (
            <Row key={p.name} icon="🧩" tone="green" title={p.name} sub={p.version ? `version ${p.version}` : undefined} value={p.enabled ? undefined : 'Off'} />
          ))}
        </Section>
      )}
      <Section title={catalog.data ? `Catalog · ${list.length}` : 'Catalog'} footer="A plugin adds tools Aetherion can use. Installing one runs code on this phone.">
        <Status loading={catalog.loading} error={catalog.error} empty={!catalog.loading && !catalog.error && list.length === 0} emptyText={catalog.data ? 'Nothing matches.' : 'The catalog is empty.'} onRetry={catalog.reload} />
        {installed.error && <div className="notice notice-warn">{`Installed list: ${installed.error}`}</div>}
        {pageOf(list, shown).map(e => (
          <Row
            key={e.name}
            icon="🧩"
            tone={e.updateAvailable ? 'gold' : e.installed ? 'green' : 'gray'}
            title={e.name}
            sub={e.description || e.capabilitySummary || e.repo || 'No description'}
            value={pluginValue(e)}
            chevron
            onClick={() => setPick(e)}
          />
        ))}
        {list.length > shown && (
          <Row icon="＋" tone="blue" title="Show more" sub={`${list.length - shown} more`} onClick={() => setShown(n => n + PLUGIN_PAGE_SIZE)} />
        )}
      </Section>
      <div className="dim small pad">The catalog is read once when this screen opens; searching and paging stay on the phone.</div>
      {pick && <PluginSheet entry={pick} enabled={enabledOf(pick.name)} onClose={() => setPick(null)} onChanged={changed} />}
    </>
  )
}

function PluginSheet({ entry, enabled, onClose, onChanged }: { entry: PluginEntry; enabled: boolean | null; onClose: () => void; onChanged: (name: string, patch: Partial<PluginEntry>) => void }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [result, setResult] = useState<PluginInstallResult | null>(null)
  const [installed, setInstalled] = useState(entry.installed)
  const [update, setUpdate] = useState(entry.updateAvailable)
  const [on, setOn] = useState<boolean | null>(enabled)
  const name = entry.name

  const install = async () => {
    const identifier = entry.catalogName || entry.name
    const typed = await promptDialog({
      title: `Install ${name}?`,
      message: 'A plugin runs code inside Aetherion on this phone. Type its name to confirm.',
      placeholder: name,
      match: name,
      confirmLabel: 'Install',
      icon: '🧩'
    })
    if (typed == null || !typedNameOk(typed, name)) return
    haptic()
    setBusy(true)
    setError('')
    try {
      const r = parsePluginInstall(await api<unknown>('POST', '/api/dashboard/agent-plugins/install', pluginInstallBody(identifier)))
      setResult(r)
      if (r.ok && !r.consentRequired) {
        setInstalled(true)
        setOn(true)
        toast(`${r.pluginName || name} installed`)
        onChanged(name, { installed: true })
      }
    } catch (e) {
      setError(errText(e))
    } finally {
      setBusy(false)
    }
  }

  const act = async (action: 'enable' | 'disable' | 'update', done: string) => {
    setBusy(true)
    setError('')
    haptic()
    try {
      const r = parsePluginInstall(await api<unknown>('POST', pluginPath(name, action), {}))
      setResult(r)
      if (!r.ok) {
        setError('Aetherion did not report success.')
        return
      }
      if (action === 'update') setUpdate(false)
      if (action !== 'update') setOn(action === 'enable')
      toast(done)
      onChanged(name, action === 'update' ? { updateAvailable: false } : {})
    } catch (e) {
      setError(errText(e))
    } finally {
      setBusy(false)
    }
  }

  const remove = () =>
    void confirmDialog({
      title: `Remove ${name}?`,
      message: 'The plugin is deleted from this phone. Its settings are kept.',
      confirmLabel: 'Remove',
      danger: true
    }).then(async ok => {
      if (!ok) return
      setBusy(true)
      setError('')
      try {
        await api('DELETE', pluginPath(name))
        toast(`${name} removed`)
        setInstalled(false)
        setOn(null)
        onChanged(name, { installed: false, updateAvailable: false })
        onClose()
      } catch (e) {
        setError(errText(e))
      } finally {
        setBusy(false)
      }
    })

  return (
    <Sheet title={name} onClose={onClose}>
      <div className="sheet-scroll">
        <div className="dim small pad">{entry.description || entry.capabilitySummary || 'No description'}</div>
        <Section>
          {entry.repo && <Row title="Repository" sub={<span className="mono small">{entry.repo}</span>} />}
          {entry.sha && <Row title="Version" sub={<span className="mono small">{shortSha(entry.sha)}</span>} />}
          {entry.category && <Row title="Category" value={entry.category} />}
          {entry.tier && <Row title="Tier" value={entry.tier} />}
          {entry.runtimeStatus && <Row title="Runtime" value={entry.runtimeStatus} />}
          {installed && entry.installedSha && <Row title="Installed version" sub={<span className="mono small">{shortSha(entry.installedSha)}</span>} />}
          {entry.capabilitySummary && <Row title="What it can do" sub={entry.capabilitySummary} />}
        </Section>
        {result && (
          <Section title="What Aetherion did">
            {result.activation && <Row title="Activation" sub={result.activation} />}
            {result.restartRequired && <div className="notice notice-warn">Restart Aetherion to finish turning it on.</div>}
            {result.missingEnv.length > 0 && <div className="notice notice-warn">{`Needs: ${result.missingEnv.join(', ')}`}</div>}
            {result.knownIssues.map(i => (
              <div key={i} className="notice notice-warn">{i}</div>
            ))}
            {result.warnings.map(w => (
              <div key={w} className="notice notice-warn">{w}</div>
            ))}
            {result.consentRequired && (
              <div className="notice notice-warn">
                <div>Nothing has changed yet: this version adds capabilities Aetherion needs your OK for.</div>
                {result.consentDelta.map(l => (
                  <div key={l} className="mono small">{l}</div>
                ))}
              </div>
            )}
          </Section>
        )}
        {error && <div className="notice notice-error">{error}</div>}
      </div>
      <div className="sheet-actions">
        {installed && (
          <button className="btn danger" disabled={busy} onClick={remove}>
            Remove
          </button>
        )}
        {installed && on !== false && (
          <button className="btn" disabled={busy} onClick={() => act('disable', `${name} off`)}>
            Turn off
          </button>
        )}
        {installed && on === false && (
          <button className="btn" disabled={busy} onClick={() => act('enable', `${name} on`)}>
            Turn on
          </button>
        )}
        {installed && update && (
          <button className="btn" disabled={busy} onClick={() => act('update', `${name} updated`)}>
            Update
          </button>
        )}
        {!installed && (
          <button className="btn primary" disabled={busy} onClick={install}>
            Install
          </button>
        )}
      </div>
    </Sheet>
  )
}

// ── connectors (a pointer, not a copy) ──────────────────────

function ConnectorsPointer() {
  const open = () => {
    haptic()
    setState({ screen: 'settings', screenBack: 'marketplace' })
  }
  return (
    <>
      <Section title="Connectors" footer="Marketplace adds skills and plugins. MCP servers and service keys stay under Settings → Connectors.">
        <Row icon="🔌" tone="teal" title="Apps and services (MCP)" sub="Servers, their tools and account sign-ins" chevron onClick={open} />
        <Row icon="🔑" tone="blue" title="Tools and keys" sub="Web search, Home Assistant and other services" chevron onClick={open} />
        <Row icon="🧰" tone="purple" title="Keys for skills" sub="Saved in the bot’s .env" chevron onClick={open} />
      </Section>
      <div className="dim small pad">Settings → Connectors has the full list. Back returns here.</div>
    </>
  )
}
