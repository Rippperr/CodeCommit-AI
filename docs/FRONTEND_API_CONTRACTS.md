# Frontend API contracts

P11.0 source inventory at `e0434f2`. These contracts come from controller mappings **intersected with** Spring Security's method allowlist. Names in braces are URL segments. All table paths except health are relative to `/api/v1`. IDs in local repository, file, chunk and job paths bind to UUIDs. Send JSON only for rows with a body. Success bodies are JSON, including unwrapped arrays. Request field names are case-sensitive.

## Transport and policy shared by every row

| Access | Meaning |
|---|---|
| Public | Omit Authorization, including for login/register. |
| Account | Explicit Authorization: Bearer header, valid 15-minute access token and enabled persisted account. |
| Owner | Account plus owner-scoped lookup of the repository or persisted child relationship. Application ownership comes from the authenticated account. |
| Public source | Owner plus anonymous upstream public identity verification. Foreign/missing/unassigned resources are concealed. Names supplied to GitHub routes must identify an owned repository. |

**Client policy codes.** R = safe local metadata read. Allow explicit refresh and in-memory session-keyed cache. Only active job-detail R reads should poll, with one request in flight, bounded backoff and stop on terminal state, auth loss, route exit or repeated failure. U = explicit upstream/analysis/evidence read, retain only in active workspace memory. M = explicit mutation, invoke once per user action, disable repeated submit, invalidate affected views on completion. For all rows default automatic retries to zero. Disable automatic mount/focus/reconnect refetch of provider-triggering operations. Abort abandoned fetches, discard late results by session generation, and never infer server rollback or job cancellation from AbortError. No persistent private caching, offline replay, optimistic job completion or request-body logging.

Provider and writer requests must fail offline without a queue. Zero retries alone can still allow a paused initial attempt. Verify the selected version and configuration in P11.1/P11.2, including offline → reconnect, focus, double submit and session replacement. Disable generic paused-mutation resumption and persistence.

**Errors.** Shared application JSON is `{timestamp:date,status:int,error:string,message:string,validationErrors:map<string,string>|null}`. Validation uses 400 and field messages, including password under `password`. Malformed JSON, enum/UUID/type conversion and invalid input generally yield sanitized 400. Framework binding errors can use the HTTP reason phrase. Missing/invalid/expired bearer or inactive account yields 401 with Bearer challenge; malformed bearer transport can give 400. Login rejection is 401 "Invalid credentials". Forbidden method/path is denied (authenticated 403); 404 "Resource not found" covers missing/foreign/unassigned and unavailable protected sources. Never distinguish those cases in the UI. Duplicate/claimed resources give generic 409. Unexpected failures, including many provider/integrity failures, give sanitized 500. Do not assume an upstream HTTP status is passed through. Handle missing/non-JSON bodies, network/CORS failures and unavailable health separately. Never echo submitted values, raw error bodies, credentials or stack traces. Source: ApiSecurityConfiguration, SecurityErrorHandler, GlobalExceptionHandler, ApiErrorResponse; tests: ApiSecurityTest, OwnedRepositoryApiIntegrationTest, ChatControllerHttpTest. CORS default origin http://localhost:5173, methods GET/POST, headers Authorization/Content-Type, no credentialed cookies.

## Route inventory

Request constraints and the named wire shapes below are part of each row. S = string, I = integer, N = JSON number, B = boolean, Uid = UUID string, Date = ISO instant/offset date-time string, Hex = exactly 64 lowercase hexadecimal characters. A suffix ? on a **type** permits null. Optional request fields may be omitted. Treat nullable response fields defensively when absent. Primary source and test groups are indexed below.

