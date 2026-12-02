# Phase 10 dependency and impact analysis acceptance

The verification baseline was clean commit `62d0f06` (Part 2), following the Part 1 engine at `2815519`. Scope is the Java backend on disposable local fixtures.

**Backend acceptance: PASS.** P10.18–P10.23 and requirements 13.1–13.6 are complete for the documented offline scope. P10.18 covers signed-account isolation; P10.19 covers source policy and consistent publication reads; P10.20 covers graph correctness and limits; P10.21 covers the local measurements below; P10.22 is the clean regression; P10.23 records acceptance and outstanding gates.

The offline `clean test` command below exited 0 with BUILD SUCCESS in 1 min 37 s. Independently summing 58 fresh Surefire suite XML files gave **402 tests, 0 failures, 0 errors, 0 skips**. This is 21 above the historical 381. There were zero benchmark XML reports in the clean suite. The separately selected benchmark passed once. Earlier focused totals overlap.

The full run used the existing random-loopback disposable PostgreSQL/pgvector fixture, generated credentials, isolated Flyway V1–V6, Hibernate schema validation, bounded pools and GitHub/Gemini doubles. Fixture shutdown waits for PostgreSQL before removing its own data directory. Both runs left zero fixture directories. The benchmark postmaster exited and the full-run loopback endpoint was available for exclusive rebind after Maven exited. The development database remained at its recorded V3 checkpoint.

Part 3 added a signed-HTTP rejection test for a sensitive-looking qualified identity assembled from individually safe tokens. Existing fixtures gained assertions for foreign snapshot/selector pairs, a valid-length SHA belonging to other content, diamond construction, exact graph limits, and exact/exceeded visited/path budgets. These changes required no production correction.

## Correctness and security evidence

| Requirement | Behavior verified | Evidence |
|---|---|---|
| 13.1–13.3 · declarations, extraction and graph | A fresh accepted JavaParser AST supplies named declarations and occurrence coordinates. Repository-local two-pass lookup confirms supported bindings, marks plausible positive-arity calls heuristic, and retains unresolved occurrences without edges. Containment is separate. Immutable forward/reverse indexes preserve repeated sites. File summaries group cross-file evidence by confidence. | DependencyAnalysisTest verifies overloads, nested owners, duplicate names, generic and abstract construction, cycles, deterministic order, and exact/exceeded build budgets. JavaSourceParserTest protects existing parsing behavior. |
| 13.4 · authenticated dependency API | GET /api/v1/repositories/{id}/dependencies uses a live bearer account, persisted owner, anonymous current-public check and repository-scoped snapshot. Selectors are scoped to the verified graph. Missing/foreign/legacy repositories share a 404. | ApiSecurityTest, OwnedRepositoryApiIntegrationTest and RepositoryAnalysisServiceTest cover invalid/expired tokens, deleted/disabled accounts, method denial, duplicate paths and symbols across users, foreign selectors/snapshots, denied upstream work and the snapshot boundary. |
| 13.5 · explained impact | POST /api/v1/repositories/{id}/impact-analysis takes snapshot, node, optional maxDepth and includeHeuristic. Reverse BFS marks on enqueue. Each reported dependent gets one minimum-distance witness in dependency direction. A heuristic step marks its witness heuristic. File and symbol traversal use separate adjacency. | ImpactTraversalTest verifies ties, loops, cycles, filtered/repeated evidence work, visitation, depth and output caps. The signed-JWT stored fixture reaches Invoice.due() at distance 1 and Reminder.deadline() at distance 2 from Clock.now(), with actual call sites and corresponding file summaries. |
| 13.6 · publication, sensitivity and isolation | SQL counts all stored Java candidates (including padded extensions) under repeatable read before materializing bounded content. A separate bean closes the transaction before parsing. Admission requires current JAVA_SYNTAX publication, allowed path/name, safe whole source, size and Git blob identity. The fingerprint uses admitted revision identities and coverage flags. | AnalysisSnapshotTest coordinates replacement between queries, then verifies deletion and a new fingerprint under the same writer epoch. AtomicIndexingTest exercises fencing. HTTP tests reject stale selections with 409, suppress unsafe intermediate files and source diagnostics, and screen identifiers assembled from individually safe tokens. |

