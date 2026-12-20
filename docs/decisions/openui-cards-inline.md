# OpenUI cards render inline in chat

**Decided:** 2026-10-23, by the owner.

Interactive HTML belongs in the canvas, not in chat messages, with one exception: ```openui-lang blocks render inline as OpenUI cards (`web/src/components/OpenUIBlock.tsx`, own shadow root, lazy `hm-openui` bundle) with OpenUI's own library and look. The canvas is for things the user asks to build or write.

**Amended 2026-12-20, by the owner:** the card *surfaces* now wear the app's Liquid Glass material instead of OpenUI's plain card chrome. OpenUI's component library, controls and behaviour are unchanged; only the card background, border, corner radius and shadow are restyled, through `web/src/openui-glass.css` (appended to the shadow root's shared sheet so the app's `--gl-*` tokens carry in). The reason: the Dynamic UI cards should match the rest of the redesigned app. A card that sits over scrolling content may also read as a translucent pane; the reduced-transparency and no-`backdrop-filter` fallbacks keep it readable.

**So:** Never import `openui-lib` / `openui-entry` from app code (it would add about 4 MB to the main bundle); refresh Hermes's reference (the plugin's `openui` skill, `skills/openui/SKILL.md`) with `npm run gen:openui`. Keep `rehype-sanitize` in front of rendered Markdown.
