# API-02 bounded response consumption plan

**Mandatory release gate.** After independent P11.2.8 acceptance, qualify API-02 in a dedicated task. Until that task receives independent acceptance, keep production registration, login, current-user and all feature API wiring disabled. P11.2.8 documents this plan. The existing client still buffers complete responses with arrayBuffer before strict UTF-8 decoding, JSON parsing and Zod validation. Schema validation runs after allocation and provides no pre-parse byte protection.

## Establish the response contracts first

Build a budget inventory across the 26 named operations and any error envelopes the client consumes. Base every budget on a documented, enforceable serialized-response bound or a separately accepted size policy. Review DTO widths, string encoding and JSON escaping, number of entries, repeated paths and evidence, and maximum valid response examples. Measure actual UTF-8 bytes on deterministic synthetic payloads and, only under separately approved runtime qualification, representative backend payloads. Compare empty, typical, and maximum legitimate cases.

| Family | Existing constraints and required decision |
| --- | --- |
| Health, account and fixed-result writes | Review the JSON envelope and all field lengths, including token representation and framework error envelopes. Establish exact accepted limits per shape. |
| Owned repositories and index job list | List responses have no established aggregate byte bound. Propose paging or an explicit server-side response contract. A small sample cannot justify a hard maximum. |
| GitHub contents, recursive trees and discovery | Source checks and truncation filtering constrain individual inputs and reject uninspectable trees. They supply no documented aggregate frontend body ceiling. Review worst-case valid metadata. If pagination or a bounded server response would change the API, obtain separate approval. Preserve authorization, source protection and ownership on every page. |
| Search and chat | Search has a result-count limit. Chat has question, prompt-context and output-screening constraints. Establish emitted field and serialized-response bounds rather than deriving a byte cap from result counts or prompt characters alone. |
| Dependency and impact analysis | Use existing node, occurrence, traversal, dependent and witness bounds. Include names, paths, source ranges, JSON escaping and repeated witness metadata when deriving the wire maximum. |
| Validation and HTTP error bodies | The client consumes field evidence only where its accepted error contract needs it. Set a separate evidence-backed error-body budget and preserve the sanitized HTTP status category when diagnostics cannot be safely read. |

An operation without a justified maximum remains blocked from production. Obtain explicit approval for pagination, backend limits, proxy policy changes or new dependencies before implementation. Use no universal arbitrary cap.

## Proposed implementation after approval

1. Associate a byte budget with each response contract that is eligible for production. Keep named route construction, expected status, bearer, cookie and redirect rules unchanged. Bodyless successes retain their explicit status handling.
2. Count bytes from the Fetch-visible response stream before retaining or decoding them. Enforce the operation budget when Content-Length is missing, understated or otherwise misleading. HTTP Content-Length can describe compressed bytes while Fetch delivers decoded bytes. Treat it as advisory unless equivalence to the enforced byte domain is demonstrated. Never use it as the only guard.
3. Read through a single local reader. Reject before retaining an over-limit chunk. Accumulate only bounded bytes or decode incrementally without repeated large concatenations. Browser delivery may allocate a chunk before JavaScript inspects it, and parsing and validation can allocate additional objects. Record those limitations and qualify worst-case memory on supported engines.
4. Cancel unread or oversized bodies and release reader locks on success, failure and abort. Ensure cancellation while a reader is awaiting data does not leave a pending stream or leak a listener. Preserve session ownership and unrelated cancellation semantics. Never fall back to unbounded buffering for an unsupported browser.
5. Preserve fatal UTF-8 decoding across chunk boundaries, JSON syntax validation and the existing per-operation Zod schemas. Keep bodyless handling separate from malformed or empty JSON successes. Return a sanitized oversized-response category without excerpts or headers that contain request or private data.
6. Keep admission, transport invocation attempt and API settlement separate. Oversized or unreadable success after an invoked write remains potentially ambiguous and uses the existing reconciliation gate. Reader cancellation provides no proof of server non-execution. HTTP rejection keeps a definitive classification only where the existing operation contract supports it. Do not retry, replay or automatically reconcile.

## Acceptance evidence and release decision

- Exercise empty bodies, exact-limit and limit-plus-one byte boundaries, a single oversized chunk, many small chunks, absent or false Content-Length, and decoded expansion from compressed delivery. Include multibyte characters split across chunk boundaries, malformed and incomplete UTF-8, malformed JSON and valid-at-limit schemas.
- Use deterministic stream doubles for abort before read, abort while waiting, reader error, early rejection, closure and cancellation or lock-release observations. Cover valid and malformed 400 validation envelopes, unexpected statuses, a declared 204 and oversized JSON success. Keep network-denial guards active.
- Trace session expiry, replacement and post-dispatch cancellation through the same transport. Assert that oversized invoked writes keep the appropriate reconciliation requirement, that acknowledgement dispatches no work, and that the underlying settlement and cancellation semantics remain intact.
- Verify actual Fetch stream and decoded-body behavior on the approved browser matrix. Qualify the minimum browser policy separately if relied on. A controlled loopback synthetic compression fixture may test native decoding without live application endpoints. Record versions, counts and any unsupported behavior.
- Run independent typecheck, lint, production build, complete unit and browser regressions, manifest and audit checks as appropriate to the approved scope, and the actual production asset measurement. Demonstrate that fixtures and private data stay outside production assets.

The independent reviewer must approve the eligible operation inventory, budget evidence and behavior at the boundary before production authentication, current-user or feature API calls are wired. Integrated backend/frontend runtime verification and deployment require separate approval even after API-02 passes.

API-02.1 source investigation is complete and awaits independent review. [Response-contract inventory and evidence](FRONTEND_API_02_RESPONSE_CONTRACT_INVESTIGATION.md)

API-02.2 design review and owner decisions OD-01 through OD-08 are recorded. Nine fixed-shape budgets and the separate diagnostic policy are approved for offline scope. Four complex budgets remain provisional offline candidates. Health and JWT profile qualification, bounded list contracts, large GitHub and maintenance workflows, and concurrent-response qualification retain their applicable gates. [Budget design and owner approval register](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md#owner-approval-register)

## Approved implementation sequence

1. API-02.2 finalizes design and records owner decisions.
2. API-02.3 implements the isolated bounded response reader after the documentation commit and separate authorization.
3. API-02.4 integrates budget enforcement, transport, session and operation safety.
4. API-02.5 qualifies native browser streams, compression, cancellation and concurrent responses.
5. API-02.6 obtains independent security acceptance.
6. Separately authorized backend and configuration work may be scheduled once its requirements are established and must complete before affected production functionality is activated.

The global production API wiring gate remains in force after API-02.6 wherever prerequisites are unresolved. Any change to that gate requires explicit independent review and owner approval. Integrated runtime qualification and deployment retain their separate approval requirements.

API-02.3 isolated bounded reader is implemented and awaits independent acceptance. API-02.4 transport integration and API-02.5 native stream and compression qualification remain separate. [Reader implementation and qualification](FRONTEND_API_02_BOUNDED_READER.md)
