# Frontend architecture

**P11.0 design and current foundation.** The production SPA implements the public overview, responsive shell and reserved routes. Account and repository workflows below describe planned feature integration. The [API inventory](FRONTEND_API_CONTRACTS.md) describes implemented server behavior. The [development plan](FRONTEND_DEVELOPMENT_PLAN.md) defines the implementation gates.

## Application structure

Build a React 19 SPA with strict TypeScript and Vite. Use React Router for navigation, TanStack Query for server state and native Fetch for transport. The foundation uses the accepted package pins, Tailwind CSS 4 semantic tokens, native reusable primitives and Lucide React icons. Form-library decisions remain with the later feature scope. Zod validates inputs and decodes boundary payloads. Keep the API base URL configurable and public. Send bearer headers only to the configured trusted API origin, using fixed route builders, omitted credentials and rejected redirects.

| Browser route | Feature responsibility |
|---|---|
| /login, /register | Public forms. Registration leads to login. Protected navigation requires a live session. |
| / | Owned repository list and import action. Derive counts only from fetched records. |
| /repositories/:id | Stored repository detail, metadata and workspace navigation. |
| /repositories/:id/jobs | Create, explicitly execute and monitor repository indexing jobs. |
| /repositories/:id/files | Browse filtered directory/tree metadata and discovery results. |
| /repositories/:id/search | Explicit keyword, semantic or hybrid submission and bounded snippet display. |
| /repositories/:id/chat | One question per request, answer-local citations and sources. |
| /repositories/:id/dependencies | File/symbol overview, forward/reverse neighborhood, relationship and confidence filters. |
| /repositories/:id/impact | Select a node in a current snapshot, show direct/indirect dependents and witness paths. |

Under `frontend/src/`, put providers, router and auth guard in `app/`; keep transport, response/error decoders and session boundary in `api/` and `session/`. Group screens, form schemas, request hooks, view adapters and fixture-driven tests under `features/{auth,repositories,jobs,files,search,chat,analysis}/`. Share accessible primitives, loading/error states and layouts in `components/`. Keep server field names at the transport boundary. Decode the specific response before mapping it to view data. A repository layout supplies the selected UUID and navigation; each child owns its loading, empty, partial, forbidden/unavailable and failure states. Keep graph and impact in one analysis feature to share selection lifecycle.

## Navigation and repository workflows

Use a read-only account dialog backed by `GET /api/v1/auth/me`. Its menu offers local logout and dark, light or system theme selection. Only the non-sensitive theme preference may persist. Anonymous visits to protected routes redirect to login. After authentication, reconstruct the destination from an allowlisted route name and validated UUID held in memory; discard query strings, fragments and arbitrary return URLs. Fall back to the dashboard. Signed-in visits to login or register go to the dashboard. Unknown paths show a page-not-found view with a link to the dashboard or login appropriate to the session.

Open the import dialog from the dashboard. Parse a supported HTTPS github.com repository URL or owner/name locally into two validated repository segments. Show them for confirmation. Only confirmation sends `POST /api/v1/github/repositories/import`; the backend validates and creates the record. On 201 navigate using the returned local UUID, then fetch owned metadata. The named GitHub metadata GET requires existing ownership. Import has no metadata preflight, direct GitHub call or local-create fallback. On conflict show a generic message and keep the user in the dialog.

An explicit full index update uses the existing repository-wide job workflow: create a job, explicitly execute it and monitor it. Discovery determines which changes need publication. Show the persisted status and separately label discovered files, processed files, total chunks and processed chunks. Never derive overall completion from `processedFiles / totalFiles`; use indeterminate progress while active when a reliable denominator is unavailable. COMPLETED records that execution finished. It guarantees neither a rebuild of every file, inclusion of all upstream sources nor current synchronization.

Java upgrade preview requires approval as an optional advanced feature. Defer Java upgrade apply, file/repository chunk rebuilds and chunk/repository embedding refresh controls pending separate approval. Any future individual embedding action also requires an authorized persisted chunk selector.

## Session and data boundaries

Hold the bearer token, generation and expiry deadline in memory. Start the 900-second lifetime conservatively from login submission, expire on timer and recheck the deadline before requests and on focus/resume. Use /auth/me to verify an issued token and load the account. Reload requires login. Local logout, expiry or an active session's protected 401 advances the generation, aborts its requests, cancels and removes private queries/mutations and discards all drafts, evidence, job state and graph selections. Capture the generation for every request, including login, and compare before handling success **or** failure. A late 401 for account A must never end account B's session. Invalidate pending login attempts on supersession or exit. Never persist tokens, private query data or source in storage, cookies, URLs, analytics, crash reports, service workers or devtools recordings. No refresh or server logout flow.

Use a private QueryClient per session. Scope keys by generation, repository UUID and applicable mode/filter/snapshot. Keep forms, snippets, chat and layout state in the mounted workspace. Discard sensitive results on repository change, concealment or loss of public access. Abort and ignore obsolete responses on route/filter change, including two submissions in the same session. Preserve backend ordering and confidence; validate every response before rendering. Generic 404 copy must cover all concealed states. The server verifies ownership, current public identity and source policy; browser validation improves feedback only. Keep frontend bundles free of signing keys and GitHub/Gemini credentials.

