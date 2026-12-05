# DEV-MIG-01 — Development migration acceptance

## A. Executive summary

**Technically accepted for continued local offline development.** The laptop reproduced the accepted frontend and backend baselines, with 536 passing regression tests. The owner independently confirmed that the restored database was preserved and that backup verification and authorized cleanup were complete.

The acceptance covers the source checkout, restored environment, offline test suites, and database preservation. Live provider qualification, production readiness, and security hardening remain separate gates. The [development handover](DEVELOPMENT_HANDOVER.md) remains the historical pre-migration record.

In this report, qualification observations come from DEV-MIG-01 Parts 1–3B. Owner verification supplies the backup, database preservation, and cleanup results. Historical baselines are identified where used for comparison.

## B. Source and Git integrity

| Check | Result |
| --- | --- |
| Accepted API-02.3 implementation | `a8c55a2a3569ddbdce0b5695eb7bd9c804e3f74e` |
| Handover commit and qualification HEAD on `main` | `70d4bd02b7a27e3067411ccf44a80d3b74cde37a` |
| Changes between checkpoints | The historical handover document was the only change. |
| Git working tree | Clean at qualification and before this report was created. The local `origin/main` reference matched HEAD during inspection. |
| Git object integrity | `git fsck --full --no-dangling` exited 0 during Part 1. |
| Source archive integrity | Covered by the owner's encrypted backup archive checksum verification. Archive checksums are retained privately. |
| Frontend lockfile | `frontend/package-lock.json` retained SHA-256 `FD65CB912AE168610CD7D3189B553D4D37A004AD3FFF5DA94F0F23573667E09F` throughout qualification and documentation verification. |

## C. Qualified laptop environment

| Component | Version or location |
| --- | --- |
| OS and hardware | Windows 11 Pro x64, build 26300. Intel Core i7-8665U, four cores and eight threads. Approximately 16 GiB RAM. Edition and hardware details are from the owner inventory. |
| Workspace | Codex Desktop local workspace at `D:\CodeCommit-AI` (`<project-root>` in commands) |
| Java and javac | Eclipse Adoptium Temurin 21.0.12.1 under `C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot`. Use the qualified JDK root as `JAVA_HOME` on another machine. |
| Maven | 3.9.16 at `C:\apache-maven-3.9.16\bin\mvn.cmd`. Use the installed, qualified Maven executable. |
| Maven cache | Explicit Windows user repository at `%USERPROFILE%\.m2\repository` |
| Git | 2.55.0.windows.3 at `C:\Program Files\Git\cmd\git.exe`. The desktop inventory recorded .5. |
| Node.js, npm and npx | Node.js 24.21.0 and npm/npx 11.19.0 under `C:\Program Files\nodejs` |
| PowerShell | System and Codex PowerShell both 7.6.9. The Windows user alias is under `%LOCALAPPDATA%\Microsoft\WindowsApps`. Codex selected its bundled PowerShell, while system Node and Git resolved first. |
| VS Code | 1.133.0 from the owner inventory. The local CLI resolved under `D:\Microsoft VS Code\bin`. |
| PostgreSQL and pgvector | PostgreSQL 18.6 under `C:\Program Files\PostgreSQL\18`, with native tools in `bin` and pgvector 0.8.6. |
| Playwright | 1.65.2 in `<project-root>\frontend\node_modules`. Browser binaries came from the Windows user's `%LOCALAPPDATA%\ms-playwright` cache. |
| Docker | The qualified workflow uses native PostgreSQL and requires no Docker engine. |

## D. Frontend qualification

All 26 exact direct dependency pins matched the installed versions. Typecheck, lint, and production build passed. Vitest passed 107 tests across 10 files. Playwright passed 27 tests, with nine each on Chromium, Firefox, and WebKit. The accepted runs had zero failures or skips, and no Playwright cases were flaky. Existing offline and network guards were preserved. The preview port was available after the run, and no test-owned browser or preview processes survived.

| Production asset | Raw bytes | Node gzip bytes |
| --- | ---: | ---: |
| HTML | 396 | 267 |
| CSS | 14,837 | 4,491 |
| JavaScript | 326,693 | 102,199 |

All three sizes matched the historical API-02.3 baseline. Source reference inspection, emitted asset marker checks, and the existing module-boundary tests support that the isolated bounded response reader remains outside the production entry graph. [API-02.3 qualification](FRONTEND_API_02_BOUNDED_READER.md)

