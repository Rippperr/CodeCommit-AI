# CodeCommit AI — Development Plan

## Milestones A and B checkpoint

Milestone A covers source-aligned Java chunking, isolated integration tests, atomic per-file publication, writer coordination and resumable Java upgrades. V4 was verified against populated V3 tables in a disposable cluster. The development database remains at the recorded V3 checkpoint.

Milestone B covers prompt-backed citations and bounded context (M3–M4), structural ranking and related chunks (M5), compatible single-query vector retrieval (M6 and L2), and API validation with sanitized errors (M9). Search and chat are implemented. The phases below retain the broader product roadmap, including frontend, authentication, ownership authorization, dependency and impact analysis, and deployment.

The Milestones A and B clean offline baseline passed 184 tests with zero failures, errors or skips. A subsequent focused offline run passed 34 tests, shut down within Surefire's exit deadline, and removed its private cluster directory. The disposable cluster disables disk syncing to avoid the slow shutdown checkpoint. Integration tests verify database transaction behavior and atomic visibility during concurrent publication. Crash recovery and storage durability need a durable deployment environment.

Backend integration tests initialize a private PostgreSQL cluster under Maven's test output, enable pgvector on its loopback connection, and run Flyway there. The fixture supplies its own random password and port and shuts down the cluster after the suite. Database-backed tests use seeded repositories and deterministic provider doubles. A missing database fixture fails closed. The suite requires local PostgreSQL server tools and a matching pgvector installation; set `TEST_PG_BIN` to the binaries directory when necessary. On Windows the default is PostgreSQL 18 under Program Files. On Unix run as a user permitted to run initdb.

From `backend`, use the cached Maven wrapper and dependencies to run the suite offline. On this workstation the cached Mockito startup agent also avoids dynamic JVM attachment.

```powershell
$agent = Join-Path $HOME '.m2/repository/org/mockito/mockito-core/5.20.0/mockito-core-5.20.0.jar'
.\mvnw.cmd -o "-DargLine=-javaagent:$agent" test
```

The optional `LiveEmbeddingSmokeIT` uses synthetic text and has no database dependency. It requires both explicit test selection and `CODECOMMIT_LIVE_GEMINI_SMOKE=true`, plus a separately supplied Gemini model and API key. Normal verification uses the provider doubles.

The upgrade release gate is an explicitly approved Java-only preflight on the intended repository, reconciliation of fallback and unverifiable files, and an approved canary with a restorable baseline. The development database still requires separate approval for migration and upgrade. Authentication and repository authorization remain prerequisites for exposing the application.

## Milestone C sequence

The C1 baseline is `785bbe1` on `main`, with 184 passing tests from the recorded clean offline run. C1 established the design. C2 completed local registration and persistence. C3 completed internal credential authentication. C4 completed login, JWT issuance, and standalone validation. C5 completed bearer enforcement for the account endpoint and deny-by-default access. The [security and ownership architecture](ARCHITECTURE.md) distinguishes repository-level ownership from the remaining C7–C9 work.

| Stage | Planned deliverable and exit criteria |
| --- | --- |
| C1 | Review the proposed security architecture, schema and migration approach. |
| C2 | Accepted for local development. V5 user storage, the JPA entity and repository, validated registration, BCrypt cost 12, safe HTTP responses, and real duplicate handling are implemented. |
| C3 | Complete for local development. Internal credential authentication uses Spring Security Core and Crypto 7.0.7, separate login validation, BCrypt verification, account checks, and credential erasure. |
| C4 | Complete for local development. Login returns short-lived HS256 access tokens. The standalone Nimbus decoder validates signature, issuer, audience, time claims, UUID subject, and role. |
| C5 | Complete. Stateless resource-server enforcement, live account checks, explicit CORS, JSON errors, and `GET /api/v1/auth/me` are verified. C7 extends the explicit allowlist. |
| C6 | Complete for repository-level ownership. Nullable V6 ownership, current bearer identity, owner-scoped repository creation and reads, and public GitHub import and read boundaries are verified. Legacy backfill requires a rehearsal and explicit approval. |
| C7 | Complete. Verified repository, GitHub, discovery, chunk, indexing, embedding, search, and chat authorization. External global vector search and legacy download are retired. The default-deny policy and existing authentication and CORS rules apply throughout. |
| C8 | Complete. Verified sensitive-source exclusion, cached-source controls, provider input and output checks, and external secret configuration. The pre-commit clean offline regression passed 378 tests. Existing-data remediation and deployment gates remain open. |
| C9 | Complete for backend implementation acceptance. The final clean offline regression passed 381 tests. Public deployment remains blocked by the release gates in the [security acceptance report](SECURITY_ACCEPTANCE_REPORT.md). |

Keep the environment private through the nullable-ownership transition. Protected APIs must deny access to unassigned repositories and their descendants. V7 is the contract step for non-null ownership and per-user uniqueness. Introduce executable V7 only after C6 enforcement is in place, the approved backfill passes verification, and the deployment order for owner-scoped imports, lookups, and constraint changes is confirmed. Future multi-repository search must explicitly scope retrieval to the authenticated owner. Refresh tokens remain deferred.

### C2 verification

