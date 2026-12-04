# Frontend API client

P11.2.5 adds the typed Fetch boundary and awaits independent acceptance. The application entry point has no client import. The integrated runtime remains pending.

## Configuration and transport

`createApiClient()` reads the public build setting `VITE_API_ORIGIN` and validates it before a client can issue requests. Set an explicit HTTPS origin in production. Vite development mode also accepts HTTP on localhost, 127.0.0.1 or [::1]. Use `http://localhost:8080` for local development. Configuration accepts a host, optional port and optional root slash. Credentials, other paths, query strings, fragments, ambiguous host aliases and unsupported protocols fail closed. Treat the supplied origin as a trusted deployment input and keep secrets outside Vite variables.

Feature code calls a named method with typed operation data and, for authenticated operations, a caller-supplied bearer token. For example, a future feature can call `client.getRepository({ repositoryId }, { accessToken, signal })`. The API modules have no React or TanStack Query imports. The client owns the complete method/path map. Routes encode dynamic path segments individually and serialize query values with URLSearchParams. UUIDs and opaque graph selectors are validated without rewriting them. Relative content paths reject traversal, controls, backslashes, absolute and protocol-relative forms, and ambiguous escaped input. The browser sends only to the configured origin, under `/api/v1` or the explicit health path. Spring owns authorization and sensitive-source decisions.

The transport uses native Fetch with omitted browser credentials, rejected redirects, CORS and no cache. It sends Accept for JSON and Content-Type only with a JSON body. Public methods never copy authorization from supplied options. Protected methods require their explicit bearer. The transport accepts no caller-supplied headers or absolute request URLs. It never persists credentials, logs inputs, redirects on 401, retries, replays, or chains indexing execution.

## Schema and error boundary

Exact Zod 4.6.7 was approved as a direct runtime dependency. It was already pinned transitively through the frontend linter. The manifest adds one runtime declaration. The lockfile adds the root declaration and promotes the existing package record from development-only. URL, version and integrity are identical. The previous 25 direct pins and all unrelated package entries are preserved. The resulting 26 direct pins include six runtime and 20 development packages. Both the initial install and the reproducible strict-peer clean install used Node 24.21.0 and npm 11.19.0. The post-install lockfile SHA-256 is `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F`.

Standard Zod schemas infer the TypeScript input and output types. Request objects reject undeclared properties. Native helpers cover URL safety, Java whitespace and UTF-16 limits, and Unicode and UTF-8 credential checks. Java normalization is evaluated during validation where the contract defines it. The client sends original text and preserves null versus omission. Response objects strip additive fields, validate required nested structure and reject incorrect types without coercion. Documented nullable fields may be omitted. Integer schemas reject values outside the lossless JavaScript integer range. Clients use local UUIDs for navigation and treat GitHub metadata IDs as data.

Each success contract specifies its HTTP status and schema. For JSON, the transport requires the JSON media type, decodes UTF-8 strictly, parses to unknown, then validates. An empty or malformed JSON success is an encoding failure. An invalid JSON shape is a contract failure. The transport supports an explicitly declared 204 contract without reading a body. All 26 current operations declare JSON success. A 204 on one of those operations is unexpected. Bodyless requests, including several POSTs, carry no body or Content-Type.

`ApiError` provides a category, fixed display message, optional HTTP status and an allowlisted array of validation field names. It classifies invalid configuration/input, cancellation, network and body-read failures, unexpected status, authentication, authorization, concealed not-found, conflict, rate limiting, server failure, decoding and contract failure. A malformed validation error still retains its HTTP status. Only validated 400 response envelopes can contribute field identifiers. Arbitrary field names and backend text are discarded, including validation strings, JSON payloads, parsed issues, underlying exception messages and cancellation reasons. The backend does not define a Retry-After contract. The client retains 429 as a typed category without retry metadata or scheduling.

