# Frontend foundation qualification

P11.1.3 covers the accepted foundation screen and an isolated library probe. Starting revision `182f49fc7ac95966c6c478cad7131897ef17532d` on main had a clean tree and zero divergence from the existing origin/main tracking reference. Windows x64 used Node 24.21.0 and npm 11.19.0 from `C:\Program Files\nodejs`.

## Dependency and build evidence

The manifest, installed direct packages and lock agree on all 23 pins. Runtime packages: `@tanstack/react-query@5.108.4`, `react@19.3.1`, `react-dom@19.3.1`. Development packages: `@eslint/js@10.0.1`, `@playwright/test@1.65.2`, `@tailwindcss/vite@4.3.5`, `@testing-library/dom@10.4.2`, `@testing-library/jest-dom@8.0.0`, `@testing-library/react@16.3.3`, `@types/node@24.19.4`, `@types/react@19.3.3`, `@types/react-dom@19.3.0`, `@vitejs/plugin-react@6.3.1`, `eslint@10.16.0`, `eslint-plugin-react-hooks@7.1.1`, `eslint-plugin-react-refresh@0.5.8`, `globals@17.15.0`, `jsdom@31.0.1`, `tailwindcss@4.3.5`, `typescript@6.0.3`, `typescript-eslint@8.74.0`, `vite@8.4.1`, `vitest@5.1.2`.

The working lock's SHA-256 was `4EA89D53202BD3C66BDF853DB6A1919F4CD3E0B4A73E88D0578F75EAFEE24D2D` before and after verification. Git records LF in the index and working copy. The existing installation passed `npm ls --all` (exit 0). A fresh `npm audit --json` returned zero reported advisories across 282 lock entries. The clean-install hash and sampled license/notice review from [P11.1.2](../frontend/README.md) apply to this unchanged lock. Advisory results are point-in-time and release notice review is still pending.

Strict browser, tool and test projects passed typecheck, including both runner configs and every test file. ESLint passed with zero errors or warnings. Browser source retains its original types. The test project gets Node and DOM types for runner code and browser callbacks. The lint configuration scopes Node globals to runner tooling and browser specs, and browser globals to component/probe tests.

The production build passed. Adding tests initially changed the CSS fingerprint because Tailwind's default discovery included test text. The sole production correction scopes Tailwind discovery to the CSS file’s source directory. All emitted asset names and byte counts then matched P11.1.2. No component or runtime JS change was required.

| Asset | Raw bytes | Node gzip bytes | Change |
|---|---:|---:|---:|
| HTML | 446 | 287 | 0 |
| JavaScript | 219651 | 68076 | 0 |
| CSS | 6627 | 2226 | 0 |

Production entry imports lead to the app and stylesheet. The test setup and interception are reachable only from runner configuration. Static inspection found no test markers or provider credential patterns in the emitted assets; JS URLs referenced React diagnostic documentation and W3C namespaces.

## Component and library evidence

`npm test` ran two Vitest files in jsdom with explicit discovery and test-only jest-dom setup. **Four tests passed, zero failed or skipped.** One RTL test verifies the semantic main, named region, heading, foundation text and absence of unsupported controls. It makes no layout or contrast claims.

| Query 5.108.4 probe | Observed synthetic invocations |
|---|---|
| Default online mode, retry disabled | 0 while initially paused; 1 after reconnect, completing the original promise. |
| Always mode, retry disabled | 1 immediate offline attempt, rejected. Still 1 after reconnect and focus. |
| Test-local rejection before mutation creation | Offline error, empty mutation cache, 0 calls. Still 0 after reconnect and focus. One new explicit online action completed once. |

Each case mounts a separate client, disposes subscriptions, clears caches and restores online state and default focus detection. The probes use synthetic functions, await settled mutation outcomes and observe the client’s own reconnect/focus lifecycle. There is no production mutation layer. The results confirm the [qualified library behavior](FRONTEND_TOOLCHAIN_DECISIONS.md). P11.2 must separately prove session-generation checks, stale success and failure handling, single flight and no automatic provider or writer replay.

The unit setup rejects and records fetch, XHR send, WebSocket, EventSource and beacon attempts, including errors caught by the caller. After each test it unmounts DOM and restores mocks, globals and real timers. This guards browser transports used by the suite. Node sockets, child processes and OS-level networking lie outside that boundary.

## Browser qualification

Playwright uses the locked local CLI, one worker, zero retries, a fresh context per case and a strict production preview on 127.0.0.1:4179. Each case checks title, semantic content, visibility and viewport fit, actual canvas/surface background colors, overflow and successful document/JS/CSS loads. Context routing admits only GET requests for the preview document and local JS/CSS assets. WebSockets are intercepted and closed; service workers are blocked. The test collects rejected or failed requests, unsuccessful responses, page exceptions and console errors. These checks cover application traffic observed through browser context APIs. They do not isolate all OS or browser-process traffic.

The owner completed the previously interrupted browser installation using the locked Playwright 1.65.2 CLI and reported successful Firefox and WebKit host validation. On resume, the cache at `C:\Users\ashis\AppData\Local\ms-playwright` contained Chromium and Headless Shell revision 1255, Firefox 1572, WebKit 2388, FFmpeg 1013 and Winldd 1007. No installer was run during the resumed verification.

On 3 December 2026 the local CLI executed the rebuilt production app. Runtime versions below come from the launched browsers. Each viewport was 800 pixels high.

| Browser | 360px | 768px | 1024px | 1440px |
|---|---|---|---|---|
| Chromium 159.0.8154.6 | Pass | Pass | Pass | Pass |
| Firefox 159.0 | Pass | Pass | Pass | Pass |
| WebKit 27.2 | Pass | Pass | Pass | Pass |

One browser spec across three projects produced 12 passes in 13.48 seconds, zero failures, skips or flaky results. Every case loaded the local production document, script and stylesheet, rendered the named content fully in view and showed no horizontal overflow. Computed canvas and surface colors matched #0C0E13 and #141720 respectively. The harness observed zero unexpected application requests, console errors or page exceptions. After runner exit, process and TCP inspection found zero matching test/browser processes and zero listeners on port 4179.

## Acceptance recommendation

Submit P11.1.3 for independent acceptance. The resumed regression reproduced the earlier four Vitest passes and added the 12 real-browser passes, for **16 executed tests, zero failures and zero skips** across three test source files. Typecheck, lint, production build, npm dependency checks and Git whitespace verification passed. Production filenames remained `index.html`, `index-DNCBZQfH.js` and `index-DXbCvh_b.css`. All 23 direct pins matched HEAD, the lock and the installation.

Oldest-supported browser versions, WCAG conformance, integrated backend behavior and P11.2 session/transport protections require separate qualification. P11.2 awaits independent acceptance and authorization. Historical backend evidence remains 402 tests across 58 suites, the development database remains recorded at V3 and public deployment remains blocked.
