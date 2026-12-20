// The marketplace's data handling: hub sources, search and preview answers, the plugin catalog and its filters,
// the install requests, and the two-minute bound on checking an asynchronous install.
import { expect, test } from 'vitest'
import {
  PLUGIN_PAGE_SIZE,
  SKILL_POLL_FIRST_MS,
  SKILL_POLL_INTERVAL_MS,
  SKILL_POLL_LIMIT_MS,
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
  typedNameOk
} from './marketplace'

test('sources: a missing field never breaks the row', () => {
  expect(parseSources({ sources: [{ id: 'all', label: 'All sources', available: true, searchable: true }, { id: 'github', label: 'GitHub', available: false, rate_limited: true }] })).toEqual([
    { id: 'all', label: 'All sources', available: true, rateLimited: false, searchable: true },
    { id: 'github', label: 'GitHub', available: false, rateLimited: true, searchable: true }
  ])
  expect(parseSources({ sources: [{ label: 'no id' }, null, 'junk'] })).toEqual([])
  expect(parseSources(null)).toEqual([])
})

test('search: identifiers fall back, installed matches by identifier or name, counts accept both shapes', () => {
  const r = parseHubSearch({
    results: [
      { name: 'pdf-tools', description: 'Read PDFs', source: 'github', trust_level: 'verified', tags: ['docs'] },
      { id: 'acme/skill', name: 'acme', installed: true },
      { slug: 'only-slug', title: 'Only slug' },
      { description: 'no name at all' }
    ],
    source_counts: { github: 2, local: 0 },
    installed: ['PDF-TOOLS']
  })
  expect(r.results.map(x => x.identifier)).toEqual(['pdf-tools', 'acme/skill', 'only-slug'])
  expect(r.results[0]).toMatchObject({ name: 'pdf-tools', source: 'github', trustLevel: 'verified', tags: ['docs'], installed: true })
  expect(r.results[1].installed).toBe(true)
  expect(r.sourceCounts).toEqual({ github: 2, local: 0 })
  expect(r.installed).toEqual(['pdf-tools'])
  expect(parseHubSearch({ results: [], source_counts: [{ source: 'github', count: 3 }] }).sourceCounts).toEqual({ github: 3 })
  expect(parseHubSearch(undefined)).toEqual({ results: [], sourceCounts: {}, timedOut: false, installed: [] })
})

test('preview: the skill document and file names survive unknown shapes', () => {
  expect(parsePreview({ name: 'pdf-tools', skill_md: '# PDF', files: ['SKILL.md', { path: 'scripts/run.py' }], tags: ['docs'] })).toEqual({
    name: 'pdf-tools',
    description: '',
    source: '',
    trustLevel: '',
    repo: '',
    tags: ['docs'],
    skillMd: '# PDF',
    files: ['SKILL.md', 'scripts/run.py']
  })
  expect(parsePreview({})['name']).toBe('')
})

test('installed skills: an object wrapper and a bare array both work, enabled defaults on', () => {
  const list = parseInstalledSkills({ skills: [{ name: 'b', enabled: false }, { name: 'a' }] })
  expect(list).toEqual([
    { name: 'a', description: '', category: 'general', enabled: true },
    { name: 'b', description: '', category: 'general', enabled: false }
  ])
  expect(parseInstalledSkills([{ name: 'c', category: 'docs' }])[0].category).toBe('docs')
  expect(parseInstalledSkills('nonsense')).toEqual([])
})

test('catalog: a field that is missing stays empty and one bad entry is skipped', () => {
  const c = parseCatalog({
    entries: [
      { name: 'kanban', repo: 'x/kanban', sha: 'abcdef1234567890', category: 'work', tier: 'community', update_available: true, installed: true, installed_sha: 'zzz' },
      { name: 'no-fields' },
      { repo: 'no/name' }
    ],
    removed: ['gone', { name: 'older' }],
    generated_at: '2026-12-10T00:00:00Z'
  })
  expect(c.entries).toHaveLength(2)
  expect(c.entries[0]).toMatchObject({ name: 'kanban', updateAvailable: true, installed: true, installedSha: 'zzz', capabilitySummary: '' })
  expect(c.entries[1]).toMatchObject({ name: 'no-fields', installed: false })
  expect(c.removed).toEqual(['gone', 'older'])
  expect(c.generatedAt).toBe('2026-12-10T00:00:00Z')
  expect(parseCatalog(null)).toEqual({ entries: [], removed: [], generatedAt: '' })
})

