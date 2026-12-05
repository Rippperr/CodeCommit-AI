# API-02.3 isolated bounded response reader

Implemented for independent API-02.3 acceptance. The starting tree was clean at `55e8715c14448563f6640eb3eb06e9584f1add2a`, with local `main` and `origin/main` zero ahead or behind. The accepted checkpoints and all eight owner decisions are recorded in the [response-budget design](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md). The reader is internal and has no import from the production shell, client or transport. API-02.4 owns the budget registry, transport integration, and mapping into the production error model. API-02.5 owns native browser stream and compressed HTTP qualification.

## Source and design reviewed

The [hardening plan](FRONTEND_API_02_HARDENING_PLAN.md), [contract investigation](FRONTEND_API_02_RESPONSE_CONTRACT_INVESTIGATION.md), [budget design](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md), [client](FRONTEND_API_CLIENT.md), [session architecture](FRONTEND_SESSION_ARCHITECTURE.md), [operation safety](FRONTEND_OPERATION_SAFETY.md), [frontend architecture](FRONTEND_ARCHITECTURE.md), [development plan](FRONTEND_DEVELOPMENT_PLAN.md), [foundation acceptance](FRONTEND_APPLICATION_FOUNDATION_ACCEPTANCE.md), and [frontend README](../frontend/README.md) establish the approved scope. The implementation was checked against the actual [transport](../frontend/src/api/transport.ts), [errors](../frontend/src/api/errors.ts), [dispatch marker](../frontend/src/api/dispatchAttempt.ts), [cancellation helper](../frontend/src/session/cancellation.ts), [session store](../frontend/src/session/sessionStore.ts), and [operation manager](../frontend/src/operations/manager.ts). The [module-boundary test](../frontend/tests/unit/module-boundaries.test.ts), [unit network guard](../frontend/tests/unit/setup.ts), existing [client](../frontend/tests/unit/api-client.test.ts) and [session tests](../frontend/tests/unit/session.test.tsx), and [browser config](../frontend/playwright.config.ts) govern qualification.

## Contract and allocation

`readBoundedResponse(stream: ReadableStream<Uint8Array>, budget: number, signal?: AbortSignal): Promise<string>` returns complete UTF-8 text after end-of-stream. Empty input returns the empty string. It validates a nonnegative safe integer before acquisition or payload allocation. Zero budget accepts only an empty byte sequence, including empty chunks. Invalid budget, pre-abort and failed acquisition leave the stream with its caller or current owner. The reader assumes native/conforming stream and typed array behavior. A non-Uint8Array chunk is a stream failure. [Reader implementation](../frontend/src/api/boundedResponseReader.ts)

The function models decoded bytes exposed by Fetch. It accepts a stream directly and counts each delivered view's byteLength, including views with a nonzero byteOffset. It uses no headers, HTTP status, endpoint names, authentication, providers, JSON interpretation or schema validation.

- Each nonempty chunk is compared with `budget − consumed` before any copy. Overflow rejects immediately, discards owned slab references and initiates cancellation. No additional read is issued by the reader after overflow, and no part of that chunk is copied or decoded. Native streams may have independently prefetched data.
- Slabs are allocated on first use and only when the current slab fills. With slab size S = 16,384 and existing capacity C, the next slab capacity is `min(S, budget − C)`. After consuming n positive bytes, retained slab capacity is at most `min(budget, ceil(n/S)*S)`, with zero capacity at n = 0. Tiny input chunks occupy space in the same owned slabs. The reader retains no input-view array or large incoming backing buffer through subarray views.
- At end-of-stream a single populated slab view is decoded directly. For multiple slabs, allocate one final array of exactly n bytes, copy populated bytes once in order and drop slab references before decoding. The same fatal TextDecoder configuration as the current transport handles split multibyte sequences and strips a leading UTF-8 BOM. Invalid leading/continuation, overlong, surrogate and incomplete sequences reject without returning replacement text.
- Processing work scales with copied bytes, input deliveries and slab count. The n-byte flatten can temporarily coexist with up to budget bytes of slabs. Encoded input delivered by the browser, decoder output, parse results and browser internals have separate allocation costs. This is a payload byte budget, not a JavaScript heap ceiling. Browser and concurrent-processing measurements remain separate work.

Reaching the limit does not decide success. The next read can observe end-of-stream, an empty chunk, more data, cancellation or an error. Decoding occurs only at end-of-stream, so malformed bytes in an earlier prefix cannot mask a later overflow.

## Cancellation, failure and ownership

A single abort listener is installed after getting a default reader and lives only for the acquired reader lifetime. The loop checks for abort before reading, after a read resolves and when a read fails. The listener calls the owning reader's cancel once and passes no AbortSignal reason. With native streams this settles a pending read independently of the source's cancellation-acknowledgement promise. The reader awaits the read itself, observes cancel acknowledgement rejection without awaiting acknowledgement, removes the listener and releases the lock. Completed streams skip unfinished-stream cancellation. Closing the stream before a queued abort can suppress the native source cancel callback, while cancellation observed before delivery still wins over returning text.

