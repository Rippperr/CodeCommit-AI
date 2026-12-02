# CodeCommit AI security acceptance report

## Scope and baseline

C9 reviews the implemented backend security controls from C1–C8 and records the separate evidence needed for deployment. The starting commit was `0e3fa4b` on `main`, titled `Protect sensitive source and AI provider payloads`. The working tree was clean. The local refs for `main` and `origin/main` were synchronized at 0 ahead and 0 behind. The accepted C8 baseline was 378 passing tests.

The review compared controller mappings, the filter allowlist, service and persistence boundaries, provider call sites, and configuration with the accepted evidence. Two confirmed defects received narrow fixes. Three regressions cover the corrections and the legacy job-diagnostic HTTP boundary. All database testing uses disposable PostgreSQL. The development database remains recorded at V3. [Development plan](DEVELOPMENT_PLAN.md) · [Architecture](ARCHITECTURE.md) · [Sensitive-source policy](SENSITIVE_SOURCE_POLICY.md)

## Security acceptance matrix

**VERIFIED** means implementation inspection plus meaningful automated evidence for the described local scope. **PARTIALLY VERIFIED** identifies a tested application safeguard with an operational or environmental portion still open. **NOT VERIFIED** means evidence was unavailable in this review. **DEFERRED** means the feature or action belongs to a separately gated phase. **BLOCKED** means public deployment cannot proceed until the named gate closes.

