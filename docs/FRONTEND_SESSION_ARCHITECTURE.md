# Frontend session architecture

P11.2.6 implements the session boundary and awaits independent acceptance. The clean starting checkpoint was `e7ec73e61f4c56a43e75722036d168c2c31db3e6` on main with the local origin/main tracking reference at the same commit.

## Backend contract and components

The public named login operation posts email and password. AuthController returns a no-store 200 containing accessToken, tokenType Bearer and expiresIn. JwtService issues HS256 tokens and JwtConfiguration enforces a 15-minute lifetime and server-side timestamp validation. The client accepts exactly 900 seconds and does not apply server clock skew as extra client lifetime. The authenticated, no-store GET /auth/me resolves the live enabled account through AccountJwtAuthenticationConverter. The backend remains authoritative for signature, claims, role and authorization. The stateless security allowlist provides no logout, refresh or revocation route.

- **sessionStore.ts** owns the state machine, candidate and verified session, timers, generation, typed request capability and private QueryClient.
- **cancellation.ts** links the caller and owning signals with native AbortController and cleans up both listeners. It races pending work against cancellation, so callers can stop waiting even when a transport ignores the signal.
- **SessionProvider.tsx and sessionContext.ts** provide verified UI state and explicit login/logout commands through React. The protected subtree gets a separate request capability. No React context exposes the bearer.
- **SessionRoutes.tsx and returnRoute.ts** provide protected and anonymous-only route boundaries and memory-only validated return destinations.

## Lifecycle and expiration

The store begins anonymous. An explicit login moves it to authenticating and captures wall time and monotonic time before dispatch. After the typed client validates the login response, the store verifies the candidate using only its token and the existing currentUser operation. The verifying state has no private client or authenticated user. A successful, current verification publishes the authenticated identity and a fresh private client. Anonymous and transitional states expose no credentials. Password references used for dispatch are dropped immediately after invoking the API client. JavaScript strings cannot be reliably zeroized.

A newer pending login supersedes the earlier candidate and aborts it. A published session must be signed out before starting another login. Every attempt receives a generation. Candidate and published session share one ownership identity during verification and publication. Before dispatch and after awaited success or failure, the store checks the owner and lifetime. Logout, supersession, expiry and unmount invalidate the owner first. A stale completion cannot publish state or change a newer session. A caller abort rejects promptly without treating an interrupted request as proof that the server did not execute it.

The remaining time is 900,000 ms minus the greater elapsed duration from Date.now and performance.now. Either elapsed clock can expire the session, including exactly at the boundary. A nonfinite or observed backward clock sample expires the owner. Candidates use the same deadline as the eventual published session. A timer schedules the next check and is guarded by owner identity. Focus, pageshow, visibility changes, private access and request boundaries also recheck the deadline. Wall time catches elapsed time across sleep where the monotonic clock pauses. If both clocks miss elapsed time that JavaScript cannot observe, the server still evaluates the authoritative expiry. No token claims, refresh or sliding lifetime participate in the decision.

## Private operations and cache

Protected consumers call `usePrivateRequest()` with a named authenticated API method, matching input and optional AbortSignal. The closed capability binds the exact owner. It injects the bearer and linked signal only at dispatch. Public login, health and registration are outside this capability. The existing typed client owns routes, origins, headers, serialization and response validation. A current private HTTP 401 terminates its owner. A public login or candidate verification 401 fails its attempt. A stale or caller-cancelled 401 cannot invalidate a newer owner. A 403 or other failure is delivered without ending the session.

Each verified owner gets a new in-memory QueryClient. RequireSession mounts it only around that generation's protected subtree. Default query and mutation retries are disabled, and private queries disable automatic refetch on mount, window focus and reconnect. Default network mode is always so the retryer does not defer an initial attempt. The private client suppresses generic paused-mutation resumption. P11.2.7 owns feature-level known-offline admission, mutation single flight, late feature callback handling and reconciliation of ambiguous writes. No feature mutation executor is attached here.

Termination first detaches the owner and authenticated snapshot. It discards credential and client references, cancels the timer and aborts the owner's signal. It cancels queries and clears the old query and mutation caches. Then React observes the anonymous snapshot and unmounts the private subtree. Unresolved transport work belongs to the disposed generation. Double logout is safe. Client logout does not revoke an already-issued server token. Provider cleanup removes focus and resume listeners and terminates any remaining owner. React StrictMode is exercised with the offline provider.

## Navigation and integration

The guard redirects anonymous protected visits to login with replacement and no router state. It remembers only an allowlisted route name and canonical-shaped repository UUID in memory. Query and fragment are discarded. The reconstructed destination is validated again before navigation. Unknown destinations, absolute and protocol-relative targets, encoded and ambiguous path segments, and login/register loops fall back to overview. The provider records opaque navigation-entry keys for protected visits. Logout, expiry, HTTP 401 and store replacement cannot turn one of those entries into an anonymous return target when the guard remounts. Keep one provider mounted for the router lifetime. Replacing its store is supported and does not reset the protected-entry history.

The production entry point and existing reserved routes continue to serve the public foundation. The provider, guard and authenticated QueryClient are wired only in test fixtures. The integrated API-02 gate remains mandatory before production feature wiring, including login and identity verification. Integrated qualification must establish per-operation response-byte budgets or paging and verify bounded consumption. No broad limit or actual backend request was introduced. Reload begins anonymous. Only the existing appearance choice persists.

