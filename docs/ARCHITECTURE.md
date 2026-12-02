# CodeCommit AI - Architecture

## Implemented indexing and publication

An indexing job atomically claims its pending row and advances the repository's writer epoch in one transaction. Every maintenance operation that writes active source or vectors uses the same epoch. A later claim supersedes an earlier writer. Each publication locks the repository row and checks the epoch; refused writers must retry with a fresh discovery. A process exit releases database locks. A later job can resume from the last published files even if the old job's status still reads RUNNING.

Discovery reads a complete GitHub tree and constructs detached candidates. It rejects missing tree data, truncation, and malformed or duplicate entries before considering deletions. Downloads check the requested blob identity, decoded size, Git object hash, and UTF-8 content. The indexer verifies every required download before the first publication. Paths absent from a valid tree are removed after changed files succeed.

For each changed file, the indexer prepares source-aligned chunks and matching vectors outside the publication transaction. It checks batch cardinality, ordering, model, dimensions, and finite nonzero vectors. Publication locks the repository, checks the expected file ID, SHA and stored text, and saves file metadata, replacement chunks, embeddings, revision and chunker outcome together. A failure rolls back that file. Files published earlier in the same job remain available and a retry skips their matching revisions. Storage retains the active generation per file. A repository-wide historical snapshot is outside this contract.

V4 introduces the writer epoch, chunker version and outcome. Version zero identifies legacy rows. Version one distinguishes Java syntax, intentional Java fallback, ordinary fixed-size content and empty/blank source. A file with verified empty/blank source can publish an empty generation; nonblank files must produce usable chunks. A change to the embedding model requires a separate coordinated model migration.

The Java upgrade endpoint is `POST /api/v1/repositories/{repositoryId}/java-upgrade`. Its default `dryRun=true` builds candidates from stored text and reports file ID, path, SHA, outcome and chunk count without calling a provider or writing data. With `dryRun=false`, eligible Java files publish through the same writer protocol while preserving the SHA. Both modes report unverifiable legacy text as `UNVERIFIED_SOURCE`. Normal indexing can recover it from a verified blob. Completed files, including intentional fallback, are excluded on subsequent runs.

The legacy file/repository chunk routes rebuild complete generations. The retired standalone download route returns HTTP 410 Gone. Clients must explicitly request a full update through the indexing API. Discovery alone is read-only. Embedding refreshes preserve chunk IDs and check repository writer ownership before committing vectors.

## Implemented search, RAG and API validation

Repository search accepts `query`, `type` and `limit` as request parameters. Keyword search matches stored symbols, qualified names and callable signatures, with literal SQL wildcard escaping. Hybrid ranking honors exact declarations and breaks ties deterministically. Vector retrieval filters by model and dimensions before limiting and projects source coordinates, text and distance in one statement. Each statement sees a complete committed file generation. Separate statements in a hybrid request can observe different generations.

Chat uses `POST /api/v1/repositories/{repositoryId}/chat`. It accepts up to 4,000 UTF-16 units and uses a prefix of at most 500 for retrieval. The full trimmed question reaches the generation prompt. Related evidence favors immediate segments of the same callable and the enclosing type header. Fixed-size chunks use positional neighbors. The builder budgets 8,000 source characters, 12 chunks total and three per file, and trims on source-line boundaries. Source IDs and coordinates describe displayed evidence. Unknown citation IDs are marked unverified. Citation checks confirm ID membership only. If no usable evidence remains, chat returns a fixed response with empty sources and skips text generation. Retrieval can still call the embedding provider.

Invalid request input returns HTTP 400. Unexpected application and provider exceptions return a generic server error. API job responses expose a generic failure message, including for older stored job errors.

V1–V6 are present in the source tree. Fresh V1–V6 and the populated V3–V6 upgrade through V4 and V5 have been verified in disposable PostgreSQL. The recorded development database checkpoint is V3.

## Architecture roadmap

The numbered sections below also describe roadmap items such as asynchronous job execution, repository history, dependency and impact analysis, frontend workflows, and deployment.

## 1. Architecture Overview

CodeCommit AI follows a modular client-server architecture.