| Method and path | Access · policy | Inputs → success | Effect / special handling | Evidence |
|---|---|---|---|---|
| GET /actuator/health | Public · R | none → 200 Health when UP | Status only; handle unhealthy HTTP status (e.g. 503), no component discovery. | A |
| POST /auth/register | Public · M | Register → 201 User | Creates account; duplicate email 409. Success leads to login. | A |
| POST /auth/login | Public · M | Login → 200 Token | Credential verification and token issue, no-store. Do not auto-resubmit. | A |
| GET /auth/me | Account · R | none → 200 User | Current account, no-store. Bind response to the initiating session. | A |
| POST /repositories | Account · M | Create → 201 Repo | Locally creates unverified GitHub metadata. Private=true rejected (400); global GitHub ID/full-name uniqueness gives 409. Outside normal import workflow. | B |
| GET /repositories | Owner · R | none → 200 Repo[] | Only caller's repositories, no upstream check, pagination or promised order. | B |
| GET /repositories/{id} | Owner · R | none → 200 Repo | Stored metadata, no upstream check. | B |
| POST /github/repositories/import | Account · M | Import → 201 Repo | Anonymous GitHub metadata lookup, then local create for the account. Private or duplicate subject to create checks. | B |
| GET /github/repositories/{owner}/{repositoryName} | Public source · U | segments → 200 UpstreamRepo | Requires an already-owned repository before upstream lookup. Never use as import preflight. Owner here is the GitHub login. | C |
| GET /github/repositories/{owner}/{repositoryName}/contents | Public source · U | none → 200 Entry[] | Immediate root entries on upstream default branch (fallback main). | C |
| GET /github/repositories/{owner}/{repositoryName}/contents/{*path} | Public source · U | safe relative path → 200 Entry[] | Immediate children or one file's metadata. File detail performs a bounded blob check; response contains no file body. | C |
| GET /github/repositories/{owner}/{repositoryName}/tree | Public source · U | optional query branch=main → 200 Tree | Filtered recursive metadata; send stored defaultBranch when appropriate. No Git refs listing. | C |
| POST /repositories/{repositoryId}/files/discover | Public source · U | none → 200 Discovered[] | Live discovery of new, modified and unchanged candidates; pending SHA is transient. Does not publish or download an entire repository. | C |
| POST /indexing/repositories/{repositoryId} | Owner · M | none → 202 Job | Persists new PENDING job, counters zero. Does not schedule background execution. | D |
| POST /indexing/jobs/{jobId}/execute | Owner then public source during execution · M | none → 200 Job on success | Claims PENDING synchronously, begins writer epoch, reads tree/blobs, embeds changes, publishes each file and fences deletion. Already claimed 409. Failure after claim records FAILED and rethrows; inspect job. | D |
| GET /indexing/jobs/{jobId} | Owner · R | none → 200 Job | Poll this ID after execution starts or transport is interrupted. | D |
| GET /indexing/repositories/{repositoryId}/jobs | Owner · R | none → 200 Job[] | Stored jobs ordered newest created first. Use to reconcile uncertain start; never auto-create another. | D |
| POST /files/{repositoryFileId}/chunks | Public source via file · M | none → 200 {repositoryFileId:Uid,chunksCreated:I} | Rebuilds verified cached file, replaces chunks and embeddings. Requires a persisted file ID. | E |
| POST /repositories/{repositoryId}/chunks | Public source · M | none → 200 {repositoryId:Uid,chunksCreated:I} | Rebuilds eligible files, embedding provider work, fenced per-file publication. | E |
| POST /repositories/{repositoryId}/java-upgrade | Public source · U for preview, M for apply | optional query dryRun=true → 200 Preview[] | Preview plans eligible outdated Java; false prepares embeddings and publishes. Never replay apply. | E |
| POST /chunks/{chunkId}/embedding | Public source via chunk · M | none → 200 {embeddingId:Uid,codeChunkId:Uid,model:S,dimensions:I} | Embeds a stored chunk. Search DTOs hide chunk IDs; do not invent selectors or expose a per-hit button. | E |
| POST /repositories/{repositoryId}/embeddings | Public source · M | none → 200 {repositoryId:Uid,embeddingsGenerated:I} | Provider-backed repository embedding maintenance. | E |
| POST /repositories/{repositoryId}/search | Public source · U | **query parameters** query, type=keyword, limit=10 → 200 Ranked[] or Vector[] | No JSON body. Keyword still checks current GitHub identity. Semantic/hybrid can embed query. No result paging. | F |
| POST /repositories/{repositoryId}/chat | Public source · U | {question:S} → 200 Chat | Retrieval/embedding and optional generation. Single turn, unstreamed. | F |
| GET /repositories/{id}/dependencies | Public source · U | graph query below → 200 Exploration | Rebuilds authorized stored graph, public metadata verification on each request. | G |
| POST /repositories/{id}/impact-analysis | Public source · U | ImpactRequest → 200 Impact | Read-only POST, same snapshot pipeline, bounded reverse traversal. | G |