test('catalog filters and paging are local', () => {
  const e = (name: string, category: string, installed = false, description = '') => ({
    name, repo: `r/${name}`, sha: '', description, category, tier: 'community', capabilitySummary: '',
    installed, installedSha: '', updateAvailable: false, runtimeStatus: '', catalogName: ''
  })
  const all = [e('alpha', 'work'), e('beta', 'media', true, 'reads PDFs'), e('gamma', 'work')]
  expect(filterPlugins(all, 'pdf', '', false).map(x => x.name)).toEqual(['beta'])
  expect(filterPlugins(all, '', 'work', false).map(x => x.name)).toEqual(['alpha', 'gamma'])
  expect(filterPlugins(all, '', '', true).map(x => x.name)).toEqual(['beta'])
  expect(pluginCategories(all)).toEqual(['media', 'work'])
  expect(pageOf(all, 2)).toHaveLength(2)
  expect(pageOf(all, PLUGIN_PAGE_SIZE)).toHaveLength(3)
  expect(pluginValue(all[0])).toBe('community')
  expect(pluginValue(all[1])).toBe('Installed')
  expect(shortSha(' 0123456789abcdef ')).toBe('0123456789')
})

test('installed plugins: names only, rows, or a plugins wrapper', () => {
  expect(parseInstalledPlugins(['hermes-mobile', { name: 'kanban', version: '1.2', enabled: false }])).toEqual([
    { name: 'hermes-mobile', version: '', enabled: true },
    { name: 'kanban', version: '1.2', enabled: false }
  ])
  expect(parseInstalledPlugins({ plugins: [{ key: 'k' }] })).toEqual([{ name: 'k', version: '', enabled: true }])
  expect(parseInstalledPlugins({})).toEqual([])
})

test('requests and paths', () => {
  expect(skillInstallBody('acme/pdf')).toEqual({ identifier: 'acme/pdf' })
  expect(pluginInstallBody('kanban')).toEqual({ identifier: '', catalog_name: 'kanban', enable: true })
  expect(pluginInstallBody('owner/repo')).toEqual({ identifier: 'owner/repo', enable: true })
  expect(pluginPath('kan ban')).toBe('/api/dashboard/agent-plugins/kan%20ban')
  expect(pluginPath('kanban', 'enable')).toBe('/api/dashboard/agent-plugins/kanban/enable')
  expect(hubSearchPath('pdf tools', 'all')).toBe('/api/skills/hub/search?q=pdf%20tools&source=all&limit=20')
  expect(hubPreviewPath('acme/pdf')).toBe('/api/skills/hub/preview?identifier=acme%2Fpdf')
})

test('an install counts as done only when the name is in the installed list, and never waits past two minutes', () => {
  const start = 1_000_000
  expect(pollVerdict(start, start + 1, ['pdf-tools'], 'PDF-Tools')).toBe('installed')
  expect(pollVerdict(start, start + 1, ['other'], 'pdf-tools')).toBe('wait')
  expect(pollVerdict(start, start + SKILL_POLL_LIMIT_MS - 1, [], 'pdf-tools')).toBe('wait')
  expect(pollVerdict(start, start + SKILL_POLL_LIMIT_MS, [], 'pdf-tools')).toBe('timeout')
  expect(pollVerdict(start, start + 1, [], '')).toBe('wait')
  expect(nextPollDelay(start, start + 1000)).toBe(SKILL_POLL_INTERVAL_MS)
  expect(nextPollDelay(start, start + SKILL_POLL_LIMIT_MS - 2000)).toBe(2000)
  expect(nextPollDelay(start, start + SKILL_POLL_LIMIT_MS + 5000)).toBe(0)
  expect(SKILL_POLL_FIRST_MS).toBeLessThan(SKILL_POLL_INTERVAL_MS)
})

test('the typed confirmation is exact', () => {
  expect(typedNameOk(' pdf-tools ', 'pdf-tools')).toBe(true)
  expect(typedNameOk('pdf-tool', 'pdf-tools')).toBe(false)
  expect(typedNameOk('Pdf-Tools', 'pdf-tools')).toBe(false)
  expect(typedNameOk('', '')).toBe(false)
})

test('a consent answer keeps its delta and adds no retry flag', () => {
  const r = parsePluginInstall({
    ok: false,
    consent_required: true,
    plugin_name: 'big',
    delta: { shell: ['exec'], network: ['egress'] },
    delta_lines: ['shell: exec']
  })
  expect(r.consentRequired).toBe(true)
  expect(r.ok).toBe(false)
  expect(r.pluginName).toBe('big')
  expect(r.consentDelta).toEqual(['shell: exec', 'network: egress'])
  expect(r.missingEnv).toEqual([])
})

test('an install answer: activation as an object, warnings, restart, missing env', () => {
  const r = parsePluginInstall({
    ok: true,
    plugin_name: 'kanban',
    enabled: true,
    activation: { loaded: ['kanban'], deferred: [] },
    restart_required: true,
    missing_env: ['KANBAN_TOKEN'],
    known_issues: ['needs a restart'],
    warnings: ['was pinned']
  })
  expect(r.activation).toBe('loaded: kanban')
  expect(r.restartRequired).toBe(true)
  expect(r.missingEnv).toEqual(['KANBAN_TOKEN'])
  expect(r.knownIssues).toEqual(['needs a restart'])
  expect(r.warnings).toEqual(['was pinned'])
  expect(r.consentRequired).toBe(false)
  expect(parsePluginInstall(null)).toMatchObject({ ok: false, pluginName: '', consentDelta: [] })
})
