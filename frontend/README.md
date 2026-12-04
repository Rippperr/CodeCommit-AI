# CodeCommit AI frontend

This foundation screen mounts React in StrictMode and displays the project identity with local CSS and system fonts. The screen makes no API calls. See the [foundation qualification report](../docs/FRONTEND_FOUNDATION_ACCEPTANCE_REPORT.md) for component, connectivity and browser evidence.

The shared header offers a keyboard-accessible Appearance selector for dark, light or system preference. It stores only `codecommit-ai.theme`. The [design system](../docs/FRONTEND_DESIGN_SYSTEM.md) documents palettes, contrast and shell interaction conventions.

## Local development

Run these commands from `frontend/` with Node **24.21.0** and npm **11.19.0**. On the qualified Windows workstation both resolve under `C:\Program Files\nodejs`.

| Command | Purpose |
|---|---|
| `npm.cmd ci --strict-peer-deps` | Install the exact locked tree from the public npm registry. |
| `npm.cmd run dev` | Serve locally at http://localhost:5173. An occupied port stops startup. |
| `npm.cmd run typecheck` | Check browser source, tooling and tests independently of bundling. |
| `npm.cmd run lint` | Run the scoped ESLint flat configuration. |
| `npm.cmd run build` | Typecheck all three configurations and generate production assets in dist/. |
| `npm.cmd run preview` | Preview the last build on localhost, default port 4173. |

## Running foundation tests

Run `npm.cmd test` for one Vitest run, or `npm.cmd run test:watch` during editing. Vitest uses jsdom and discovers only `tests/unit/**/*.test.{ts,tsx}`. The setup installs jest-dom matchers, rejects unexpected browser transport calls, and restores the test environment after each case.

Use `npm.cmd run browsers:install` once per Playwright revision to install the three engines using the locked local CLI. Run `npm.cmd run build`, then `npm.cmd run test:browser`. Playwright discovers only `tests/browser/**/*.spec.ts`, starts a temporary production preview at http://127.0.0.1:4179 and requires the port to be free. Each case gets a fresh context. Browser downloads and generated results are local artifacts.

## Source layout

The P11.1.3 regression passed four Vitest tests and twelve production browser cases across Chromium, Firefox and WebKit. Use the existing matching browser cache when available. Full versions, viewport results and isolation limits are in the qualification report above.

- `index.html` and `src/main.tsx` mount the browser router. `src/app/routes.tsx` supplies public breadcrumb labels and nests feature content inside the outlet in `src/app/AppShell.tsx`. `src/app/RouteViews.tsx` owns unavailable, missing and standalone failure views. `src/features/foundation/FoundationPage.tsx` renders the overview and planned capability descriptions. The app composes features and shared components using relative imports.
- `src/styles.css` imports Tailwind CSS 4 and defines six theme colors and the system font stack. `vite.config.ts` registers the React and Tailwind plugins and pins production JavaScript targets.
- `tsconfig.json` holds shared strict options. `tsconfig.app.json` scopes JSX and browser libraries to the app. `tsconfig.node.json` checks Vite configuration with Node types. `eslint.config.js` separates browser and tooling rules.
- `package.json`, `package-lock.json` and `.npmrc` record exact direct versions, resolved packages, registry and strict peer policy. Use npm ci for an existing checkout. Changes to the approved pins require review.
- `.env.example` documents the typed client's public API origin. The shell needs no local environment file. VITE-prefixed values are public build inputs. Keep credentials outside the frontend. [Frontend API client](../docs/FRONTEND_API_CLIENT.md)
- `.gitignore` supplements the repository rules for generated files and local test reports.

The production JavaScript target covers Chrome/Edge 111, Firefox 128 and Safari/iOS 16.4. Transpilation does not polyfill browser APIs or establish CSS support. Minimum-browser rendering and interaction require separate qualification. [Toolchain decisions and exact dependency inventory](../docs/FRONTEND_TOOLCHAIN_DECISIONS.md)

## P11.1.2 verification

The following section records the historical pre-router baseline.

On Windows x64 with the versions above, the three runtime and twenty development pins resolved under strict peers. Two transitive Babel archive downloads initially returned 404. The same public registry subsequently served them and the unchanged install command succeeded. The v3 lock records 282 package locations excluding the root. The clean Windows installation contains 246; the remaining 36 are optional. All 276 independently fetched archive entries use the official npm HTTPS registry and SHA-512 integrity. Six nested entries are bundled inside the optional Tailwind WASI archive.

The initial and post-ci lockfile SHA-256 were both `4EA89D53202BD3C66BDF853DB6A1919F4CD3E0B4A73E88D0578F75EAFEE24D2D`. The manifest hash also matched. On the clean install, npm ls --all exited 0 with no missing required or invalid peers, npm audit reported zero advisories at every severity, and typecheck, lint and build exited 0. The audit result describes the checked tree at qualification time.