## Payloads and edge cases

**A · Authentication.** Register = {displayName:S,email:S,password:S}; Login = {email:S,password:S}. Registration strips display name, requires nonblank and at most 100 UTF-16 units. Email on both strips surrounding Unicode whitespace and lowercases ASCII input; max 254, ASCII dot-atom local part 1–64, no empty atom, domain with at least two labels of 1–63 ASCII alphanumeric/hyphen characters, no leading/trailing hyphens. Mirror EmailNormalizer.FORMAT for parity. Passwords preserve original whitespace. Both reject NUL, malformed Unicode, empty or >72 UTF-8 bytes. Registration additionally requires ≥15 Unicode code points and a non-whitespace/non-space character. Login must allow older shorter valid inputs. Use TextEncoder for bytes after checking well-formed surrogate pairs. User = {id:Uid,displayName:S,email:S,role:"USER",createdAt:Date}; Token = {accessToken:S,tokenType:"Bearer",expiresIn:I} in seconds (900). Health = {status:S}; handle statuses other than UP.

**B · Repository records.** Create = {githubId:I,owner:S,name:S,fullName:S,defaultBranch:S?,description:S?,htmlUrl:S?,privateRepository:B}. Required githubId and nonblank owner/name (≤255 each), fullName ≤511, optional defaultBranch ≤255. Omitted primitive privateRepository defaults false; send false. No client owner-user ID or role. Repo has those same fields plus id:Uid, createdAt:Date, updatedAt:Date. BIGINT GitHub IDs arrive as JSON numbers; reject unsafe JS integers on manual creation. Use local UUIDs for navigation. Import = {owner:S,repositoryName:S}, both nonblank. Import cannot independently duplicate the same upstream repository for a second user under V6. Do not use a conflict to identify its owner.

**Import sequence.** Parse the GitHub URL or owner/name locally, obtain explicit confirmation, then POST the parsed pair to import. Navigate with the local UUID from the 201 response before requesting owned metadata. A generic 409 ends the attempt. No direct GitHub request or fallback POST to /repositories.

**C · GitHub and discovery.** UpstreamRepo = {id:I,name:S,full_name:S,description:S?,html_url:S?,default_branch:S?,private:B,owner:{login:S}}. Wire keys differ from Repo. Treat missing upstream metadata as unavailable. Entry = {name:S,path:S,sha:S,type:"dir"|"file",size:I?,download_url:null,html_url:null}. Tree = {sha:S,tree:[{path:S,mode:"040000"|"100644"|"100755",type:"tree"|"blob",size:I?,sha:S,url:null}],truncated:false}; sizes may be null on directories. The server refuses an uninspectable/truncated tree. Encode path segments separately, reject absolute/traversal paths, controls, backslashes and residual encoded octets; server also rejects sensitive paths, symlinks and submodules. Discovered = {id:Uid?,repositoryId:Uid,path:S,fileName:S,extension:S?,language:S?,githubSha:S?,pendingGithubSha:S?,fileSizeBytes:I?}. New candidates can lack a local ID/committed SHA. Discovery and directory listing are metadata, not grants to fetch source elsewhere.

**D/E · Jobs and maintenance.** Job = {id:Uid,repositoryId:Uid,status:"PENDING"|"RUNNING"|"COMPLETED"|"FAILED",totalFiles:I,processedFiles:I,totalChunks:I,processedChunks:I,errorMessage:S?,startedAt:Date?,completedAt:Date?,createdAt:Date}. Error text is null or "Indexing failed". COMPLETED and FAILED are terminal. RUNNING can persist after interruption; there is no cancel/resume/recovery endpoint. Completion counts processed changed files, while totalFiles includes discovery inventory. Do not require their equality or fabricate percent complete. Polling a PENDING job does not execute it. Source = committed per-file publication; a later job failure does not undo earlier successful files. Preview = {fileId:Uid,path:S,sha:S?,outcome:"UNVERIFIED_SOURCE"|"EMPTY"|"FIXED"|"JAVA_FALLBACK"|"JAVA_SYNTAX",candidateChunks:I}. Unsafe inputs can be omitted entirely.