| Requirement | Implemented control and component | Automated evidence | Status and remaining work |
| --- | --- | --- | --- |
| C1 security and ownership design | External secrets, stateless accounts, default-deny routes, and expand–backfill–contract schema design. V5 creates users and V6 introduces nullable, immutable ownership with a restrictive foreign key. | `PopulatedV3MigrationTest`, `RepositoryOwnershipIntegrationTest`, and `RegistrationIntegrationTest` exercise fresh V1–V6 and the populated path through V6. | **VERIFIED** in disposable PostgreSQL. Real V4–V6, explicitly assigned ownership, and V7 are **DEFERRED**. |
| C2 registration and isolation of credentials | `AuthService`, `User`, `EmailNormalizer`, `PasswordPolicy`, and V5 enforce normalized unique email, BCrypt cost 12, password length and encoding, server-controlled USER/enabled values, persistence of hashes, and a safe response DTO. The insertion translates only the named email constraint. | `AuthControllerTest`, `AuthServiceTest`, `RegistrationIntegrationTest`, and validator tests cover privileged fields, sanitized failures, policy boundaries, real persistence, and concurrent normalized duplicates. | **VERIFIED** for the API and database contract. Benchmark BCrypt and throttle registration before public exposure. |
| C3 login and credential failures | `AuthenticationConfiguration`, `CustomUserDetailsService`, and `AuthenticationService` use the DAO provider, BCrypt comparison, dummy comparison for unknown users, enabled checks, and credential erasure. Login DTO bounds verification input to 72 UTF-8 bytes. | `AuthenticationConfigurationTest`, `AuthenticationIntegrationTest`, `LoginIntegrationTest`, and `LoginRequestTest` cover correct, wrong, unknown, and disabled accounts and clean outbound responses. Security tests check statelessness. | **VERIFIED** for credential handling. Lookup paths, BCrypt cost variation, and response timing can still support account enumeration. |
| C4 token issuance and validation | `JwtConfiguration` and `JwtService` pin HS256, require an externally supplied key of at least 32 decoded bytes, enforce issuer, audience, canonical UUID subject, USER role, and exact NumericDate values. `iat` and `exp` are required and optional `nbf` is validated. Expiration is strict. The 900-second maximum lifetime is enforced with five seconds of future `iat`/`nbf` skew. | `JwtConfigurationTest` checks missing, invalid, and short keys. `JwtTokenTest` covers wrong keys, tampering, unsupported algorithms, unsigned and malformed tokens, missing or invalid claims, skew, and expiration. | **VERIFIED** for token behavior. Production key entropy, delivery, and rotation require deployment evidence. Refresh and per-token revocation are **DEFERRED**. |
| C5 bearer filter and live identity | `ApiSecurityConfiguration`, `AccountJwtAuthenticationConverter`, and `SecurityErrorHandler` use the framework bearer filter, no retained security context, live enabled-account and role checks, and sanitized challenges. No second BCrypt check is used on bearer requests. Explicit CORS disallows credentialed cookies. CSRF is disabled for explicit bearer headers with no cookie or Basic authentication. | `ApiSecurityTest` verifies filter order, session/cookie absence, DPoP and metadata denial, ERROR/FORWARD handling, CORS and infrastructure errors. `BearerSecurityIntegrationTest` covers actual disabled and deleted accounts and status-only health. | **VERIFIED** for the application filter chain. Production origins and proxy behavior still require verification. |
| C6 owner and legacy isolation | `CurrentUser`, `RepositoryOwnershipService`, and `RepositoryService` derive the application owner from the bearer account. SQL lookups are owner-scoped. Missing, foreign, and unassigned rows are concealed. | `RepositoryOwnershipServiceTest`, `RepositoryIsolationIntegrationTest`, and `OwnedRepositoryApiIntegrationTest` cover owner assignment, request ownership spoofing, lookup, and concealment. | **VERIFIED**. V6 global uniqueness still prevents independent imports of the same repository by multiple accounts. A generic conflict can reveal availability indirectly. |
| C7 child ownership and jobs | `OwnedRepositoryOperations` resolves file → repository, chunk → file → repository, or job → repository before work. `IndexingJobStateService` claims the verified job and repository together. Internal processing takes verified IDs without a fabricated account or inherited HTTP context. | `OwnedRepositoryApiIntegrationTest` covers cross-user, missing, unassigned, mismatched resource types, worker context independence, unchanged foreign state, and no upstream work on denied requests. | **VERIFIED**. Interrupted RUNNING-job recovery is **DEFERRED**. |
| C7 public GitHub access | `GitHubService`, `GitHubClient`, and `PublicRepositoryAccess` require an owned repository and confirm current public identity. User-triggered metadata, trees, and blobs use the anonymous client. Direct reads and publishing recheck upstream identity at the applicable boundary. | `GitHubClientCredentialBoundaryTest`, `GitHubOwnershipTest`, and `OwnedRepositoryApiIntegrationTest` cover absent shared credentials, private/changed identity, and isolation from the trusted client. | **VERIFIED** with upstream doubles. Checks are point-in-time. Provider availability and subsequent visibility changes are operational limitations. |
| C7 search and RAG isolation | Keyword and pgvector joins scope results before ranking and LIMIT. Hybrid checks both candidate sets. `RepositoryEvidence`, `StoredEvidencePolicy`, and `RelatedChunkService` bind approved fragments to the repository and current file. Sources advertised by the prompt become the only citation IDs. No global fallback or citation lookup exists. | `KeywordSearchRepositoryTest`, `VectorSearchServiceRepositoryTest`, `RelatedChunkSelectionTest`, `ChatServiceTest`, and `SearchChatSecurityIntegrationTest` cover higher-scoring foreign matches, publication snapshots, stale fragments, unsafe neighbors, captured prompts, and invented citation IDs. | **VERIFIED**. Evidence filtering can reduce results. Generation quality and unsupported sensitive content remain separate concerns. |
| C8 source eligibility and publication | `SensitiveSourcePolicy`, `SecretDetector`, `RepositoryFileService`, `RepositoryFileContentService`, `FilePublication`, and `IndexMaintenance` block sensitive paths, malformed Unicode, and source over the 1 MiB UTF-8 limit. Complete decoded or cached source is checked before reuse, chunking, persistence, embedding, or serving. | `SensitiveSourcePolicyTest`, `SecretDetectorTest`, `AtomicIndexingTest`, and `SearchChatSecurityIntegrationTest` cover file limits, placeholders, unchanged SHA, failed runs, replaced evidence, and fenced removal. | **VERIFIED** for supported patterns and per-file publication. Unknown or obfuscated formats can evade detection. Real data and retained backups still require separate remediation. |
| C8 AI provider and generated output | `EmbeddingService`, `SemanticSearchService`, `GeminiEmbeddingProvider`, `ChatService`, and `GeminiTextGenerationProvider` check whole-file evidence, every batch item, user text, and the final assembled prompt. Policy rejection precedes retry. Empty safe evidence skips generation. Detected unsafe generated output is withheld. | `EmbeddingServiceTest`, `GeminiEmbeddingProviderTest`, `GeminiTextGenerationProtectionTest`, and `SearchChatSecurityIntegrationTest`. | **VERIFIED** for the application guard and simulated provider boundaries. Live behavior and deployment data-processing terms are **NOT VERIFIED**. |
| C8 direct file and tree exposure | `GitHubService` filters prohibited paths, symlinks, submodules, and alternate links. The file detail path verifies bounded decoded blob content before returning metadata. | `OwnedRepositoryApiIntegrationTest` exercises signed-JWT file and tree requests, unsafe encoded content, link omission, and early exclusions. | **VERIFIED**. Directory and tree entries contain permitted metadata without decoding each file. |
| C8 diagnostic and error handling | `GlobalExceptionHandler`, `SecurityErrorHandler`, `IndexingJobStateService`, `IndexingJobResponse`, and provider diagnostics avoid raw credentials, prompts, and upstream details. Job persistence writes a fixed message. HTTP mapping replaces non-null legacy diagnostics. | `ApiSecurityTest`, `AuthControllerTest`, `AtomicIndexingTest`, `CodebasePromptBuilderTest`, `GeminiTextGenerationProtectionTest`, and the C9 signed-JWT job detail/list regression. | **VERIFIED** for reviewed application paths. Deployment wire, access, and proxy logs need separate configuration and checks. |
| C9 runtime dependency and environment suitability | Offline Maven resolves one Spring Security version and keeps test libraries out of runtime. Source config checks signing-key requirements, Actuator, CORS, and the placeholder template. | Offline dependency trees and the clean regression. | **PARTIALLY VERIFIED**. Current dependency advisories and deployment configuration are **NOT VERIFIED** and block public deployment. |