A caller signal is checked before dispatch, passed into Fetch and checked again through body reading and validation. An abort remains distinguishable even when the response status is known. An interrupted write may already have executed. Session ownership, stale callbacks, mutation reconciliation and duplicate-submit protection belong to later milestones.

## Operation coverage matrix

All paths below use `/api/v1` except the absolute health path. Backend controllers, security and DTOs were checked against the [accepted contract inventory](FRONTEND_API_CONTRACTS.md). The named response shapes and subordinate field limits are defined there. A = authenticated, O = authenticated and owner-scoped, S = authenticated, owner-scoped and checked for current public source, P = public. The index execute operation checks ownership first and verifies public source during execution.

All rows are implemented and covered by the offline operation matrix test. All success bodies are JSON, so missing bodies fail validation on every row. The shared failure boundary handles transport and contract errors, sanitized HTTP 400/401/403/404/409/429/5xx where applicable, and preserves statuses for other HTTP failures. Provider failures need not retain upstream status. Local reads and upstream/analysis reads can be abandoned without implying server work stopped. For writes, reconcile an uncertain result and require an explicit next action.

| Method and path | Access | Path parameters | Query | Body and constraints | Success | Operation-specific failure or effect |
| --- | --- | --- | --- | --- | --- | --- |
| GET /actuator/health | P | — | — | — | 200 Health | Local status read. Unhealthy status can be 503. |
| POST /auth/register | P | — | — | Register. Display name ≤100 UTF-16 units after Java strip, normalized ASCII email ≤254, registration password ≥15 code points and ≤72 UTF-8 bytes. | 201 User | Account creation, duplicate 409. |
| POST /auth/login | P | — | — | Login. Same email policy, credential password nonempty and ≤72 UTF-8 bytes, legacy shorter passwords allowed. | 200 Token | Credential verification and token issue, invalid credentials 401. |
| GET /auth/me | A | — | — | — | 200 User | Current-account read. |
| POST /repositories | A | — | — | Create. Safe integer GitHub ID, nonblank owner/name ≤255, fullName ≤511, optional branch ≤255, private=false. | 201 Repo | Local create, uniqueness 409. Out of the normal import workflow. |
| GET /repositories | O | — | — | — | 200 Repo[] | Local list scoped to caller. |
| GET /repositories/{id} | O | Local UUID | — | — | 200 Repo | Local read, concealed 404. |
| POST /github/repositories/import | A | — | — | Import. Nonblank owner and repositoryName. | 201 Repo | Upstream metadata check and local create, duplicate 409. |
| GET /github/repositories/{owner}/{repositoryName} | S | Nonblank safe segments | — | — | 200 UpstreamRepo | Upstream metadata for an already-owned repository. |
| GET /github/repositories/{owner}/{repositoryName}/contents | S | Nonblank safe segments | — | — | 200 Entry[] | Upstream root listing. |
| GET /github/repositories/{owner}/{repositoryName}/contents/{*path} | S | Nonblank safe segments and relative path | — | — | 200 Entry[] | Upstream metadata for children or one file. Unsafe or unavailable sources are concealed. |
| GET /github/repositories/{owner}/{repositoryName}/tree | S | Nonblank safe segments | branch=main | — | 200 Tree | Filtered upstream tree. Uninspectable trees fail. |
| POST /repositories/{repositoryId}/files/discover | S | Repository UUID | — | — | 200 Discovered[] | Upstream discovery, no publication. |
| POST /indexing/repositories/{repositoryId} | O | Repository UUID | — | — | 202 Job | Creates PENDING job. Reconcile uncertain creation with the job list. |
| POST /indexing/jobs/{jobId}/execute | O/S | Job UUID | — | — | 200 Job | Claims and executes synchronously, claimed 409. Reconcile uncertain execution with job detail. |
| GET /indexing/jobs/{jobId} | O | Job UUID | — | — | 200 Job | Local read. Polling is a later feature policy. |
| GET /indexing/repositories/{repositoryId}/jobs | O | Repository UUID | — | — | 200 Job[] | Local list, newest first. |
| POST /files/{repositoryFileId}/chunks | S | File UUID | — | — | 200 repositoryFileId, chunksCreated | Rebuild and per-file publication. |
| POST /repositories/{repositoryId}/chunks | S | Repository UUID | — | — | 200 repositoryId, chunksCreated | Repository rebuild and embedding work. |
| POST /repositories/{repositoryId}/java-upgrade | S | Repository UUID | dryRun=true | — | 200 Preview[] | Preview read by default. Explicit false applies writes. |
| POST /chunks/{chunkId}/embedding | S | Chunk UUID | — | — | 200 embeddingId, codeChunkId, model, dimensions | Embedding mutation. |
| POST /repositories/{repositoryId}/embeddings | S | Repository UUID | — | — | 200 repositoryId, embeddingsGenerated | Repository embedding mutation. |
| POST /repositories/{repositoryId}/search | S | Repository UUID | query nonblank, ≤500 UTF-16 units after Java trim, type keyword/semantic/hybrid case-insensitive, limit 1–50. Defaults keyword, 10. | — | 200 Ranked[] or Vector[] | Read and possible provider work. Semantic returns distance. |
| POST /repositories/{repositoryId}/chat | S | Repository UUID | — | question nonblank, ≤4000 UTF-16 units | 200 Chat | Read with possible provider generation. Source IDs are answer-local. |
| GET /repositories/{id}/dependencies | S | Repository UUID | view=SYMBOL, direction=FORWARD, optional kind and paired node/snapshot, includeHeuristic=false, limit=128 within 1–256 | — | 200 Exploration | Analysis read, stale 409, build limit 413, unsafe derived metadata 422. |
| POST /repositories/{id}/impact-analysis | S | Repository UUID | — | node and snapshot 64 lowercase hex, maxDepth 1–12 default 6, includeHeuristic default false | 200 Impact | Read-only traversal, stale 409, build limit 413, unsafe derived metadata 422. |