## Qualification and limits

Vitest exercises verified publication, candidate and request cancellation, timing and clock movement, overlapping authentication, generation isolation for late success/failure/401, cache disposal, no generic paused-mutation resume, StrictMode cleanup and return-route rejection. The existing global transport guard remains active. Tests inject Fetch-compatible synthetic responses into the actual typed API client.

The browser-only fixture is built in memory and serves exact local documents and generated assets under a separate allowlist. It exercises safe return navigation, protected-state publication, route focus, appearance, logout, reload and expiry. It inspects storage, cookies, current router history state and console output for fixture markers and verifies private state removal. Browser test evidence is scoped to those fixtures and engines. It does not establish integrated runtime behavior, server token revocation or protection against arbitrary script running inside the application origin.

The session code is excluded from Tailwind class discovery and the production JavaScript import graph. The shell's bundle comparison excludes the eventual cost of wiring session, Query, API and Zod modules.

### Initial qualification

The full frontend regression passed 54 Vitest tests in seven files and 24 distinct Playwright journeys with zero failures or skips. The 44 accepted unit tests and 21 accepted browser journeys passed. The three added browser journeys ran in Chromium, Firefox and WebKit, one per engine. The test suite used the existing browser cache and the approved Windows Node 24.21.0 and npm 11.19.0. Independent typecheck, ESLint, production build, npm dependency tree, npm audit and Git whitespace checks passed. The audit reported zero advisories. Both package files match the starting commit. All 26 exact pins remain, and lockfile SHA-256 is `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F`.

| Initial production asset | Raw bytes | Node gzip bytes | Gzip delta from P11.2.5 |
| --- | ---: | ---: | ---: |
| JavaScript | 326693 | 102199 | 0 |
| CSS | 14837 | 4491 | 0 |
| HTML | 396 | 267 | 0 |

Initial JavaScript remains below 250000 gzip bytes. Production asset inspection found no session fixture markers, synthetic credentials or API route markers. Development database remains recorded at V3. Integrated runtime and public deployment remain pending.

## Independent review corrections

- **SESSION-01.** Anonymous route redirects belong to the exact store and generation. Replacing the store cleans up the old owner and cannot suppress an equal-generation redirect. The private subtree also keys on a provider-local store revision, so an equal generation cannot reuse the previous store's mounted view state.
- **SESSION-02.** The provider stores anonymous return intent as one validated route associated with the current store. A failed verification leaves that intent available. Successful navigation consumes it once. Protected history markers are opaque router entry keys. They contain no path, UUID, token or query data. They survive guard remounts and store replacement within the mounted provider. A fresh application and router start with empty memory. Tests exercise logout, clock expiry, private HTTP 401 and store replacement around a guard remount.
- **SESSION-03.** The cancellation helpers keep their existing implementation. Direct tests pair signal-listener registrations with removals across pre-aborted signals, deferred dispatch cancellation, success, asynchronous failure, synchronous failure and owner/caller cancellation. Provider tests exercise development StrictMode effect replay, unmount during login and verification, cleanup of expiry and browser listeners, and a late callback from a replaced store. The production-mode Playwright StrictMode wrapper does not exercise development effect replay.
- **SESSION-04.** A synthetic mutation forced into legacy online mode starts paused. The mounted private QueryClient receives real TanStack Query reconnect and focus notifications without dispatching it. The test restores the online and focus managers and settles the synthetic promise explicitly after the event assertions. The production default remains always mode with retries disabled. Router tests exercise anonymous entry, verified return, authenticated redirects from login and registration, and removal of private UI while a cancelled request is pending.

API-02 still gates production authentication and current-user requests. The production shell retains the public foundation and reserved routes. Known-offline feature admission and operation-level mutation single flight remain P11.2.7 work.

The isolated pre-review comparison reproduced three failures. An equal-generation replacement could suppress navigation and leave the anonymous route blank. A remounted guard could remember the previous account's protected entry and navigate the next account back to it. Equal generations could also retain the prior store's mounted private presentation state. The cancellation and mutation probes are additional qualification of existing behavior.

### Review qualification

The complete regression passed 62 Vitest tests and all 24 Playwright journeys with zero failures or skips. All 54 earlier Vitest cases were preserved, with eight added cases. The existing browser session fixture continued to verify memory-only operation, route focus, expiry, reload and appearance across Chromium, Firefox and WebKit. Independent TypeScript, ESLint, build, npm dependency tree, npm audit and Git whitespace checks passed. The audit reported zero advisories. The approved package files and all 26 exact pins are identical to the checkpoint. All three raw and gzip asset measurements match the initial qualification table above and remain within budget.

P11.2.7 adds a private owner validity check and a sanitized request lifecycle observer. The observer keeps caller cancellation distinct from underlying request settlement. Protected features use the persisted-read hook for ordinary reads and the operation hook for explicit work. The production session remains offline infrastructure under API-02. [Operation safety](FRONTEND_OPERATION_SAFETY.md)

For P11.2.7 OP-05, the private capability forwards an internal dispatch-attempt marker separately from the admission observer and underlying promise settlement. It rechecks the owner after admission and before returning control to the transport. [OP-05 evidence](FRONTEND_OPERATION_SAFETY.md#op-05-dispatch-accounting)