```text
React Frontend
      |
      | HTTPS / REST
      v
Spring Boot Backend
      |
      +------ PostgreSQL + pgvector
      |
      +------ GitHub API
      |
      +------ LLM / Embedding Provider

The system consists of:

- React frontend
- Spring Boot backend
- PostgreSQL with pgvector
- GitHub API integration
- LLM provider
- Embedding provider

## 2. Architecture Style

CodeCommit AI uses a modular monolith architecture.

The backend runs as one Spring Boot application with clear internal module boundaries.

Initial modules:

- auth
- repository
- github
- indexing
- search
- ai
- analysis
- common


## 3. Architectural Principles

The project follows:

1. Separation of concerns
2. SOLID principles
3. Dependency inversion
4. Secure-by-default design
5. Testability
6. Maintainability
7. Incremental development
8. Minimal unnecessary abstraction

## 4. Technology Stack

### Backend

- Java 21
- Spring Boot
- Spring MVC
- Spring Security
- Spring Data JPA
- Maven

### Database

- PostgreSQL
- pgvector

### Frontend

- React
- TypeScript
- Vite
- Tailwind CSS

### Infrastructure

- Docker
- Docker Compose

### External Systems

- GitHub API
- LLM provider
- Embedding provider


## 5. Backend Package Structure

The backend package root is:

com.codecommitai

The main application class is:

CodeCommitAiApplication

The initial backend structure is:

backend/
└── src/
    ├── main/
    │   ├── java/
    │   │   └── com/
    │   │       └── codecommitai/
    │   │           ├── CodeCommitAiApplication.java
    │   │           ├── auth/
    │   │           ├── repository/
    │   │           ├── github/
    │   │           ├── indexing/
    │   │           ├── search/
    │   │           ├── ai/
    │   │           ├── analysis/
    │   │           └── common/
    │   │
    │   └── resources/
    │       ├── application.yml
    │       └── db/
    │
    └── test/

Controllers should remain thin.

Business logic belongs primarily in services.

Database access belongs in repositories.

External integrations belong behind dedicated clients or services.

## 6. Backend Request Flow

A typical API request follows:

Client
  |
  v
Controller
  |
  v
Validation
  |
  v
Service
  |
  +---- Repository
  |
  +---- External Client
  |
  v
Database / External System
  |
  v
DTO Response
  |
  v
Client

Controllers should not contain complex business logic.

Services contain application and business logic.

Repositories handle persistence.

DTOs define API contracts.



## 7. Account registration and credential authentication

### Implemented in C2

`POST /api/v1/auth/register` accepts `displayName`, `email`, and `password`. The request strips surrounding display-name and email whitespace, lowercases ASCII email with `Locale.ROOT`, and preserves dots and plus tags. It validates the normalized email and display name against limits of 254 and 100 respectively. Passwords require at least 15 Unicode code points and at most 72 UTF-8 bytes. The policy rejects whitespace-only input, NUL, and malformed Unicode. BCrypt cost 12 hashes the supplied password unchanged. Production benchmarking remains pending.

`User` maps the V5 schema, and `UserRepository` provides exact lookups by normalized email. The server sets `USER` and enables new accounts. The service validates direct calls, checks for duplicate email before hashing, rejects ambient transactions, and lets the repository manage the `saveAndFlush` transaction. Concurrent inserts are resolved by PostgreSQL. A unique-violation SQLSTATE and the specific `uq_users_email` constraint identify duplicate email. Other integrity failures retain their original classification.

Success returns HTTP 201 with `UserResponse` (`id`, `displayName`, `email`, `role`, and `createdAt`). Invalid input returns HTTP 400, with password violations under `validationErrors.password`. Duplicates return generic HTTP 409 and unexpected failures return generic HTTP 500. Response bodies omit raw passwords, hashes, and SQL details.

### Internal credential authentication implemented in C3

Spring Security Core and Crypto 7.0.7 supply the authentication components. `LoginRequest` canonicalizes and validates email as registration does. The password is JSON write-only and preserved exactly. Login rejects null, empty, malformed Unicode, NUL, and values over 72 UTF-8 bytes. It accepts short and whitespace-only nonempty input for verification. Registration's password creation rules remain separate.

`CustomUserDetailsService` looks up the normalized email through `UserRepository` and creates a fresh `UserPrincipal` for each lookup. The principal copies the internal UUID, account status, persisted role and BCrypt hash. It derives immutable authorities from the role and omits the hash from JSON and diagnostic text. `ProviderManager` delegates to `DaoAuthenticationProvider`, which checks account status and verifies the password with the existing BCrypt cost-12 encoder.

`AuthenticationService` validates direct calls and delegates to the manager. `Propagation.NEVER` rejects an existing transaction, keeping BCrypt verification outside a transaction opened at the service boundary. The service returns a credential-free `AuthenticatedUser` containing the UUID, normalized email, and trusted role. The manager erases successful token credentials and the principal's hash reference. The service also clears the request token and returned credential container in `finally`. Erasure drops references from those objects. The immutable request string cannot be zeroed this way, and the persisted BCrypt hash remains available for future authentication.

Unknown accounts, wrong passwords, and disabled accounts produce the same application-level `Invalid credentials` failure. Infrastructure errors retain their classification. The DAO provider preserves Spring Security's dummy BCrypt comparison for unknown users. Database lookup paths, stored hash cost, and warm-up can still produce timing differences. Login rate limiting and production cost benchmarking remain deployment gates.

### Login and JWTs implemented in C4

`POST /api/v1/auth/login` validates `LoginRequest`, uses the existing credential service, and issues a token from the resulting trusted identity. Success returns HTTP 200, a `LoginResponse` with `accessToken`, `tokenType` set to `Bearer`, and `expiresIn` set to the configured 900-second lifetime. It sends `Cache-Control: no-store`. Invalid requests return 400, including malformed JSON and a public `password` validation key. Invalid credentials return generic 401. Unexpected failures return sanitized 500. The registration contract is unchanged.

Spring Security OAuth2 JOSE 7.0.7 uses Nimbus JOSE + JWT 10.4. Both encoder and decoder pin HS256 and share one key decoded from `JWT_SECRET_BASE64` at startup. Missing, malformed, or undersized key material prevents startup. Generate key material with a cryptographically secure random source and encode at least 32 random bytes using standard Base64. Base64 is a transport encoding and the length check cannot establish entropy. Keep the key in deployment secret management, separate from database, GitHub, and Gemini credentials, and distribute it only to trusted application instances. Keep credentials, signing material, and JWTs out of logs and diagnostics.

Access tokens contain only canonical internal UUID `sub`, `iss` (`codecommit-ai`), `aud` (`codecommit-ai-api`), whole-second `iat` and `exp`, and the persisted `USER` role. The decoder verifies the signature, issuer, audience, claim types, canonical UUID, and role. Expiration must follow issuance and fall within 15 minutes of it. The clock allows five seconds of future drift for `iat` and optional `nbf`. Expiration is strict. Signed numeric dates must round-trip exactly to avoid lossy timestamp conversions. Decoder failures omit token content.

### Bearer enforcement implemented in C5

Spring Security 7.0.7 OAuth2 Resource Server wires its standard bearer filter and JWT authentication provider to the C4 decoder. Credential login retains the C3 DAO provider and manager. After cryptographic validation, a bearer request looks up the subject UUID and checks account existence, enabled status, identity, and consistency with the supported persisted role. The request principal contains only safe account details, exposes the internal UUID as its name, and receives `ROLE_USER` from the persisted role. There is one short account lookup per authenticated request. The bearer path does not call BCrypt.

The filter chain operates with `STATELESS`, a null security context repository, and request caching disabled. Form login, HTTP Basic, remember-me, and default logout are disabled. The chain registers the standard bearer filter in its framework-defined position. Spring Security 7.0.7's resource-server DSL also installs DPoP and protected-resource metadata filters, so this bearer-only configuration wires the bearer filter and JWT provider directly. It rejects tokens with confirmation claims to prevent sender-constrained credentials from being treated as ordinary bearer tokens. The Actuator web extension suppresses component details and health group names even if local settings request them. ERROR and FORWARD dispatches are denied. The security handlers write JSON directly so they do not require another error dispatch.

| Method and path | Current access |
| --- | --- |
| `POST /api/v1/auth/register`, `POST /api/v1/auth/login` | Public |
| `GET /actuator/health` | Public and status only |
| `GET /api/v1/auth/me` | Valid bearer token and live enabled account |
| C7 repository and source operations, including scoped search and chat | Bearer required, with the service checks listed in the C7 inventory |
| All other routes and method variants | Denied |

`GET /api/v1/auth/me` returns the safe `UserResponse` from the request principal and sends `Cache-Control: no-store`. Missing or invalid authentication produces JSON 401 and a sanitized `WWW-Authenticate: Bearer` challenge. Invalid tokens and missing or disabled accounts share the `invalid_token` challenge. Authenticated denials return JSON 403. Account lookup infrastructure failures return a generic JSON 500. Malformed bearer transport requests classified as `invalid_request` return a sanitized 400. Credential-login errors retain the C4 contract.

C7 enables the verified repository, GitHub, file discovery, chunk maintenance, indexing, embedding, search, and chat methods. External global vector search, retired direct download, other Actuator routes, unsupported metadata and DPoP routes, and unknown paths or methods remain denied. Access tokens expire after 15 minutes. Live account checks reject tokens for disabled and deleted accounts. Individual token revocation and refresh tokens are deferred. Plan key rotation before public deployment.

## 8. Repository Architecture

A repository belongs to a user.

User
 |
 +--- Repository
        |
        +--- RepositoryVersion

A repository contains metadata such as:

- id
- userId
- name
- fullName
- githubUrl
- defaultBranch
- description
- language
- status
- createdAt
- updatedAt

Possible repository states:

- CONNECTED
- INDEXING
- READY
- FAILED

## 9. Repository Version Architecture

Every indexing operation is associated with a specific repository commit.

Repository
    |
    +--- RepositoryVersion
            |
            +--- commitSha
            +--- branchName
            +--- createdAt

The commit SHA identifies the exact source version that was indexed.

This prevents ambiguity about which version of a repository produced the indexed data.




## 10. GitHub Integration Architecture

GitHub communication is isolated from the core business logic.

The flow is:

Repository Service
       |
       v
GitHub Service
       |
       v
GitHub Client
       |
       v
GitHub API

The GitHub module is responsible for:

- Repository information
- Branch information
- Commit information
- Repository file retrieval
- GitHub authentication
- API error handling
- Rate-limit handling

Other modules should not directly call GitHub APIs.

## 11. Repository Indexing Architecture

Repository indexing is the core processing pipeline of CodeCommit AI.

The high-level pipeline is:

GitHub Repository
       |
       v
Repository Fetcher
       |
       v
File Scanner
       |
       v
File Filter
       |
       v
Language Detection
       |
       v
Code Parser
       |
       v
Symbol Extraction
       |
       v
Semantic Chunker
       |
       v
Embedding Generator
       |
       v
PostgreSQL + pgvector

Each stage should have a clearly defined responsibility.

## 12. Indexing Stages

### Stage 1 - Fetch

Retrieve the selected repository version from GitHub.

The system should identify:

- Repository
- Branch
- Commit SHA

### Stage 2 - Scan

Identify files contained in the repository.

### Stage 3 - Filter

Exclude files that should not be indexed.

Examples include:

- .git
- node_modules
- Build output
- Compiled binaries
- Images
- Videos
- Archives
- Temporary files
- Dependency caches
- Generated files

The filtering rules should be configurable.

### Stage 4 - Language Detection

Determine the programming language of each supported source file.

Java is the first-class language for the initial implementation.

Additional languages can be supported later.

### Stage 5 - Parse

Parse supported source files to understand their structure.

The parser should identify:

- Classes
- Interfaces
- Enums
- Methods
- Functions
- Constructors
- Fields
- Imports
- Packages

### Stage 6 - Symbol Extraction

Extract structured symbols from parsed source code.

Each symbol should retain:

- Name
- Symbol type
- Fully qualified name
- File
- Start line
- End line
- Parent symbol

### Stage 7 - Semantic Chunking

Source code should be divided into meaningful chunks.

The system should prefer structural boundaries such as:

- Classes
- Methods
- Interfaces
- Logical code sections

Arbitrary fixed-size splitting should not be the only strategy.

### Stage 8 - Embedding

Generate vector embeddings for code chunks.

The embedding provider should be configurable.

### Stage 9 - Storage

Store:

- Repository metadata
- Repository versions
- Files
- Symbols
- Chunks
- Embeddings
- Indexing job information

### Stage 10 - Completion

When all stages finish successfully, the repository version is marked as indexed and ready.


## 13. Indexing Job Architecture

Repository indexing can be a long-running operation.

Job creation returns immediately. A separate execution request runs indexing synchronously.

```text
POST /api/v1/indexing/repositories/{repositoryId}
              |
              v
       Create IndexingJob
              |
              v
       Return pending job
              |
              v
       POST /api/v1/indexing/jobs/{jobId}/execute
              |
              v
       Synchronous indexing pipeline
              |
              v
       Update Job Progress
