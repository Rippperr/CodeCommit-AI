# API-02.4 transport integration plan

## Scope and checkpoint

API-02.4.1C records the owner's approval of OD-09, OD-10 and OD-11 and finalizes the design for review. API-02.4.1 source investigation was accepted in principle. DEV-MIG-01 is closed, and API-02.3 is accepted at `a8c55a2a3569ddbdce0b5695eb7bd9c804e3f74e`. The documentation baseline is clean `main` at `4f009ea35b4f9e4f4f64e5618b56e02de49678ac`, matching local `origin/main`. The changes since the runtime checkpoint are the migration handover and acceptance report. Each implementation stage requires separate execution authorization.

The qualified laptop baseline is historical evidence: 107 Vitest tests in 10 files, 27 Playwright tests across Chromium, Firefox and WebKit, and 402 backend tests in 58 suites, for 536 passing tests. [Migration acceptance](DEVELOPMENT_MIGRATION_ACCEPTANCE_REPORT.md) · [Handover](DEVELOPMENT_HANDOVER.md) · [API-02.3 reader](FRONTEND_API_02_BOUNDED_READER.md)

## Owner approval record

### OD-09 — Refuse unresolved success policies before Fetch

Perform existing pre-abort and request validation, then refuse unresolved policies with a sanitized local `configuration` error without HTTP status. Unresolved entries have no executable cap. Fetch and the attempt marker are never reached, no receipt is created, and existing admission, local rejection and slot release apply. Temporary arbitrary caps, unrestricted buffering and dispatching held writers to retrieve diagnostics are excluded.

Default-client login and the normal login-to-current-user identity flow remain unavailable pending separate login policy approval. A held operation can retain diagnostic eligibility in the registry while its default dispatch path remains closed. Held repository and job lists restrict recovery for uncertain writes. An approved write budget alone conveys no production reconciliation eligibility. The global production wiring gate remains in force.

### OD-10 — Strictly isolated synthetic policies

Preserve existing offline API, authentication, session, cancellation, operation and browser fixture coverage with finite test-only budgets derived from deterministic fixture payloads. Existing unit network denial, browser allowlists, console/error guards and controlled Fetch doubles remain active. Real default-client refusal is tested separately, including zero dispatches, attempts and receipts. Fixtures must preserve the substance of existing assertions.