Installed manifests declared no preinstall, install or postinstall scripts. The lock flags an install script on optional macOS fsevents. Windows platform packages include Rolldown, Tailwind Oxide, Lightning CSS and napi-windows-process-start-time. The lock declares MIT (221 entries), Apache-2.0 (21), MPL-2.0 (12), ISC (11), BSD-2-Clause (8), BlueOak-1.0.0 (4), BSD-3-Clause (3), CC-BY-4.0 (1) and 0BSD (1). The review sampled React, React DOM, Scheduler and Tailwind MIT notices, Lightning CSS’s MPL license, caniuse-lite’s attribution license and Rolldown’s third-party notices. Distribution notice review remains a release task.

| Production output | Bytes | Gzip bytes (Node zlib) |
|---|---:|---:|
| HTML | 446 | 287 |
| JavaScript | 219651 | 68076 |
| CSS | 6627 | 2226 |

Static inspection found all six theme utilities in the emitted CSS and local asset references only in HTML/CSS. JavaScript URL strings referenced React diagnostics and W3C namespace identifiers. Inspection of the source and production output found no provider credential markers, mock authentication or test interception. Browser and network behavior remain to be exercised in P11.1.3.

## P11.2.1 routing

The data router uses one route table for browser history and memory-based tests. Its root outlet shares a main landmark and its error boundary displays a sanitized recovery message. The root path retains the foundation screen. The following registered paths display only a generic unavailable message and a fixed internal link home:

- `/login` and `/register`.
- `/repositories/:id` and its `jobs`, `files`, `search`, `chat`, `dependencies` and `impact` children.

Unknown paths display “Page not found”. A direct document request requires the host to serve the SPA entry for frontend routes, as Vite preview does. No loader or action fetches private data. No route infers ownership, trusts URL return destinations or reads authentication flags. Later guards require the session module and validated internal return routes; backend authorization remains authoritative. The small views share the initial bundle. Route-level loading UI and deferred chunks belong with substantial workspace features.