```

Automatic background execution is a future extension.

The initial implementation may use Spring asynchronous processing.

A dedicated queue or worker architecture can be introduced later if repository size and workload require it.

## 14. Indexing Job States

Possible states:

- PENDING
- CLONING
- SCANNING
- PARSING
- CHUNKING
- EMBEDDING
- COMPLETED
- FAILED

The indexing job tracks:

- id
- repositoryId
- repositoryVersionId
- status
- totalFiles
- processedFiles
- totalChunks
- processedChunks
- currentStage
- errorMessage
- startedAt
- completedAt

## 15. File Architecture

Each indexed file belongs to a repository version.

RepositoryVersion
       |
       +--- File

File metadata includes:

- id
- path
- name
- extension
- language
- size
- contentHash
- createdAt

The system should avoid unnecessary duplication of large source content.

## 16. Symbol Architecture

File
 |
 +--- CodeSymbol

A symbol contains:

- id
- fileId
- name
- symbolType
- fullyQualifiedName
- startLine
- endLine
- parentSymbolId

Supported symbol types initially include:

- Class
- Interface
- Enum
- Method
- Constructor
- Field
- Function

## 17. Code Chunk Architecture

File
 |
 +--- CodeChunk
        |
        +--- Embedding

Each code chunk should retain enough metadata to locate its original source.

Example:

File:
src/main/java/com/example/payment/PaymentService.java

Symbol:
processPayment()

Start line:
25

End line:
68

The chunk should also retain information about:

- Repository version
- File
- Symbol
- Chunk index
- Token count
- Source line range

## 18. Embedding Architecture

Embedding generation should be abstracted behind a service.

Conceptually:

EmbeddingService
       |
       +--- Embedding Provider

The rest of the application should not depend directly on one specific AI provider.

The provider and embedding model should be configurable.

## 19. Vector Storage

PostgreSQL is the primary database.

pgvector provides vector storage and similarity search.

The embedding vector dimension must match the selected embedding model.

The dimension should be configuration-driven rather than an arbitrary hard-coded value.

Conceptual relationship:

CodeChunk
    |
    v
Embedding
    |
    v
pgvector vector column



## 20. Search Architecture

CodeCommit AI will support multiple search strategies.

### Keyword Search

Keyword search handles exact or text-based searches such as:

- Class names
- Method names
- File names
- Variable names
- Code fragments
- Text

Example:

"PaymentService"

### Semantic Search

Semantic search allows users to search by meaning rather than exact words.

Example:

"Where is payment validation performed?"

The system should be able to find relevant code even when the exact phrase does not appear.

### Hybrid Search

Hybrid search combines:

- Keyword relevance
- Semantic similarity
- Structural relevance

Conceptual flow:

User Query
     |
     +---- Keyword Search
     |
     +---- Semantic Search
     |
     +---- Structural Signals
     |
     v
  Ranking
     |
     v
Final Search Results

Potential ranking signals include:

- Keyword relevance
- Vector similarity
- Symbol relevance
- File relevance
- Exact identifier matches

The ranking logic should be independently testable.

## 21. RAG Architecture

AI questions about a repository use Retrieval-Augmented Generation.

The flow is:

User Question
      |
      v
Query Processing
      |
      v
Retriever
      |
      v
Candidate Code Chunks
      |
      v
Ranking
      |
      v
Context Builder
      |
      v
Prompt Builder
      |
      v
LLM
      |
      v
Answer Generator
      |
      v
Source References

The LLM should receive relevant repository context instead of the entire repository.

## 22. RAG Retrieval Context

Each retrieved code chunk should contain metadata.

Example:

Repository:
CodeCommit-AI

File:
src/main/java/com/example/payment/PaymentService.java

Symbol:
processPayment()

Start Line:
25

End Line:
68

Code:
<retrieved source code>

The context builder should format retrieved chunks clearly so the LLM can distinguish different source locations.

The retrieval system should prefer relevant and diverse chunks instead of simply returning the nearest vectors.

The system should enforce reasonable context limits before sending information to the LLM.



## 23. AI Response Architecture

The AI response layer is responsible for converting retrieved repository context into a useful and grounded answer.

The conceptual flow is:

Retrieved Context
      |
      v
Prompt Construction
      |
      v
LLM Request
      |
      v
LLM Response
      |
      v
Response Validation
      |
      v
Source Mapping
      |
      v
API Response

The AI layer should not directly access the database.

Instead, it should receive structured context from the retrieval layer.

The AI response should contain:

- Natural language answer
- Relevant source references
- File paths
- Symbol names when available
- Line ranges when available
- Optional confidence or relevance metadata

The AI service should remain independent from the HTTP layer.

This allows the same AI functionality to be reused by:

- REST APIs
- Background jobs
- Future CLI tools
- Future integrations

## 24. Source Grounding Architecture

CodeCommit AI should prioritize grounded answers.

Every factual statement about repository code should be supported by retrieved repository context whenever possible.

The system should preserve the relationship between:

Repository
    |
    v
Repository Version
    |
    v
File
    |
    v
Symbol
    |
    v
Code Chunk
    |
    v
AI Answer

Source references should identify the original location of the information.

Example:

Source:
PaymentService.java

Lines:
25-68

Symbol:
processPayment()

The response layer should return structured source information rather than only plain text.

Example conceptual response:

{
  "answer": "...",
  "sources": [
    {
      "file": "src/main/java/.../PaymentService.java",
      "symbol": "processPayment",
      "startLine": 25,
      "endLine": 68
    }
  ]
}

The system should avoid presenting unsupported assumptions as repository facts.

If sufficient repository context cannot be retrieved, the AI layer should clearly indicate that the available context is insufficient.

Source grounding is a core reliability requirement of CodeCommit AI.



## 25. Code Explorer Architecture

The Code Explorer provides a structured way to navigate indexed repositories.

The explorer should allow users to browse:

- Repository versions
- Directories
- Files
- Classes
- Interfaces
- Methods
- Functions
- Other extracted symbols

Conceptual structure:

Repository
    |
    +-- Directory
    |     |
    |     +-- File
    |           |
    |           +-- Class
    |           |     |
    |           |     +-- Method
    |           |
    |           +-- Function
    |
    +-- Other Files

The Code Explorer should use indexed metadata rather than repeatedly scanning the GitHub repository.

When a user opens a file, the system should be able to provide:

- File metadata
- Source content
- Language
- Symbols
- Line information
- Related code chunks

## 26. Dependency Analysis Architecture

Phase 10 Part 1 implements a pure Java engine. `DependencyAnalysis.build(repository, sources, limits, completeInput)` accepts one caller-supplied repository snapshot. The three-argument overload assumes the caller supplied all relevant Java sources. The authorized Part 2 adapter uses the four-argument overload. The engine itself performs no I/O.

**Evidence and identity.** The engine checks repository and file IDs, path and complete content with the existing sensitive-source policy, then parses each eligible Java file with a fresh accepted JavaParser compilation unit. Files are processed in file UUID order. The first pass records declarations, written occurrences and scope facts. The second pass resolves against the complete eligible index. Neither the AST nor raw source is retained in the result.

An ID combines repository UUID, file UUID, declaration kind and qualified name. File nodes use the repository-relative path. Types use package and named enclosing types. Methods and constructors append their ordered written parameter types, removing generic arguments and normalizing varargs to arrays. This is a syntactic signature. Same-file identity collisions reject the build, and duplicate qualified types across files cannot serve as unique targets. Containment is a separate owner ID. Locations use inclusive one-based JavaParser line and column pairs, with tab size one. Blank files use a file anchor at (1,1).

| Occurrence | Owner and evidence |
|---|---|
| IMPORTS | File. Preserve explicit type, static-member and both wildcard forms. |
| EXTENDS / IMPLEMENTS | Named declaring type. Include interface inheritance and record/enum implementations. |
| USES | Declaring type for fields and record components, callable for parameters and return type. Descend into arrays, generic arguments and wildcard bounds. |
| CALLS | Method or explicit constructor body. Capture method name or constructor marker, supported receiver/type, argument count and call-site range. Named member types have their own owners. Lambda bodies, local and anonymous class bodies, initializers and implicit members are outside execution-context coverage. |

**Resolution.** A unique accessible top-level type can bind through a qualified name, explicit import or same-package lookup. A supported explicit static import binds an accessible, uniquely named declared static method. A simple type receiver or explicit object construction can bind a unique accessible declared callable on a target without modeled parents. A zero-argument, zero-parameter, fixed-arity match is confirmed. The same rule with matching positive arity is heuristic because argument types have not been checked. Confidence describes the compile-time reference. There is no runtime dispatch analysis.

File-wide shadow and import checks deliberately give up some valid bindings. Competing overloads, type variables, receiver shadows, inaccessible targets, unsupported receivers, wildcard imports and missing external types can all produce unresolved occurrences. Inheritance conservatively restricts lookups inside bodies. Nested types are represented as declarations but member-type target lookup, inheritance lookup, compiler-generated members and general Java overload inference are outside this increment.

Calls with explicit invocation type arguments, construction with explicit class type arguments or diamond inference, and direct construction of an abstract class remain unresolved.

**Graph views.** Each resolved occurrence points from dependent to dependency. Forward and reverse indexes group evidence by unique neighbor. An occurrence includes its source declaration, syntax form, relation, written lookup evidence and range. Identical occurrences deduplicate, while two calls at different columns remain separate. Recursion, cycles and isolated declarations are valid. Cross-file DEPENDS_ON summaries group by file pair **and confidence**, retaining the original kinds and locations. A confirmed-only consumer selects confirmed groups. File summaries use independent adjacency indexes and omit same-file edges.

**Limits and coverage.** Defaults are 512 files, 8 MiB aggregate source, 40,000 declarations (including files), 100,000 occurrences and 100,000 resolved occurrence edges. Each summary requires at least one contributing edge. Per-file sensitive-source limits also apply, and qualified identities are capped at 4,096 UTF-16 units. Budget rejection yields a fixed exception and no partial graph. Caller-declared incomplete coverage, a policy exclusion, an unsupported file or a rejected parse disables binding for the entire build. Eligible declarations and unresolved occurrences remain inspectable without disclosing excluded file metadata or parser diagnostics. A complete input may still contain unresolved references.

### Authorized stored Java analysis

Phase 10 verification covers both API boundaries, committed snapshot consistency, conservative binding and bounded impact traversal. Local measurements and the independent clean regression are recorded in the [Phase 10 acceptance report](DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md).

Both endpoints require the live bearer account and `PublicRepositoryAccess.require`. Ownership precedes anonymous GitHub public-identity verification. Source comes exclusively from stored publications. A separate Spring bean captures input in a short read-only REPEATABLE READ transaction. Parsing and traversal run after that transaction returns. There is no writer lock or shared graph cache.

Both SQL reads scope `repository_files` by the verified repository ID and the same Java-candidate predicate (path, file name, extension, language or Java publication outcome). The first checks count, sum and maximum of stored content bytes and the maximum path length before the second selects ordered rows. Hard limits are 512 candidates, 1 MiB per file, 8 MiB aggregate candidate content and 4,096 bytes per path. The Part 1 graph budgets also apply.

Admission requires current publication version, JAVA_SYNTAX, matching path basename and stored file name, permitted path/name, safe nonblank whole source, matching byte size and verified Git blob SHA. Any omitted candidate makes the stored snapshot incomplete. This includes EMPTY, FIXED, fallback, unsupported paths, inconsistent and legacy rows. Rejected parses also disable binding. An empty candidate set gives EMPTY. An external unresolved reference on complete input simply increments the unresolved count. Responses conceal excluded identities and reasons. Approved projected names and paths are checked again before output.

Pending discovery SHA is transient. Readers see the previous committed revision until replacement commits. A repository read can fall between two per-file commits in one indexing job. The scope is **stored Java candidates**. The schema cannot establish completeness against an upstream tree. Snapshot IDs hash a version tag, repository ID, ordered admitted file IDs, paths, verified SHAs and adapter completeness. An equivalent visible snapshot can reuse its ID. Excluded content is outside the fingerprint. Node IDs hash repository ID, file ID, kind and qualified identity. Both IDs are lowercase SHA-256 hex and carry no authority.

**GET /api/v1/repositories/{id}/dependencies** accepts `view=SYMBOL|FILE`, `direction=FORWARD|REVERSE`, optional `kind`, `includeHeuristic=false` and `limit=128` (1–256). First values are defaults. Supplying `node` requires its `snapshot`. Only exact opaque IDs are accepted, so overloaded names are never guessed. The response includes `snapshot, view, nodes, edges, coverage, limited`. Both node count and evidence count use the requested limit. Each edge includes both returned endpoint IDs, kind, underlying contribution, confidence, reason, path and inclusive range. Each cross-file summary occurrence is projected separately. A FILE kind filter can match DEPENDS_ON or its contributing kind. A bounded overview can omit isolated nodes or edges; `limited=true` flags this.

**POST /api/v1/repositories/{id}/impact-analysis** is read-only. Send the IDs returned by GET, for example `{"snapshot":"<snapshot>","node":"<Clock.now ID>","maxDepth":6,"includeHeuristic":false}`. Placeholders in these examples stand for 64 hex characters. A successful response includes `snapshot, seed, direct, indirect, relatedFiles, coverage, status`. For Clock ← Invoice ← Reminder, a representative indirect entry has `distance: 2`, `confidence: "CONFIRMED"` and two path steps in order, Reminder → Invoice and Invoice → Clock. Each step gives an actual call-site range and source path. Related files include the seed's file only if another reached declaration belongs to it.

Reverse BFS marks each ID on enqueue and follows the Part 1 incoming adjacency for the seed's view. First discovery in stable engine neighbor/evidence order wins equal-distance ties. A file summary supplies its first witness per confidence group. Each incoming edge records one predecessor. Iterative reconstruction validates contiguous endpoints and termination at the seed. Any heuristic step makes the returned witness heuristic. A different confirmed path might exist. The seed, repeated occurrences and cycles never add duplicate dependents.

Depth defaults to 6 (1–12). Fixed ceilings are 257 visited IDs including the seed, 4,096 examined evidence entries, 128 dependents/paths and 512 aggregate path steps. EXHAUSTED means the admitted traversal finished. DEPTH_LIMIT, WORK_LIMIT and RESPONSE_LIMIT report constrained results. INCOMPLETE disables all binding. Coverage reports STORED_JAVA, status, binding availability, declaration count and resolved/unresolved occurrence counts for the whole graph, independent of filters. Errors use sanitized 400 for invalid input, 401 for authentication, concealed 404 for resources/selectors, 409 for stale snapshots, 413 for build limits, 422 for unsafe derived display metadata and generic 500 for unexpected failures.

Coverage limitations are fixed codes. A verified safe fallback publication, or a rejected parse of otherwise complete input, can report UNSUPPORTED_JAVA. Other incomplete input reports STORED_INPUT_INCOMPLETE. The fingerprint includes the adapter's fallback flag. Neither code identifies an excluded file.

Example GET response for an empty stored Java snapshot (identifier abbreviated):

```json
{"snapshot":"<snapshot>","view":"SYMBOL","nodes":[],"edges":[],"coverage":{"scope":"STORED_JAVA","status":"EMPTY","bindingsAvailable":true,"declarations":0,"resolved":0,"unresolved":0,"limitations":[]},"limited":false}
```

Example impact response for a single class with no known dependents:

```json
{"snapshot":"<snapshot>","seed":{"id":"<node>","kind":"CLASS","qualified":"Clock","path":"Clock.java","range":{"line":1,"column":1,"endLine":1,"endColumn":14}},"direct":[],"indirect":[],"relatedFiles":[],"coverage":{"scope":"STORED_JAVA","status":"COMPLETE","bindingsAvailable":true,"declarations":2,"resolved":0,"unresolved":0,"limitations":[]},"status":"EXHAUSTED"}
```

## 27. Impact Analysis Architecture

Impact analysis determines which parts of a repository may be affected by a change.

Example:

Developer changes:

PaymentService.processPayment()

The system may identify:

PaymentController
        |
        v
PaymentService.processPayment()
        |
        +---- PaymentRepository
        |
        +---- PaymentValidator

The analysis should consider:

- Direct dependencies
- Reverse dependencies
- Method calls
- Class relationships
- Imports
- Module relationships

Impact analysis should provide structured results such as:

- Directly affected symbols
- Indirectly affected symbols
- Related files
- Dependency paths

The analysis should clearly distinguish confirmed relationships from heuristic relationships.

## Sensitive source and provider exposure

The local source policy applies across discovery, verified blob decoding, publication, maintenance, stored evidence, and provider requests. User-facing source access retains the C7 ownership and GitHub public-source checks. The detailed boundary inventory describes the complete-source and chunk checks, response rules, and remediation prerequisites. [Sensitive-source policy](SENSITIVE_SOURCE_POLICY.md)

C8 verified 91 focused unit and service tests, 52 focused disposable PostgreSQL and provider-boundary tests, and 34 tests in the final detector and file policy rerun. The implementation baseline passed 375 clean tests. The pre-commit review passed 68 focused tests and 378 clean tests with zero failures, errors, or skips. GitHub and Gemini used test doubles for external calls, and the development database stayed at its recorded V3 checkpoint.

C9 corrected property-literal detection and replaced repository paths in prompt diagnostics with response-local source IDs. Backend implementation acceptance passed with **381 clean offline tests**. The endpoint inventory, residual risks, and public deployment gates are tracked separately. [Security acceptance report](SECURITY_ACCEPTANCE_REPORT.md)

## 28. Database Architecture

### Implemented V5 user schema and V6 ownership foundation

V5 creates the `users` table with normalized email uniqueness, nonblank display name and hash, and a `USER`-only role check. It seeds no accounts. V5 and V6 are verified only in disposable PostgreSQL. The recorded development schema is V3.

| Users column | V5 contract |
| --- | --- |
| `id` | UUID primary key |
| `email` | Normalized, non-null and unique |
| `password_hash` | Non-null BCrypt hash |
| `display_name` | Non-null display name validated at registration |
| `role` | Non-null, server-controlled, initially `USER` |
| `enabled` | Non-null account status, defaults to true |
| `created_at`, `updated_at` | Non-null UTC-aware timestamps |

1. **Expand.** V5 creates `users`. V6 adds nullable `repositories.owner_user_id` referencing `users.id` with `ON DELETE RESTRICT`. The partial owner index supports owned listings and account deletion checks. The repository primary key and existing global GitHub identity indexes already narrow identity lookups to one candidate. V6 preserves repository UUIDs, downstream foreign keys, and `repositories.owner` as the GitHub namespace. Global uniqueness on `github_id` and `full_name` still prevents independent imports of the same GitHub repository by two owners.
2. **Migrate.** Legacy backfill requires explicit approval of a reviewed repository-to-user mapping. Verify every assignment. Unassigned repositories and their descendants remain inaccessible through protected APIs. Keep those routes unavailable until service-level ownership enforcement is active. GitHub owner text, email, registration order, and the first login confer no ownership.
3. **Contract.** Introduce executable V7 only after the approved backfill is complete, preflight confirms zero unassigned rows and no per-user duplicates, and the deployment sequence for owner-scoped imports and lookups is verified. Coordinate the cutover so application code uses owner-scoped lookups before global uniqueness is removed. V7 enforces `owner_user_id NOT NULL`, adds uniqueness on `(owner_user_id, github_id)` and `(owner_user_id, full_name)`, and removes the global unique constraints. Preserve existing repository IDs and child relationships.

### Implemented repository ownership boundary

`CurrentUser` requires an authenticated `BearerAccount` with a valid account UUID. Repository creation uses that UUID and the immutable JPA ownership field. The public DTOs carry no application owner ID. `RepositoryOwnershipService` lists and resolves repositories by account UUID in SQL. UUID and full-name lookups return the same sanitized `Repository not found` result for missing, foreign, and unassigned rows. There are currently no repository metadata update or deletion APIs.

Repository creation flushes within its transaction. PostgreSQL duplicate-key violations on the existing GitHub ID or full-name constraints map to a generic 409 with no owner IDs, repository IDs, or indexed data. Other integrity failures propagate. The generic conflict can still reveal that the GitHub identity is unavailable. Independent imports remain gated on V7.

GitHub import requires a signed-in account and accepts public repositories only. Repository-backed GitHub metadata, contents, and tree lookups require an owned row before any upstream request. They verify the upstream public repository identity and use a client without the shared GitHub token. Trusted indexing can still read trees and blobs with its existing client. Background workers use internal IDs and rely on authorization before user-driven scheduling or job execution. They require no fabricated account or inherited security context.

C6 passed 23 targeted tests and a 312-test clean offline regression. Disposable PostgreSQL verified fresh V1–V6, the populated upgrade through V6, cross-user service isolation, and one successful insert plus one sanitized conflict under concurrent creation. The C6 HTTP tests verified the pre-C7 lockdown.

### C7 authorization inventory

All paths below are relative to `/api/v1`. Each listed enabled method requires a live authenticated bearer account. Repository and GitHub controllers use the ownership-aware C6 services. Discovery, chunk, job, and embedding controllers use `OwnedRepositoryOperations`. Search and chat use their own user-facing service boundaries. File and job queries join to their repository and chunk ownership follows chunk → file → repository in SQL. Exact method and path matchers keep the default-deny policy.

| Entry point | Authorization and effects |
| --- | --- |
| `GET /repositories`, `POST /repositories`, `GET /repositories/{id}` | Enabled. Account-scoped list and lookup. Creation assigns the account UUID and inserts metadata. No provider calls. |
| `POST /github/repositories/import`, `GET /github/repositories/{owner}/{repositoryName}` and its `/contents`, `/contents/{*path}`, and `/tree` routes | Enabled. Import checks the account before reading public metadata and inserting a repository. Reads check an owned local row and the upstream public identity before fetching data. Reads are credential-free and make no database writes. |
| `POST /repositories/{repositoryId}/files/discover` | Enabled. Checks ownership, reads the public GitHub tree, and returns file metadata without stored source text. Discovery makes no database writes. |
| `POST /repositories/{repositoryId}/chunks`, `POST /repositories/{repositoryId}/java-upgrade`, `POST /files/{repositoryFileId}/chunks` | Enabled. Checks the repository directly or via the file. Rebuilds and live upgrades process stored source and may generate embeddings and publish complete per-file revisions. The Java dry run plans changes without publication. |
| `POST /indexing/repositories/{repositoryId}`, `GET /indexing/repositories/{repositoryId}/jobs`, `POST /indexing/jobs/{jobId}/execute`, `GET /indexing/jobs/{jobId}` | Enabled. Checks ownership directly or via job → repository. Creation saves a pending job, reads return job status, and execution claims the matching job, reads public GitHub sources, generates embeddings, and publishes changes. |
| `POST /repositories/{repositoryId}/embeddings`, `POST /chunks/{chunkId}/embedding` | Enabled. Checks ownership before loading stored chunks, calling the embedding provider, or writing vectors. |
| `POST /repositories/{repositoryId}/files/download` | Retired and denied. Its old controller returns 410 if reached in isolation. |
| `POST /repositories/{repositoryId}/search`, `POST /repositories/{repositoryId}/chat` | Enabled. Check ownership and current public source identity before retrieval, query embeddings, prompt construction, or generation. Scope keyword, semantic, hybrid, and RAG evidence in SQL. |
| `GET /repositories/{id}/dependencies`, `POST /repositories/{id}/impact-analysis` | Bearer account, persisted ownership and current public identity precede the bounded stored Java snapshot. Selectors resolve within the resulting graph. |
| `GET /search` | Retired. The controller mapping is removed and default-deny blocks external access. Internal vector retrieval remains available. Any future multi-repository retrieval must explicitly scope candidates by owner before ranking and limiting. |

User-driven discovery and indexing verify upstream public identity by GitHub repository ID and full name before fetching the tree. Tree and blob requests omit the shared token. Indexing rechecks public identity after downloading and validating blobs, before publication or deletion. Direct contents and tree reads also recheck identity and visibility before returning the response.

`PublicRepositoryAccess` verifies ownership and checks current upstream identity and public visibility before search, chat, cached-source rebuilding, Java upgrade, and embedding refresh. One anonymous metadata lookup covers the request rather than each candidate, citation, or embedding batch. The check fails closed for a private, missing, gone, or changed upstream repository and for unexpected upstream failures. These checks are point-in-time. They do not purge cached records or continuously monitor visibility, and public source can still contain sensitive data. C8 adds local file and content checks before exposure and provider calls. [Sensitive-source policy](SENSITIVE_SOURCE_POLICY.md)

Keyword and vector retrieval apply the repository predicate before ranking and limiting. pgvector follows embedding → chunk → file → repository in one query and retains model, dimensions, and cosine-distance compatibility. Internal repository provenance comes from SQL and stays out of HTTP DTOs. Hybrid verifies both result sets before merging. RAG verifies original and expanded hits before prompt assembly. Neighbor SQL anchors the file, repository, chunk index, and content. Only prompt-selected sources receive citation IDs. Invalid model citations are replaced without database lookups, and empty evidence skips generation.

Missing or invalid bearer credentials receive 401, and authenticated policy denials receive 403. Missing, foreign, and unassigned IDs receive the same sanitized 404. Private, missing, gone, or changed upstream sources also receive 404 for owned resources. Database uniqueness conflicts and repeat job claims receive sanitized 409 responses. Unexpected database, upstream, and provider failures receive sanitized 5xx responses. Provider failure logging omits the exception message and stack trace on generation errors.

The user boundary hands trusted job and repository IDs to execution. Claiming binds the job and repository in the atomic update. The current execute endpoint runs synchronously, and the trusted execution method works without an HTTP security context. Existing writer epochs, per-file atomic publication, and failure handling remain in place. Internal privileged source helpers are outside the user-triggered call path.

Part 1 passed 76 focused offline tests, including six signed-JWT MockMvc and disposable PostgreSQL tests covering the enabled routes, cross-user and legacy isolation, and credential-free execution.

Part 2 passed 65 focused unit and security tests, 25 focused PostgreSQL and HTTP tests, and a final 32-test rerun of the modified boundary suites. The clean offline regression of both parts passed 332 tests with zero failures, errors, or skips. The signed-JWT search and chat tests demonstrated isolation under stronger foreign matches, prompt and citation isolation, retired route denial, and fail-closed upstream verification.

Keep V1–V5 intact. Keep the application private until authentication and ownership checks are in place.

PostgreSQL is the primary persistent data store.

pgvector is used for vector similarity search.

The database is responsible for storing:

- User data
- Repository metadata
- Repository versions
- Files
- Symbols
- Code chunks
- Embeddings
- Indexing jobs
- Dependency relationships

Conceptual database structure:

PostgreSQL
    |
    +-- Users
    |
    +-- Repositories
    |
    +-- Repository Versions
    |
    +-- Files
    |
    +-- Symbols
    |
    +-- Code Chunks
    |
    +-- Embeddings
    |
    +-- Indexing Jobs
    |
    +-- Dependencies

Large source content should be handled carefully to avoid unnecessary duplication.

Database access should be isolated behind repository/data-access components.

Business logic should not contain raw database queries unless there is a justified performance requirement.

Database migrations should be version controlled and applied consistently across environments.




## 29. Frontend Architecture

The frontend will be implemented using React and TypeScript.

The frontend communicates with the backend exclusively through REST APIs.

Conceptual structure:

React Application
      |
      +-- Pages
      |
      +-- Components
      |
      +-- Hooks
      |
      +-- API Clients
      |
      +-- State Management
      |
      +-- Utilities
      |
      v
Spring Boot REST API

The frontend should separate:

- Presentation logic
- Application state
- API communication
- Reusable UI components
- Domain-specific functionality

Major frontend areas include:

- Authentication
- Dashboard
- Repository management
- Code Explorer
- Search
- AI Chat
- Dependency Graph
- Impact Analysis

The frontend must never contain backend secrets such as:

- Database credentials
- JWT signing secrets
- GitHub client secrets
- LLM API keys

## 30. API Architecture

The backend exposes versioned REST APIs.

Base path:

/api/v1

API responsibilities include:

- Authentication
- Repository management
- Indexing
- Search
- AI questions
- Dependency analysis
- Impact analysis

Controllers should remain thin.

A typical request flow is:

HTTP Request
     |
     v
Controller
     |
     v
DTO Validation
     |
     v
Application Service
     |
     v
Domain Logic
     |
     v
Repository / External Service
     |
     v
Response DTO
     |
     v
HTTP Response

Controllers should not contain complex business logic.

## 31. DTO Architecture

Data Transfer Objects are used to define API boundaries.

DTOs should be separated from persistence entities.

Examples:

- RegisterRequest
- LoginRequest
- LoginResponse
- RepositoryCreateRequest
- RepositoryResponse
- SearchRequest
- SearchResponse
- AskRequest
- AskResponse
- SourceReferenceResponse

DTOs should expose only information required by the client.

Database entities should not be returned directly from controllers.

Validation should be applied to incoming request DTOs.

Examples include:

- Required fields
- String length
- Valid URLs
- Valid identifiers
- Numeric boundaries

## 32. Error Handling Architecture

The backend should use centralized exception handling.

Spring's global exception handling mechanism should convert application exceptions into consistent API responses.

Conceptual flow:

Exception
    |
    v
Global Exception Handler
    |
    v
Standard Error Response

The error response should contain useful information such as:

- Timestamp
- HTTP status
- HTTP error label
- Human-readable message
- Optional validation details

Example:

{
  "timestamp": "...",
  "status": 404,
  "error": "Not Found",
  "message": "Repository not found",
  "validationErrors": null
}

Internal implementation details and sensitive information must not be exposed to clients.

## 33. Configuration Architecture

Application configuration should be externalized.

Environment-specific values should not be hard-coded.

Examples:

DATABASE_URL
DATABASE_USERNAME
DATABASE_PASSWORD
JWT_SECRET
GITHUB_CLIENT_ID
GITHUB_CLIENT_SECRET
LLM_API_KEY
EMBEDDING_API_KEY

Configuration should be organized by environment where appropriate.

Example environments:

- Local development
- Test
- Staging
- Production

Secrets should be provided through secure environment configuration or a secret-management system.

A safe `.env.example` file may document required configuration variables without containing real secrets.

The application should fail clearly when mandatory configuration is missing.




## 34. Docker Architecture

Docker will provide consistent development and deployment environments.

The initial local environment should support:

- Backend application
- Frontend application
- PostgreSQL
- pgvector

Conceptual structure:

Docker Compose
      |
      +-- Backend
      |
      +-- Frontend
      |
      +-- PostgreSQL + pgvector

The database should use a persistent Docker volume so development data is not lost when containers restart.

Environment variables should be supplied through environment configuration rather than hard-coded inside Docker images.

Docker configuration should support reproducible local development.

## 35. Deployment Architecture

The application should be designed so individual components can be deployed independently when required.

Initial deployment model:

Client
  |
  v
Frontend
  |
  v
Backend API
  |
  +---- PostgreSQL + pgvector
  |
  +---- GitHub API
  |
  +---- LLM Provider
  |
  +---- Embedding Provider

The production environment should use:

- HTTPS
- Secure secrets
- Production database credentials
- Restricted network access
- Proper logging
- Health checks
- Resource limits

The exact cloud provider and infrastructure services may be selected during the deployment phase.

## 36. Security Boundaries — Milestone C1 proposal

Deny endpoints by default. Explicitly allow anonymous registration, login, and a minimal Actuator health response with no component details. Require authentication for explicitly enabled user endpoints and deny every unmatched route. Keep management diagnostics outside the public surface.

Enforce ownership in the service layer for repository, file, chunk, job, search, chat, indexing, and embedding operations before returning data, making provider calls, or writing changes. Resolve files and jobs through their repository, chunks through their file, and embeddings through their chunk. Scope collection and vector queries by the authenticated user's UUID before ranking and limiting. Recheck ownership for deferred jobs before execution. Treat missing, unassigned, and other users' repositories or descendants identically with a concealed HTTP 404. Return standard sanitized HTTP 401 for missing or invalid credentials and HTTP 403 for an authenticated principal denied an otherwise accessible action.

C5 configures CORS through the security filter chain using explicit trusted origins from `CORS_ALLOWED_ORIGINS`, defaulting to `http://localhost:5173` for local development. Only GET and POST with Authorization and Content-Type headers are allowed, and credentialed cookies are disabled. The bearer-only API uses explicit Authorization headers and disables CSRF protection. Revisit that decision if cookie or browser HTTP Basic authentication is introduced. CORS governs browser cross-origin access. The endpoint rules govern authorization independently. Rate limiting for login and registration remains planned.

