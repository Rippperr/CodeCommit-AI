# Frontend development plan

P11.0 records the architecture and contract inventory. P11.1 and P11.2.1–P11.2.7 are accepted. The remaining feature rows describe proposed work. Use the [frontend architecture](FRONTEND_ARCHITECTURE.md) and [wire contracts](FRONTEND_API_CONTRACTS.md) together. Implement and verify one increment at a time; reuse existing fixtures, run affected checks during development and run the complete offline frontend suite at major acceptance checkpoints, including P11.2.8 and P11.11.

| Step | Scope and acceptance criteria | Verification |
|---|---|---|
| P11.0 · Architecture and contracts | Document actual reachable operations, typed payloads, side effects, access, safety boundaries, fixtures, gaps and delivery gates. | Compare inventory to controllers, security allowlist, DTOs and contract tests. Check document links, fixtures and documentation-only diff. |
| P11.1 · Toolchain | After acceptance review exact versions, React 19 compatibility, Node/browser support, licenses and advisories. Record decisions and lockfile. Initialize strict TypeScript, Vite, Tailwind 4 and agreed test tools under frontend/. | Reproducible install from lockfile, typecheck, build and a single offline render smoke test. Flag unresolved compatibility or security issues before adopting a package. Probe the selected TanStack Query version offline and on reconnect. Evaluate `networkMode: 'always'` with `retry: false` or a proven equivalent and record observed behavior. |
| P11.2 · Foundation | Router, accessible shell, primitives, error boundary, Fetch/client, session generation, abort handling and isolated query cache. Only approved API origins receive credentials. | Vitest with an injected Fetch transport for header/origin rules, malformed errors, 401, abort and late callbacks; RTL for route guard, loading and keyboard navigation. Test the configured client with a transport spy. Known-offline submit followed by reconnect/focus sends zero requests. Double submit sends at most one. Stale session work cannot dispatch or update another session. Disable persistence and generic paused-mutation resumption. Test unknown routes, anonymous redirects, authenticated auth-page redirects, safe internal returns and external/encoded redirect rejection. |
| P11.3 · Accounts | Registration, login, me and local logout; preserve password Unicode/byte semantics, older login inputs, 15-minute lifetime and cache erasure. | Boundary/Unicode form tests, fake-clock expiry and resume, reload, A→B switch, superseded login and stale 401/response. Test the read-only /auth/me dialog, theme selection and local logout. |
| P11.4 · Repositories | Dashboard shows owned records, import, detail and generic missing/unavailable states. Submission is explicit; conflict discloses no ownership. | MSW/RTL for empty/list/detail, snake_case upstream vs local DTO, import/409 and concealed 404, canceled navigation and cross-account cache separation. Test URL and owner/name input: local parsing and confirmation before any import traffic, one import POST, 201 → navigation by returned UUID → owned metadata GET. Invalid input, cancellation and generic 409 must trigger no metadata preflight, direct GitHub call, local create or success navigation. |
| P11.5 · Index updates | A full index update creates a repository job, requires explicit execution and monitors stored state. Show separate persisted file/chunk counters and indeterminate progress. Java preview requires advanced-scope approval. Defer apply, chunk rebuilds and embedding refresh controls. | Exercise PENDING, RUNNING, claimed-job 409, interrupted execution and terminal poll stop. Use the COMPLETED fixture with 8 discovered and 2 processed files. Show both values without an overall percentage, all-files-rebuilt or synchronized claim. On failure reconcile job and partially published evidence. Assert deferred actions absent and no duplicate execution. |
| P11.6 · Explorer | Navigate authorized directory/tree metadata, encode segments, handle missing local file IDs and branch semantics. Offer no raw content fetch. | Filtered paths, malicious names, directory/null sizes, empty/denied trees, default-branch differences, cancellation; assert no external request. |
| P11.7 · Search | Submit query parameters, validate limits, decode each mode, show ranked or distance evidence with safe snippets and available ranges. | Contract fixtures for keyword/semantic/hybrid, null component/range, empty/short results, invalid inputs, stale results and literal HTML display. |
| P11.8 · Chat | Render single-turn replies safely with response-local citations, source list, withheld/no-evidence states and explicit submit. | Mock missing/unknown citation, repeat S1 across answers, unsafe Markdown/URLs, empty evidence, timeout and logout while waiting. |
| P11.9 · Dependencies | Bounded lazy graph and equivalent keyboard-accessible table. Support views, direction, kind, confidence and occurrence details; show coverage and stale selections. | Fixtures for cycles, repeated occurrences, limited/incomplete/empty, 400/404/409/413/422, repo switching and retention of original edge direction. |
| P11.10 · Impact | Explicitly submit a current node/snapshot/depth; display direct/indirect dependents, minimum distances, witness confidence, related files and all stop reasons. | Fixtures for cycles, exhausted, depth/work/response ceilings and incomplete traversal; assert stale snapshot requires reselection, no invisible heuristic inclusion. |
| P11.11 · Offline qualification | Produce acceptance evidence for production build, typecheck, full frontend tests, accessibility, session isolation, banned outbound calls and representative large fixture latency/rendering. Record environment, fixture sizes, commands, counts, timings and remaining limitations. | Vitest/RTL/MSW then mock-only Playwright journeys covering two accounts, logout/reload/expiry, protected errors, indexing, explorer, search, chat and both analysis routes. Exercise keyboard and narrow viewport; inspect bundle and browser storage for private data. |

