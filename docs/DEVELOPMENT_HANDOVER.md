# CodeCommit AI development handover

## Start here

Development is paused for a Windows desktop-to-laptop transfer. The accepted code checkpoint is **API-02.3**. The next development milestone is **API-02.4** after laptop acceptance and explicit authorization. API-02 is unresolved. Production authentication, current-user verification, feature API wiring and public deployment remain blocked.

| Repository checkpoint | Value |
| --- | --- |
| Desktop checkout | `D:\CodeCommit-AI` |
| Remote | [Rippperr/CodeCommit-AI](https://github.com/Rippperr/CodeCommit-AI.git) |
| Branch | `main` |
| Accepted commit | `a8c55a2a3569ddbdce0b5695eb7bd9c804e3f74e` |
| Commit subject | Implement and qualify isolated bounded response reader |
| Local verification before handover | Clean tree, HEAD and local `origin/main` at the accepted commit, 0 ahead and 0 behind |
| Owner verification | Successful push of the accepted commit |
| Pending migration work | Tool installation, logical backup and restore, private configuration transfer, and laptop acceptance |

The Git comparison in this handover used the local tracking reference without fetching. API-02.3 acceptance is the owner's reported milestone decision. The committed reader report and hardening plan retain their earlier “awaiting independent acceptance” wording from implementation qualification. [Reader report](FRONTEND_API_02_BOUNDED_READER.md) · [API-02 hardening plan](FRONTEND_API_02_HARDENING_PLAN.md)

### Milestone checkpoint

| Scope | Status |
| --- | --- |
| Backend through Phase 10 | Complete for the accepted offline scope. Dependency and impact analysis are implemented. |
| P11.0 and P11.1 | Frontend architecture, API inventory and toolchain foundation complete. |
| P11.2.1–P11.2.8 | Application foundation complete for the accepted offline scope. |
| API-02.1 and API-02.2 | Response-contract investigation and budget design complete. All eight owner decisions carry forward with their recorded scope. |
| API-02.3 | Isolated bounded response reader accepted and pushed. |
| API-02.4 | Pending. Integrate approved budgets, transport, session and operation safety after migration and separate authorization. |
| API-02.5 and API-02.6 | Pending. Native browser streams, HTTP decompression, cancellation and concurrent processing qualification, then independent security acceptance. |
| P11.3 and subsequent frontend features | Pending. The global production API wiring gate remains in force. |

[Backend development plan](DEVELOPMENT_PLAN.md) · [Phase 10 acceptance](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md) · [Frontend development plan](FRONTEND_DEVELOPMENT_PLAN.md) · [Application foundation acceptance](FRONTEND_APPLICATION_FOUNDATION_ACCEPTANCE.md)

## Desktop toolchain inventory

These versions and installation details come from the owner's verified desktop inventory. Laptop installation paths can differ. Validate both the interactive terminal and the shell used by Codex when restoring the environment.

| Tool | Desktop version / observation |
| --- | --- |
| OS | Windows 11 x64 |
| Git | 2.55.0.windows.5 |
| Java / javac | Eclipse Temurin 21.0.12.1 LTS / javac 21.0.12.1 |
| Maven | 3.9.16 |
| Node.js / npm | 24.21.0 / 11.19.0 |
| Docker CLI / Docker Compose | 29.8.0 / 5.5.1 |
| PostgreSQL server / psql / pg_dump / pg_restore | 18.6 each |
| Interactive Windows PowerShell | 5.1 |
| Previously qualified Codex PowerShell | 7.6.9 |
| Playwright | 1.65.2, locked by the frontend manifest and lockfile |

| Component | Desktop location |
| --- | --- |
| Java executable | `C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe` |
| Maven installation | `C:\Program Files\Apache\apache-maven-3.9.16` |
| Node executable | `C:\Program Files\nodejs\node.exe` |
| PostgreSQL binaries | `C:\Program Files\PostgreSQL\18\bin` |
| Playwright cache | `%LOCALAPPDATA%\ms-playwright` for the Windows user running the tests |

The inspected interactive shell had no `JAVA_HOME`. Java and Maven worked through PATH. Docker Desktop's engine was unavailable during inventory, while the native PostgreSQL service was running independently. Verify Docker engine availability and the requirements of the approved disposable backend fixture separately. The accepted native fixture starts its own cluster using PostgreSQL binaries and requires pgvector on that installation. It supports a `TEST_PG_BIN` override for the PostgreSQL executable directory. The development service cannot stand in for a disposable fixture. [Backend fixture](../backend/src/test/java/com/codecommitai/support/DisposablePostgres.java) · [Phase 10 test isolation](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md)

## Development database checkpoint

The following facts are the owner's desktop inventory observations. This documentation task did not query PostgreSQL or validate a backup.

| Property | Desktop observation |
| --- | --- |
| Database | `codecommit_ai` |
| Server | PostgreSQL 18.6, Windows x64 |
| Address | `localhost:5432` |
| Database owner | `postgres` |
| Schema | `public` |
| Encoding | `UTF8` |
| Timezone | `Asia/Calcutta` |
| Reported database size | 13 MB |
| Windows service | `postgresql-x64-18` |
| Desktop physical data directory | `C:/Program Files/PostgreSQL/18/data` |
| Extensions | `pgcrypto` 1.4, `plpgsql` 1.0, `vector` 0.8.6 |

| Public table | Recorded rows |
| --- | ---: |
| `repositories` | 1 |
| `repository_files` | 90 |
| `code_chunks` | 204 |
| `embeddings` | 204 |
| `indexing_jobs` | 11 |
| `flyway_schema_history` | 3 |

All six tables were owned by `postgres`, the only non-system role identified during inventory. Preserve logical schema, data, ownership and Flyway history. Use the reported size for inventory context since physical size can differ after a logical restore.

| Successful Flyway migration | Script | Recorded checksum |
| --- | --- | ---: |
| V1 | `V1__initial_schema.sql` | 1439108005 |
| V2 | `V2__add_embedding_dimensions.sql` | 1036124632 |
| V3 | `V3__add_code_chunk_syntax_metadata.sql` | 1602563405 |

**The development schema must stay at V3.** V4–V6 exist in source and were verified in disposable testing. Applying them to this database, assigning legacy ownership, implementing or applying V7, and starting the current backend against a restored copy all need separate review and approval. Migration acceptance for the device transfer means reproducing V3 and validating the restored state. [Backend schema and migration gates](DEVELOPMENT_PLAN.md) · [Security acceptance](SECURITY_ACCEPTANCE_REPORT.md)

## Local configuration and files

The configuration inventory identifies names and locations only. Verify resolved setting names and where credentials are stored privately on the target. The tracked configuration shows the expected JWT key input name, `JWT_SECRET_BASE64`. The current desktop storage location for signing material was not established. Keep backend credentials out of the frontend environment and browser bundles.

| Item | Owner observation and laptop handling |
| --- | --- |
| `backend/src/main/resources/application.properties` | Ignored local configuration, reported as 952 bytes. Transfer through a secure private backup after authorization. Check machine-specific settings privately on the laptop. |
| `GEMINI_API_KEY` | Reported Windows user environment variable. Recover its value privately if separately needed for later approved runtime work. |
| `GITHUB_TOKEN` | Reported Windows user environment variable. Restore privately for separately approved trusted-provider use. |
| `MAVEN_HOME` | Reported Windows machine variable. Set it for the laptop installation if needed. |
| `.env.example`, `frontend/.env.example` | Tracked templates restored with Git. Use them to check names and scope. |
| `backend/src/main/resources/application.yml` | Tracked application configuration restored with Git. Review alongside the private configuration before approving any startup. |
| JWT signing material and any additional credentials | Securely verify the actual source and restore only through a private channel. Keep separate from Git, diagnostics and frontend assets. |

| Owner-reported ignored item | Handover handling |
| --- | --- |
| `backend/src/main/resources/application.properties` | Preserve privately for configuration recovery. |
| `backend/src/main/java/com/codecommitai/search/repository/KeywordSearchRepository.java.bak` | Preserve privately if the owner still needs the source snapshot. The accepted source comes from Git. |
| `backend/src/test/java/com/codecommitai/codechunk/parser/CodeUnitExtractorTest.javacode` | Preserve privately until the owner confirms whether this is a needed work file. |
| `backend/build-error.txt`, `backend/server.log`, `frontend/debug.log` | Retain only when needed for diagnostics, in restricted storage. Logs can contain sensitive content. |
| `backend/target/`, `frontend/dist/`, `frontend/node_modules/`, `frontend/test-results/` | Generated outputs or dependency trees. Recreate from the accepted checkout when authorized. Archive selected reports privately if historical evidence is needed. |

Database dumps may contain source, historical artifacts and provider-derived data. Use a private, access-controlled destination for any future dump or local configuration backup. Keep these files out of GitHub, chat uploads and public storage. No backup or restore is evidenced by this inventory. [Sensitive-source handling](SENSITIVE_SOURCE_POLICY.md)

## Historical qualification

Historical evidence from the accepted checkpoint. No suites, builds, browser sessions or audit checks were rerun for this handover.

| Measure | Accepted result |
| --- | --- |
| Backend Phase 10 | 402 tests across 58 suites |
| Vitest | 107 passes |
| Playwright | 27 passes, nine per engine |
| Total frontend | 134 passes |
| Frontend dependencies | 26 exact direct pins, 286 resolved package entries |
| Lockfile SHA-256 | `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F` |

| Production shell asset | Raw bytes | Node gzip bytes |
| --- | ---: | ---: |
| Initial JavaScript | 326,693 | 102,199 |
| CSS | 14,837 | 4,491 |
| HTML | 396 | 267 |

The initial JavaScript gzip budget is 250,000 bytes. The numbers concern the shell. The isolated reader was outside the production import graph at the accepted checkpoint.

| Browser | Qualified version | Playwright cache revision |
| --- | --- | ---: |
| Chromium | 159.0.8154.6 | 1255 |
| Chromium Headless Shell | Cache companion to Chromium | 1255 |
| Firefox | 159.0 | 1572 |
| WebKit | 27.2 | 2388 |
| Cache support binaries | FFmpeg / Winldd | 1013 / 1007 |

The first API-02.3 browser run encountered a Firefox Windows registry restriction in the sandbox before page execution. The approved rerun used the same cached binaries and assertions outside that sandbox and passed all 27 cases. Browser integration of the actual response reader, HTTP compression and concurrent-memory qualification remain API-02.5 work. [Playwright revisions](FRONTEND_FOUNDATION_ACCEPTANCE_REPORT.md) · [Browser versions](FRONTEND_APPLICATION_FOUNDATION_ACCEPTANCE.md) · [API-02.3 browser regression](FRONTEND_API_02_BOUNDED_READER.md#browser-regression)

## Architecture and boundaries to preserve

- **Backend.** Java 21, Spring Boot 4.0.8, Spring Security, Maven, Flyway, PostgreSQL 18 and pgvector. GitHub supplies repository metadata and source, and Gemini supplies embeddings and generation where used. JavaParser 3.28.0 powers Java-first analysis. The Phase 10 engine uses repository-local two-pass binding, a bounded request-local graph of authorized stored Java, and reverse BFS with witness paths. Keep PostgreSQL authoritative, preserve writer epochs and atomic per-file publication, and respect coverage and truncation indications. [Backend architecture](ARCHITECTURE.md) · [Backend POM](../backend/pom.xml) · [Phase 10 acceptance](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md)
- **Frontend.** React 19, strict TypeScript, Vite, React Router, TanStack Query, Zod, Tailwind CSS 4 and Lucide. The deployed-build entry point at this checkpoint is a public shell and reserved routes. The 26 named API operations, session capabilities and operation safety are offline-qualified infrastructure. Use the established feature hooks and named transport boundary. [Frontend architecture](FRONTEND_ARCHITECTURE.md) · [Frontend toolchain](FRONTEND_TOOLCHAIN_DECISIONS.md) · [API contracts](FRONTEND_API_CONTRACTS.md) · [Typed API client](FRONTEND_API_CLIENT.md)
- **Authentication and session.** Bearer-only requests use a configured trusted origin, omitted cookies and rejected redirects. The backend verifies an enabled account and derives ownership from it. On the frontend the token, private state, QueryClient and safe return intent remain memory-only. Candidate token identity is verified using current-user before publication. The token lifetime is 900 seconds. Expiry, sign-out, replacement and active-session 401 clear the owning session; stale completions and 401s cannot affect a newer session. [Security acceptance](SECURITY_ACCEPTANCE_REPORT.md) · [Session architecture](FRONTEND_SESSION_ARCHITECTURE.md)
- **Operation safety.** Scope explicit actions to the current session and presentation context. Preserve admission and same-key single flight, the 128 per-session active/unresolved slot capacity, OP-05 invocation-attempt accounting after final pre-Fetch guards, and separate underlying settlement. Ambiguous writes use memory-only reconciliation receipts. An invocation or cancellation does not establish server execution or rollback. No automatic retry, replay or reconciliation requests. [Operation safety](FRONTEND_OPERATION_SAFETY.md)
- **Source security.** Preserve C1–C9 guarantees, owner and child-resource scoping, anonymous current-public GitHub identity checks for user-triggered source operations, sanitized concealment, and screening before retrieval, publication, provider transmission and response. Keep the per-file policy, provider and stored-evidence guardrails, and graph coverage. Raw source routes and direct provider calls from frontend features stay outside approved scope. Runtime screening is best effort, so private backups remain sensitive. [Sensitive-source policy](SENSITIVE_SOURCE_POLICY.md) · [Security acceptance](SECURITY_ACCEPTANCE_REPORT.md)
- **API-02 boundary.** The current Fetch transport still buffers whole applicable bodies before decoding and Zod. The isolated reader counts stream bytes before copying into bounded slabs and performs fatal UTF-8 decoding after EOF. It has no production transport import. API-02.4 owns approved per-operation enforcement, the optional HTTP 400 diagnostic allowance, HTTP and error mapping, and session/operation integration. The byte domain is cumulative Fetch-visible bytes after content decoding. Content-Length alone cannot enforce it. Preserve reconciliation when an invoked writer returns an oversized success. [Response-contract investigation](FRONTEND_API_02_RESPONSE_CONTRACT_INVESTIGATION.md) · [Approved budget design](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md) · [Isolated reader](FRONTEND_API_02_BOUNDED_READER.md)

### Owner decisions carried forward

All sizes below are decoded bytes. The full operation matrix and rationale are authoritative in the [API-02.2 decision register](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md#owner-approval-register).

| Decision | Approved scope and remaining approval |
| --- | --- |
| OD-01 | Nine fixed-shape offline caps. `register`, `startIndexing`, `executeIndexing`, `getIndexingJob` each 1,280. `currentUser` 4,608. `rebuildFileChunks`, `rebuildRepositoryChunks`, `generateRepositoryEmbeddings` each 128. `generateChunkEmbedding` 1,792. Packaged-runtime serialization and production qualification still apply. |
| OD-02 | Separate 1,280 allowance for eligible JSON HTTP 400 diagnostics for `register`, `login`, `createRepository`, `importRepository` and `chat`. Unreadable diagnostics keep sanitized status without field details, subject to cancellation and ownership. |
| OD-03 | Prefer enforceable configuration bounds. `health` 256 and `login` 3,072 remain conditional on configuration and runtime qualification. Backend/configuration changes require separate approval. |
| OD-04 | Prefer owner-scoped stable pagination and bounded metadata for repository/job lists. Detailed contracts, ownership on every page, continuation and reconciliation require separate approval. |
| OD-05 | Provisional offline candidates only. `search` 2,097,152, `chat` 524,288, `dependencies` 786,432 and `impactAnalysis` 1,048,576. These may reject otherwise legitimate responses. Qualify workloads and secure production-policy approval. Keep ranking, evidence and visible completeness. |
| OD-06 | Large GitHub and Java maintenance contracts are deferred. Preserve possible write effects and reconciliation for oversized apply results. Production remains gated. |
| OD-07 | The approved isolated slab reader was implemented in API-02.3. Transport integration is subsequent work. |
| OD-08 | Qualify concurrent response memory before large production workflows. The 128 slots are per-session operation state. Any aggregate scheduler or admission mechanism needs evidence and separate authorization. |

## Laptop restoration and acceptance

All steps below are prospective. Follow the applicable owner authorization for network access, backup, restore, test execution and later implementation.

1. **Check the laptop.** Confirm supported Windows architecture, user permissions and storage for the clone, Maven and npm caches, three browser engines, PostgreSQL, and independently stored backup and restore copies.
2. **Install compatible tools.** Match the verified versions where feasible. Check executable resolution and versions in the laptop interactive and Codex shells. Check the Docker CLI, Compose and engine separately for the approved fixture/workflow.
3. **Clone from the configured GitHub URL** into a user-selected laptop path after network access is authorized. Use the existing secure Git credential flow.
4. **Verify the checkpoint.** Compare HEAD and the local tracking reference with `a8c55a2a3569ddbdce0b5695eb7bd9c804e3f74e`. Check the remote, commit subject and clean status. If remote main has advanced, use a separate checkout for the accepted revision and record the newer ref without resetting or force-pushing main.
5. **Restore frontend dependencies.** In `frontend`, use `npm ci --strict-peer-deps` with the approved Node/npm versions. Installation is future migration work. Retain the lockfile from Git.
6. **Verify lockfile integrity.** Compare SHA-256 with the recorded value before and after install. Verify 26 direct pins and 286 resolved entries, with no package-file changes.
7. **Restore Maven dependencies.** Use the approved Maven installation or repository wrapper and configured artifact access, with dependency resolution separated from test execution and application startup. Verify the dependencies required by the approved offline fixture and test command.
8. **Restore Playwright binaries.** Reuse a compatible trusted cache or install the locked Playwright 1.65.2 revisions using the repository's browser installation script after authorization. Verify the three engines and Chromium Headless Shell. Keep the existing harness and assertions.
9. **Install compatible PostgreSQL and pgvector.** Match the recorded PostgreSQL 18.6 and vector 0.8.6 where feasible. Confirm the target has the extension binaries and expected logical restore prerequisites. Record the laptop's actual service, paths, owner and port.
10. **Restore from a verified logical backup.** Obtain separate backup and restore authorization. Create the logical backup privately on the desktop during that stage, verify its integrity and restore it first to an isolated, explicitly selected target. Keep the desktop baseline and documented recovery point until acceptance. Use a logical restore even though the desktop physical data directory is known.
11. **Restore local settings and credentials privately.** Transfer the ignored properties file through the approved private backup path. Verify settings names and provenance without putting values in handover notes or logs. Keep restored settings inactive for the latest backend pending startup and migration review.
12. **Verify restored V3 using approved read-only checks.** Compare database identity, encoding, timezone, extension versions, public table inventory, row counts, ownership, role expectations and all three successful Flyway script/checksum entries. Investigate discrepancies before accepting the laptop. Check that no V4–V6 row or backfill appeared. Physical size may differ after restore.
13. **Run explicitly authorized offline frontend qualification.** Follow the pinned offline guardrails for typecheck, lint, shell build, Vitest and Playwright in all three cached engines. Use the local preview and existing fixtures. Compare with the recorded baseline and verify cleanup and shell gzip sizes.
14. **Run separately approved disposable backend regression.** Use the fixture-owned random loopback cluster and test-only datasource and Flyway settings, current compatible fixture prerequisites, and provider doubles. Follow the accepted Phase 10 command and test-only JVM settings. Keep the development database outside the test target.
15. **Record migration acceptance.** Require verified code and toolchain, lockfile, browser qualification, privately restored configuration, restorable backup evidence and V3 data/ownership/history comparison. Record outstanding exceptions and approval status. Integrated runtime validation and any development schema upgrade remain independently gated.
16. **Resume API-02.4 only after acceptance and authorization.** Reopen the approved budget design, isolated reader qualification, client, session and operation documents. Integrate only authorized scopes. Preserve pending contracts, browser/compression qualification, independent security acceptance and the global production wiring gate.

[Frontend setup and scripts](../frontend/README.md) · [Disposable backend regression](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md#local-performance-measurement) · [API-02 implementation sequence](FRONTEND_API_02_HARDENING_PLAN.md#approved-implementation-sequence)

### Entry point for the next Codex session

Start from this document and the accepted commit. Verify the laptop restoration evidence before any feature work. Development remains paused while backup, private transfer, V3 restore and approved qualification are pending. After acceptance, take only the separately authorized API-02.4 scope. Public deployment, live integrated runtime use, V4–V6 deployment to the development database, ownership backfill and V7 remain pending separate decisions.
