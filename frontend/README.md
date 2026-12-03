# CodeCommit AI frontend

This foundation screen mounts React in StrictMode and displays the project identity with local CSS and system fonts. The screen makes no API calls. See the [foundation qualification report](../docs/FRONTEND_FOUNDATION_ACCEPTANCE_REPORT.md) for component, connectivity and browser evidence.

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

- `index.html` and `src/main.tsx` define the HTML and React entry points. `src/App.tsx` contains the foundation screen.
- `src/styles.css` imports Tailwind CSS 4 and defines six theme colors and the system font stack. `vite.config.ts` registers the React and Tailwind plugins and pins production JavaScript targets.
- `tsconfig.json` holds shared strict options. `tsconfig.app.json` scopes JSX and browser libraries to the app. `tsconfig.node.json` checks Vite configuration with Node types. `eslint.config.js` separates browser and tooling rules.
- `package.json`, `package-lock.json` and `.npmrc` record exact direct versions, resolved packages, registry and strict peer policy. Use npm ci for an existing checkout. Changes to the approved pins require review.
- `.env.example` documents the public API origin reserved for later integration. This screen needs no local environment file. VITE-prefixed values are public build inputs. Keep credentials outside the frontend.
- `.gitignore` supplements the repository rules for generated files and local test reports.

The production JavaScript target covers Chrome/Edge 111, Firefox 128 and Safari/iOS 16.4. Transpilation does not polyfill browser APIs or establish CSS support. Minimum-browser rendering and interaction require separate qualification. [Toolchain decisions and exact dependency inventory](../docs/FRONTEND_TOOLCHAIN_DECISIONS.md)

## P11.1.2 verification

On Windows x64 with the versions above, the three runtime and twenty development pins resolved under strict peers. Two transitive Babel archive downloads initially returned 404. The same public registry subsequently served them and the unchanged install command succeeded. The v3 lock records 282 package locations excluding the root. The clean Windows installation contains 246; the remaining 36 are optional. All 276 independently fetched archive entries use the official npm HTTPS registry and SHA-512 integrity. Six nested entries are bundled inside the optional Tailwind WASI archive.

The initial and post-ci lockfile SHA-256 were both `4EA89D53202BD3C66BDF853DB6A1919F4CD3E0B4A73E88D0578F75EAFEE24D2D`. The manifest hash also matched. On the clean install, npm ls --all exited 0 with no missing required or invalid peers, npm audit reported zero advisories at every severity, and typecheck, lint and build exited 0. The audit result describes the checked tree at qualification time.

Installed manifests declared no preinstall, install or postinstall scripts. The lock flags an install script on optional macOS fsevents. Windows platform packages include Rolldown, Tailwind Oxide, Lightning CSS and napi-windows-process-start-time. The lock declares MIT (221 entries), Apache-2.0 (21), MPL-2.0 (12), ISC (11), BSD-2-Clause (8), BlueOak-1.0.0 (4), BSD-3-Clause (3), CC-BY-4.0 (1) and 0BSD (1). The review sampled React, React DOM, Scheduler and Tailwind MIT notices, Lightning CSS’s MPL license, caniuse-lite’s attribution license and Rolldown’s third-party notices. Distribution notice review remains a release task.

| Production output | Bytes | Gzip bytes (Node zlib) |
|---|---:|---:|
| HTML | 446 | 287 |
| JavaScript | 219651 | 68076 |
| CSS | 6627 | 2226 |

Static inspection found all six theme utilities in the emitted CSS and local asset references only in HTML/CSS. JavaScript URL strings referenced React diagnostics and W3C namespace identifiers. Inspection of the source and production output found no provider credential markers, mock authentication or test interception. Browser and network behavior remain to be exercised in P11.1.3.