A database-consistent read may include several committed per-file generations. Its fingerprint describes stored Java input, not an upstream commit. Missing, legacy, fallback, unsafe or rejected input disables **all** bindings. Eligible declarations can still be explored. Empty impact results with incomplete coverage cannot establish an absence of dependents. Public visibility is point-in-time and the sensitive-source detector is best effort.

The snapshot caps candidates at 512, aggregate content at 8 MiB, individual files at 1 MiB and paths at 4,096 bytes. Build caps are 40,000 declarations, 100,000 occurrences, 100,000 resolved edges and 4,096 UTF-16 units per qualified identity. GET defaults to 128 nodes and evidence entries with a maximum of 256 each. Impact defaults to depth 6 (maximum 12), 257 visited IDs including the seed, 4,096 examined evidence entries, 128 dependents/witnesses and 512 aggregate path steps. Both APIs default to confirmed relationships. [Endpoint fields, defaults, status codes and examples](ARCHITECTURE.md#authorized-stored-java-analysis)

## Local performance measurement

From `backend`, run the benchmark by explicit Surefire selector. The class name falls outside ordinary test discovery. Both commands use the cached Mockito 5.20.0 agent.

```powershell
$agent = Join-Path $HOME '.m2/repository/org/mockito/mockito-core/5.20.0/mockito-core-5.20.0.jar'
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1 -Xmx1g" "-Dtest=DependencyAnalysisBenchmark" test
.\mvnw.cmd -o "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" clean test
```

Windows 11 (10.0, amd64), Intel Core i7-8700K @ 3.70 GHz, 12 logical CPUs visible, Eclipse Adoptium Java 21.0.12.1+1-LTS. The benchmark test JVM used only the agent, tier-1 compilation workaround and a 1,073,741,824-byte maximum heap. One test fork processed the workloads sequentially in ascending size. Each workload used 5 warm-ups and 20 recorded iterations with System.nanoTime(), no forced GC, deterministic IDs and synthetic committed rows in the private PostgreSQL fixture. Setup, seed lookup, statistics, HTTP and public-identity checks were outside measured operations.

Each file declares one class and two static methods. Each run method calls its tree parent twice, calls a one-argument parent method and references external Math.abs. The root calls the last file, closing a cycle. The benchmark times the entire production snapshot capture (bounds query, ordered retrieval, validation and fingerprint), complete DependencyAnalysis.build, view/index construction, GET projection, BFS including witness/DTO construction, and Spring application JSON serialization. Internal parser/SQL substage costs were not independently timed.

| Files | UTF-8 bytes | Declarations | Occurrences | Confirmed / heuristic / unresolved | File summaries | Coverage | GET JSON bytes | GET limited |
|---:|---:|---:|---:|---:|---:|---|---:|---|
| 25 | 3,280 | 100 | 100 | 50 / 25 / 25 | 50 | COMPLETE | 35,777 | No |
| 100 | 13,330 | 400 | 400 | 200 / 100 / 100 | 200 | COMPLETE | 45,739 | Yes |
| 500 | 68,230 | 2,000 | 2,000 | 1,000 / 500 / 500 | 1,000 | COMPLETE | 45,743 | Yes |

Each cell below is **min / P50 / P95 / max in ms**, rounded to three decimals. Percentiles use nearest rank, sorted samples 10 and 19 of 20.

| Timed operation | 25 files | 100 files | 500 files |
|---|---:|---:|---:|
| Transactional snapshot | 4.244 / 5.011 / 7.403 / 8.143 | 10.777 / 11.547 / 17.934 / 19.523 | 48.459 / 50.432 / 55.783 / 70.704 |
| Graph build | 12.147 / 14.259 / 18.859 / 22.146 | 46.301 / 52.776 / 85.096 / 87.344 | 229.662 / 246.638 / 268.301 / 278.169 |
| Safety checks and selector index | 2.053 / 2.129 / 3.291 / 12.134 | 8.376 / 9.227 / 19.442 / 19.627 | 46.027 / 48.419 / 62.305 / 71.822 |
| Dependency DTO projection | 0.121 / 0.143 / 0.338 / 0.388 | 0.167 / 0.207 / 0.632 / 0.733 | 0.189 / 0.216 / 0.433 / 0.723 |
| Dependency JSON | 0.242 / 0.293 / 0.460 / 0.541 | 0.285 / 0.359 / 0.620 / 0.675 | 0.280 / 0.366 / 0.584 / 0.837 |
| File BFS and impact DTO | 0.064 / 0.072 / 0.171 / 0.334 | 0.303 / 0.382 / 1.043 / 1.052 | 0.301 / 0.336 / 0.850 / 2.941 |
| File impact JSON | 0.173 / 0.200 / 0.301 / 0.367 | 0.779 / 0.979 / 1.892 / 2.933 | 0.808 / 0.923 / 1.175 / 1.818 |
| Callable BFS and impact DTO | 0.061 / 0.064 / 0.102 / 0.123 | 0.282 / 0.387 / 0.957 / 1.087 | 0.270 / 0.301 / 0.599 / 0.626 |
| Callable impact JSON | 0.161 / 0.175 / 0.275 / 0.291 | 0.778 / 0.827 / 1.736 / 1.843 | 0.791 / 0.867 / 1.268 / 2.450 |

File N0.java and callable bench.N0.run() produced identical traversal counts. Bytes are measured uncompressed JSON from the actual DTOs.

| Files | Direct / indirect | Witnesses | Greatest distance | Total steps | Status | File / callable JSON bytes |
|---:|---:|---:|---:|---:|---|---:|
| 25 | 2 / 22 | 24 | 4 | 74 | EXHAUSTED | 30,765 / 30,645 |
| 100 | 2 / 97 | 99 | 6 | 480 | EXHAUSTED | 182,799 / 181,399 |
| 500 | 2 / 102 | 104 | 6 | 510 | RESPONSE_LIMIT | 193,926 / 192,426 |

Graph build dominated the measured stages. A 20-fold file-count increase raised median build time about 17-fold, from 14.26 to 246.64 ms. At 500 files, snapshot and view construction each took roughly 50 ms at median. BFS stayed below 0.4 ms at median for both seeds across all sizes. The default GET cap kept these responses under 46 kB; witness evidence brought impact output close to 194 kB. The 500-file impact stopped because its next witness would exceed 512 total steps. This explains why its bounded traversal time stayed close to the 100-file result. The tested limits handled many short files; this run covered only 68,230 source bytes at the largest size and does not validate near-8-MiB latency or production concurrency capacity.

Highest sampled whole-JVM heap used at measured iteration end was 169,864,448 / 187,012,496 / 174,216,696 bytes respectively. Sampling includes the Spring context, JDBC and runtime garbage. These observations do not measure peak RSS, allocation per operation or retained graph size. Sequential synthetic timings with tier-1 compilation establish neither production JVM throughput nor a latency SLO. There is no evidence here requiring a storage or caching change.

## Deployment boundary

Java-only static analysis provides potential impact. Compiler-complete resolution, runtime dispatch, general inheritance and overload inference are outside its supported rules. Requests rebuild their graph on demand. Integrated development runtime remains pending. Public deployment remains blocked by the recorded V3 database, controlled V4–V6 rollout, approved legacy ownership backfill and V7 preflight, Java re-indexing, historical sensitive-data remediation, interrupted-job recovery, live Gemini and privacy review, current vulnerability review, native C2 investigation and production JVM qualification. BCrypt benchmarking, auth rate limits, resource/provider quotas, JWT rotation, frontend integration, TLS, backups, monitoring and operational readiness also remain open. [Deployment gates](SECURITY_ACCEPTANCE_REPORT.md#deployment-readiness-matrix)