On 2026-11-29, the targeted offline integration run passed **6 tests** and the final clean offline backend run passed **219 tests**, both with zero failures, errors or skips. Fresh V1–V5 and populated V3–V5 migration paths passed in disposable PostgreSQL. The tests verified Flyway validation, preservation of legacy data and V4 metadata, V5 defaults and constraints, Hibernate mapping, real BCrypt persistence, and transaction boundaries. The forced duplicate race produced one success, one sanitized duplicate error, and one stored user. Both database paths used the fixture-owned loopback cluster. The fixture removed its cluster directory after each run.

V5 remains verified only in disposable PostgreSQL. The recorded development database remains at V3.

### C3 verification

The verified offline baseline includes **5** new login DTO tests, **10** standalone authentication tests, **3** disposable PostgreSQL authentication integration tests, and **237** tests in the clean backend regression suite. All passed with zero failures, errors, or skips. The integration tests exercised the real provider and encoder, credential erasure, repeat authentication, and the `Propagation.NEVER` boundary. The development database was untouched and remains at the recorded V3 checkpoint.

C3 acceptance covers internal credential authentication for local development.

### C4 verification

The offline checks passed **53 targeted tests** across the JWT, controller, and shared handler suites, **2 disposable PostgreSQL login integration tests**, and **280 tests** in the clean backend regression. All reported zero failures, errors, or skips. The login integration exercised registration through JWT decoding, identical credential-failure responses, and the unchanged stored hash. The development database was untouched and remains at the recorded V3 checkpoint.

C4 acceptance covered login and standalone JWT validation. Individual token revocation and refresh tokens remain pending.

### C5 verification

Offline verification covered **65** distinct targeted tests, including **11** new security tests, **2** new disposable PostgreSQL security integration tests, and **293** tests in the clean backend regression. The final runs reported zero failures, errors, or skips. The database tests verified real registration, login, bearer enforcement, account disable and deletion, and fixture cleanup. The development database remains at the recorded V3 checkpoint.

The chat/search and legacy download MVC slices explicitly exclude MockMvc filters to preserve their controller contract assertions. Signed-JWT PostgreSQL integration tests cover the actual security policy. Production BCrypt benchmarking and login and registration rate limiting remain open. Public deployment stays blocked.

### C6 acceptance

The offline runs passed **23 targeted tests** and **312 clean backend regression tests**, with zero failures, errors, or skips. Disposable PostgreSQL verified fresh V1–V6, populated migration through V6, both global GitHub identity constraints, owner-scoped reads, legacy data preservation, and a concurrent creation race with one stored row and one sanitized conflict. GitHub requests used test doubles, and the HTTP tests verified that sensitive routes remain denied. Both runs cleaned up their disposable cluster directories. The development database was untouched and remains at the recorded V3 checkpoint.

### C7 Part 1