Keep provider credentials server-side. Restrict imports to public GitHub repositories until the application supports user-scoped GitHub authorization and verifies private-repository access. A shared server token confers no permission to import private content. Enforce ownership before retrieving source for search, chat or embedding. Keep source, prompts, tokens and upstream error bodies out of routine logs, and require an approved policy for sending sensitive source to external providers.

C7 retires the externally accessible global vector search route (`GET /api/v1/search`). Preserve internal vector retrieval and existing repository-scoped keyword, semantic, hybrid, and RAG functionality under the ownership rules above. Any future multi-repository search must explicitly scope retrieval to repositories owned by the authenticated caller before ranking and limiting.

## 37. Observability Architecture

The system should provide enough observability to diagnose failures and monitor important operations.

The application should support:

- Structured logging
- Error logging
- Request tracing
- Indexing job status
- Health checks
- Important performance metrics

Important operations to observe include:

- Authentication
- Repository synchronization
- Indexing
- Embedding generation
- Search
- AI requests
- Dependency analysis

Logs must not expose:

- Passwords
- API keys
- JWT secrets
- Sensitive user information
- Authorization tokens

## 38. Testing Architecture

Testing should exist at multiple levels.

### Unit Tests

Unit tests validate isolated components such as:

- Services
- Validators
- Parsers
- Chunking logic
- Ranking logic
- Dependency analysis