## Endpoint authorization matrix

Paths below use the `/api/v1` prefix unless shown with a leading `/actuator`. The matrix was derived from controllers and `ApiSecurityConfiguration`.

| Method and route | Policy | Application boundary |
| --- | --- | --- |
| `POST /auth/register`, `POST /auth/login` | Public | Validated DTOs and authentication services |
| `GET /actuator/health` | Public | Aggregate status only |
| `GET /auth/me` | Bearer | Live account principal, safe DTO, no-store |
| `GET /repositories`, `POST /repositories`, `GET /repositories/{id}` | Bearer | Current owner list, create, and UUID lookup |
| `POST /github/repositories/import` | Bearer | Current owner and public upstream identity |
| `GET /github/repositories/{owner}/{repositoryName}`, and its `/contents`, `/contents/{*path}`, and `/tree` routes | Bearer | Owner-scoped full name, upstream public identity, and content policy |
| `POST /repositories/{repositoryId}/files/discover` | Bearer | Owned repository, public source, sensitive path filtering |
| `POST /repositories/{repositoryId}/chunks`, `POST /repositories/{repositoryId}/java-upgrade`, `POST /files/{repositoryFileId}/chunks` | Bearer | Owned repository directly or from the file, inspected stored source |
| `POST /indexing/repositories/{repositoryId}`, `GET /indexing/repositories/{repositoryId}/jobs` | Bearer | Owned repository before scheduling or listing |
| `GET /indexing/jobs/{jobId}`, `POST /indexing/jobs/{jobId}/execute` | Bearer | Owned persisted job and associated repository, fixed diagnostic response |
| `POST /repositories/{repositoryId}/embeddings`, `POST /chunks/{chunkId}/embedding` | Bearer | Repository or chunk-to-file ownership, public identity, whole-source preflight |
| `POST /repositories/{repositoryId}/search`, `POST /repositories/{repositoryId}/chat` | Bearer | Ownership and current public source before retrieval or provider work |
| `GET /repositories/{id}/dependencies`, `POST /repositories/{id}/impact-analysis` | Bearer | Ownership and current public identity precede repository-scoped committed snapshot reads. Only eligible evidence enters bounded responses and impact paths. |
| `GET /search`, alternate global search paths, and `POST /repositories/{repositoryId}/files/download` | Denied | Global mapping removed. Retired download controller returns 410 in isolation and is denied by the deployed filter policy. |
| Other Actuator routes, unknown routes, unsupported methods, OAuth2 metadata and DPoP routes, and ERROR/FORWARD dispatches | Denied | Default-deny and dispatcher policy |

The signed-JWT suites cover authentication requirements, foreign-resource concealment, wrong methods, and retired routes. The filter tests cover invalid transport, unexpected trailing separators, malformed paths rejected by the firewall, explicit CORS preflights, and restricted dispatches. The GitHub HTTP path policy rejects ambiguous separators and residual percent-encoded octets before returning content. Identifiers in other controller paths must bind to UUIDs. Ownership comes from persisted relationships.

Invalid or sensitive input returns sanitized **400**. Missing or invalid authentication is **401** with the applicable bearer challenge. Authenticated access denied by endpoint policy is **403**. Missing, foreign, and unassigned resources share **404**. Uniqueness and repeated job claims use **409** where applicable. Infrastructure and provider failures are sanitized **5xx**. The firewall can reject malformed transport paths before controller dispatch.

## Dependency and configuration findings

