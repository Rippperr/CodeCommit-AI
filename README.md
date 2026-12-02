# CodeCommit AI

CodeCommit AI is a Java 21 and Spring Boot backend for indexing GitHub repositories, searching source code, and answering questions with cited source excerpts. It uses PostgreSQL with pgvector, Flyway, and Gemini.

## Java dependency analysis

The backend also serves dependency and impact analysis over an owner's stored Java publications. Start with `GET /api/v1/repositories/{id}/dependencies`, then send its snapshot and a node ID to `POST /api/v1/repositories/{id}/impact-analysis`. Both routes require a bearer token and a currently public repository. [Analysis contracts and limits](docs/ARCHITECTURE.md#authorized-stored-java-analysis)

Offline backend acceptance passed 402 clean tests. The local benchmark measured graph construction and impact traversal separately on 25, 100 and 500 synthetic Java files. Integrated runtime qualification and public deployment remain pending. [Phase 10 acceptance and measurements](docs/DEPENDENCY_ANALYSIS_ACCEPTANCE_REPORT.md)

## Frontend planning

Phase 11 starts with the proposed [SPA architecture](docs/FRONTEND_ARCHITECTURE.md), the [implemented HTTP contracts](docs/FRONTEND_API_CONTRACTS.md) and the [frontend delivery plan](docs/FRONTEND_DEVELOPMENT_PLAN.md).

## Registration

`POST /api/v1/auth/register` accepts a JSON object with `displayName`, `email`, and `password`. Success returns HTTP **201** with `id`, `displayName`, `email`, `role`, and `createdAt`. Invalid requests return **400**, duplicate registration returns **409**, and unexpected failures return a sanitized **500**.

Registration strips surrounding email whitespace and lowercases conventional ASCII addresses. Passwords must contain at least 15 Unicode code points and fit within 72 UTF-8 bytes. BCrypt cost 12 hashes the original password before the database write. Production cost benchmarking and login rate limiting remain pending.

V5 adds the `users` table in source. Fresh and populated upgrade paths have been verified only in disposable PostgreSQL. The recorded development schema is V3.

C2 registration and persistence are accepted for local development. The offline checks passed 6 targeted integration tests and 219 tests in the clean backend suite.

## Internal credential authentication

C3 is complete for local development. Spring Security Core and Crypto 7.0.7 verify credentials internally using the existing BCrypt cost-12 encoder. The login request uses registration's email normalization and a separate password policy for verification. Successful authentication returns only the internal user ID, normalized email, and trusted role.

Offline verification passed 5 new login DTO tests, 10 standalone authentication tests, 3 disposable PostgreSQL authentication tests, and 237 tests in the clean backend suite. All reported zero failures, errors, or skips. The development database was untouched and remains at the recorded V3 checkpoint.

## Login and access tokens

`POST /api/v1/auth/login` accepts a JSON object with `email` and `password`. Successful authentication returns HTTP **200** with `accessToken`, `tokenType` (`Bearer`), and `expiresIn` (`900` seconds), plus `Cache-Control: no-store`. Invalid input returns **400**. Wrong passwords, unknown users, and disabled accounts receive the same generic **401**. Unexpected failures return a sanitized **500**.

Supply `JWT_SECRET_BASE64` through a secret manager or a private runtime environment. Generate at least 32 bytes with a cryptographically secure random source before Base64 encoding. Base64 changes the representation and adds no entropy. Production startup requires a valid key. Keep keys, passwords, hashes, and tokens out of logs and version control.

C4 verification passed **53 targeted checks** across the JWT, controller, and shared handler suites, **2** disposable PostgreSQL login tests, and **280** tests in the clean offline backend regression.

## Bearer authentication and API access

C5 enables Spring Security's stateless OAuth2 Resource Server and reuses the C4 JWT decoder. Public routes are `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, and `GET /actuator/health` (status only). `GET /api/v1/auth/me` requires an `Authorization: Bearer <access-token>` header. It returns `id`, `displayName`, `email`, `role`, and `createdAt` with `Cache-Control: no-store`. Each bearer request checks the current account by UUID. Authentication errors return sanitized JSON and a Bearer challenge. Authenticated requests to forbidden routes return JSON 403.

`CORS_ALLOWED_ORIGINS` takes a comma-separated list of explicit, trusted frontend origins. The default is `http://localhost:5173`. CORS allows GET and POST with Authorization and Content-Type and handles browser preflight without credentialed cookies. The API uses explicit bearer headers, so CSRF protection is disabled for this configuration. Revisit that decision if browser cookie authentication is introduced.

C7 enables the exact authenticated repository, GitHub, file discovery, chunk, indexing, embedding, search, and chat routes in the [API authorization matrix](docs/ARCHITECTURE.md#c7-authorization-inventory). The service layer verifies repository ownership through persisted relationships. Foreign, missing, and unassigned resources give the same 404. Global vector search and direct file download are retired. Unlisted methods and paths remain denied.

C8 adds local sensitive-file and credential checks for indexing, cached retrieval, direct GitHub metadata, and Gemini inputs and outputs. The pre-commit clean offline backend suite passed 378 tests with zero failures, errors, or skips. Configure secrets outside Git using the [environment template](.env.example). Existing databases and backups require separately approved review. [Sensitive-source policy and provider data flow](docs/SENSITIVE_SOURCE_POLICY.md)

Milestone C passed backend implementation acceptance in C9. The final clean offline suite passed **381 tests**, with zero failures, errors, or skips. Public deployment remains blocked, including current dependency advisory verification, operational controls, provider review, and frontend integration. [Security acceptance report](docs/SECURITY_ACCEPTANCE_REPORT.md)

Search, chat, and cached-source maintenance require a current anonymous GitHub check of public visibility and repository identity. Keyword, semantic, and hybrid retrieval scope candidates in PostgreSQL before ranking and limiting. Chat checks retrieval and neighbor scope before building the prompt and returns citations from the evidence it actually supplied to the model. Existing global GitHub uniqueness still prevents two accounts from independently importing the same repository.

V6 adds nullable repository ownership and was verified in disposable PostgreSQL. C7 passed 332 tests in the clean offline backend suite, with zero failures, errors, or skips. The recorded development schema remains V3. Legacy ownership requires an explicitly approved backfill before the gated V7 constraint transition. Public deployment remains blocked. Refresh tokens, individual token revocation, production BCrypt benchmarking, and login and registration rate limiting remain pending. See the [architecture](docs/ARCHITECTURE.md) and [development plan](docs/DEVELOPMENT_PLAN.md) for details and verification.
