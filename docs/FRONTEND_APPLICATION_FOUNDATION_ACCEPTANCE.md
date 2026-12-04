# P11.2.8 application foundation acceptance

**Recommended verdict: accept the offline application foundation, pending independent acceptance.** The production shell serves the public overview and reserved route states. The API, authentication session and operation layers are qualified through synthetic integrations. Production authentication, current-user and feature API wiring remain gated by [API-02](FRONTEND_API_02_HARDENING_PLAN.md). This report supersedes older pending-status statements for the accepted P11.2.1–P11.2.7 increments. The [P11.1 report](FRONTEND_FOUNDATION_ACCEPTANCE_REPORT.md) remains historical toolchain and test-foundation evidence.

## Scope and starting checkpoint

The checkout was clean on main at `ad3f906ce2411dfa0405b6fb26c4291a7854710a` (Establish operation safety, single-flight execution and reconciliation guards). The local origin/main tracking reference matched and the ahead/behind comparison was 0/0. Work was qualified on Windows using Node 24.21.0 and npm 11.19.0 under `C:\Program Files\nodejs`. The locked stack includes React 19.3.1, React Router 8.5.3, TanStack Query 5.108.4, Zod 4.6.7, Lucide React 1.86.0 and Playwright 1.65.2. Chromium, Firefox and WebKit executables were present in the existing Windows cache. The accepted 402 backend tests across 58 suites are historical evidence. P11.2.8 does not run a backend test or process.

## Traceability

| Accepted increment and commit | Actual foundation behavior | Qualification reused for P11.2.8 |
| --- | --- | --- |
| P11.2.1 · `52dc0c1` | Feature layout, browser router, route error boundary and public route labels | Router and App suites, production deep links, missing route and recovery |
| P11.2.2 · `960a6a6` | Semantic tokens, dark/light/system appearance and validated theme persistence | Theme suite, documented contrast calculations and cross-browser computed colors |
| P11.2.3 · `e27c676` | Desktop navigation, native mobile drawer, skip link and focus after navigation | Twelve viewport journeys and three normal-motion drawer journeys including rapid reopen and width changes. SHELL-01 and SHELL-02 retained |
| P11.2.4 · `7561f65` | Fifteen native shared controls, feedback and state components | Component suite and six browser-native dialog/control journeys. UI-01–UI-04 retained |
| P11.2.5 · `e7ec73e` | Typed and runtime-validated client for 26 reachable API operations | Contract matrix and negative tests for paths, headers, schemas, UTF-8, failures and cancellation. API-01 and API-03–API-05 retained. API-02 remains open |
| P11.2.6 · `3bd4260` | Verified memory-only sessions, safe return routes and per-generation private QueryClient | Session and Query suites, session fixture journeys, all SESSION-01–SESSION-04 cases |
| P11.2.7 · `ad3f906` | Session-bound admission, scoped single flight, dispatch accounting and reconciliation | Operation suite and browser offline and duplicate journeys. OP-01–OP-05 retained |

## Architecture and boundaries

The TypeScript runtime-import review covered 33 source modules and found no relative runtime import cycle. The 11 local modules reachable from main.tsx are the entry point, router, shell and route views, overview, theme preference/context/provider/selector, PagePanel and Card. The production graph includes local CSS and existing framework/icon imports. The typed API, session ownership, private QueryClient, operation policy/manager/hooks and their React integration are outside that graph. The isolated browser fixture composes those layers separately.

Features have approved entry points for session state and commands, persisted reads and explicit named operations. The unrestricted session capability, operation manager, transport, URL builder and dispatch marker are infrastructure. Regular lint plus the focused module-boundary test check static imports, re-exports, quoted literal dynamic imports and no-substitution template dynamic imports within the supported source layout. Authorized infrastructure imports and safe feature hooks still pass. These are development-time guardrails. Server authentication, ownership, public-identity checks and source policy remain authoritative. Computed paths and behavior of arbitrary scripts are outside this lint boundary.

## Routes, appearance and components

The public overview continues to serve the shell. Login, registration and repository detail, jobs, files, search, chat, dependencies and impact routes are reservations with honest unavailable states. Unknown routes show a usable recovery link. The standalone error route uses fixed copy and gives main-content focus. Breadcrumb labels are static and avoid displaying private IDs or route query values. The shell tests cover keyboard skip navigation, main focus, desktop navigation, the native drawer, responsive cleanup and theme controls.

The semantic palette is shared across dark, light and system appearance. Theme tests cover invalid or unavailable storage, preference fallback, matching and listener cleanup. System mode follows media changes and retains its resolved snapshot when live media events are unavailable. The accepted palette tables show normal-text action colors above 4.5:1 and focus and control boundaries at or above 3:1 for the documented combinations. The dark decorative accent remains distinct from the action fill. Shared controls preserve the existing typography, spacing, focus outlines, minimum targets and reduced-motion behavior. [Design system](FRONTEND_DESIGN_SYSTEM.md)

