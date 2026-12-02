# Frontend toolchain decisions

**P11.1.1 qualification, 2 December 2026.** The installed Node and npm meet the proposed packages’ declared requirements. Exact-version registry checks support the selection below. Installation, resolved-tree auditing, browser execution and application behavior are separate acceptance steps.

## Environment and repository

| Check | Observed result |
|---|---|
| Git | Clean at entry on main, `4aa63003c1cee9f7311dc620c5cd48c165affe4e`, “Establish Phase 11 frontend architecture and API contracts”. Local main and existing origin/main tracking ref differ by 0 commits in either direction. |
| Workspace | `D:\CodeCommit-AI\frontend` exists with zero entries including hidden files. Windows NT 10.0.26300 x64, PowerShell 7.6.9. |
| Active toolchain | `C:\Program Files\nodejs\node.exe` v24.21.0, `npm.cmd` and `npx.cmd` in the same directory, both 11.19.0. npm’s installed engine range is ^20.17.0 or >=22.9.0. |
| PATH conflict | A second node.exe (v24.22.3) is under the Codex WindowsApps runtime. Standard Node wins PATH here. Record resolved paths in CI and subsequent shells; pair npm with its matching Node and avoid relying on the bundled executable. |
| npm | Effective registry https://registry.npmjs.org/, strict-ssl=true, legacy-peer-deps=false. Sandboxed DNS failed; approved read-only HTTPS registry requests succeeded. Check availability in the actual install context. |
| Ignore rules | node_modules/, dist/, build/, .npm/, coverage/, logs, .env and .env.* ignored; .env.example excepted. package.json and package-lock.json belong under version control. Add Playwright output ignores at setup if used. |