User-facing discovery, chunk maintenance, indexing jobs, and embedding refresh require ownership in the service layer. Child identifiers are authorized through the persisted repository relationship. The worker boundary receives trusted identifiers, checks the job-to-repository pairing at claim, and reads live GitHub trees and blobs without shared credentials. [The architecture lists the exact enabled methods and paths.](ARCHITECTURE.md#c7-authorization-inventory)

Verification passed **24** focused unit and security tests and **52** focused regression tests, with zero failures, errors, or skips. The regression run covered six new signed-JWT MockMvc and PostgreSQL tests. Both owners could use their own resources. Foreign, missing, and unassigned targets were concealed, with rows and writer epochs preserved and no provider work triggered. The disposable loopback cluster was cleaned up. The development database remains at the recorded V3 checkpoint.

### C7 Part 2

Repository-scoped search and chat require ownership and anonymous upstream public identity verification before retrieval or provider work. Keyword and semantic SQL restrict candidates before ranking and limiting. Hybrid and chat reject out-of-scope evidence. Prompt assembly and citations use the verified evidence set. Cached-source maintenance and embedding use the same current public-source gate. The external global vector controller has been removed and its route remains denied. Legacy download remains retired.

The offline runs passed **65** focused unit and security tests, **25** focused PostgreSQL and HTTP tests, and **32** tests in the boundary rerun. The combined clean backend regression passed **332** tests with zero failures, errors, or skips. Tests used disposable PostgreSQL and provider doubles. The development database was untouched and remains recorded at V3.

Public deployment stays blocked pending operational and deployment evidence, including provider privacy review. Refresh tokens and individual token revocation remain deferred.

### C8 acceptance

The offline runs passed **91** unit and service tests, **52** PostgreSQL, HTTP, and provider-boundary tests, and **34** tests in a focused policy rerun. The combined clean regression passed **375** tests with zero failures, errors, or skips. Disposable verification covered unsafe unchanged files, atomic removal after successful publication, failure preserving stored rows, legacy evidence isolation, and independent provider guards. Development data and backups were outside the exercise. [Sensitive-source policy and remediation prerequisites](SENSITIVE_SOURCE_POLICY.md)

The pre-commit review added regression tests for complete placeholder values, malformed Unicode, and stale fragments. The focused suite passed **68** tests and the clean rerun passed **378**, with zero failures, errors, or skips. The clean rerun used `-XX:TieredStopAtLevel=1` for Surefire after a native C2 compiler crash in the first run. Disposable PostgreSQL cleanup was verified.

### C9 final acceptance

Milestone C passed backend implementation acceptance. The C9 focused runs passed 69 tests and a five-test detector rerun. The final clean offline suite passed **381** tests, with zero failures, errors, or skips. The test JVM used Temurin 21.0.12.1+1 and the test-only C2 workaround. Production JVM stability and current dependency advisories remain unverified. [Security acceptance report](SECURITY_ACCEPTANCE_REPORT.md)

### Outstanding acceptance tasks

- **Existing-data sensitive-source remediation.** Approve a controlled audit and validate re-indexing or purge with a restorable baseline. Verify affected source, chunks, vectors, and ownership. Review retained backups separately. [Remediation prerequisites](SENSITIVE_SOURCE_POLICY.md#existing-data-remediation)
- **Deployment privacy and abuse limits.** Review applicable provider data-processing terms and implement resource and provider abuse limits. Close the network, logging, runtime, dependency, frontend, and credential lifecycle release gates recorded in the security acceptance report.

- **V4, V5, and V6 development migrations.** Apply them only with approval, a restorable baseline, and pre- and post-migration checks. Fresh V1–V6 and populated upgrades from V3 have been verified in disposable PostgreSQL. The recorded development schema remains V3.
- **Legacy ownership backfill and V7.** Rehearse and explicitly approve repository-to-account assignments. Verify each assignment, zero unassigned rows, and no per-owner duplicates. Coordinate the application and constraint cutover before adding executable V7. Unassigned rows stay inaccessible.
- **Controlled Java re-indexing.** Review the dry run, including fallback and unverifiable files, then run an approved canary. Verify source revisions, chunks, and embeddings before expanding.
- **Indexing job recovery.** Define and verify recovery for interrupted jobs left in `RUNNING`. Safe file publication and retries are already covered. Persisted job-state recovery is still outstanding.
- **Live Gemini verification.** Run the opt-in smoke test with approved credentials and synthetic input. Offline tests use provider doubles.



\## 1. Development Strategy



CodeCommit AI will be developed incrementally as a production-oriented modular monolith.



The implementation will follow this principle:



Understand

&#x20;   |

&#x20;   v

Design

&#x20;   |

&#x20;   v

Implement

&#x20;   |

&#x20;   v

Run

&#x20;   |

&#x20;   v

Test

&#x20;   |

&#x20;   v

Review

&#x20;   |

&#x20;   v

Commit



Each phase should produce a working and verifiable result before the next phase begins.



The project should not attempt to implement the entire system at once.



Development should proceed from the foundation toward higher-level functionality.



\---



\## 2. Development Principles



The following principles apply throughout development.



\### 2.1 Build Incrementally



Each feature should be implemented in small, understandable steps.



\### 2.2 Keep the Application Runnable



The application should remain buildable and runnable throughout development whenever practical.



\### 2.3 Test Each Major Feature



Every major backend capability should have appropriate unit and integration tests.



\### 2.4 Commit Meaningful Milestones



Git commits should represent meaningful development milestones.



Examples:



\- Initialize backend project

\- Add database configuration

\- Implement authentication

\- Add repository management

\- Implement GitHub integration

\- Implement indexing pipeline

\- Add semantic search

\- Implement RAG

\- Add dependency analysis

\- Complete frontend dashboard



\### 2.5 Avoid Unnecessary Complexity



The first implementation should solve the requirements without premature microservices or unnecessary infrastructure.



\### 2.6 Maintain Documentation



Important architectural or implementation decisions should be reflected in the project documentation.



\---



\## 3. Overall Development Phases



CodeCommit AI will be developed through the following phases:



Phase 0  — Project Planning and Documentation

Phase 1  — Project and Development Environment Setup

Phase 2  — Backend Foundation

Phase 3  — Authentication and Authorization

Phase 4  — Repository Management

Phase 5  — GitHub Integration

Phase 6  — Repository Indexing Engine

Phase 7  — Embeddings and Vector Storage

Phase 8  — Search Engine

Phase 9  — AI Codebase Chat and RAG

Phase 10 — Dependency and Impact Analysis

Phase 11 — Frontend Application

Phase 12 — Security, Testing and Hardening

Phase 13 — Deployment and Infrastructure

Phase 14 — Documentation, Demo and Portfolio Preparation



Each phase has specific objectives, implementation tasks, testing requirements, and completion criteria.







\# 4. Phase 1 - Project and Development Environment Setup



\## Objective



Prepare the complete local development environment and establish the initial project structure.



\## Tasks



\### 4.1 Verify Development Tools



Required tools:



\- Java 21

\- Maven

\- Node.js

\- npm

\- Git

\- Docker

\- Docker Compose

\- IntelliJ IDEA

\- VS Code



\### 4.2 Backend Project Initialization



Create the Spring Boot backend using:



\- Java 21

\- Spring Boot

\- Maven



Initial package:



com.codecommitai



Main application class:



CodeCommitAiApplication



\### 4.3 Frontend Project Initialization



Create the frontend using:



\- React

\- TypeScript

\- Vite

\- Tailwind CSS



\### 4.4 Local Infrastructure



Prepare Docker configuration for:



\- PostgreSQL

\- pgvector



\### 4.5 Environment Configuration



Create:



.env.example



Document required variables without storing real secrets.



\### 4.6 Initial Git Workflow



Establish:



\- main branch

\- meaningful commit messages

\- development workflow

\- `.gitignore`



\## Completion Criteria



Phase 1 is complete when:



\- Backend builds successfully

\- Frontend starts successfully

\- PostgreSQL starts successfully

\- pgvector is available

\- Docker Compose works

\- Git repository is configured

\- Project structure matches the architecture documentation



\---



\# 5. Phase 2 - Backend Foundation



\## Objective



Build the foundational Spring Boot backend structure before implementing business features.



\## Tasks



\### 5.1 Spring Boot Configuration



Configure:



\- Spring MVC

\- Spring Data JPA

\- PostgreSQL

\- Validation

\- Actuator where appropriate



\### 5.2 Package Structure



Create the planned backend modules:



\- auth

\- repository

\- github

\- indexing

\- search

\- ai

\- analysis

\- common



\### 5.3 Database Configuration



Configure:



\- PostgreSQL connection

\- JPA

\- Hibernate

\- Database migrations



\### 5.4 Common Infrastructure



Implement foundational components such as:



\- Base exception handling

\- API error responses

\- Validation handling

\- Common DTO patterns

\- Configuration properties

\- Logging configuration



\### 5.5 Health Endpoint



Create a basic health endpoint so the backend can be verified independently.



\## Testing



Verify:



\- Application starts

\- Database connection works

\- Health endpoint responds

\- Invalid configuration fails clearly

\- Basic integration test passes



\## Completion Criteria



Phase 2 is complete when the backend runs successfully and provides a stable foundation for feature development.



\---



\# 6. Phase 3 - Authentication and Authorization



\## Objective



Implement secure user authentication and authorization.



\## Tasks



\### 6.1 User Entity



Create the user persistence model.



Required concepts include:



\- User ID

\- Name

\- Email

\- Password hash

\- Account status

\- Created timestamp

\- Updated timestamp



\### 6.2 Registration



Implement:



POST /api/v1/auth/register



Requirements:



\- Validate input

\- Validate email uniqueness

\- Hash passwords using BCrypt

\- Never store plain-text passwords



\### 6.3 Login



Implement:



POST /api/v1/auth/login



The login process should:



1\. Validate credentials

2\. Authenticate the user

3\. Generate a JWT

4\. Return an appropriate authentication response



\### 6.4 Spring Security



Configure:



\- Security filter chain

\- JWT authentication

\- Password encoder

\- Authentication provider

\- Protected endpoints

\- Public authentication endpoints



\### 6.5 Authorization



Users must only be able to access resources they are authorized to access.



Repository ownership must be enforced on the backend.



\### 6.6 Authentication Testing



Test:



\- Successful registration

\- Duplicate email

\- Invalid registration data

\- Successful login

\- Invalid credentials

\- Missing token

\- Invalid token

\- Expired token

\- Unauthorized repository access



\## Completion Criteria



Phase 3 is complete when users can securely register and authenticate and protected API endpoints enforce authorization.







\# 7. Phase 4 - Repository Management



\## Objective



Allow authenticated users to add, view, update, and remove GitHub repositories from CodeCommit AI.



\## Tasks



\### 7.1 Repository Entity



Create the repository persistence model.



Important fields:



\- Repository ID

\- Owner/user ID

\- GitHub repository ID

\- Repository name

\- Full repository name

\- Repository URL

\- Default branch

\- Description

\- Visibility

\- Created timestamp

\- Updated timestamp



\### 7.2 Repository APIs



Implement:



POST /api/v1/repositories

GET /api/v1/repositories

GET /api/v1/repositories/{id}

DELETE /api/v1/repositories/{id}



\### 7.3 Repository Ownership



Every repository must belong to a user.



All repository operations must verify ownership or authorization.



\### 7.4 Validation



Validate:



\- Repository URL

\- Repository identifier

\- Required fields

\- Duplicate repositories

\- Ownership



\### 7.5 Testing



Test:



\- Create repository

\- List repositories

\- Get repository

\- Delete repository

\- Duplicate repository

\- Invalid repository data

\- Unauthorized access



\## Completion Criteria



A user can securely manage their connected repositories through the REST API.



\---



\# 8. Phase 5 - GitHub Integration



\## Objective



Integrate CodeCommit AI with GitHub so repository metadata and source code can be retrieved.



\## Tasks



\### 8.1 GitHub Client



Create a dedicated GitHub integration layer.



The rest of the application should not depend directly on GitHub API implementation details.



Example conceptual interface:



GitHubClient

&#x20;   |

&#x20;   +-- Repository Metadata

&#x20;   +-- Branch Information

&#x20;   +-- Repository Tree

&#x20;   +-- File Content

&#x20;   +-- Commit Information



\### 8.2 GitHub Authentication



Support secure GitHub authentication using appropriate credentials or tokens.



Credentials must never be stored in source code.



\### 8.3 Repository Validation



When a repository is added:



1\. Validate the GitHub URL

2\. Verify repository existence

3\. Retrieve repository metadata

4\. Determine the default branch

5\. Store required metadata



\### 8.4 Repository Retrieval



Implement the ability to retrieve:



\- Directories

\- Files

\- File paths

\- File contents

\- Branch information

\- Commit information where required



\### 8.5 API Error Handling



Handle:



\- Repository not found

\- Invalid credentials

\- Rate limiting

\- Network failures

\- Permission errors

\- GitHub API errors



External errors should be converted into meaningful application-level exceptions.



\### 8.6 Testing



Test the GitHub integration using mocked or controlled responses where appropriate.



Test:



\- Successful repository lookup

\- Invalid repository

\- Unauthorized access

\- Rate limiting

\- API failure

\- File retrieval



\## Completion Criteria



CodeCommit AI can securely communicate with GitHub and retrieve the repository information required by the indexing pipeline.



\---



\# 9. Phase 6 - Repository Indexing Engine



\## Objective



Build the core indexing pipeline that converts a GitHub repository into searchable structured code data.



\## Indexing Pipeline



GitHub Repository

&#x20;     |

&#x20;     v

Fetch

&#x20;     |

&#x20;     v

Scan

&#x20;     |

&#x20;     v

Filter

&#x20;     |

&#x20;     v

Language Detection

&#x20;     |

&#x20;     v

Parsing

&#x20;     |

&#x20;     v

Symbol Extraction

&#x20;     |

&#x20;     v

Semantic Chunking

&#x20;     |

&#x20;     v

Embedding

&#x20;     |

&#x20;     v

Storage



\### 9.1 Repository Version



Create a repository version for each indexing operation.



Track information such as:



\- Commit SHA

\- Branch

\- Indexing start time

\- Indexing completion time

\- Status



\### 9.2 File Scanning



Discover repository files recursively.



The scanner should handle:



\- Directories

\- Files

\- Nested directories

\- File paths



\### 9.3 File Filtering



Exclude unnecessary files and directories.



Examples:



\- `.git`

\- `node\_modules`

\- `target`

\- `build`

\- `dist`

\- Binary files

\- Generated files

\- Large files



Filtering rules should be configurable where practical.



\### 9.4 Language Detection



Identify supported programming languages from:



\- File extension

\- File metadata

\- Content when necessary



Unsupported languages should be handled gracefully.



\### 9.5 Source Parsing



Parse supported source files to obtain structural information.



The parser should identify relevant constructs such as:



\- Classes

\- Interfaces

\- Methods

\- Functions

\- Imports

\- Fields

\- Packages/modules



\### 9.6 Symbol Extraction



Create structured symbols linked to their source files.



Each symbol should preserve location information such as:



\- Name

\- Type

\- Start line

\- End line

\- Parent symbol

\- File



\### 9.7 Semantic Chunking



Split source code into meaningful chunks.



Chunks should preferably preserve logical boundaries such as:



\- Classes

\- Methods

\- Functions

\- Related declarations



Avoid arbitrary splitting whenever structural boundaries are available.



\### 9.8 Indexing Jobs



Long-running indexing operations should execute through the indexing job architecture.



Track states such as:



\- QUEUED

\- RUNNING

\- COMPLETED

\- FAILED

\- CANCELLED



\### 9.9 Failure Handling



If an individual file cannot be processed, the system should record the failure appropriately without unnecessarily destroying the entire indexing operation.



Critical pipeline failures should mark the indexing job as failed.



\### 9.10 Indexing Testing



Test individual pipeline stages independently.



Important tests include:



\- File filtering

\- Language detection

\- Parsing

\- Symbol extraction

\- Chunking

\- Job state transitions

\- Failure handling

\- Repository version creation



\## Completion Criteria



Phase 6 is complete when a supported GitHub repository can be fetched, processed, structurally analyzed, and stored as indexed repository data ready for embedding and search.









\# 10. Phase 7 - Embeddings and Vector Storage



\## Objective



Convert indexed code chunks into vector embeddings and store them in PostgreSQL using pgvector.



\## Tasks



\### 10.1 Embedding Provider



Create an abstraction for the embedding provider.



The application should not tightly couple business logic to one AI provider.



Example:



EmbeddingClient

&#x20;   |

&#x20;   +-- generateEmbedding(text)

&#x20;   +-- generateEmbeddings(texts)



\### 10.2 Embedding Generation



For each code chunk:



Code Chunk

&#x20;   |

&#x20;   v

Embedding Client

&#x20;   |

&#x20;   v

Vector Representation

&#x20;   |

&#x20;   v

PostgreSQL + pgvector



\### 10.3 Vector Storage



Store:



\- Chunk ID

\- Embedding vector

\- Embedding model

\- Dimensions

\- Creation timestamp



The embedding must remain associated with its original code chunk.



\### 10.4 Vector Similarity



Support similarity searches using pgvector.



The system should be able to retrieve chunks based on vector distance.



\### 10.5 Batch Processing



Embedding generation should support batching where the provider allows it.



The implementation should consider:



\- API limits

\- Request size

\- Rate limits

\- Retry behavior

\- Partial failures



\### 10.6 Failure Handling



Handle:



\- Provider failures

\- Rate limits

\- Invalid responses

\- Network failures

\- Embedding dimension mismatches



\### 10.7 Testing



Test:



\- Embedding generation

\- Vector persistence

\- Similarity queries

\- Provider failures

\- Retry behavior

\- Batch processing



\## Completion Criteria



Indexed code chunks can be converted into embeddings and stored in pgvector for semantic retrieval.



\---



\# 11. Phase 8 - Search Engine



\## Objective



Build a code search engine supporting keyword, semantic, and hybrid search.



\## Tasks



\### 11.1 Keyword Search



Support searches based on:



\- File names

\- Class names

\- Method names

\- Function names

\- Identifiers

\- Source text



\### 11.2 Semantic Search



Convert the user's search query into an embedding and retrieve semantically similar code chunks.



Example:



User query:



Where is user authentication handled?



The system should retrieve code related to authentication even when the exact wording differs.



\### 11.3 Hybrid Search



Combine:



\- Keyword relevance

\- Semantic similarity

\- Symbol relevance

\- File relevance

\- Exact identifier matches



Conceptual flow:



Query

&#x20;  |

&#x20;  +---- Keyword Retrieval

&#x20;  |

&#x20;  +---- Vector Retrieval

&#x20;  |

&#x20;  +---- Structural Signals

&#x20;  |

&#x20;  v

Ranking

&#x20;  |

&#x20;  v

Final Results



\### 11.4 Result Ranking



Create a ranking component that combines retrieval signals.



Ranking should be independently testable.



\### 11.5 Search API



Implement:



POST /api/v1/repositories/{id}/search



The request should support concepts such as:



\- Query

\- Search mode

\- Result limit

\- Optional filters



\### 11.6 Search Results



Results should contain useful source information:



\- File path

\- Symbol

\- Start line

\- End line

\- Relevant code

\- Relevance score where appropriate



\### 11.7 Search Testing



Test:



\- Keyword search

\- Semantic search

\- Hybrid search

\- Ranking

\- Empty results

\- Repository isolation

\- Result limits



\## Completion Criteria



Users can search an indexed repository using keyword, semantic, and hybrid retrieval and receive relevant source locations.



\---



\# 12. Phase 9 - AI Codebase Chat and RAG



\## Objective



Implement AI-powered repository questions using Retrieval-Augmented Generation.



\## RAG Pipeline



User Question

&#x20;     |

&#x20;     v

Query Processing

&#x20;     |

&#x20;     v

Hybrid Retrieval

&#x20;     |

&#x20;     v

Candidate Chunks

&#x20;     |

&#x20;     v

Ranking

&#x20;     |

&#x20;     v

Context Builder

&#x20;     |

&#x20;     v

Prompt Builder

&#x20;     |

&#x20;     v

LLM

&#x20;     |

&#x20;     v

Answer + Sources



\### 12.1 LLM Client



Create an abstraction for the language model provider.



Example:



LlmClient

&#x20;   |

&#x20;   +-- generate(...)

&#x20;   +-- generateStream(...) where supported



The AI module should not depend directly on a specific provider implementation.



\### 12.2 Query Processing



Process the user question before retrieval.



Possible processing includes:



\- Normalization

\- Query classification

\- Search query creation

\- Repository context selection



\### 12.3 Context Retrieval



Retrieve relevant code chunks using the search engine.



The RAG layer should prefer:



\- Relevant chunks

\- Diverse chunks

\- Structurally related chunks

\- Source-aware context



\### 12.4 Context Limits



The system must enforce reasonable limits on the amount of repository code sent to the LLM.



Avoid sending the entire repository.



\### 12.5 Prompt Construction



The prompt should clearly separate:



\- User question

\- Repository context

\- Source metadata

\- Instructions



The AI should be instructed to base repository-specific claims on supplied context.



\### 12.6 AI Response



Implement:



POST /api/v1/repositories/{id}/chat



The response should contain:



\- Answer

\- Source references

\- Relevant file paths

\- Line ranges

\- Symbols where available



\### 12.7 Source Grounding



The AI should not invent repository facts.



If retrieved context is insufficient, the response should clearly communicate that limitation.



\### 12.8 AI Safety and Reliability



The system should:



\- Avoid exposing secrets from indexed repositories unnecessarily

\- Limit context

\- Validate retrieved sources

\- Preserve repository isolation

\- Handle LLM failures gracefully



\### 12.9 RAG Testing



Test:



\- Retrieval quality

\- Context construction

\- Prompt construction

\- Source references

\- Insufficient context

\- LLM failures

\- Repository isolation



AI tests should not depend solely on exact generated wording.



\## Completion Criteria



Users can ask natural-language questions about an indexed repository and receive grounded answers with source references.







\# 13. Phase 10 - Dependency and Impact Analysis



\## Objective



Build code intelligence features that identify relationships between symbols and determine potential impact from code changes.

**Part 1 implementation checkpoint (13.1–13.3).** P10.1–P10.4 cover the parser contract, shared accepted AST, declaration identity and reference occurrences. P10.5–P10.8 cover whole-file extraction, repository-local binding, the immutable directed graph, both adjacency views and bounded construction. P10.9 verifies these behaviors with offline unit fixtures, including the confirmed Clock/Invoice/Reminder chain. The implemented contract and limits are in [architecture section 26](ARCHITECTURE.md#26-dependency-analysis-architecture).

Part 2 implements P10.10–P10.17 for stored Java snapshot reads, dependency exploration, bounded reverse BFS and evidence-backed impact paths. See [the endpoint contracts](ARCHITECTURE.md#authorized-stored-java-analysis).

**Part 3 complete for offline backend acceptance.** P10.18–P10.23 verified cross-user isolation, source and publication consistency, graph and traversal behavior, measured synthetic workloads and completed the clean 402-test regression. Requirements 13.1–13.6 are accepted within the documented Java scope. The recorded development database stays at V3 and public deployment remains blocked. [Acceptance evidence and limits](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md)

Part 2 focused verification passed 60 tests across graph, traversal, snapshot, signed-JWT API, security, ownership and atomic publication suites. A subsequent 7-test run covered the final coverage projection and authorization boundary. A final 1-test run verified anonymous upstream access denial concealment before snapshot access. All runs had zero failures, errors and skips. Database-backed suites used the disposable loopback PostgreSQL fixture with provider doubles. A coordinated replacement between the budget and content queries verified a consistent read and a changed fingerprint on the next request under the same writer epoch.



\## Tasks



\### 13.1 Dependency Model



Represent relationships between code elements.



Supported relationship types may include:



\- IMPORTS

\- EXTENDS

\- IMPLEMENTS

\- CALLS

\- USES

\- DEPENDS\_ON



\### 13.2 Dependency Graph



Build a graph containing:



\- Nodes

\- Relationships

\- Source locations



Nodes may represent:



\- Classes

\- Interfaces

\- Methods

\- Functions

\- Modules



\### 13.3 Dependency Extraction



Extract relationships from parsed source code.



The system should distinguish between:



\- Confirmed relationships

\- Heuristic relationships



\### 13.4 Dependency API



Implement:



GET /api/v1/repositories/{id}/dependencies



The API should allow the frontend to retrieve dependency information.



\### 13.5 Impact Analysis



Implement:



POST /api/v1/repositories/{id}/impact-analysis



Input may identify:



\- File

\- Class

\- Method

\- Function



The system should identify:



\- Direct dependents

\- Indirect dependents

\- Related files

\- Dependency paths



\### 13.6 Testing



Test:



\- Dependency extraction

\- Graph creation

\- Direct dependencies

\- Reverse dependencies

\- Impact analysis

\- Repository isolation



\## Completion Criteria



Users can inspect code relationships and determine which parts of a repository may be affected by a change.



\---



\# 14. Phase 11 - Frontend Application

For implementation scope and offline acceptance at the Phase 10 checkpoint, use the [Phase 11 frontend milestones](FRONTEND_DEVELOPMENT_PLAN.md) and [current API inventory](FRONTEND_API_CONTRACTS.md). The feature descriptions below record the original roadmap.



\## Objective



Build the React frontend that exposes CodeCommit AI functionality through a usable developer interface.



\## Tasks



\### 14.1 Frontend Foundation



Configure:



\- React

\- TypeScript

\- Vite

\- Tailwind CSS

\- Routing

\- API client



\### 14.2 Authentication Screens



Implement:



\- Login

\- Registration

\- Logout

\- Authentication state



\### 14.3 Dashboard



The dashboard should show:



\- Connected repositories

\- Repository status

\- Indexing status

\- Recent activity



\### 14.4 Add Repository



Provide a form to:



\- Enter GitHub repository

\- Validate repository

\- Add repository

\- Start indexing



\### 14.5 Repository Overview



Display:



\- Repository metadata

\- Default branch

\- Current version

\- Indexing status

\- Repository statistics



\### 14.6 Code Explorer



Implement navigation for:



\- Directories

\- Files

\- Symbols

\- Source code



\### 14.7 Search Interface



Provide:



\- Search input

\- Search mode

\- Results

\- File paths

\- Symbols

\- Line ranges

\- Relevant code



\### 14.8 AI Chat



Provide a repository-aware chat interface.



Display:



\- User questions

\- AI responses

\- Source references

\- File paths

\- Line ranges



\### 14.9 Dependency Graph



Display dependency relationships visually.



Users should be able to:



\- Explore nodes

\- Inspect relationships

\- Navigate to source locations



\### 14.10 Impact Analysis



Provide an interface for selecting a symbol or file and displaying potentially affected code.



\### 14.11 Frontend Error Handling



Handle:



\- Authentication failures

\- API errors

\- Network failures

\- Empty states

\- Loading states

\- Indexing failures



\### 14.12 Frontend Testing



Test:



\- Authentication flow

\- Repository creation

\- Search

\- AI chat

\- Navigation

\- Error states



\## Completion Criteria



The major CodeCommit AI workflows are usable through the React frontend.



\---



\# 15. Phase 12 - Security, Testing and Hardening



\## Objective



Harden the application for production-oriented usage.



\## Tasks



\### 15.1 Authentication Security



Review:



\- Password hashing

\- JWT validation

\- Token expiration

\- Authentication failures

\- Authorization checks



\### 15.2 Repository Isolation



Verify that one user cannot access:



\- Another user's repositories

\- Another user's files

\- Another user's chunks

\- Another user's search results

\- Another user's AI context



\### 15.3 Input Validation



Review all externally supplied input.



Validate:



\- Request bodies

\- IDs

\- URLs

\- Search queries

\- Repository references

\- Pagination parameters



\### 15.4 Secret Management



Verify that secrets are never committed to Git.



Review:



\- Environment variables

\- `.env.example`

\- Git history

\- Application logs

\- Docker configuration



\### 15.5 API Security



Review:



\- CORS

\- CSRF strategy where applicable

\- Rate limiting

\- Request size limits

\- Error responses

\- HTTP security headers



\### 15.6 Dependency Security



Review project dependencies for:



\- Known vulnerabilities

\- Outdated versions

\- Unnecessary dependencies



\### 15.7 Testing Expansion



Complete:



\- Unit tests

\- Integration tests

\- API tests

\- Security tests

\- Repository isolation tests

\- Indexing tests

\- Search tests

\- RAG tests

\- Frontend tests

\- End-to-end tests



\### 15.8 Performance Testing



Measure important workflows:



\- Repository indexing

\- Search

\- Vector retrieval

\- AI response generation

\- Dependency analysis



Identify bottlenecks before optimizing.



\### 15.9 Failure Recovery



Test failures involving:



\- GitHub API

\- Database

\- Embedding provider

\- LLM provider

\- Network

\- Indexing jobs



The system should recover gracefully where possible.



\## Completion Criteria



The application has been security-reviewed, tested across major workflows, and hardened against common failures.





\# 16. Phase 13 - Deployment and Infrastructure



\## Objective



Prepare CodeCommit AI for production deployment with reproducible infrastructure and secure configuration.



\## Tasks



\### 16.1 Production Configuration



Create production-specific configuration for:



\- Backend

\- Frontend

\- PostgreSQL

\- pgvector

\- External APIs



Production configuration must not contain hard-coded secrets.



\### 16.2 Docker Production Images



Create production-ready Docker images for:



\- Backend

\- Frontend



Images should:



\- Use appropriate base images

\- Minimize unnecessary dependencies

\- Expose only required ports

\- Run with appropriate users

\- Support health checks



\### 16.3 Database Deployment



Prepare PostgreSQL + pgvector for production.



Requirements include:



\- Persistent storage

\- Database backups

\- Migration management

\- Connection security

\- Restricted access



\### 16.4 Environment Management



Production secrets should be provided through a secure secret-management mechanism.



Never commit:



\- Database passwords

\- JWT secrets

\- GitHub secrets

\- LLM API keys

\- Embedding API keys



\### 16.5 HTTPS



Production traffic should use HTTPS.



The deployment should protect communication between:



\- Browser and frontend

\- Frontend and backend

\- Backend and external services



\### 16.6 CI/CD



Create a GitHub Actions workflow for:



1\. Checkout

2\. Build

3\. Run tests

4\. Static checks

5\. Build Docker images

6\. Deploy when appropriate



\### 16.7 Monitoring



Production should provide:



\- Application logs

\- Health checks

\- Error monitoring

\- Resource monitoring

\- Database monitoring



\### 16.8 Deployment Documentation



Document:



\- Required infrastructure

\- Environment variables

\- Database setup

\- Deployment commands

\- Rollback process

\- Backup strategy

\- Troubleshooting



\## Completion Criteria



CodeCommit AI can be deployed reproducibly to a production environment using documented infrastructure and secure configuration.



\---



\# 17. Phase 14 - Documentation, Demo and Portfolio Preparation



\## Objective



Prepare the project for professional presentation, demonstration, and portfolio use.



\## Tasks



\### 17.1 README



The README should clearly explain:



\- Project overview

\- Problem statement

\- Features

\- Architecture

\- Technology stack

\- Setup instructions

\- Environment configuration

\- Running locally

\- Testing

\- Deployment

\- Screenshots

\- Demo information



\### 17.2 Architecture Documentation



Ensure the following documents remain accurate:



\- PROJECT\_SPEC.md

\- ARCHITECTURE.md

\- DEVELOPMENT\_PLAN.md



Update documentation whenever major architectural decisions change.



\### 17.3 API Documentation



Document the REST APIs.



Include:



\- Endpoint

\- HTTP method

\- Authentication requirements

\- Request format

\- Response format

\- Error responses

\- Example requests



OpenAPI/Swagger documentation may be added where appropriate.



\### 17.4 Demo Repository



Prepare a safe demonstration repository containing representative code.



The demo should demonstrate:



\- Repository connection

\- Indexing

\- Search

\- AI questions

\- Source references

\- Dependency analysis

\- Impact analysis



\### 17.5 Screenshots and Video



Capture important application screens.



Potential screenshots:



\- Login

\- Dashboard

\- Repository overview

\- Code Explorer

\- Search

\- AI Chat

\- Dependency Graph

\- Impact Analysis



Create a short project demonstration video showing the main workflow.



\### 17.6 Portfolio Presentation



Prepare a concise project description covering:



Problem

&#x20;   |

&#x20;   v

Solution

&#x20;   |

&#x20;   v

Architecture

&#x20;   |

&#x20;   v

Implementation

&#x20;   |

&#x20;   v

Results



The portfolio description should emphasize engineering decisions rather than only listing technologies.



\### 17.7 Resume Project Entry



Prepare a concise resume-ready project description.



Include:



\- Project purpose

\- Major technical features

\- Technology stack

\- Engineering contributions



\### 17.8 Final Quality Review



Before declaring the project complete, review:



\- Functionality

\- Security

\- Testing

\- Performance

\- Code quality

\- Documentation

\- UI/UX

\- Error handling

\- Deployment

\- Git history



\### 17.9 Final End-to-End Validation



Run the complete workflow:



Register

&#x20;   |

&#x20;   v

Login

&#x20;   |

&#x20;   v

Connect GitHub Repository

&#x20;   |

&#x20;   v

Start Indexing

&#x20;   |

&#x20;   v

Index Repository

&#x20;   |

&#x20;   v

Search Code

&#x20;   |

&#x20;   v

Ask AI

&#x20;   |

&#x20;   v

View Sources

&#x20;   |

&#x20;   v

Explore Dependencies

&#x20;   |

&#x20;   v

Run Impact Analysis



\## Completion Criteria



CodeCommit AI is considered portfolio-ready when the core workflow works end-to-end, security requirements are satisfied, tests pass, documentation is complete, and the project can be demonstrated reliably.