**Phase 11 controls.** A full index update uses job creation, explicit execution and monitoring. Show persisted status and file/chunk counters separately. Never use processedFiles / totalFiles for overall progress. Use indeterminate progress when needed. COMPLETED makes no claim about rebuilding every file, complete upstream coverage or current synchronization. Java upgrade preview is optional with approval. Apply, chunk rebuilds and embedding refreshes are deferred pending separate approval. A chunk-level action also needs an authorized persisted selector.

**F · Search and chat.** Nonblank trimmed query ≤500 UTF-16 units, type keyword/semantic/hybrid (case-insensitive), limit 1–50. Use URLSearchParams on the API request only. The server applies source policy to the original text and filters results; fewer than limit is valid. Common hit fields = {filePath:S,fileName:S,chunkIndex:I,startLine:I?,endLine:I?,content:S}. Known ranges are one-based inclusive. Omit the line label when the range is unavailable. Ranked adds {score:N,keywordScore:N?,semanticScore:N?}; keyword returns keywordScore with null semanticScore, hybrid may lack either component. Vector adds **only** {cosineDistance:N}, with smaller distance closer. Keep server order; select the decoder from the submitted mode. No common score, internal ranking flags, chunk UUID or repository UUID in either payload. Do not reconstruct full files from hits.

Chat question is nonblank and ≤4,000 UTF-16 units before trimming. Retrieval uses at most the first 500 units, avoiding a split surrogate. Chat = {answer:S,sources:[{filePath:S,startLine:I?,endLine:I?,sourceId:S}]}. Canonical citations are `[S1]`, `[S2]`, etc. IDs belong to one answer and its supplied context. Recognized invalid markers become `(unverified source)`. Resolve only exact tokens whose IDs appear in that response. Sources are supplied evidence and can include entries the answer did not cite; membership does not establish factual correctness. Empty evidence or withheld unsafe generation can return 200 with a fixed answer and empty sources. No history/session ID, streaming, persistent citation lookup or provider key belongs in this flow.

**G · Graph and impact.** GET accepts view=SYMBOL (or FILE), direction=FORWARD (or REVERSE), optional node and snapshot (both together), optional kind, includeHeuristic=false and limit=128 (1–256 for both nodes and occurrence entries). POST body = {snapshot:Hex,node:Hex,maxDepth?:I,includeHeuristic?:B}; defaults 6 and false; depth 1–12. Unknown body fields rejected. Use exact uppercase enum spellings. The server chooses impact traversal from seed kind. No text selector or fuzzy overload fallback.

```text
Span = {line:I,column:I,endLine:I,endColumn:I}   // inclusive, one-based
Node = {id:Hex,kind:Kind,qualified:S,path:S,range:Span}
Step = {from:Hex,to:Hex,kind:Relation,contribution:Relation,confidence:Confidence,
        reason:Reason,path:S,range:Span}
Coverage = {scope:"STORED_JAVA",status:"COMPLETE"|"EMPTY"|"INCOMPLETE",
            bindingsAvailable:B,declarations:I,resolved:I,unresolved:I,limitations:S[]}
Exploration = {snapshot:Hex,view:"FILE"|"SYMBOL",nodes:Node[],edges:Step[],coverage:Coverage,limited:B}
Dependent = {node:Node,distance:I,confidence:Confidence,path:Step[]}
Impact = {snapshot:Hex,seed:Node,direct:Dependent[],indirect:Dependent[],
          relatedFiles:S[],coverage:Coverage,status:TraversalStatus}
```

