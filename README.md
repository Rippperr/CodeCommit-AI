# CodeCommit AI

CodeCommit AI is a Java 21 and Spring Boot backend for indexing GitHub repositories, searching source code, and answering questions with cited source excerpts. It uses PostgreSQL with pgvector, Flyway, and Gemini.

## Registration

`POST /api/v1/auth/register` accepts a JSON object with `displayName`, `email`, and `password`. Success returns HTTP **201** with `id`, `displayName`, `email`, `role`, and `createdAt`. Invalid requests return **400**, duplicate registration returns **409**, and unexpected failures return a sanitized **500**.

Registration strips surrounding email whitespace and lowercases conventional ASCII addresses. Passwords must contain at least 15 Unicode code points and fit within 72 UTF-8 bytes. BCrypt cost 12 hashes the original password before the database write. Production cost benchmarking and login rate limiting remain pending.

V5 adds the `users` table in source. Fresh and populated upgrade paths have been verified only in disposable PostgreSQL. The recorded development schema is V3.

C2 registration and persistence are accepted for local development. The offline checks passed 6 targeted integration tests and 219 tests in the clean backend suite. Login, JWT authentication, and repository ownership authorization are planned. Keep the backend private pending those controls. See the [architecture](docs/ARCHITECTURE.md) and [development plan](docs/DEVELOPMENT_PLAN.md) for implementation details, test commands, and remaining acceptance tasks.