**Chosen seam.** Replace the response policy module only in the test module graph. Keep the application client and transport on their real source at both test entry points. In Vitest, use file-local module mocks in workflow suites that import an immutable fixture policy export, with dedicated unmocked registry, default-client and manager cases. In Playwright, give only the existing in-memory fixture `build()` call a test-local resolver plugin that substitutes the exact registry import from the named client with the same fixture policy module. Validate resolved importer and target identities, require the expected substitution in the fixture graph, and retain the in-memory artifact allowlist and existing synthetic Fetch implementation. Failure to establish the seam without a broader runtime override blocks cutover pending review. [Unit network guard](../frontend/tests/unit/setup.ts#L7) · [Browser build and allowlist](../frontend/tests/browser/session.spec.ts#L10) · [Synthetic Fetch](../frontend/tests/browser/session-fixture/main.tsx#L32)

Proposed shared file `frontend/tests/fixtures/response-budgets.ts` declares explicit finite fixture sizes per enabled held key, based on the largest controlled normal or boundary payload needed by its tests. Verify those payload sizes with UTF-8 bytes. Its table builder takes the original registry as input and creates a distinct immutable table, preserving unaffected limits and all diagnostic metadata. Vitest obtains the original through `importOriginal`. The browser resolver can provide a test-only shim that imports the original registry from a different importer path, outside the client-only substitution rule. This avoids a recursive substitution. Review each fixture allowance as test evidence, with no runtime approval implied. Preserve at least one unmocked path for each held operation, plus managed-writer cases proving attempt and receipt behavior. Unit mocks must not leak into unmocked cases.

Neither public `createApiClient` options, Vite environment switches, production build configuration, feature imports, mutation of the default registry nor a default-client fallback can select these values. The substitution and data live under `tests/`. Import probes and build-graph/asset inspection must verify that the production graph has no test policies, resolver, fixture entry or private markers. A fixture build may reach them only through its separately constructed test graph.

### OD-11 — Sanitized error and atomic classification

Add `response-too-large` with the exact fixed message **“The response exceeded the permitted size.”** Keep the existing `ApiError` shape and expected HTTP status once received. Exclude response contents, raw causes, headers, URLs, abort reasons, tokens and private data. Recommend **“The API configuration is invalid or unsupported.”** as the shared configuration message. The current origin-specific literal is declared in `errors.ts`; the inspected origin rejection assertions check `kind` or whether an exception is thrown, and no exact-message assertion or other reference to the literal was found in frontend source/tests. Recheck message consumers at cutover. [Error model](../frontend/src/api/errors.ts#L1) · [Origin tests](../frontend/tests/unit/api-client.test.ts#L132)

Replace the manager's negative kind list with **positive HTTP rejection provenance**. Mark in-module, for example with a private WeakSet in `errors.ts`, only errors constructed from the transport's accepted non-redirect unexpected-status branch. Provide an internal predicate for the manager. A definitive outcome requires the slot's actual invocation marker, a marked HTTP rejection, and membership of its observed status in the operation's existing definitive policy. The session forwards the same `ApiError` after its ownership and cancellation checks. The compact manager failure can keep its existing shape, since the predicate checks the original error before projection. [Status handling](../frontend/src/api/transport.ts#L95) · [Session error forwarding](../frontend/src/session/sessionStore.ts#L174) · [Manager predicate](../frontend/src/operations/manager.ts#L121)

Preserve definitive createRepository 400/409, importRepository 409 and executeIndexing 409. ImportRepository 400 remains ambiguous. Diagnostic suppression preserves status and provenance for eligible HTTP rejections. Oversized, unreadable, cancelled, schema-invalid and post-attempt configuration failures cannot acquire that provenance. Future error kinds cannot silently become definitive. Keep ownership, receipt identity and release logic unchanged. An injected redirected response or fabricated status-bearing ApiError could satisfy the old negative predicate. Preserve the redirect's public status mapping, but treat it as lacking genuine rejection evidence. If review finds supported callers depending on the old classification of such synthetic or internal errors, pause cutover for review of that wider behavior change.

## Named operation inventory

All 26 named successes are JSON. Schema names refer to `wire.ts` or inline client schemas. Bytes are decoded Fetch-visible bytes. D denotes the independent OD-02 diagnostic policy. Approved and provisional values apply only to offline scope. Historical numeric scenarios for held entries remain non-executable design evidence in the original register. **9 approved + 4 provisional + 13 held = 26.** [Named client](../frontend/src/api/client.ts#L40) · [Wire schemas](../frontend/src/api/wire.ts#L11) · [Effect policy and Java apply](../frontend/src/operations/policy.ts#L13) · [Original matrix and OD-01–OD-08](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md#complete-proposal-matrix)

| Operation | Success status | JSON schema | Success policy and bytes | Diagnostic | Effect and reconciliation |
| --- | ---: | --- | --- | --- | --- |
| health | 200 | health | held | — | public read |
| register | 201 | user | approved-offline 1280 | D | public account write outside manager |
| login | 200 | loginToken | held | D | candidate token issuance outside manager |
| currentUser | 200 | user | approved-offline 4608 | — | persisted read and candidate verification |
| createRepository | 201 | repository | held | D | write, owned-repositories, definitive 400/409 |
| listRepositories | 200 | repository[] | held | — | persisted read and create/import recovery |
| getRepository | 200 | repository | held | — | persisted read |
| importRepository | 201 | repository | held | D | write, owned-repositories, definitive 409 |
| getGitHubRepository | 200 | upstreamRepository | held | — | provider read |
| listRootContents | 200 | entry[] | held | — | provider read |
| listPathContents | 200 | entry[] | held | — | provider read, including verified singleton |
| getGitHubTree | 200 | tree | held | — | provider read |
| discoverFiles | 200 | discovered[] | held | — | provider read via POST |
| startIndexing | 202 | job | approved-offline 1280 | — | write, repository-jobs |
| executeIndexing | 200 | job | approved-offline 1280 | — | write, job-detail, definitive 409 |
| getIndexingJob | 200 | job | approved-offline 1280 | — | persisted read and job-detail recovery |
| listIndexingJobs | 200 | job[] | held | — | persisted read and uncertain-start recovery |
| rebuildFileChunks | 200 | inline file ID and chunk count | approved-offline 128 | — | write, verified-state |
| rebuildRepositoryChunks | 200 | inline repository ID and chunk count | approved-offline 128 | — | write, verified-state |
| upgradeJava | 200 | preview[] | held | — | preview provider read, apply write with verified-state, both held |
| generateChunkEmbedding | 200 | inline embedding ID, chunk ID, model and dimensions | approved-offline 1792 | — | write, verified-state |
| generateRepositoryEmbeddings | 200 | inline repository ID and embedding count | approved-offline 128 | — | write, verified-state |
| search | 200 | vector[] for semantic, ranked[] otherwise | provisional-offline 2097152 | — | provider/evidence read |
| chat | 200 | chat | provisional-offline 524288 | D | provider read |
| dependencies | 200 | exploration | provisional-offline 786432 | — | analysis read |
| impactAnalysis | 200 | impact | provisional-offline 1048576 | — | analysis read via POST |

Approve no production limits by implication. OD-01 requires packaged serialization and schema qualification. OD-05 requires workload and concurrency evidence, and rejects whole responses on overflow while preserving ranking, evidence, citations and completeness semantics. OD-03 health/JWT profiles, OD-04 bounded owner-scoped lists, OD-06 provider and maintenance contracts and OD-08 aggregate memory retain their separate gates. [Owner decisions OD-01–OD-08](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md#owner-approval-register)

### Independent OD-02 diagnostic policy

Exactly five operations can read eligible `application/json` HTTP 400 responses with a separate **1,280-byte** allowance.

| Operation | Allowlisted field names |
| --- | --- |
| register | displayName, email, password |
| login | email, password |
| createRepository | githubId, owner, name, fullName, defaultBranch |
| importRepository | owner, repositoryName |
| chat | question |

Validate the existing diagnostic envelope and project only own, allowlisted field names. For overflow, missing or empty bodies, invalid media, malformed UTF-8 or JSON, invalid envelopes and unreadable bodies, retain sanitized `request`/400 with no field details. A null map also yields no details. Keep cancellation and current-owner precedence. Server diagnostic messages never cross the boundary. Diagnostic eligibility cannot authorize default dispatch of a held operation. [Diagnostic behavior](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md#separate-diagnostic-acceptance-budget) · [Current transport](../frontend/src/api/transport.ts#L20)

## Registry and binding

Place the internal registry in `frontend/src/api/responseBudgets.ts`. Keep the policy literal as an independently inferred key set. At cutover build named operation descriptors from the existing client declarations, with inputs, route builders, exact status and Zod output contracts inferred independently of policy. Check the two key sets for exact equality in both directions at compile time. Bind the descriptor and lookup through the same key in the internal client assembler. If TypeScript needs a mapped-type assertion for keyed iteration, isolate it in that assembler and test every key-to-policy binding. Avoid repeated operation IDs in individual declarations. The public return type comes from the descriptors and typed wrappers, while the registry imports neither the client nor its inferred return type. This gives an acyclic runtime dependency and avoids circular inference. In disconnected 02.4.2, compare registry keys against the unchanged client type in a type-only test.

```ts
type SuccessPolicy =
  | Readonly<{ kind: 'approved-offline'; bytes: number }>
  | Readonly<{ kind: 'provisional-offline'; bytes: number }>
  | Readonly<{ kind: 'unresolved' }>

type DiagnosticPolicy =
  | Readonly<{ kind: 'status-only' }>
  | Readonly<{ kind: 'validation-400'; bytes: 1280; fields: readonly string[] }>

type ResponsePolicy = Readonly<{
  success: SuccessPolicy
  diagnostic: DiagnosticPolicy
}>

// Policy keys derive from the literal checked with satisfies Record<string, ResponsePolicy>.
// Named keys derive from the descriptor object. Assert exact key-set equality.
// bind(key, descriptor[key], policy[key]) always uses the same key.
```

Keep readonly data and freeze the registry, nested policies and diagnostic field arrays. Validate executable JSON and diagnostic budgets as positive safe integers before dispatch. Invalid policy is configuration failure without an attempt. A reader `invalid-budget` result after an invocation would signal a broken invariant and remains uncertain for a writer. Keep diagnostics in the registry as their single source of truth after cutover. Express hypothetical bodyless success separately in the transport contract. Public options retain their existing responsibilities, and features cannot import the registry, transport or reader. [Current named client](../frontend/src/api/client.ts#L19) · [Existing import restrictions](../frontend/eslint.config.js#L8)

## Transport lifecycle and precedence

Today exact JSON successes and the five eligible JSON 400 diagnostics share unbounded `arrayBuffer()` before UTF-8 decoding and parsing. The cutover replaces both consumers and keeps exact status and schema handling. [Current transport](../frontend/src/api/transport.ts#L29) · [Reader](../frontend/src/api/boundedResponseReader.ts#L19)

1. Run existing request abort checks and Zod request validation.
2. Select the policy using the named operation key, validate executable limits, and refuse unresolved success before constructing or invoking Fetch.
3. Keep existing trusted URL, validated explicit bearer, JSON request handling, omitted cookies, CORS, no-store and redirect rejection settings.
4. Preserve OP-05 order: abort check, existing admission/owner callback, final abort check, record the optional attempt marker, then invoke Fetch with no intervening callback.
5. Check abort at headers, then classify redirect, exact status and media before reading. Read only eligible bodies with the same linked signal.
6. Count cumulative Fetch-visible decoded bytes, including when Content-Length is absent or misleading. Accept the exact limit only after EOF, and reject overflow before copying. Decode fatally after EOF, parse JSON once, then validate the existing Zod shape.
7. Preserve final transport cancellation and session ownership checks. Track actual underlying API settlement separately from the session-facing abort race, then apply operation classification, presentation checks and reconciliation.

| Condition | Outcome and precedence |
| --- | --- |
| Observed abort or ownership loss | Transport cancellation and existing session expiry/current-owner checks take precedence at their existing boundaries. A stale result never publishes. |
| Fetch rejection or synchronous throw | Sanitized network unless aborted. Invocation remains recorded once attempted. |
| Returned redirected response or opaque redirect | Preserve current status mapping and skip diagnostic reads. Best-effort discard unused body. |
| Unmatched status including unexpected 2xx or 204 | Preserve status mapping, including 401, 403, 404, 409, 429, 5xx and generic status. Only eligible JSON 400 reads a diagnostic. |
| Explicitly declared bodyless success | No read. Validate undefined and best-effort discard unused body. None of the 26 declares this success. |
| Expected JSON with wrong media or missing/empty/whitespace body | Encoding failure with expected status. A valid empty array remains accepted where the schema allows it. |
| Stream acquisition/read failure, locked stream or invalid delivered data | Reader stream maps to network with expected status. Respect the existing lock owner. |
| Over-limit expected JSON | Reader oversized maps to response-too-large with expected status. No partial body result or parsing. |
| Malformed or incomplete UTF-8, invalid JSON | Encoding with expected status. |
| Valid JSON failing Zod | Contract with expected status. |
| Reader cancellation | Cancelled, with known status where available. No raw abort reason. |
| Invalid executable budget | Local configuration failure before dispatch. Unexpected post-attempt reader invalid-budget maps to sanitized configuration and retains uncertainty. |
| Eligible JSON 400 with invalid or oversized diagnostic | Preserve request/400 and empty field list, subject to cancellation and ownership. |

Acquired readers exclusively own their pending read, cancellation, listener removal and lock release. Transport requests best-effort cancellation only for an unused, transport-owned, unlocked body. Observe throws and rejections without awaiting an indefinite acknowledgement or changing the primary outcome. Once a pending read settles, a pending source acknowledgement need not retain the lock. A nonconforming read that stays pending remains part of the underlying promise. No unbounded body consumer, clone fallback or Content-Length substitute is allowed. [Reader cleanup](../frontend/src/api/boundedResponseReader.ts#L111) · [Dispatch marker](../frontend/src/api/dispatchAttempt.ts#L2)

## Session and operation safety

Existing session runtime is sufficient in design. Qualify its behavior with deterministic multi-chunk reads before proposing changes. Login starts the existing expiry deadline and validates the 900-second candidate token before current-user verification. Invalid or oversized responses cannot publish identity, token or private query state. Expiry, logout and replacement abort the owning signal and dispose private state. Caller abort and manager presentation invalidation propagate through the linked signal. The current uncancelled protected 401 ends its owner. A stale 401 or successful response cannot affect a new owner, including if the underlying call finishes after the outer cancellation race. [Linked cancellation](../frontend/src/session/cancellation.ts#L3) · [Owner disposal](../frontend/src/session/sessionStore.ts#L94) · [Private requests and candidate flow](../frontend/src/session/sessionStore.ts#L146)

Keep input snapshots, normalized same-resource operation keys, final admission, actual attempt accounting and the 128-slot capacity. Pre-attempt rejection releases locally without a receipt. Post-attempt cancellation can settle presentation early. Duplicate protection stays until the underlying API promise settles, and an ambiguous writer's exact memory-only receipt can continue gating its key. Acknowledge only the same receipt in a current session and presentation after completion and settlement through verified state or explicit confirmation. Acknowledgement sends no request. Replacement retires old slots and prevents late work from affecting new ones. Registration is outside the authenticated manager and overflow cannot imply rollback or justify resubmission. [Operation identity](../frontend/src/operations/policy.ts#L46) · [Admission and settlement](../frontend/src/operations/manager.ts#L41) · [Acknowledgement](../frontend/src/operations/manager.ts#L151)

Hung transports may retain slots for their owner while active. Receipts remain memory-only, and the held lists can prevent authoritative workflow recovery. Preserve the existing capacity without a new timeout, scheduler, aggregate-memory mechanism, automatic retry, replay or reconciliation dispatch.

## Implementation sequence and file scope

| Stage | Proposed files and exit condition |
| --- | --- |
| API-02.4.2 | Add `frontend/src/api/responseBudgets.ts` and `frontend/tests/unit/response-budgets.test.ts`. Update `frontend/eslint.config.js` and `frontend/tests/unit/module-boundaries.test.ts`. Verify exact keys, budgets, diagnostics, immutable policy and import restrictions. Keep runtime disconnected and defer the test seam. |
| API-02.4.3 | Update `frontend/src/api/client.ts`, `frontend/src/api/transport.ts`, `frontend/src/api/errors.ts` and `frontend/src/operations/manager.ts` atomically. Add `frontend/tests/fixtures/response-budgets.ts` and `frontend/tests/unit/default-response-policy.test.ts`. Adapt `frontend/tests/unit/api-client.test.ts`, `frontend/tests/unit/session.test.tsx`, `frontend/tests/unit/operation-safety.test.tsx` and `frontend/tests/browser/session.spec.ts` for the seam and cutover. Its build substitution preserves `frontend/tests/browser/session-fixture/main.tsx` and existing assertions. Extend registry and boundary tests for production isolation. Commit-level acceptance requires compatible error classification and functioning offline workflow coverage together. |
| API-02.4.4 | Extend `frontend/tests/unit/session.test.tsx`, reusing `frontend/tests/unit/api-fixtures.ts` for deterministic streams if shared support is needed. Consider a narrow `frontend/src/session/sessionStore.ts` or `frontend/src/session/cancellation.ts` correction only if a demonstrated gap requires it. |
| API-02.4.5 | Extend `frontend/tests/unit/operation-safety.test.tsx` for bounded errors, definitive diagnostics, held writers, underlying settlement and receipt identity. Runtime classification lands with 02.4.3. |
| API-02.4.6 | Run authorized typecheck, lint, build and full frontend regression. Record actual test and asset counts, dependency integrity, graph and boundary evidence, and remaining limitations. Independent security acceptance remains API-02.6. |

## Acceptance matrix

| Area | Required deterministic evidence |
| --- | --- |
| Registry and default client | Every named key maps to the exact expected policy. Check all 26 dispositions, five diagnostic policies, positive safe integers, independent held diagnostic eligibility and immutable ownership. Every held operation, including both Java upgrade modes, refuses before Fetch or marker. Held writer completes locally without receipt or retained slot. |
| Byte and JSON boundaries | Valid exact-limit JSON after EOF, N+1, single overflow chunk before copy, many tiny and zero-byte chunks, split multibyte UTF-8, missing and misleading Content-Length, missing/empty JSON, invalid and truncated UTF-8, bad syntax, wrong schema, valid empty collection and whole-response rejection. Spy on all forbidden unbounded consumer paths. |
| HTTP and diagnostics | Unexpected statuses and 204, explicit bodyless fixture, wrong media, redirect/opaque redirect, Fetch failures and status-only errors. Validate all five allowlists, unknown keys, null map, oversized/invalid/unreadable/missing diagnostics, sanitized 400 preservation and cancellation precedence. |
| Reader cleanup | Abort before acquisition, during pending read and near EOF, read rejection, locked stream ownership, unread body cleanup, throwing/rejected/pending cancellation acknowledgements, single release and listener removal. Preserve outstanding read settlement and prevent unhandled rejections. Replace the existing arrayBuffer spy with controlled stream coverage of the same assertion. |
| Session | Candidate login/current-user invalid or oversized response, expiry and replacement mid-read, logout, caller cancellation, obsolete presentation, current/stale 401 and late stale success. Verify no stale identity, private data or cache publication. |
| Operation | Invoked writer overflow/read/parse/schema/configuration failure, synchronous and asynchronous Fetch failure, cancellation before and after attempt, definitive create 400/409 (including oversized 400 diagnostics), import 409 and execute 409, ambiguous import 400, and unmarked status-bearing errors. Assert duplicate protection through underlying settlement, exact receipt identity and acknowledgement, capacity, owner/presentation isolation and zero retry/replay/automatic reconciliation. |
| Test and production graphs | Fixture substitution only in the intended test graphs. Keep pinned fixture allowances and network guards, static imports/re-exports and supported dynamic-import probes, no test/client/reader wiring in the production entry graph, no test markers in emitted assets, and existing frontend regression assertions. |

API-02.5 separately qualifies native browser reader/abort behavior, decoded expansion under HTTP compression, chunked delivery and concurrent-response memory. API-02.4 uses deterministic payloads and streams for the integration boundary. [Historical reader evidence](FRONTEND_API_02_BOUNDED_READER.md#unit-and-module-boundary-evidence) · [Existing unit read-cancellation test](../frontend/tests/unit/api-client.test.ts#L318) · [Hardening sequence](FRONTEND_API_02_HARDENING_PLAN.md#approved-implementation-sequence)

## Laptop requirements and deferred work

Use qualified Node.js 24.21.0 and npm 11.19.0. For an authorized browser gate, scope `PLAYWRIGHT_BROWSERS_PATH` to the verified Windows user's `%LOCALAPPDATA%\ms-playwright` directory, resolving the actual profile if Codex substitutes a sandbox-local path. Use scoped approval if local browser execution requires it. If backend commands are separately authorized, explicitly select Temurin JDK 21.0.12.1 in that subprocess and use the verified user Maven cache as recorded in the migration report. Keep environment changes process-scoped and preserve dependencies. Backend acceptance counts remain historical for this frontend plan. [Laptop workarounds](DEVELOPMENT_MIGRATION_ACCEPTANCE_REPORT.md#g-codex-environment-deviations-and-workarounds)

Production API wiring, health and JWT profile qualification, repository/job pagination, GitHub and maintenance redesign, backend serialization/configuration changes, new admission scheduling, live provider calls, database migrations and public deployment remain outside this scope. The protected development database remains Flyway V3. API-02.5 owns native browser, compression and concurrency qualification. API-02.6 owns independent security acceptance. Separate production authorization remains required.