### Integration Tests

Integration tests validate interactions between components.

Examples:

- Database repositories
- REST APIs
- GitHub integration
- Indexing pipeline
- Search pipeline

### End-to-End Tests

The main end-to-end workflow should cover:

Register
    |
    v
Login
    |
    v
Add GitHub Repository
    |
    v
Start Indexing
    |
    v
Index Completed
    |
    v
Search Code
    |
    v
Ask AI Question
    |
    v
Receive Answer + Sources

AI-related tests should avoid depending exclusively on exact generated text.

Retrieval quality and source grounding should also be tested.

## 39. Future Scalability Architecture

The initial system should remain a modular monolith.

The architecture should nevertheless allow future extraction of independently scalable services.

Potential future services include:

- Repository Service
- Indexing Service
- Search Service
- AI Service
- Analysis Service

A possible future architecture:

API Gateway
     |
     +---- Repository Service
     |
     +---- Indexing Service
     |
     +---- Search Service
     |
     +---- AI Service
     |
     +---- Analysis Service

This separation should only be introduced when scale, team structure, deployment requirements, or operational complexity justify it.

The initial implementation should avoid premature microservice complexity.



## 40. Architecture Decision Rules

The following rules should guide implementation decisions throughout the project.

### Rule 1: Prefer Simplicity