Graph DTO fields above are non-null. Kind = FILE, CLASS, INTERFACE, RECORD, ENUM, ANNOTATION, METHOD, CONSTRUCTOR. Relation = IMPORTS, EXTENDS, IMPLEMENTS, CALLS, USES, DEPENDS_ON. Returned edges and paths carry CONFIRMED or HEURISTIC. UNRESOLVED has a count, no edge. Emitted binding reasons are EXACT_TYPE, EXPLICIT_STATIC_IMPORT, EXACT_ZERO_ARGUMENT_CALL or UNCHECKED_ARGUMENT_TYPES. Coverage limitations are empty or contain UNSUPPORTED_JAVA or STORED_INPUT_INCOMPLETE. Any incomplete input disables all bindings. COMPLETE concerns stored candidates; unresolved external references can remain. File summaries expose DEPENDS_ON and the original contributing kind and range. Group repeated call sites without losing evidence or mixing confidence. Every exploration edge's endpoints are represented; limited=true signals omitted output, with no continuation token.

TraversalStatus = EXHAUSTED, DEPTH_LIMIT, WORK_LIMIT, RESPONSE_LIMIT or INCOMPLETE. BFS follows incoming edges. A witness reads dependent → dependency → seed and has minimum distance under the chosen filters. Its confidence describes that witness only. The seed is excluded; relatedFiles lists files of reached nodes. Per-request ceilings are 257 visited, 4,096 examined evidence, 128 reported dependents/paths and 512 total witness steps. A 409 on a graph selection means stale snapshot: drop selection, reload overview deliberately and require reselection. A valid unavailable ID yields concealed 404, malformed ID 400, build limit 413, unsafe derived display metadata 422. Reducing display limit cannot fix an input-build 413. Unknown statuses should display a generic limitation.

## Implementation evidence

Java paths below are relative to `backend/src/main/java/com/codecommitai/`, tests under the corresponding `backend/src/test/java/` tree. Controllers and DTOs establish field names; service and security tests establish reachability and side effects.

| Group | Sources reviewed | Contract evidence |
|---|---|---|
| A | auth/controller/AuthController, auth/dto/{RegisterRequest,LoginRequest,UserResponse,LoginResponse}, auth/validation/{EmailNormalizer,PasswordPolicy}, auth/config/ApiSecurityConfiguration, auth/security/{SecurityErrorHandler,AccountJwtAuthenticationConverter}, exception/{GlobalExceptionHandler,ApiErrorResponse} | ApiSecurityTest, AuthControllerTest, AuthenticationIntegrationTest, RegistrationIntegrationTest |
| B | repository/controller/RepositoryController, repository/dto/{CreateRepositoryRequest,RepositoryResponse}, repository/service/{RepositoryService,RepositoryOwnershipService,PublicRepositoryAccess}, github/dto/ImportRepositoryRequest | OwnedRepositoryApiIntegrationTest, RepositoryIsolationIntegrationTest, GitHubOwnershipTest |
| C | github/controller/GitHubController, github/dto/{GitHubRepositoryResponse,GitHubContentResponse,GitHubTreeResponse}, github/service/GitHubService, github/client/GitHubClient, repository/controller/RepositoryFileController, repository/service/RepositoryFileService, security/source/SensitiveSourcePolicy | OwnedRepositoryApiIntegrationTest, GitHubClientCredentialBoundaryTest, SensitiveSourcePolicyTest |
| D/E | indexing/controller/IndexingController, indexing/dto/IndexingJobResponse, indexing/service/{IndexingService,IndexingJobStateService,RepositoryWriter}, codechunk/controller/CodeChunkController, codechunk/service/{IndexMaintenance,FilePublication}, embedding/controller/EmbeddingController, repository/service/OwnedRepositoryOperations | OwnedRepositoryApiIntegrationTest, AtomicIndexingTest |
| F | search/controller/SearchController, search/service/{AuthorizedSearchService,KeywordSearchService,SemanticSearchService,HybridSearchService}, search/dto/SearchResult, embedding/dto/VectorSearchResult, ai/controller/ChatController, ai/dto/{ChatRequest,ChatResponse,SourceReference}, ai/service/{ChatService,CodebasePromptBuilder}, security/source/StoredEvidencePolicy | SearchControllerTest, SearchChatSecurityIntegrationTest, ChatControllerHttpTest, ChatServiceTest, CodebasePromptBuilderTest |
| G | analysis/api/{RepositoryAnalysisController,RepositoryAnalysisService,AnalysisSnapshot,AnalysisView,ImpactTraversal}, analysis/dependency/DependencyGraph | AnalysisSnapshotTest, RepositoryAnalysisServiceTest, ImpactTraversalTest, OwnedRepositoryApiIntegrationTest |