The reader preserves ownership until its pending read settles. A nonconforming source or reader that never settles a pending read can therefore keep the reader unresolved. Reader completion does not establish HTTP or backend settlement. OP-05 attempt accounting, session ownership, and writer reconciliation stay with their existing modules. The isolated reader adds no timeout, retry or replay.

| Internal error kind | Meaning and precedence |
| --- | --- |
| `invalid-budget` | Invalid number is rejected first, before abort validation, stream acquisition or payload allocation. |
| `cancelled` | Already-observed abort wins at acquisition and read boundaries before text delivery or a new failure decision. |
| `oversized` | A delivered chunk exceeds remaining bytes. Rejection precedes UTF-8 decoding and remains primary if cancellation cleanup fails. |
| `encoding` | Entire body fit and reached end-of-stream, but fatal UTF-8 decoding failed. |
| `stream` | Acquisition or reading failed, or a default stream yielded an unsupported value. A previously owned lock stays with its current consumer. |

Errors contain a kind and fixed message, with no response data, raw cause or abort reason. The module leaves HTTP precedence and JSON/Zod interpretation to API-02.4. The current transport still uses its existing arrayBuffer path and production API wiring remains gated.

## Unit and module-boundary evidence

The dedicated tests use native synthetic streams. Cases include invalid budgets before acquisition, zero and empty input, approved and provisional test-only byte limits, exact-limit/EOF races, final overflow after accepted bytes, tiny chunks, ordered multi-slab assembly, nonzero view offsets and a producer mutating a backing buffer after the reader has copied it. A test-scoped allocation probe observed no sized allocation before input, a full 16 KiB slab, a nine-byte budget-capped slab and one flatten sized to consumed bytes. A copy spy and a native default reader read-count spy demonstrate no copy of an offending chunk and no subsequent request from the reader. The capacity proof and lack of individual retained input-chunk entries also follow directly from source. These are allocation and behavior observations, not heap measurements.

The cancellation cases observe abort before acquisition, pending reads before progress, after progress, and at the exact limit, plus queued EOF, failed reads, an already owned lock, invalid chunks, cancellation rejection or pending acknowledgement, and listener and lock cleanup. Source cancellation acknowledgements are settled in tests even when they outlive the reader. The boundary test now rejects static imports, re-exports and supported literal dynamic imports of the reader in feature modules while allowing internal API imports. Existing guards remain active. ESLint supplies a development-time boundary. [Reader tests](../frontend/tests/unit/bounded-response-reader.test.ts) · [ESLint config](../frontend/eslint.config.js) · [Boundary test](../frontend/tests/unit/module-boundaries.test.ts)

## Qualification

The standard Windows Node and npm executables reported Node 24.21.0 and npm 11.19.0. Independent TypeScript, ESLint, production build, and full Vitest passed. The final Vitest run passed 107 tests in 10 files, including the 79 previously accepted tests and 28 reader tests, with no skips or unhandled rejections. The existing module-boundary test retains its earlier assertions and adds five reader import probes. The 402 backend passes remain historical.

`npm ls --all` passed and `npm audit --json` reported zero advisories. The first audit attempt encountered sandbox DNS restrictions; the authorized registry audit completed. Both package files match the checkpoint. There are 26 exact direct pins (six runtime, 20 development) and 286 resolved entries. The accepted lockfile SHA-256 remains `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F`. The Git whitespace checks cover the tracked diff and new files.

| Initial production asset | Raw bytes | Node gzip bytes | Delta from checkpoint |
| --- | ---: | ---: | --- |
| JavaScript | 326,693 | 102,199 | 0 |
| CSS | 14,837 | 4,491 | 0 |
| HTML | 396 | 267 | 0 |

Measured with `Buffer.length` and `node:zlib.gzipSync` on the emitted shell assets. Initial JavaScript is below 250,000 gzip bytes. The emitted assets contain no reader marker. These measurements exclude the eventual integrated reader and API costs.

## Browser regression

The initial Windows-sandbox run hit a Firefox launch failure before page execution. Firefox installer preferences reported a denied registry operation through nsIWindowsRegKey.create. The approved run outside that sandbox used the same installed cache and unchanged Playwright assertions. It passed all 27 journeys in 1.2 minutes, with zero failures, skips, flaky results or global errors.

| Browser | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Chromium | 9 | 0 | 0 |
| Firefox | 9 | 0 | 0 |
| WebKit | 9 | 0 | 0 |

The existing application-level network and browser error assertions passed, with no unexpected application requests, failed requests, console errors or page exceptions. No browser installs or configuration changes were needed. The process check found zero remaining browser or worker processes, and a loopback bind verified preview port 4179 was free. The journeys exercise the existing shell and fixtures. Reader behavior is qualified by the isolated native-stream unit tests. Browser-native reader integration, HTTP compression and concurrent memory remain for API-02.5.

## Integration gates

API-02.4 will add the approved operation budget selection and diagnostic mapping, HTTP/media behavior, transport use and session/operation integration when authorized. API-02.5 will exercise native browser reader behavior, compression and concurrent memory. API-02.6 and the production integration gate still apply. Production authentication, current-user and feature API wiring remain blocked. Development database stays recorded at V3 and public deployment remains blocked.