Use Node **24 LTS**. The official release index lists **24.23.0** with npm **11.21.3** as the current 24.x pair. Prefer that pair for a newly provisioned environment; the audited 24.21.0/11.19.0 pair meets the declared ranges. Standardize one exact pair for generating the lock and running CI. No host upgrade was performed. [Node release schedule](https://nodejs.org/en/about/previous-releases) · [Official release index](https://nodejs.org/dist/index.json)

## Exact candidates and peer compatibility

Each link is the official exact npm manifest checked on the date above. All 36 candidates are stable releases without a deprecation marker. Each row shares the direct-advisory result below. An em dash means no Node engine declared or no peer in this selection, respectively. The peer column includes required peers and selected optional peers. Other optional adapters, compilers, preprocessors and test environments are excluded. React and TS compatibility is declared where a peer or declaration floor exists; absence of a peer is only metadata evidence. Native builds, TypeScript declaration compilation and runtime integration still require qualification.

| Package / official manifest | Exact | Node engine | Peers used by this set | SPDX license | First use / installation scope |
|---|---|---|---|---|---|
| [react](https://registry.npmjs.org/react/19.3.1) | 19.3.1 | >=0.10.0 | — | MIT | P11.1.2 runtime |
| [react-dom](https://registry.npmjs.org/react-dom/19.3.1) | 19.3.1 | — | react ^19.3.1 | MIT | P11.1.2 runtime |
| [typescript](https://registry.npmjs.org/typescript/6.0.3) | 6.0.3 | >=14.17 | — | Apache-2.0 | P11.1.2 dev |
| [vite](https://registry.npmjs.org/vite/8.4.1) | 8.4.1 | ^20.19.0 \|\| >=22.12.0 | @types/node ^20.19.0 \|\| >=22.12.0 (opt.) | MIT | P11.1.2 dev |
| [@vitejs/plugin-react](https://registry.npmjs.org/@vitejs/plugin-react/6.3.1) | 6.3.1 | ^20.19.0 \|\| >=22.12.0 | vite ^8.0.0 | MIT | P11.1.2 dev |
| [tailwindcss](https://registry.npmjs.org/tailwindcss/4.3.5) | 4.3.5 | — | — | MIT | P11.1.2 dev |
| [@tailwindcss/vite](https://registry.npmjs.org/@tailwindcss/vite/4.3.5) | 4.3.5 | — | vite ^5.2.0 \|\| ^6 \|\| ^7 \|\| ^8 | MIT | P11.1.2 dev |
| [@types/react](https://registry.npmjs.org/@types/react/19.3.3) | 19.3.3 | — | — | MIT | P11.1.2 dev |
| [@types/react-dom](https://registry.npmjs.org/@types/react-dom/19.3.0) | 19.3.0 | — | @types/react ^19.3.0 | MIT | P11.1.2 dev |
| [@types/node](https://registry.npmjs.org/@types/node/24.19.4) | 24.19.4 | — | — | MIT | P11.1.2 dev |
| [react-router](https://registry.npmjs.org/react-router/8.5.3) | 8.5.3 | >=22.22.0 | react >=19.2.7; react-dom >=19.2.7 (opt.); @types/react >=19.2.0 (opt.); @types/react-dom >=19.2.0 (opt.) | MIT | P11.2 routing |
| [@tanstack/react-query](https://registry.npmjs.org/@tanstack/react-query/5.108.4) | 5.108.4 | — | react ^18 \|\| ^19; @types/react ^18 \|\| ^19 (opt.) | MIT | P11.1.2 runtime |
| [zod](https://registry.npmjs.org/zod/4.6.7) | 4.6.7 | — | — | MIT | P11.2 boundary validation |
| [react-hook-form](https://registry.npmjs.org/react-hook-form/7.92.0) | 7.92.0 | >=18.0.0 | react ^16.8.0 \|\| ^17 \|\| ^18 \|\| ^19; @types/react * (opt.) | MIT | P11.3 forms |
| [@hookform/resolvers](https://registry.npmjs.org/@hookform/resolvers/7.0.10) | 7.0.10 | — | zod ^3.25.0 \|\| ^4.0.0 (opt.); react-hook-form ^7.55.0 | MIT | P11.3 Zod adapter |
| [shadcn](https://registry.npmjs.org/shadcn/4.23.1) | 4.23.1 | >=20.18.1 | — | MIT | P11.2 reviewed CLI only |
| [lucide-react](https://registry.npmjs.org/lucide-react/1.86.0) | 1.86.0 | — | react ^16.5.1 \|\| ^17.0.0 \|\| ^18.0.0 \|\| ^19.0.0; @types/react * (opt.) | ISC | P11.2 icons |
| [react-markdown](https://registry.npmjs.org/react-markdown/10.1.0) | 10.1.0 | — | react >=18; @types/react >=18 | MIT | P11.8 safe answers |
| [remark-gfm](https://registry.npmjs.org/remark-gfm/4.0.1) | 4.0.1 | — | — | MIT | P11.8 Markdown tables/lists |
| [@xyflow/react](https://registry.npmjs.org/@xyflow/react/13.0.3) | 13.0.3 | >=20 | react >=18; react-dom >=18; @types/react >=18 (opt.); @types/react-dom >=18 (opt.) | MIT | P11.9 graph canvas |
| [@dagrejs/dagre](https://registry.npmjs.org/@dagrejs/dagre/3.1.4) | 3.1.4 | — | — | MIT | P11.9 directed layout |
| [eslint](https://registry.npmjs.org/eslint/10.16.0) | 10.16.0 | ^20.19.0 \|\| ^22.13.0 \|\| >=24 | — | MIT | P11.1.2 dev |
| [@eslint/js](https://registry.npmjs.org/@eslint/js/10.0.1) | 10.0.1 | ^20.19.0 \|\| ^22.13.0 \|\| >=24 | eslint ^10.0.0 (opt.) | MIT | P11.1.2 dev |
| [typescript-eslint](https://registry.npmjs.org/typescript-eslint/8.74.0) | 8.74.0 | ^18.18.0 \|\| ^20.9.0 \|\| >=21.1.0 | eslint ^8.57.0 \|\| ^9.0.0 \|\| ^10.0.0; typescript >=4.8.4 <6.1.0 | MIT | P11.1.2 dev |
| [eslint-plugin-react-hooks](https://registry.npmjs.org/eslint-plugin-react-hooks/7.1.1) | 7.1.1 | >=18 | eslint ^3.0.0 \|\| ^4.0.0 \|\| ^5.0.0 \|\| ^6.0.0 \|\| ^7.0.0 \|\| ^8.0.0-0 \|\| ^9.0.0 \|\| ^10.0.0 | MIT | P11.1.2 dev |
| [eslint-plugin-react-refresh](https://registry.npmjs.org/eslint-plugin-react-refresh/0.5.8) | 0.5.8 | — | eslint ^9 \|\| ^10 | MIT | P11.1.2 dev |
| [globals](https://registry.npmjs.org/globals/17.15.0) | 17.15.0 | >=18 | — | MIT | P11.1.2 dev |
| [vitest](https://registry.npmjs.org/vitest/5.1.2) | 5.1.2 | ^22.12.0 \|\| ^24.0.0 \|\| >=26.0.0 | vite ^6.4.0 \|\| ^7.0.0 \|\| ^8.0.0; jsdom * (opt.); @types/node ^22.0.0 \|\| >=24.0.0 (opt.) | MIT | P11.1.2 dev |
| [jsdom](https://registry.npmjs.org/jsdom/31.0.1) | 31.0.1 | ^22.22.2 \|\| ^24.15.0 \|\| >=26.0.0 | — | MIT | P11.1.2 dev |
| [@testing-library/react](https://registry.npmjs.org/@testing-library/react/16.3.3) | 16.3.3 | >=18 | react ^18.0.0 \|\| ^19.0.0; react-dom ^18.0.0 \|\| ^19.0.0; @types/react ^18.0.0 \|\| ^19.0.0 (opt.); @types/react-dom ^18.0.0 \|\| ^19.0.0 (opt.); @testing-library/dom ^10.0.0 | MIT | P11.1.2 dev |
| [@testing-library/dom](https://registry.npmjs.org/@testing-library/dom/10.4.2) | 10.4.2 | >=18 | — | MIT | P11.1.2 dev |
| [@testing-library/jest-dom](https://registry.npmjs.org/@testing-library/jest-dom/8.0.0) | 8.0.0 | >=22 | vitest >=5 <6 (opt.); @testing-library/dom >=10 <11 | MIT | P11.1.2 dev |
| [@testing-library/user-event](https://registry.npmjs.org/@testing-library/user-event/14.6.14) | 14.6.14 | >=12 | @testing-library/dom >=7.21.4 | MIT | P11.2 interaction tests |
| [msw](https://registry.npmjs.org/msw/3.0.8) | 3.0.8 | >=22.12.0 | vite >=6 (opt.); typescript >=5.9.x (opt.) | MIT | P11.2 test interception |
| [@playwright/test](https://registry.npmjs.org/@playwright/test/1.65.2) | 1.65.2 | >=20 | — | Apache-2.0 | P11.1.2 dev |
| [@axe-core/playwright](https://registry.npmjs.org/@axe-core/playwright/4.14.1) | 4.14.1 | >=22.12.0 | playwright-core >= 1.0.0 | MPL-2.0 | P11.11 accessibility (earlier if used) |

TypeScript 7.0.2 was the current stable release but typescript-eslint 8.74.0 requires TypeScript below 6.1. Select 6.0.3. The React, React DOM and Node declaration packages declare a TypeScript 5.6 floor. Align Node declarations to the host major (24.19.4) and both React runtimes to 19.3.1. Router, Query, form hooks, Markdown, graph and testing peers accept the React 19 selection. ESLint 10 satisfies both React plugins and typescript-eslint. React Flow and Dagre both ship declarations. Dagre supplies its own graphlib dependency and has no React peer. Their integration will map measured node dimensions and layout coordinates in an adapter at P11.9.

Vite 8 satisfies the React and Tailwind Vite plugins and Vitest 5. jsdom 31 admits the installed Node 24 patch; jest-dom 8 admits Vitest 5 and DOM Testing Library 10. Declare @testing-library/dom because the React test adapter requires it. Declare globals for typed flat-config browser and Node global sets. Playwright Test resolves playwright 1.65.2 and playwright-core 1.65.2, satisfying axe’s core peer. Query resolves query-core 5.108.4. A read-only semver comparison checked 42 selected peer edges and all declared Node ranges, with zero mismatches. Installation may expose further mandatory transitive peers.

Use the pinned shadcn CLI only when adding reviewed component source. Inspect the proposed files, registry origin and any added packages before using the Vite setup. Avoid unversioned CLI execution. Use escaped plain code text for excerpts; the approved reader provides no need for a syntax highlighter. [Official Vite setup for shadcn](https://ui.shadcn.com/docs/installation/vite)

## Security and license evidence

The npm public bulk advisory endpoint returned `{}` for all 36 proposed exact name/version pairs plus the selected query-core and playwright-core. This means **no applicable advisory returned by that source** for those versions on the check date. Confirmed historical example: CVE-2025-55182 affects specific React Server Components packages. This client-rendered SPA proposes none of those packages. Registry and vendor checks cannot establish exhaustive advisory coverage. No resolved tree or transitive audit exists yet. Recheck deferred pins when adopted. Review advisories for the actual lock, native build tooling, copied UI code and browser binaries separately. Record scope, severity and disposition; do not auto-fix. [npm advisory protocol](https://docs.npmjs.com/cli/v11/commands/npm-audit#bulk-advisory-endpoint) · [React vendor advisory](https://react.dev/blog/2025/12/03/critical-security-vulnerability-in-react-server-components)

The table records registry-declared licenses. Preserve applicable license notices for redistributed output and copied components. Review MPL-2.0 for the axe test integration and inspect bundled third-party notices after resolution. CLI dependencies and browser distribution terms need their own review when used.

## Explicit submissions and TanStack Query

In 5.108.4, the default online mode can pause **before the first attempt**. Disabling retries only governs subsequent attempts. Always mode permits an immediate attempt regardless of reported connectivity. OfflineFirst permits the first attempt and can pause retries while offline. QueryClientProvider mounts its client; the mounted client subscribes to focus and online events and invokes paused-mutation resumption. Calling resumePausedMutations explicitly can also continue paused work. Shared mutation scopes can queue operations even in always mode. The online manager starts optimistic and listens for connectivity events. Neither that signal nor navigator.onLine establishes reachability of this API. [Network mode guide](https://tanstack.com/query/latest/docs/framework/react/guides/network-mode) · [Exact retryer](https://unpkg.com/@tanstack/query-core@5.108.4/src/retryer.ts) · [Client subscriptions](https://unpkg.com/@tanstack/query-core@5.108.4/src/queryClient.ts) · [Mutation scopes](https://unpkg.com/@tanstack/query-core@5.108.4/src/mutationCache.ts) · [Online manager](https://unpkg.com/@tanstack/query-core@5.108.4/src/onlineManager.ts)

P11.2 policy: on an explicit gesture acquire a synchronous single-flight guard and capture the session generation. Reject known offline immediately **before submitting any mutation**. On dispatch recheck generation, active session and offline indicators before native Fetch. Use `networkMode: 'always'`, `retry: false`, no serial scope, persistence, background sync or replay queue. Disable automatic mount, reconnect and focus fetching for provider-backed reads. If connectivity appears available and the API is unreachable, allow one immediate attempt, report failure and require a fresh gesture. On ambiguous writer outcomes reconcile via owned job reads. Session change aborts outstanding requests and drops the old private client. Guard both success and failure handlers against stale generations.

In P11.2 use a transport spy and controlled connectivity/focus: (1) known-offline submit yields an immediate error and zero HTTP calls, including after reconnect and focus; (2) unknown outage yields at most one attempted fetch and no delayed retry; (3) double submission yields at most one request; (4) superseding the session before dispatch yields zero old-session requests; (5) late success and late failure, including 401, cannot change the new session. P11.1.1 establishes source behavior only.

## Browser, build and test policy

Target Chrome/Edge 111+, Firefox 128+ and Safari/iOS Safari 16.4+ as minimum engine families, subject to real-browser qualification. Set explicit build targets to these floors. Tailwind v4 needs modern CSS and Vite’s JS transform cannot polyfill browser APIs. Feature-detect or avoid newer APIs, including when validating Unicode. Test current Chromium, Firefox and WebKit and distinguish engine smoke tests from evidence at the oldest supported versions. [Vite build target](https://vite.dev/guide/build) · [Tailwind browser requirements](https://tailwindcss.com/docs/compatibility)

Use a minimal React TypeScript Vite template layout, with manually reviewed exact pins and no floating scaffolder. Separate browser and Node tool tsconfigs, strict mode, noEmit, bundler module resolution, react-jsx, noUncheckedIndexedAccess and exactOptionalPropertyTypes. Typecheck independently of Vite transpilation. Attach React and Tailwind Vite plugins, import Tailwind through CSS and define accepted design tokens in CSS. Use ESLint flat ESM config, JS and TS recommended rules, Hooks and React Refresh, with globals scoped by file role. Keep dev server on loopback. VITE_* values are public build inputs: permit only a validated public API origin; signing keys, database, GitHub and Gemini credentials belong outside the frontend. Keep mock setup confined to tests.

## Later installation and acceptance

**P11.1.2, after explicit approval.** From frontend/ after creating the reviewed private manifest, these proposed commands install only foundation dependencies. Query is included for the P11.1 offline probe. Keep feature dependencies in their indicated milestones. Pin every direct version exactly, retain one npm lockfile and enable strict peer resolution. Do not use force or legacy peer flags.

```powershell
npm.cmd install --save-exact --strict-peer-deps react@19.3.1 react-dom@19.3.1 @tanstack/react-query@5.108.4
npm.cmd install --save-dev --save-exact --strict-peer-deps typescript@6.0.3 vite@8.4.1 @vitejs/plugin-react@6.3.1 tailwindcss@4.3.5 @tailwindcss/vite@4.3.5 @types/react@19.3.3 @types/react-dom@19.3.0 @types/node@24.19.4 eslint@10.16.0 @eslint/js@10.0.1 typescript-eslint@8.74.0 eslint-plugin-react-hooks@7.1.1 eslint-plugin-react-refresh@0.5.8 globals@17.15.0 vitest@5.1.2 jsdom@31.0.1 @testing-library/react@16.3.3 @testing-library/dom@10.4.2 @testing-library/jest-dom@8.0.0 @playwright/test@1.65.2
```

Accept P11.1.2 when manifest and lock agree, npm ls reports no invalid or missing required peers, the full npm audit and license review have recorded dispositions, strict typecheck, lint and production build pass, and a clean `npm.cmd ci --strict-peer-deps` reproduces the installation without changing the lockfile. Record Node/npm versions and lockfile hash before and after. Investigate resolution or advisory failures before changing a pin.

**P11.1.3.** Configure Vitest with jsdom and jest-dom’s Vitest setup, unmount/clean after tests and fail unexpected network access. Run one offline RTL render smoke and a scoped Query probe with simulated offline/reconnect. For browser smoke, use the locked local Playwright CLI, e.g. `.\node_modules\.bin\playwright.cmd install chromium firefox webkit` on the approved machine. Record browser revisions and cache location, and reuse the matching cache for offline execution. Accept when the pinned browsers launch, the fixture-free shell renders, smoke tests pass with no real backend/provider requests, and production startup contains no test interception. Windows 11+, current supported Node 24 and the corresponding Playwright browser binaries are the intended host baseline. [Playwright requirements](https://playwright.dev/docs/intro) · [Browser management](https://playwright.dev/docs/browsers)

These steps preserve the [accepted frontend architecture](FRONTEND_ARCHITECTURE.md), [API contracts](FRONTEND_API_CONTRACTS.md) and [delivery gates](FRONTEND_DEVELOPMENT_PLAN.md). Backend acceptance remains 402 tests across 58 suites. The recorded development database remains V3 and public deployment remains blocked. P11.1 is pending.