Choose the simplest design that satisfies the current requirement.

Avoid unnecessary abstractions, frameworks, services, and dependencies.

### Rule 2: Preserve Module Boundaries

Each backend module should have a clearly defined responsibility.

Modules should communicate through well-defined interfaces and application services.

### Rule 3: Keep Business Logic Independent

Business logic should not depend directly on:

- HTTP controllers
- Database implementation details
- Specific AI providers
- Specific GitHub client implementations

External integrations should be isolated behind interfaces where practical.

### Rule 4: Avoid Premature Optimization

Optimize based on measured performance problems.

Correctness, maintainability, and testability should come first.

### Rule 5: Prefer Explicit Data Flow

Important processing pipelines should be easy to understand.

For example:

Repository
    |
    v
Indexing
    |
    v
Parsing
    |
    v
Chunking
    |
    v
Embedding
    |
    v
Storage
    |
    v
Retrieval
    |
    v
RAG
    |
    v
AI Response

### Rule 6: Protect External Boundaries

External APIs and infrastructure components should be isolated behind dedicated clients or adapters.

Examples:

- GitHubClient
- LlmClient
- EmbeddingClient

This allows providers to be replaced without rewriting business logic.

### Rule 7: Make Important Logic Testable

Important algorithms should be independently testable.

Examples:

- Chunking
- Search ranking
- Dependency analysis
- Impact analysis
- Query processing

### Rule 8: Do Not Duplicate Responsibilities

A responsibility should have one clear owner.

For example, authentication decisions belong to the security/authentication layer rather than individual controllers.

## 41. Architecture Source of Truth

The architecture of CodeCommit AI is defined primarily by the project documentation and the actual implementation.

The following documents form the architectural source of truth:

- `docs/PROJECT_SPEC.md`
- `docs/ARCHITECTURE.md`
- `docs/DEVELOPMENT_PLAN.md`

The project specification defines:

- What the product should do
- Functional requirements
- User workflows
- Core features

The architecture document defines:

- How the system should be structured
- Module boundaries
- Data flow
- Integration boundaries
- Infrastructure expectations

The development plan defines:

- Implementation phases
- Development order
- Milestones
- Completion criteria

If implementation decisions conflict with these documents, the conflict should be identified before making a significant architectural change.

The architecture may evolve as the project develops.

However, significant architectural changes should be intentional, documented, and justified.

CodeCommit AI should prioritize:

- Correctness
- Security
- Maintainability
- Testability
- Scalability
- Clear architecture
- Developer experience

This document should be updated when major architectural decisions change.