**Unavailable.** No repository edit/delete, public repository search, raw-source reader, active file/chunk list, global vector search, citation resolver, streaming chat, server-side conversation history, progress events, job cancellation or repository-wide immutable revision. The legacy files/download controller is denied by security. No refresh, password reset or logout API exists. Keep those affordances out of the SPA.

## Synthetic wire fixtures

Each label selects one fixture. Send or decode its value alone. Repository and job list responses wrap the corresponding object in an array; job detail uses the start/execute shape. Search examples use `?query=Example&type=keyword&limit=10` with the selected mode substituted. Example token is inert. Each group illustrates an independent request scenario.

```json
{
  "register.request": {"displayName":"Reader","email":"reader@example.invalid","password":"synthetic fixture only"},
  "login.request": {"email":"reader@example.invalid","password":"synthetic fixture only"},
  "login.response": {"accessToken":"fixture-only","tokenType":"Bearer","expiresIn":900},
  "register-or-me.response": {"id":"00000000-0000-4000-8000-000000000001","displayName":"Reader","email":"reader@example.invalid","role":"USER","createdAt":"2026-01-01T00:00:00Z"},
  "health.response": {"status":"UP"},
  "concealed.error": {"timestamp":"2026-01-01T00:00:00Z","status":404,"error":"Not Found","message":"Resource not found","validationErrors":null}
}
```

```json
{
  "create.request": {"githubId":42,"owner":"sample","name":"demo","fullName":"sample/demo","defaultBranch":"main","description":null,"htmlUrl":null,"privateRepository":false},
  "import.request": {"owner":"sample","repositoryName":"demo"},
  "repository.response": {"id":"00000000-0000-4000-8000-000000000002","githubId":42,"owner":"sample","name":"demo","fullName":"sample/demo","defaultBranch":"main","description":null,"htmlUrl":null,"privateRepository":false,"createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"},
  "upstream.response": {"id":42,"name":"demo","full_name":"sample/demo","description":null,"html_url":"https://example.invalid/sample/demo","default_branch":"main","private":false,"owner":{"login":"sample"}},
  "contents.response": [{"name":"Example.java","path":"src/Example.java","sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","type":"file","size":16,"download_url":null,"html_url":null}],
  "tree.response": {"sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","tree":[{"path":"src/Example.java","mode":"100644","type":"blob","size":16,"sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","url":null}],"truncated":false},
  "discover.response": [{"id":null,"repositoryId":"00000000-0000-4000-8000-000000000002","path":"src/Example.java","fileName":"Example.java","extension":"java","language":"Java","githubSha":null,"pendingGithubSha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","fileSizeBytes":16}]
}
```

```json
{
  "start.response": {"id":"00000000-0000-4000-8000-000000000003","repositoryId":"00000000-0000-4000-8000-000000000002","status":"PENDING","totalFiles":0,"processedFiles":0,"totalChunks":0,"processedChunks":0,"errorMessage":null,"startedAt":null,"completedAt":null,"createdAt":"2026-01-01T00:00:00Z"},
  "execute.response": {"id":"00000000-0000-4000-8000-000000000003","repositoryId":"00000000-0000-4000-8000-000000000002","status":"COMPLETED","totalFiles":8,"processedFiles":2,"totalChunks":3,"processedChunks":3,"errorMessage":null,"startedAt":"2026-01-01T00:00:00Z","completedAt":"2026-01-01T00:00:00Z","createdAt":"2026-01-01T00:00:00Z"},
  "fileChunks.response": {"repositoryFileId":"00000000-0000-4000-8000-000000000004","chunksCreated":1},
  "repositoryChunks.response": {"repositoryId":"00000000-0000-4000-8000-000000000002","chunksCreated":1},
  "upgrade.response": [{"fileId":"00000000-0000-4000-8000-000000000004","path":"src/Example.java","sha":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","outcome":"JAVA_SYNTAX","candidateChunks":1}],
  "chunkEmbedding.response": {"embeddingId":"00000000-0000-4000-8000-000000000005","codeChunkId":"00000000-0000-4000-8000-000000000006","model":"fixture-model","dimensions":768},
  "repositoryEmbeddings.response": {"repositoryId":"00000000-0000-4000-8000-000000000002","embeddingsGenerated":1}
}
```

