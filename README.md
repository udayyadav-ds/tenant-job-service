# tenant-job-service

Multi-tenant job API: each tenant sees only its own jobs, submissions are rate-limited per tenant, and background jobs retry with backoff before landing in a dead-letter list.

## How each part works
| Part | Solution | Where |
|---|---|---|
| Tenant isolation | `X-Tenant-Id` filter binds the tenant to the request thread (`ThreadLocal`); every service call reads it and every query filters by it; another tenant's job id returns 404 | `TenantFilter`, `TenantContext`, `JobService` |
| Rate limiting | Sliding-window log per tenant, 429 + `Retry-After` | `SlidingWindowRateLimiter`, `JobController` |
| Retries | Exponential backoff 1s, 2s, 4s ... capped at 60s | `Backoff`, `JobWorker` |
| Dead-letter | After max attempts the job is parked as DEAD; `GET /api/jobs/dead` lists them | `JobWorker`, `JobService.deadLetters` |
| N+1 | Naive listing issues 1 + N queries; `join fetch` does it in 1; the test measures both with Hibernate statistics | `JobRepository`, `JobFlowTests` |

## Try it
```
mvn spring-boot:run
curl -s -X POST localhost:8080/api/jobs -H 'X-Tenant-Id: acme' -H 'Content-Type: application/json' -d '{"type":"flaky","payload":"hi"}'
curl -s localhost:8080/api/jobs -H 'X-Tenant-Id: acme'      # watch attempts climb, then SUCCEEDED
curl -s -X POST localhost:8080/api/jobs -H 'X-Tenant-Id: acme' -H 'Content-Type: application/json' -d '{"type":"poison"}'
curl -s localhost:8080/api/jobs/dead -H 'X-Tenant-Id: acme' # appears after 4 failed attempts
```
Job types: `echo` (succeeds), `flaky` (fails twice then succeeds), `poison` (always fails).

## Known limits (good interview answers)
- Isolation is enforced by convention in the service layer. A stronger design uses Hibernate's `@TenantId` or database row-level security.
- The rate limiter is in-memory, so it limits one instance; several instances would need Redis.
- One worker only; several would need `SELECT ... FOR UPDATE SKIP LOCKED` to claim jobs.