The fifteen components are Button, IconButton, Input, Textarea, Label, Card, StatusBadge, Alert, Dialog, ConfirmationDialog, Spinner, Skeleton, LoadingState, EmptyState and ErrorState. PagePanel composes Card for route states. Existing evidence covers native semantics, disabled/loading controls, safe accessible names and error descriptions, urgency, native validation, focus containment, restoration, fallback focus, long dialog content and rapid transitions. Tests isolate the fixture outside the production import graph. Loading and error presentation has component evidence and representative browser checks. Nested/concurrent modals, physical touch, full accessibility and assistive-technology qualification remain open. No WCAG 2.2 AA conformance claim is made. [Components and evidence](FRONTEND_UI_COMPONENTS.md)

## API, session and operation assessment

The client, API contract table and operation matrix each account for 26 reachable operations. The 23 protected methods use explicit bearer credentials and the three public methods omit them. The contract test verifies method, path/query, body, expected success status, headers and one dispatch for every named operation. Raw routes and values pass fixed URL and request validation before Fetch. The transport omits cookies, rejects redirects, uses no-store requests and requires strict UTF-8, valid JSON and operation-specific response schemas. Errors retain safe categories and allowlisted field identifiers. Retired GET search and the unauthorized raw-file path are absent. Source review confirmed repository POST search, the authenticated current-user contract, and the security allowlist around protected routes. [Accepted wire contracts](FRONTEND_API_CONTRACTS.md) · [Client](FRONTEND_API_CLIENT.md)

The six session modules establish anonymous, authenticating, verifying and authenticated phases. Candidate tokens stay in memory through current-user verification. Expiry starts on submission, accepts the backend's exact 900-second contract, uses the greater elapsed wall or monotonic time, and fails closed on observed rollback. Ownership is checked before and after work. Latest pending login wins. Authenticated users sign out before switching. Current private 401 ends only its owner, stale 401 cannot affect the new owner, and 403 keeps the session. Logout, expiry, replacement and unmount dispose the prior client and cancel private work. Native abort, exact generations and private-subtree remounts prevent stale publication. Return routes are allowlisted and reconstructed without queries or fragments. [Session architecture](FRONTEND_SESSION_ARCHITECTURE.md)

The three operation modules use the active session capability and a current React-managed presentation context. They acquire a JSON tuple identity synchronously before mutation creation and snapshot valid flat inputs. Keys scope fixed operations to account, repository, job or resource as appropriate and exclude tokens, passwords, questions and source. Known-offline submissions create zero mutations or dispatches; connectivity and ownership are rechecked at dispatch. The internal attempt marker records only the invocation attempt after the final ownership and abort checks. Underlying settlement remains separate from caller cancellation and server execution. Explicit mutations use always mode, no retries or paused-mutation resumption, and no automatic provider work. Conservative uncertainty retains the correct slot. Receipt identity, settled state and current ownership gate acknowledgement. Acknowledgement itself makes no request and future features must establish verified state or informed confirmation. Indexing creation and execution remain distinct actions. [Operation policy](FRONTEND_OPERATION_SAFETY.md)

## Cross-layer evidence

The existing isolated session fixture drives explicit login through the actual typed client and synthetic Fetch, verifies the candidate before protected rendering, exercises the persisted-read hook against the generation-scoped QueryClient, and then tests the named operation hook. It verifies scoped admission and cancellation, result presentation, sign-out, expiry, reload, focus and private-state removal. Unit tests supplement the fixture at the exact races browsers cannot reliably reorder on demand.

| Required evidence | Existing coverage |
| --- | --- |
| Obsolete login or verification | Session suite defers both responses, supersedes candidates and tests provider teardown before release |
| Private work after logout and stale 401 | Session and operation suites hold success, failure and 401 through replacement and assert fresh cache and owner state |
| Expiry immediately before dispatch, final-admission cancellation and no false receipt | OP-05 regression cases observe actual injected Fetch calls, cancelled-before-dispatch classification and free slots |
| Post-dispatch cancel with ignored signal, late settlement and receipt ownership | Operation suite holds the underlying response, rejects duplicate and premature acknowledgement, then checks one eligible acknowledgement and zero dispatches |
| Context replacement and same-gesture duplication | Operation React tests change repository, node and snapshot, suppress old success/failure and navigation, and run two attempts in one StrictMode gesture |
| Offline, reconnect and focus | Operation and Query suites assert zero offline mutations and dispatches, actual reconnect/focus events and one fresh explicit action |
| 128 slots and cache isolation | Capacity probe rejects excess work before mutation creation, settles synthetic promises, cleans the old cache and verifies independent new-session capacity |

The only added test is the targeted lint regression for P1128-01. No new runtime workflow or synthetic production flag was needed.

## Persistence and network isolation

The unit guard rejects Fetch, XHR, WebSocket, EventSource and sendBeacon attempts, with scoped synthetic transport injection. Production browser tests allow only expected loopback documents and emitted assets. Component and session fixtures build in memory and intercept only their exact documents and generated assets. Browser guards reject other request destinations and WebSockets, block service workers and fail on console errors, page exceptions and unexpected failed requests. EventSource would require a disallowed browser request. These are application-level guards, and they do not assert OS-wide or browser-process network confinement. The public npm audit is separate.

