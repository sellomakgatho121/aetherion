### 3.22 Marketplace

**Source files:** `web/src/components/Marketplace.tsx` (`Marketplace.tsx`: `MarketplaceScreen`, `SkillsTab`, `SkillPreviewSheet`, `PluginsTab`, `PluginSheet`, `ConnectorsPointer`) and `web/src/marketplace.ts` (`marketplace.ts`: all parsing, filtering, request bodies, the install poll rules and their constants). The screen reads Hermes's own dashboard routes through the shared `api()` helper in `web/src/api.ts`; it adds no bridge method and no plugin route.

**Opens from:** the hub card Marketplace. **Closes with:** Back or Android Back (returns to the hub, `screenBack`). **Source:** `MarketplaceScreen`.

**Layout, top to bottom:** the title "Marketplace", a `Segmented` switch with Skills, Plugins and Connectors, then the chosen tab. Every colour is a CSS variable, so the screen follows the dark, OLED and light themes; no native form control and no browser dialog is used.

#### Skills tab
**Source:** `SkillsTab`.

| Element | Looks like | Tap | States |
|---|---|---|---|
| 🔍 Search skills… | Text field (`set-search`) with a Clear button (`aria-label` "Clear") | Typing pauses for `SEARCH_DEBOUNCE_MS` (450 ms) and asks the hub once; fewer than `SEARCH_MIN_CHARS` (2) characters asks nothing | |
| Sources (section) | A `SelectRow` "Search in" with the choice All sources or one source, and a line naming sources that are unavailable or rate limited | Picking a source searches again | The source list comes from `GET /api/skills/hub/sources` through `parseSources`; a missing field is read as available/searchable |
| Results (section) | One `Row` per hit: name, description (or repo), and its source, or "Installed" when the hub says it is already here | Opens the skill sheet | "Type at least two characters to search." or "Nothing matches “…”", an error with Try again, "Loading…"; a source that timed out shows a warning |
| Installed on this phone (section) | Up to 40 installed skills (name and description, "Off" when disabled), filtered by the same search text | | "No skills installed yet."; from `GET /api/skills` through `parseInstalledSkills`; more than 40 says how many are hidden |

Skill sheet (title = the skill's name, from `GET /api/skills/hub/preview?identifier=` through `parsePreview`): description, then rows for Source, Trust, Repository and Tags, then up to 30 file names (Files), then the skill's Markdown rendered by `Markdown` (sanitized like every rendered Markdown in the app). Buttons: Close, and Install (hidden when the hub says it is already installed, and after a successful install).

**Installing a skill.** Install asks `promptDialog` for the skill's name with `match` set to it, so the button stays disabled until the typed text is exactly the name; the request runs code on the phone, hence the typed-name confirmation. It then posts `POST /api/skills/hub/install` with `{ identifier }` (the identifier the search returned). The install is asynchronous: the sheet says it is installing, then checks `GET /api/skills` after `SKILL_POLL_FIRST_MS` (1.5 s) and then every `SKILL_POLL_INTERVAL_MS` (10 s), for at most `SKILL_POLL_LIMIT_MS` (2 minutes), using `pollVerdict` and `nextPollDelay`; the last check is shortened so it never falls past the bound. When the name appears in the installed list the sheet says it is installed, toasts, and refreshes the installed section. At two minutes it says so and stops. Closing the sheet or leaving the screen cancels its only timer. `ok: false` in the answer is shown as an error, not as success.

#### Plugins tab
**Source:** `PluginsTab`.

| Element | Looks like | Tap | States |
|---|---|---|---|
| 🔍 Search plugins… | Text field with a Clear button (`aria-label` "Clear") | Filters the catalog locally, per keystroke, with no request | |
| Category | `SelectRow` listing All categories and the catalog's categories (`pluginCategories`) | Filters locally | |
| Installed only | `ToggleRow` | Filters locally to entries the catalog marks installed | |
| Installed agent plugins (section) | One static row per installed plugin: name, version, "Off" when disabled | | From `GET /api/dashboard/plugins` through `parseInstalledPlugins`; hidden when empty |
| Catalog (section) | Up to `PLUGIN_PAGE_SIZE` (40) rows: name, description or capability summary, and its tier or category, or "Installed"/"Update" | Opens the plugin sheet | A "Show more" row adds the next page; an error with Try again; "Nothing matches." or "The catalog is empty." |

**The catalog is read once per screen open** (`GET /api/dashboard/plugins/catalog`, about 11 MB). `parseCatalog` reads every field defensively (camelCase or snake_case, anything missing stays empty) and drops an entry without a name. Searching, the category and paging are all in memory (`filterPlugins`, `pageOf`); the screen never asks again per keystroke. An action updates the affected row in place through a local override, so it does not re-download the catalog.

Plugin sheet (title = the entry's name): description, then rows for Repository, Version, Category, Tier, Runtime, Installed version and What it can do. Buttons:
| Button | Request | Notes |
|---|---|---|
| Install | `POST /api/dashboard/agent-plugins/install` with `{ identifier: "", catalog_name, enable: true }` for a curated entry (its pinned SHA), or `{ identifier, enable: true }` for a Git URL / `owner/repo`. A bare slug sent as `identifier` is refused with "Invalid plugin identifier" | Asks for the name in `promptDialog` with `match` first (a plugin runs code on the phone). The answer is read by `parsePluginInstall` |
| Turn off / Turn on | `POST /api/dashboard/agent-plugins/<name>/disable` or `…/enable` | Shown for an installed plugin once `GET /api/dashboard/plugins` says whether it is enabled |
| Update | `POST /api/dashboard/agent-plugins/<name>/update` | Shown when the catalog row is an update |
| Remove | `DELETE /api/dashboard/agent-plugins/<name>` | `confirmDialog`, danger, "Remove" |

**What Aetherion did (section, after an action):** the activation text, "Restart Aetherion to finish turning it on." when `restart_required`, the missing environment variables, known issues and warnings, each as a notice. A `consent_required` answer changes nothing: the section says so and lists the returned delta (`delta` and `delta_lines`, as "surface: added"), with no retry and no invented flag.

#### Connectors tab
**Source:** `ConnectorsPointer`. A read-only pointer, not a second copy: three rows (Apps and services (MCP), Tools and keys, Keys for skills) open Settings with `screen: 'settings'` and `screenBack: 'marketplace'`, so Back returns to the Marketplace. The footer says the full list is under Settings → Connectors.

**Data:** `GET /api/skills/hub/sources`, `GET /api/skills/hub/search`, `GET /api/skills/hub/preview`, `POST /api/skills/hub/install`, `GET /api/skills`, `GET /api/dashboard/plugins/catalog`, `GET /api/dashboard/plugins`, `POST /api/dashboard/agent-plugins/install`, `POST /api/dashboard/agent-plugins/<name>/enable|disable|update`, `DELETE /api/dashboard/agent-plugins/<name>`. Responses are parsed by `marketplace.ts`; unknown fields are ignored, so a route that grows or drops one does not break the screen. All waits are bounded: one debounce per search, one catalog read per open, and the install check stops at two minutes.