## P11.11 qualification criteria

- Production build and strict TypeScript checks pass. ESLint reports zero errors. Unit, component and browser suites have zero failures. Record a reason for every skip.
- Target WCAG 2.2 AA. Run automated accessibility checks with zero unresolved serious or critical findings. Manually verify keyboard navigation, drawer/dialog focus restoration, forms and graph/table evidence in both themes. Test layouts at 360, 768, 1024 and 1440px.
- Measure initial JavaScript transferred for the shell, including eagerly loaded vendor chunks. Target 250 KB gzipped, excluding lazy workspace bundles. Record byte counts and justify measured exceptions. Exercise graph fixtures up to 256 nodes and 256 evidence entries, including both maxima together. Report layout and rendering times separately with fixture sizes, browser, build, hardware and measurement method.
- Verify zero persisted private data or tokens after account switch, expiry and logout, and zero unauthorized outbound requests. Inspect and exercise the production build for absence of mock authentication, MSW worker registration and fixture API bypass. Keep browser mocks in the test harness.

## Independent gates

P11.2.1 introduced the feature-based source layout, central data router, shared outlet and honest reserved-route states. The [routing implementation evidence](../frontend/README.md#p1121-routing) records the qualified pin, 15 Vitest and 12 cross-browser passes and 98,801 gzip bytes of initial JavaScript. P11.2.8 consolidates the accepted foundation evidence.

The [P11.1.3 foundation qualification report](FRONTEND_FOUNDATION_ACCEPTANCE_REPORT.md) records four passing Vitest tests and twelve passing production browser cases, accepted at commit `7056008`. P11.2 and integrated runtime acceptance remain separate.

P11.2.2 was accepted at `960a6a6`. The [design system](FRONTEND_DESIGN_SYSTEM.md) records its palettes, local appearance preferences and cross-browser theme evidence.

P11.2.3 adds the responsive application shell and route focus management. The [shell qualification](../frontend/README.md#p1123-shell-qualification) records normal-motion and keyboard-boundary findings alongside the reduced-motion matrix. P11.2.3 was accepted at `e27c676`.

The [P11.1.1 toolchain qualification](FRONTEND_TOOLCHAIN_DECISIONS.md) records the environment, exact candidate versions and separate P11.1.2 installation and P11.1.3 verification criteria.

Frontend fixtures can exercise V6-shaped contracts while the recorded development schema is V3. Applying development migrations, assigning legacy owners, any V7 change, configured runtime integration, live GitHub/Gemini checks and deployment require separate decisions. Offline frontend qualification cannot establish those outcomes. Public deployment remains blocked. Preserve the [backend security evidence](SECURITY_ACCEPTANCE_REPORT.md) and [Phase 10 results](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md); rerunning backend regression is outside this documentation checkpoint.

P11.2.4 was accepted at `7561f65`. The shared primitives preserve the existing router, shell, theme and dependency pins. [Component inventory and evidence](FRONTEND_UI_COMPONENTS.md)

The P11.2.4 review corrections cover UI-01 through UI-04. [Review corrections](FRONTEND_UI_COMPONENTS.md#independent-review-corrections)

## P11.2.5 typed Fetch client

Accepted at `e7ec73e`. The typed boundary covers the 26 reachable API operations with offline contract tests. Session lifecycle, feature integration and mutation reconciliation belong to later milestones. [API client and verification](FRONTEND_API_CLIENT.md)

The independent API client review corrected search normalization, shared bearer validation and internal transport imports. The response-byte budgeting gate remains part of integrated runtime qualification before production feature wiring. [Independent review corrections](FRONTEND_API_CLIENT.md#independent-review-corrections)

## P11.2.6 secure session architecture

Accepted at `3bd4260`. The session boundary verifies candidate identity, isolates private state by generation and scopes authenticated requests to the active owner. Production feature wiring remains gated by API-02. P11.2.7 continues to own operation-level single flight and ambiguous-mutation reconciliation. [Session architecture and evidence](FRONTEND_SESSION_ARCHITECTURE.md)

The P11.2.6 independent review corrections cover redirect and private view ownership across store replacements, provider-owned return-route history, cancellation cleanup and paused-mutation behavior. [Independent review corrections](FRONTEND_SESSION_ARCHITECTURE.md#independent-review-corrections)

## P11.2.7 operation safety and race conditions

Accepted at `ad3f906`. Named explicit operations use the session-owned manager and private QueryClient. Feature UIs, authoritative reconciliation interactions and production wiring remain deferred. API-02 still gates any production API feature wiring. [Operation policy and qualification](FRONTEND_OPERATION_SAFETY.md)

The P11.2.7 review corrections qualify the feature import boundary, presentation context cleanup, reconciliation receipts and bounded flight capacity. [Review corrections](FRONTEND_OPERATION_SAFETY.md#independent-review-corrections)

## P11.2.8 application foundation acceptance

The offline application foundation qualification awaits independent acceptance. The report records traceability, the final regression and the remaining limitations. A dedicated API-02 hardening task follows independent foundation acceptance and must be independently accepted before production authentication, current-user or feature API wiring, including P11.3. [Application foundation acceptance](FRONTEND_APPLICATION_FOUNDATION_ACCEPTANCE.md) · [API-02 hardening plan](FRONTEND_API_02_HARDENING_PLAN.md)