Run from `<project-root>\frontend` with the qualified Node and npm and the installed pinned dependencies. Confirm provider credentials are absent from the test environment. Run the commands in order and stop at a failed gate. [Frontend commands](../frontend/README.md)

```powershell
npm.cmd run typecheck
npm.cmd run lint
npm.cmd run build
npm.cmd test
```

For the browser gate, use a dedicated subprocess with port 4179 available. Resolve the Windows user's actual Local AppData path outside the sandbox if that environment substitutes a sandbox-local path.

```powershell
$windowsUserLocalAppData = '<verified Windows user Local AppData path>'
$env:PLAYWRIGHT_BROWSERS_PATH = Join-Path $windowsUserLocalAppData 'ms-playwright'
npm.cmd run test:browser
```

The cache contained Chromium and Chromium Headless Shell revision 1255, Firefox 1572, WebKit 2388, FFmpeg 1013, and Winldd 1007. The existing harness used one worker, zero retries, blocked service workers, and a dedicated production preview at `127.0.0.1:4179` with strict port binding and server reuse disabled. [Playwright configuration](../frontend/playwright.config.ts)

## E. Backend qualification

Maven reported **BUILD SUCCESS**, exit code 0, in approximately **71.28 seconds** measured around the command. Aggregation of newly generated Surefire XML independently confirmed **402 tests across 58 suites**, with zero failures, errors, or skips. The Spring Boot 4.0.8 project ran offline from the prepared explicit repository with the Mockito 5.20.0 Java agent. [Historical Phase 10 baseline](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md)

The native PostgreSQL fixture created its cluster under `backend/target/pg-fixture-*/data` and bound a dynamically assigned IPv4 loopback port. Runtime inspection confirmed its separate data directory and listener. Spring datasource and Flyway settings pointed to the fixture. GitHub, embedding, and text generation were mocked. The fixture stopped, its directory and process disappeared, and its port was available for exclusive rebind. The live embedding smoke test and the separately selected benchmark were outside the run. [Fixture implementation](../backend/src/test/java/com/codecommitai/support/DisposablePostgres.java) · [Integration test setup](../backend/src/test/java/com/codecommitai/support/PostgresIntegrationTest.java)

Use a dedicated subprocess in `<project-root>\backend`. Before execution, check for Spring configuration, datasource, Flyway, PostgreSQL, Java startup and Maven overrides. Isolate any conflicting settings. Confirm there is no surviving disposable fixture and that the repository and agent are readable. The accepted subprocess removed the inherited `MAVEN_HOME` and used the installed executable directly. If Codex substitutes a sandbox-local profile, resolve and verify the actual Windows user profile path before execution.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:TEST_PG_BIN = 'C:\Program Files\PostgreSQL\18\bin'

foreach ($name in 'GEMINI_API_KEY', 'GITHUB_TOKEN', 'JWT_SECRET_BASE64',
                  'CODECOMMIT_LIVE_GEMINI_SMOKE', 'MAVEN_HOME') {
    Remove-Item -LiteralPath "Env:$name" -ErrorAction SilentlyContinue
}

$maven = 'C:\apache-maven-3.9.16\bin\mvn.cmd'
$windowsUserProfile = '<verified Windows user profile path>'
$repository = Join-Path $windowsUserProfile '.m2\repository'
$agent = Join-Path $repository 'org\mockito\mockito-core\5.20.0\mockito-core-5.20.0.jar'

java -version
javac -version
& $maven -version
& $maven "-Dmaven.repo.local=$repository" -o -B -ntp `
    "-DargLine=-javaagent:$agent -XX:TieredStopAtLevel=1" clean test
```

## F. Database restoration and preservation

The owner verified that PostgreSQL 18.6 retained the restored **Flyway V3** schema, with six tables including Flyway history, **513 records**, three successful migrations, and no `users` table. **All six content fingerprints matched** across desktop, laptop restore, and post-regression verification. Extensions were `pgcrypto` 1.4, `plpgsql` 1.0, and `vector` 0.8.6. The application database retained its original `English_United States.1252` locale. The laptop installation templates use `English_India.1252`.

Codex verified that the normal service listened only on `127.0.0.1:5432` and `[::1]:5432` before and after the regression. Database preservation counts and fingerprint comparisons come from the owner. The regression accessed only the disposable cluster.