### Source clarifications and scope

- The impact request record accepts explicit JSON null for maxDepth and includeHeuristic and applies its defaults. The client represents both fields as nullable and optional. Unknown properties fail validation.
- The default Spring Security 7.0.7 firewall rejects encoded percent and semicolon in URL paths, in addition to the controller's relative-path rules. The client rejects those path characters before dispatch. Query encoding is independent of path encoding.
- Search is POST with query parameters. The mapped file-download route is absent from the security allowlist. That route and the retired GET search are absent from the client.
- Maintenance operations have typed contracts and offline tests only. Feature controls for apply, chunk rebuilds and embedding refreshes remain deferred under the accepted contract plan. The transport offers no implicit provider calls or workflow transitions.

## Test and production isolation

Vitest injects a narrow Fetch-compatible function and constructs synthetic wire responses. The existing global transport-denial setup stays active. The operation matrix exercises every reachable route, with focused probes for hostile and encoded paths, status and schema isolation, malformed payloads, sanitized server errors, native request policy, and cancellation. The accepted Playwright suite exercises only the local frontend and retains its network allowlists. There is no integrated API browser fixture.

The initial production graph does not import the client or Zod. Tailwind skips the transport source directory when finding class candidates. Initial bundle measurements therefore describe the shell. Future features that import operation schemas will incur their own JavaScript cost.

### Qualification results

Vitest passed 44 tests in six files, including all 30 accepted non-API tests. The expanded operation matrix checks exact URLs, query strings, method, expected and unexpected success statuses, one dispatch, bearer headers, JSON bodies and body omission for all 26 operations. Playwright passed all 21 accepted journeys across Chromium, Firefox and WebKit with zero failures or skips. Firefox used the existing cache outside the sandbox because its Windows registry initialization had failed there during P11.2.4. No browser binaries were installed.

Independent TypeScript, ESLint, build, npm dependency tree, strict-peer clean install and Git whitespace checks passed. The clean install preserved the lockfile hash. npm audit reported zero advisories across 286 resolved packages. Production assets contained no API client, synthetic API data or fixture markers.