| Resolved dependency | Version |
| --- | --- |
| Spring Boot | 4.0.8 |
| Spring Security | 7.0.7 |
| Spring Framework MVC | 7.0.9 |
| Nimbus JOSE + JWT | 10.4 |
| PostgreSQL JDBC | 42.7.13 |
| Hibernate ORM and vector | 7.2.24.Final |
| Hibernate Validator | 9.0.1.Final |
| Google GenAI Java SDK | 1.73.0 |
| Flyway | 11.14.1 |
| Embedded Tomcat | 11.0.24 |
| HikariCP | 7.0.2 |
| Logback | 1.5.38 |
| JavaParser | 3.28.0 |

Offline `dependency:tree -Dverbose` and runtime-scope inspection show one resolved version for each listed library. Some explicit Spring Security dependencies are also brought in by the starters. Maven resolves them to the same version. Transitive mediation selects Guava `33.4.0-android`, gRPC Context `1.70.0`, Checker Qual `3.55.1`, and Error Prone annotations `2.36.0` over other requested versions. The clean regression uses that resolved classpath. The test starters, Mockito, and JUnit are test-scoped. No dependency updates were made. **Current CVE status is NOT VERIFIED.** The resolved tree is inventory evidence. A current authoritative assessment of release artifacts is a separate gate, and no dependency inventory or source was uploaded.

The tracked production config uses external PostgreSQL, JWT, and Gemini settings, an optional shared GitHub credential for trusted work, explicit CORS, and health-only Actuator exposure. The JWT key has no working fallback. The connection pool suppresses PostgreSQL server error details. The tracked template leaves credential values empty. Ignore rules match zero tracked files. Test credentials and datasource overrides are confined to fixtures. This checkout has no tracked frontend, Docker Compose, or deploy manifests to validate. No local secret files were read.

## Confirmed corrections and residual risks

1. **Credential literals in property files.** Dotted property assignments could miss an unquoted value containing a semicolon. A hash attached directly to a value could also look like the end of a placeholder. The narrow pattern changes distinguish these cases from valid environment references and spaced YAML comments. The regression also verifies a quoted value with an escaped quote.
2. **Prompt diagnostics.** The prompt builder emitted repository-relative paths in context logs. It now logs the response-local source ID, selected bounds, and counts. An output-capture test confirms the path and source are omitted from diagnostics, while prompt citation behavior is preserved.
3. **Legacy job diagnostics verification.** No production correction was needed. The existing DTO substitutes a fixed message in both job-read routes. A signed-JWT regression seeds a synthetic persisted diagnostic, checks owner detail/list and foreign denial, and verifies the original fixture record remains intact.

Source screening is best effort and does not establish permission to transmit all content in a public repository. Unknown, encoded, or otherwise unsupported credential forms can evade detection. Public visibility checks are point-in-time. Indexing publishes individual file revisions atomically under writer-epoch fencing. A repository can contain a mix of completed and pending file revisions after an interrupted run. Existing databases and backups have not been independently sanitized. Any deployment must review provider privacy and retention terms separately.

## Deployment-readiness matrix

Phase 10 subsequently verified both repository analysis routes in the 402-test clean offline regression. Signed bearer isolation, published source checks and bounded response evidence are recorded in the [Phase 10 acceptance report](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md). The deployment gates below remain open.