Explicit actions drive requests with provider or writer effects. Disable retries, focus/reconnect replay and duplicate submission. Use bounded job-detail polling only while a job is active. After a transport interruption reconcile through stored jobs. Writer epochs and atomic per-file publication are backend boundaries; show actual counters and invalidate affected evidence and graphs even after partial failure. Display evidence only as returned by the authorized API. No direct GitHub reads, reconstruction of files or use of download URLs. Keep user queries and questions out of navigation history; the search API itself requires query parameters, so avoid recording request URLs.

Disabling retries alone does not prevent a paused mutation from starting on reconnect. In P11.1 verify the selected TanStack Query version's network-mode behavior; in P11.2 test the configured client and transport. Evaluate `networkMode: 'always'` with `retry: false` or a proven equivalent. Reject known-offline submissions immediately, allow at most one transport attempt per explicit action and require a new gesture after failure. Never queue, persist, resume or replay provider-backed reads or writes on focus or reconnect. Omit generic paused-mutation resumption. Guard dispatch and completion with the active session generation.

## Evidence and graph rendering

Render snippets as escaped plain text. Use safe Markdown for answers (candidate react-markdown), disable raw HTML, remote images, executable embeds and unsafe link schemes. Render exact response-local citation IDs as keyboard-operable controls opening the supplied path/range in a source panel. Missing ranges stay unknown. Do not manufacture a file reader or hyperlink unverified markers. No HTML injection or execution of repository text.

Lazy-load React Flow and Dagre on analysis routes. Retain opaque server IDs, snapshot, original direction, occurrence range, contributing relationship and confidence. Dagre lays out the bounded response. Switching repo, view or snapshot clears incompatible selections. On stale snapshot 409 discard graph-dependent results, reload overview by explicit action and request a new selection. Show coverage, binding availability, unresolved count, limited flag and traversal status beside the result. An incomplete or bounded empty result cannot establish absence of impact. Distinguish depth from work and response limits. Provide a list/table alternative with the same selection, filtering and witness inspection as the canvas.

## Presentation, performance and verification

Design a premium developer workspace with a quiet canvas, compact navigation and readable evidence. Use original styling inspired by professional developer tools. Start dark-first with a supported light theme. These initial foreground/background pairs require WCAG 2.2 AA verification in both themes, including hover, selected and focus states.

| Token or use | Dark | Light |
|---|---|---|
| Canvas / raised surface / decorative border | #0C0E13 / #141720 / #242833 | #F6F7FA / #FFFFFF / #D5D8E1 |
| Primary / muted text on canvas or surface | #F1F2F7 / #969BAA | #191C26 / #525969 |
| Primary button foreground / accent fill | #FFFFFF / #7064F5 | #FFFFFF / #5548CE |
| Success / warning / error / information text on surface | #78D6A1 / #F2C572 / #FF939E / #92C8FF | #17643C / #785300 / #A62137 / #215A96 |

Use Inter and JetBrains Mono or equivalent system UI and monospace fallbacks. Self-host any supplied fonts. Use a 4px spacing scale, 6px control and 12px panel radii, consistent default, hover, pressed, selected, disabled, focus-visible and invalid states. Verify text contrast (4.5:1 for normal text) and 3:1 for essential control boundaries and focus indicators; use a stronger outline where the decorative border is insufficient. Use a desktop sidebar plus repository workspace navigation, a keyboard-accessible mobile drawer, and collapsible evidence panels that restore focus. Keep transitions restrained and honor `prefers-reduced-motion`. Loading, empty, error, partial and unavailable views each explain what the user can do next.

Provide one primary action per form, visible text labels, semantic landmarks and headings, skip navigation, persistent focus outlines, labeled icons, sufficient contrast, reduced motion and accessible dialogs with focus restoration. Use text alongside color for confidence, coverage and job state. Associate validation errors with inputs, announce submission/status changes without announcing every poll, preserve keyboard focus through navigation and support narrow viewports. Keep shared spacing, typography, colors and interaction states in theme tokens.

Split workspaces by route, defer graph layout until visible, cap the rendered graph to server results and window long metadata lists when measured. Avoid automatic whole-tree expansion, per-node requests, simulated pagination and provider-backed prefetch. Preserve an accessible equivalent when windowing. Measure representative fixture views during P11.11.

Use Vitest for validators, reducers, decoding and graph adapters; React Testing Library for forms, focus and state transitions; MSW for exact methods, response variants and delayed/out-of-order requests; Playwright for isolated browser flows with mock transport and blocked external traffic. Runtime database and upstream integration require a separate approval. The [security acceptance report](SECURITY_ACCEPTANCE_REPORT.md), [sensitive-source policy](SENSITIVE_SOURCE_POLICY.md) and [Phase 10 acceptance](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md) remain authoritative for backend guarantees.

## Differences from earlier plans

The [project specification](PROJECT_SPEC.md), [architecture](ARCHITECTURE.md) and [development plan](DEVELOPMENT_PLAN.md) describe a broader product. Global statistics, an activity feed, full source/symbol navigation, repository editing, stream/cancel controls and persistent chat lack current routes. Scope the dashboard to owned metadata, explorer to filtered metadata and citations to returned evidence. The graph represents eligible stored Java with conservative resolution. A tree branch selector cannot imply that search, chat or analysis switch revisions.

### P11.2.6 integration status

The session provider and guards are qualified through an isolated fixture. The production foundation keeps its existing public and reserved routes until API-02 response-size hardening clears feature integration. The provider rechecks ownership and expiry on return navigation and removes its private QueryClient at termination. [Implemented session boundary](FRONTEND_SESSION_ARCHITECTURE.md)