| Initial production asset | Raw bytes | Node gzip bytes | Gzip change from P11.2.4 |
| --- | ---: | ---: | ---: |
| JavaScript | 326693 | 102199 | 0 |
| CSS | 14837 | 4491 | 0 |
| HTML | 396 | 267 | 0 |

The initial JavaScript budget is 250000 gzip bytes. The development database remains recorded at V3. Public deployment remains blocked.

## Independent review corrections

- **API-01.** SearchController forwards the raw query. AuthorizedSearchService uses the original Java isBlank check, evaluates the Java trim length in UTF-16 units and applies SensitiveSourcePolicy.requireUserText to the original value. Search implementations apply Java trim for retrieval. The client rejects empty trimmed output, NUL and lone surrogates before URLSearchParams can substitute replacement characters. Successful validation preserves the original query and its surrounding characters. Tests exercise empty and blank text, below-space Java trim characters, the first non-trim character, nonbreaking space, NUL, malformed Unicode, supplementary characters and the 500/501-unit boundary.
- **API-02.** The transport still buffers the full decoded response body before strict UTF-8 decoding, JSON parsing and Zod validation. Schema checks cannot bound memory used before parsing. Backend boundaries vary by operation. The owner repository list has no pagination or row ceiling. GitHub contents and recursive trees filter unsafe entries and reject truncated trees, but do not define an aggregate byte ceiling. Discovery filters candidates and limits per-source size to 1 MiB without an aggregate response ceiling. Search limits results to 50 and screens stored evidence. Chat retrieves up to 10 initial hits, caps included prompt context at 12 chunks and 8000 characters and screens the generated text. Dependency exploration bounds output at 256 nodes and 256 occurrences. Impact traversal bounds visited nodes, work, dependents and witness steps at 257, 4096, 128 and 512 respectively. Counts and source limits do not define maximum JSON bytes after escaping and decompression.
- **API-02 release gate.** Before wiring production features to this client, integrated runtime qualification must measure decompressed response bytes for representative and worst-case legitimate collections, agree on server paging or per-operation byte budgets, and verify bounded streaming or equivalent enforcement. Qualification must cover absent or misleading Content-Length, decompression, cancellation during body consumption, and sanitized oversize failures. This milestone adds no universal cap.
- **API-03.** JwtService issues a signed HS256 token through Spring's JwtEncoder and labels it Bearer in LoginResponse. The login schema and request transport now share the same bearer syntax check. The client does not decode token claims or decide authorization. Tests cover valid round-trip representation, blanks, controls, invalid characters and sanitized rejection.
- **API-04.** The operation matrix checks positive and alternate success statuses, exact URL and serialization, authorization and Content-Type policy, and one dispatch per explicit call. Focused tests cover unsafe integer IDs, required and unexpected fields, invalid timestamps and nested graph values, incompatible search result modes, sanitized validation envelopes and cancellation while reading an HTTP 400 body. This review added no wire-shape discrepancies beyond the input and token checks above.
- **API-05.** Application code consumes the 26 named methods through api/client. Transport and URL assembly helpers remain internal production modules. ESLint restricts direct imports of those modules from application source outside api. Offline tests retain direct access for boundary probes. Server authorization remains authoritative.

P11.2.7 adds a sanitized pre-Fetch dispatch observer. It runs after request validation and before the remaining ownership and abort checks. It carries no HTTP payload or credentials. The internal OP-05 marker records the separate invocation attempt after those final checks. The session operation manager uses it to distinguish local admission failures from uncertain dispatched requests. API-02 remains in force. [Operation safety](FRONTEND_OPERATION_SAFETY.md)

P11.2.7 OP-05 separates pre-dispatch admission and transport accounting. An internal marker records the invocation attempt after the final abort check and directly before Fetch. It carries no payload or callback. The attempt does not establish server receipt, execution or rollback. [OP-05 evidence](FRONTEND_OPERATION_SAFETY.md#op-05-dispatch-accounting)