| Gate | Current status and why it matters | Next action and evidence required | Blocks public deployment |
| --- | --- | --- | --- |
| Development schema, backups, and rollback | **BLOCKED.** Recorded V3, with V4–V6 verified only in disposable PostgreSQL. | Approve a development rollout. Restore-test a backup, rehearse on a populated copy, confirm Flyway validation and data preservation, and verify rollback or restore criteria. | Yes |
| Legacy ownership and V7 | **DEFERRED.** V6 permits unassigned rows, and GitHub ID/full-name uniqueness remains global. | Approve an explicit mapping and rehearse backfill. Confirm zero unassigned rows and no per-owner duplicates. Coordinate app lookups and the constraint cutover before creating executable V7. | Yes for the planned legacy-data rollout |
| Controlled Java re-indexing and sensitive-source remediation | **BLOCKED.** Test coverage establishes runtime guards. Existing source, vectors, backups, and historical exposure need review. | Use a restorable baseline, approved audits and canaries, validate current source/chunk/vector state, rotate affected credentials, and review retained backups. | Yes |
| Interrupted indexing and active visibility | **PARTIALLY VERIFIED.** Writer epochs and per-file atomic publication are tested. Restart recovery and visibility monitoring are pending. | Rehearse interrupted jobs and recovery of RUNNING state. Verify canary indexing, source visibility behavior, active searchable revisions, and response to source access loss. | Yes |
| Credential abuse and BCrypt cost | **BLOCKED.** Generic failures and dummy comparison reduce disclosure. They do not remove timing differences or throttle attempts. | Benchmark cost 12 on the deployment target. Verify login and registration limits and account-enumeration monitoring. | Yes |
| JWT lifecycle | **PARTIALLY VERIFIED.** A signed 15-minute bearer token is validated against live accounts. Signing-key rotation is operational. Refresh and individual revocation are deferred. | Approve and rehearse key rotation and incident handling. Record accepted exposure windows and the user flow when tokens expire. | Yes for rotation and incident procedures |
| Request and provider abuse | **PARTIALLY VERIFIED.** Query, question, source, prompt, and result limits exist, with embedding batches/retries, a generation timeout, and writer-epoch coordination. Per-user quotas, gateway body limits, workload admission, and storage ceilings lack deployment evidence. | Set and test body limits, indexing and concurrent job admission, search/chat throttles, provider quotas, retry/timeout budgets, cost alarms, and storage growth limits under load. | Yes |
| Network, secret injection, and logging | **NOT VERIFIED.** Production hosting configuration is outside this checkout. | Verify HTTPS/TLS, the exact production frontend origins, secret injection and rotation, private PostgreSQL exposure, least-privilege roles, redacted application/proxy logs, monitoring, alerting, backups, and recovery. | Yes |
| Dependency advisories and JVM | **NOT VERIFIED** for current advisories or unmodified C2 stability. Offline inventory and a test-only JVM setting are available. | Review a current authoritative vulnerability report and triage findings. Verify the approved production runtime on its target settings and track compiler instability separately. | Yes until release runtime is qualified |
| Live Gemini, privacy, and costs | **NOT VERIFIED.** External calls use doubles in this review. | Approve a live synthetic smoke test. Review provider terms, retention, data residency, source-code exposure, quota caps, cost alerts, and incident procedures. | Yes |
| Frontend integration | **NOT VERIFIED.** No frontend source or integration configuration is tracked at the reviewed commit. | Verify registration, login, bearer handling, authenticated requests, 401 handling, account switching and repository isolation, current search/chat paths, and absence of retired endpoint usage in the intended frontend. | Yes for the public product |

## Test evidence and JVM

The previous C8 native crash occurred on the JVM C2 compiler thread after 230 passing tests. The disposable PostgreSQL process was gone and the stale fixture directory was removed. The root cause remains unknown. The previous C8 rerun passed 378 with `-XX:TieredStopAtLevel=1` used only for Surefire. C9 starts with that test-only setting on Temurin OpenJDK 21.0.12.1+1 for Windows amd64 and uses the cached Mockito 5.20.0 javaagent. Production JVM and Maven build settings are unchanged.

The database tests use the existing random loopback disposable PostgreSQL fixture, generated credentials, fixture-owned directories, both datasource and Flyway pointed at the fixture, Hibernate schema validation, and bounded connection pools. GitHub and Gemini calls are mocked. The opt-in live smoke test is outside the normal regression selector.

| Run | Passed | Failures / errors / skips |
| --- | ---: | ---: |
| Focused detector, prompt, source policy, signed-JWT repository, and search/chat tests | 69 | 0 / 0 / 0 |
| Initial clean regression | 381 | 0 / 0 / 0 |
| Detector rerun after adding support for a leading semicolon | 5 | 0 / 0 / 0 |
| Final clean regression on the reviewed sources | **381** | **0 / 0 / 0** |

Commands were run from the backend directory.

```powershell
$agent = Join-Path (Get-Item Env:USERPROFILE).Value '.m2/repository/org/mockito/mockito-core/5.20.0/mockito-core-5.20.0.jar'
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" "-Dtest=SecretDetectorTest,SensitiveSourcePolicyTest,CodebasePromptBuilderTest,OwnedRepositoryApiIntegrationTest,SearchChatSecurityIntegrationTest" test
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" clean test
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" "-Dtest=SecretDetectorTest" test
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" clean test
```

The final run used PostgreSQL 18.6 with pgvector and validated the populated migration through V6. Disposable directories were removed after execution. The run left development data unchanged and made no live provider calls. The result qualifies this test invocation. Stability with the production JVM settings remains unverified.

## Final verdict

- **C9.1–C9.9: PASS.** The two confirmed implementation defects were corrected and the final regression passed.
- **Milestone C implementation acceptance: PASS.** This applies to the reviewed backend and test scope.
- **Public deployment readiness: BLOCKED.** Each applicable gate in the deployment matrix needs closure evidence.