```json
{
  "keyword.response": [{"filePath":"src/Example.java","fileName":"Example.java","chunkIndex":0,"startLine":1,"endLine":1,"content":"class Example {}","score":0.5,"keywordScore":0.5,"semanticScore":null}],
  "hybrid.response": [{"filePath":"src/Example.java","fileName":"Example.java","chunkIndex":0,"startLine":1,"endLine":1,"content":"class Example {}","score":0.7,"keywordScore":0.5,"semanticScore":0.9}],
  "semantic.response": [{"filePath":"src/Example.java","fileName":"Example.java","chunkIndex":0,"startLine":1,"endLine":1,"content":"class Example {}","cosineDistance":0.1}],
  "chat.request": {"question":"Which class is declared?"},
  "chat.response": {"answer":"Example is declared here [S1].","sources":[{"filePath":"src/Example.java","startLine":1,"endLine":1,"sourceId":"S1"}]}
}
```

```json
{
  "exploration.response": {"snapshot":"cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc","view":"SYMBOL","nodes":[{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","kind":"CLASS","qualified":"Example","path":"src/Example.java","range":{"line":1,"column":1,"endLine":1,"endColumn":29}},{"id":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","kind":"CLASS","qualified":"Base","path":"src/Base.java","range":{"line":1,"column":1,"endLine":1,"endColumn":16}}],"edges":[{"from":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","to":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","kind":"EXTENDS","contribution":"EXTENDS","confidence":"CONFIRMED","reason":"EXACT_TYPE","path":"src/Example.java","range":{"line":1,"column":23,"endLine":1,"endColumn":26}}],"coverage":{"scope":"STORED_JAVA","status":"COMPLETE","bindingsAvailable":true,"declarations":4,"resolved":1,"unresolved":0,"limitations":[]},"limited":false},
  "impact.request": {"snapshot":"cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc","node":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","maxDepth":2,"includeHeuristic":false},
  "impact.response": {"snapshot":"cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc","seed":{"id":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","kind":"CLASS","qualified":"Base","path":"src/Base.java","range":{"line":1,"column":1,"endLine":1,"endColumn":16}},"direct":[{"node":{"id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","kind":"CLASS","qualified":"Example","path":"src/Example.java","range":{"line":1,"column":1,"endLine":1,"endColumn":29}},"distance":1,"confidence":"CONFIRMED","path":[{"from":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","to":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","kind":"EXTENDS","contribution":"EXTENDS","confidence":"CONFIRMED","reason":"EXACT_TYPE","path":"src/Example.java","range":{"line":1,"column":23,"endLine":1,"endColumn":26}}]}],"indirect":[],"relatedFiles":["src/Example.java"],"coverage":{"scope":"STORED_JAVA","status":"COMPLETE","bindingsAvailable":true,"declarations":4,"resolved":1,"unresolved":0,"limitations":[]},"status":"EXHAUSTED"}
}
```

### P11.2.5 source clarifications

The impact request DTO applies default values when either optional option is explicitly null. The existing Spring Security firewall rejects encoded percent and semicolon in the path before controller-level source checks. The typed operation inventory records both findings and the offline evidence. [Frontend API client](FRONTEND_API_CLIENT.md#source-clarifications-and-scope)

Search request validation uses the Java trim boundary for the 500 UTF-16 unit limit and rejects empty normalized text. The backend screens the original input for NUL and malformed Unicode. The frontend rejects those encodings before query serialization and forwards the original text for valid requests.