The session fixture inspected localStorage, sessionStorage, cookies, IndexedDB and Cache Storage where enumeration was available, active URL, current router-history state and console. Only the validated theme key persisted intentionally. Synthetic private markers did not appear in the inspected locations, and protected views and caches were removed on logout/expiry or fresh session. This scope does not cover browser internals, every historic entry, hostile scripts, extensions or memory inspection. Memory-only credentials remain vulnerable to script execution within the application origin. Production asset inspection was separate from fixture checks.

## Findings and documentation reconciliation

**P1128-01 · API-05 literal import gap.** A read-only ESLint probe against the starting config rejected static imports of the internal Fetch transport and URL helper but returned zero errors for literal dynamic imports of those same modules. The narrow correction extends the existing import rule to literal dynamic paths, including no-substitution template literals. The probe now checks both the API and private-capability boundaries and confirms safe hooks and authorized imports still pass. The issue was a development-time rule gap, with no demonstrated runtime security bypass. It is resolved for the supported literal paths. No production runtime code changed.

Older statements describing an empty frontend, shadcn as a proposed primitive choice, or pending acceptance of implemented increments reflect earlier checkpoints. The current architecture uses native primitives. P11.2.8 records this clarification without changing the future feature plan. Older backend roadmap prose mentions the retired download controller and provider-free Java preview in the context of local processing. The current security allowlist excludes the standalone download route, and authorized preview still requires a live public GitHub identity check. Accepted API and operation contracts describe the actual accessible behavior. No backend change was needed.

## Gates and limitations

| Classification | Open item |
| --- | --- |
| Mandatory before production feature wiring | Independently accept bounded response consumption under API-02. Current full-body buffering occurs before decoding and schema validation. Approve per-operation budgets or separately approve pagination/contract changes. The gate includes production authentication and current-user requests. |
| Offline scope | Provider history-entry tracking grows for the mounted router lifetime. A hung transport can retain one of 128 operation slots until session termination. Reconciliation is memory-only. Client single flight cannot ensure cross-session or cross-device exactly-once backend execution. |
| Future feature responsibilities | Implement verified reconciliation or explicit uncertainty confirmation, presentation-safe callbacks, capacity feedback, and controlled reads/polling. Acknowledging a receipt provides no backend confirmation. |
| Performance and compatibility | Measure integrated feature bundles and runtime separately. Oldest configured browser versions, mobile devices, assistive technology and full accessibility remain unqualified. |
| Integrated-runtime and deployment blockers | Obtain separate approval for integrated backend/frontend qualification and live providers. The recorded development schema remains V3. V4–V6 rollout requires controlled approval and restore evidence. Ownership backfill is separately gated and precedes any independently approved V7 cutover. Public deployment remains blocked. |
| Optional improvements | Revisit history-entry retention and operation-capacity diagnostics with real usage evidence. UI enhancements such as tooltips or toasts remain deferred. |

The proposed next task after independent foundation acceptance is dedicated [API-02 hardening and acceptance](FRONTEND_API_02_HARDENING_PLAN.md). P11.3 and production API wiring remain outside this milestone.

## Final regression and production measurements

The complete frontend regression passed **79 Vitest tests in nine files** and **27 Playwright journeys** with zero failures or skips. The 78 accepted unit tests and all 27 previously accepted journeys passed. Vitest added one ESLint tooling regression with 15 import probes. That probe runs ESLint under native Node and preserves the existing jsdom transport guard for application tests. Offline manager tests restore their focus and online state and settle synthetic deferred work.

| Played engine | Version reported by the browser | Journeys passed |
| --- | --- | ---: |
| Chromium | 159.0.8154.6 | 9 |
| Firefox | 159.0 | 9 |
| WebKit | 27.2 | 9 |

Versions come from Playwright browser annotations during the actual run on Windows x64 10.0.26300. The suite uses the existing browser cache and covers 360, 768, 1024 and 1440px, light and dark appearance, system preference, normal and reduced motion, native dialog and drawer controls, and session and operation fixtures. These are tested engine builds. The oldest configured targets, physical devices and assistive technology are separate qualification.

Independent TypeScript, ESLint, production build, npm dependency tree, npm audit and Git whitespace checks passed. npm audit reported zero advisories at verification time. The package files match the checkpoint. All 26 exact direct pins remain, with six runtime dependencies, 20 development dependencies and 286 resolved package entries. Lockfile SHA-256 remains `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F`. These checks do not constitute a complete dependency security assessment. The preview port and browser/test workers were released.

| Initial production asset | Raw bytes | Node gzip bytes | Gzip delta from P11.2.7 |
| --- | ---: | ---: | ---: |
| JavaScript | 326693 | 102199 | 0 |
| CSS | 14837 | 4491 | 0 |
| HTML | 396 | 267 | 0 |

The initial JavaScript stays below 250000 gzip bytes. Emitted assets contained no synthetic credential, private fixture or API route markers. These are shell measurements. Integrated authentication and feature-bundle cost remains unmeasured.