**Startup of the current Spring Boot application against the restored V3 database remains unauthorized.** V4–V6 deployment, ownership backfill, and V7 enforcement remain separate development gates. [Historical database checkpoint](DEVELOPMENT_HANDOVER.md#development-database-checkpoint) · [Backend development plan](DEVELOPMENT_PLAN.md)

## G. Codex environment deviations and workarounds

| Observed deviation | Qualified handling |
| --- | --- |
| Codex selected Java 8 even though Windows user and machine `JAVA_HOME` pointed to JDK 21. | Set process-scoped `JAVA_HOME` and prepend its `bin` to that subprocess's PATH. Verify java, javac, and the Java runtime reported by Maven. |
| Codex resolved a sandbox-local Playwright cache location. | Set `PLAYWRIGHT_BROWSERS_PATH` only in the browser subprocess to the actual Windows user's verified `%LOCALAPPDATA%\ms-playwright` directory. |
| Firefox exited during sandboxed launch before application assertions. | The unchanged 27-test suite passed under specifically approved local execution. The precise launch failure cause was unconfirmed. |
| The user Maven cache lacked the Spring Boot parent and Mockito agent. | Resolve dependencies and plugins into the explicit user repository, including the Surefire provider and launcher. The subsequent offline `clean test` passed with that repository. |
| Codex did not inherit the Windows user `GEMINI_API_KEY` or `GITHUB_TOKEN`. `JWT_SECRET_BASE64` was absent as expected. | Offline qualification excluded production credential inputs. Live provider access and production credential provisioning remain separate work. |
| pgvector was compiled with the existing Visual Studio 2019 MSVC 19.29 toolchain. | The owner reported successful extension loading, vector distance, HNSW, and IVFFlat smoke tests. The backend regression also passed with the installed extension. |
| Some process, service, filesystem, and browser operations were restricted. | Use narrowly scoped execution approvals where needed, with ordinary sandbox protections in place for the rest of the workflow. |

## H. Backup and cleanup acceptance

The following final verification and cleanup results were supplied by the owner.

- All four encrypted backup archives matched their original SHA-256 checksums. The archives, fingerprint reports, and Surefire reports were preserved.
- All six database fingerprints matched after the regression.
- The original private `backend/src/main/resources/application.properties` was preserved unchanged and remains ignored by Git.
- The generated `backend/target/classes/application.properties` and the extracted plaintext database dump were removed.
- The Git working tree remained clean.

Codex observed the generated private configuration during Part 3B. The owner verified its later removal. Future Maven builds can recreate this copy. Ordinary file deletion does not guarantee secure erasure.

## I. Residual risks and deferred work

- BitLocker remains deferred by owner decision. Sensitive local configuration, credentials, and database data remain unencrypted at rest. Persistent environment variables provide no dedicated secret vault.
- Live provider access from Codex is unqualified. The restored database password in private application configuration remains unverified through application startup.
- The Maven wrapper distribution qualification was deferred. The installed Maven 3.9.16 executable completed qualification.
- Production deployment and production database migrations remain unauthorized. No performance benchmark equivalence was established.

## J. Final acceptance matrix

| Area | Result |
| --- | --- |
| Environment restoration | PASS with documented workarounds |
| Source integrity | PASS |
| Frontend static verification | PASS |
| Frontend unit tests | 107/107 |
| Browser tests | 27/27 |
| Backend regression | 402/402 |
| Combined regression | 536/536 |
| Database preservation | PASS, based on owner verification |
| Backup integrity and authorized cleanup | PASS, based on owner verification |
| Full-disk encryption | DEFERRED |
| Live provider qualification | NOT PERFORMED |
| Production readiness | NOT QUALIFIED |

## K. Next development checkpoint

DEV-MIG-01 technical migration acceptance is complete. Administrative closure requires owner review, a documentation commit, and Git synchronization.

API-02.3 remains the accepted implementation checkpoint. API-02.4 has yet to start and requires separate authorization after closure. Its scope is integrating the bounded response reader with the approved operation-specific response budgets and the existing transport, session, and operation safety mechanisms. [Approved budget design](FRONTEND_API_02_RESPONSE_BUDGET_DESIGN.md) · [Implementation sequence](FRONTEND_API_02_HARDENING_PLAN.md)