The verified public manifest for react-router 8.5.3 requires Node >=22.22.0, React >=19.2.7 and compatible optional React DOM and declaration peers. The selected Node 24.21.0, React/DOM 19.3.1 and React 19 types satisfy these constraints. TypeScript 6.0.3 compiled the package declarations and DOM provider entry. Browser history, URL handling and direct navigation ran in all three qualified engines. Oldest supported versions remain unverified. [Registry manifest](https://registry.npmjs.org/react-router/8.5.3) · [Route object API](https://reactrouter.com/start/data/routing)

The prior 23 direct pins remain unchanged. The new MIT router adds two MIT transitive packages, @remix-run/route-pattern 0.22.1 and cookie-es 3.1.1. Their three registry archives have SHA-512 integrity. The only previous package entry changed was @types/react-dom, reclassified from dev to devOptional with the same version and integrity. Full npm audit returned zero reported advisories over 285 lock entries. Strict npm ci and npm ls --all passed. Lock SHA-256 before and after ci: `6737FA2709E7AE67D8770178B1610CF33293B6AC7C7A82E658E5E7350CDBEEA4`.

Independent typecheck, lint and production build passed. Vitest passed 15 tests in three files, including all reserved routes, recovery, an unknown nested path and the original three offline probes. All 12 Playwright journeys passed with zero skips across the three engines and four viewport widths. Each exercised direct deep links, return home, back/forward and an unmatched document, with the existing network and rendering assertions active. Use the test commands above with the existing browser cache.

Initial production JavaScript measured 316182 bytes raw and 98801 bytes gzip, up 30725 gzip bytes from the pre-router foundation and below the 250 KB initial budget. CSS measured 6746/2255 bytes raw/gzip and HTML 446/285. There are no lazy chunks. The increase includes the history/data router, DOM provider and route views. Source and asset checks found no test interception, mock authentication or credential markers.

## P11.2.3 shell qualification

Overview is the sole sidebar destination. Planned capabilities contain no links or fabricated data. Reserved URLs show generic unavailable content; the title and breadcrumb derive from trusted route handles. The root title is CodeCommit AI. Unavailable and missing pages use their state label followed by the product name. The standalone failure view uses Page error and provides a return-home link independently of the shell.

AppShell owns the header, desktop rail, native drawer, skip link and nested outlet. Client navigation focuses main after a location-key change. Initial render and theme changes preserve focus. Opening the drawer focuses Close; Escape and explicit close return to the trigger. Navigation and desktop resize move focus to main. The drawer mirrors the element’s current open state when handling an asynchronous close event, including rapid reopening. It releases background pointer and keyboard interaction on dismissal. No custom focus trap or persisted navigation state is used.

**Review findings.** SHELL-01 added one normal-motion journey per engine at 360px, including three immediate keyboard open/Escape cycles, the 180ms transition, reopening, desktop resize, scroll unlock, background focus recovery and navigation. These probes exposed Chromium focus loss under animation. The final fix releases native modal overlay behavior immediately and reads the live dialog state on close notifications. SHELL-02 exercises initial close-button focus, forward and reverse movement, six repeated presses in each direction, explicit attempts to focus a background control, trigger restoration and destination focus. The test allows the browser chrome boundary and requires both drawer controls to remain reachable. No application-level keyboard trap is involved.

**Dependency evidence.** Node 24.21.0 and npm 11.19.0 resolved from the standard Windows installation. The ISC-licensed lucide-react 1.86.0 manifest declares no Node engine or runtime dependencies; the React peer includes 19 and its optional declaration peer accepts the installed React types. Verified the published declarations, installed named exports and compilation under TypeScript 6.0.3. The 24 previous pins and existing package entries are unchanged. Lucide is the only added package, bringing direct pins to 25. Its official registry archive has SHA-512 integrity. The exact-version public advisory check and full npm audit returned zero applicable advisories in the checked sources. Clean npm ci with strict peers passed during initial implementation. Lock SHA-256 before and after ci and at final verification was `9B53CEE54AB3E6F53717ADE705B7973DE669ED5CED57E487E91D06EDBDE63F16`. [Exact manifest](https://registry.npmjs.org/lucide-react/1.86.0)

**Evidence provenance.** Before the resume the owner independently passed typecheck, lint, build (5.20s), 24 Vitest cases and 12 Playwright journeys (23.4s) and approved five screenshots. Final verification used the updated tests and the owner's existing browser cache. The reduced-motion matrix still covers Chromium, Firefox and WebKit at 360, 768, 1024 and 1440px in both themes. Unit coverage includes theme (8), offline probes (3), overview (1) and routes/drawer state (12). The shared browser harness continues to reject unexpected requests, WebSockets, response failures, page exceptions and console errors. This is application-context isolation, not process-wide network confinement.

Final resumed run: independent typecheck, lint, production build, npm ls --all, npm audit --json and Git whitespace checks passed. Vitest passed all 24 tests in four files. Playwright passed all 15 journeys (12 reduced-motion plus 3 normal-motion), zero failures or skips. All three engines passed the normal-motion keyboard boundary probes. The Chromium regression also passed three consecutive focused runs.

| Final production asset | Raw bytes | Node gzip bytes | Gzip change from P11.2.2 |
|---|---:|---:|---:|
| index.html | 396 | 266 | −1 |
| index-DOxWxqvY.js | 326599 | 102161 | +2921 |
| index-DD9ShQ-q.css | 11937 | 3894 | +1027 |

The single initial JS asset stays below 250000 gzip bytes. Inspection of the emitted icon definitions found exactly chevron-right, git-branch, menu, panels-top-left, search, terminal, waypoints and x. Local markup and CSS use no remote assets. Source review and production marker checks found no application API, test interception, mock authentication or provider credentials.

The browser suite captures five PNGs under ignored `frontend/test-results/shell/`: desktop-dark.png, desktop-light.png, mobile-dark.png, mobile-drawer.png and mobile-light.png. Desktop captures use 1440×800; mobile captures use 360×800. Full WCAG, assistive technology, minimum browser versions and integrated backend qualification remain open. Public deployment remains blocked.

## Shared UI components

P11.2.4 introduces native controls, dialogs, feedback and application states. The component guide includes usage, test isolation and production measurements. Independent acceptance is pending. [Shared UI components](../docs/FRONTEND_UI_COMPONENTS.md)

The P11.2.4 independent review corrections qualify enabled-only button interaction styles, native form validation and dialog focus restoration. The component guide records the final evidence. [Shared UI components](../docs/FRONTEND_UI_COMPONENTS.md)

## P11.2.6 session infrastructure

The memory-only session store, route guards and generation-bound private QueryClient have an isolated test integration. The production shell retains its public foundation and reserved routes while API-02 response-size hardening and integrated runtime qualification remain pending. [Session architecture and evidence](../docs/FRONTEND_SESSION_ARCHITECTURE.md)

## P11.2.7 operation safety

The offline-qualified operation manager adds synchronous single flight, known-offline admission, generation and presentation ownership, and explicit acknowledgement of uncertain writes. The production shell retains its public foundation pending API-02 response-size hardening. [Operation policy and evidence](../docs/FRONTEND_OPERATION_SAFETY.md)

## P11.2.8 application foundation acceptance

The complete offline foundation qualification awaits independent acceptance. Use the application report for current regression, browser versions and the production shell bundle baseline. The P11.1 report remains the toolchain qualification. API-02 requires separate implementation and independent acceptance before production authentication, current-user or feature API wiring. [Application foundation acceptance](../docs/FRONTEND_APPLICATION_FOUNDATION_ACCEPTANCE.md) · [API-02 hardening plan](../docs/FRONTEND_API_02_HARDENING_PLAN.md)
