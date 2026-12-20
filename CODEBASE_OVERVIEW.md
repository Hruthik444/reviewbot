# ReviewBot Codebase Overview & Architecture

`reviewbot` is a Spring Boot (Java 25, Maven) backend service that receives GitHub Pull Request webhook events, authenticates as a GitHub App, fetches and filters changed PR files, and persists review jobs and file diffs in PostgreSQL.

---

## 1. High-Level Working Flow

1. **Application Startup (`ReviewbotApplication.java`)**
   - Boots Spring Boot with `@SpringBootApplication` and enables async execution via `@EnableAsync`.
   - Connects to PostgreSQL (`jdbc:postgresql://localhost:5432/reviewbot_db`) and runs Flyway migrations (`V1__init.sql` and `V2__create_pull_request_file_table.sql`).

2. **Webhook Ingestion (`WebhookController.java`)**
   - Listens on `POST /api/webhooks/github` (server port `8080`).
   - **Signature Verification:** Validates the `X-Hub-Signature-256` header against the raw payload bytes using `SignatureVerifier` (`HmacSHA256` with `${github.webhook.secret}` and constant-time `MessageDigest.isEqual`). Returns `401 UNAUTHORIZED` if invalid.
   - **Header Validation:** Requires `X-GitHub-Event` and non-blank `X-GitHub-Delivery`; returns `400 BAD REQUEST` if missing.
   - **Event & Action Filtering:** Ignores events other than `"pull_request"` (`200 OK` `"Event ignored"`), and only processes PR actions `"opened"`, `"synchronize"`, or `"reopened"` (`200 OK` `"Pull request action ignored"` for others).
   - **Idempotency / Deduplication:** Checks `reviewJobRepository.existsByDeliveryId(deliveryId)` (and catches `DataIntegrityViolationException` on the unique `delivery_id` column) so duplicate webhook deliveries return `200 OK` `"Duplicate delivery ignored"`.
   - **Payload Extraction & Job Creation:** Parses JSON using Jackson (`tools.jackson.databind.ObjectMapper`), extracts `repository.full_name`, `pull_request.number`, `pull_request.head.sha`, and `installation.id`, validates them, saves a `ReviewJob` (default status `"PENDING"`) via `saveAndFlush`, triggers `reviewJobProcessor.processAsync(job)`, and immediately returns `200 OK` `"Review job created"`.

3. **Asynchronous PR File Processing (`ReviewJobProcessor.java`)**
   - Runs off the HTTP request thread via `@Async`.
   - Validates `job.getInstallationId()` is non-null and splits `job.getRepoFullName()` into `owner` and `repo`.
   - Requests a GitHub App installation access token from `GitHubClient.getInstallationToken(installationId)`.
   - Fetches all changed files on the PR across pages via `GitHubClient.listPullRequestFiles(...)`.
   - Filters the file list using `FileFilter.filter(...)`.
   - Maps each remaining `PrFile` record to a `PullRequestFile` JPA entity linked to `ReviewJob` and persists them via `pullRequestFileRepository.saveAll(entities)`. Errors are caught and logged without updating `ReviewJob.status`.

---

## 2. APIs Used & How They Work

### Inbound HTTP API (Exposed by `reviewbot`)

| Method & Path | Headers / Body | Behavior & Responses |
| --- | --- | --- |
| `POST /api/webhooks/github` | Body: raw JSON `byte[]`<br>Headers: `X-Hub-Signature-256`, `X-GitHub-Event`, `X-GitHub-Delivery` | Verifies HMAC-SHA256 signature (`401` on failure), checks headers (`400` if missing), filters to `pull_request` (`opened`, `synchronize`, `reopened`), deduplicates by `deliveryId`, creates a `ReviewJob`, starts async processing, and returns `200` (`"Review job created"` or ignore messages). |
| `GET /actuator/health` | None | Exposed via Spring Boot Actuator (`management.endpoints.web.exposure.include=health`, `management.endpoint.health.show-details=always`). |

### Outbound GitHub REST APIs (Called in `GitHubClient.java`)

`GitHubClient` uses `java.net.http.HttpClient` with `Accept: application/vnd.github+json` and `X-GitHub-Api-Version: 2022-11-28`:

1. **Create Installation Access Token**
   - **Endpoint:** `POST https://api.github.com/app/installations/{installationId}/access_tokens`
   - **Authentication:** `Authorization: Bearer <GitHub App JWT>`
   - **How JWT is built (`createJwt` / `loadPrivateKey`):** Reads an RSA private key from `${github.app.private-key-path}`, strips PEM headers/whitespace, wraps PKCS#1 bytes into a PKCS#8 `PrivateKey` via `KeyFactory.getInstance("RSA")`, and signs a JWT (`io.jsonwebtoken` / `jjwt`) with `RS256`, `issuer = ${github.app.id}`, `issuedAt = now - 60s`, and `expiration = now + 540s` (9 minutes).
   - **Caching (`tokenCache`):** Caches `CachedToken(token, expiresAt)` in a `ConcurrentHashMap<Long, CachedToken>` per `installationId` and reuses it while `expiresAt` is more than 300 seconds (5 minutes) in the future. Expects HTTP `201` and parses `token` and `expires_at`.

2. **List Pull Request Files**
   - **Endpoint:** `GET https://api.github.com/repos/{owner}/{repo}/pulls/{prNumber}/files?per_page=100&page={page}`
   - **Authentication:** `Authorization: Bearer <installationToken>`
   - **Pagination & Mapping:** Loops starting at `page = 1` until the returned JSON array is empty or non-array, mapping each item (`filename`, `status`, `additions`, `deletions`, `patch`) into a `PrFile` record. Expects HTTP `200`.

### Filtering Rules (`FileFilter.java`)

`FileFilter.filter(List<PrFile>)` keeps a file only if all of the following hold:
- `patch` is non-null and not blank.
- `status` is not `"removed"`.
- Filename is not ignored (`shouldIgnore`):
  - Base filename (lowercased) is not in `package-lock.json`, `yarn.lock`, `pnpm-lock.yaml`, `gradle.lockfile`.
  - Path does not include `node_modules/`, `dist/`, or `build/` segments.
  - Filename does not end with `.min.js`.
  - Filename does not end with `.png`, `.jpg`, `.jpeg`, `.gif`, `.svg`, `.ico`, `.pdf`, `.zip`, `.jar`, or `.class`.
- `patch.length() <= 20_000`.

---

## 3. Database Schema & Persistence

Managed by Flyway (`spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.enabled=true`):

- **`review_job` (`V1__init.sql` -> `ReviewJob.java`):** Stores `id` (`BIGSERIAL` PK), `delivery_id` (`VARCHAR(100)`, unique, not null), `repo_full_name` (`VARCHAR(255)`, not null), `pr_number` (`INT`, not null), `head_sha` (`VARCHAR(64)`), `installation_id` (`BIGINT`), `status` (`VARCHAR(20)`, default `'PENDING'`), and `created_at` (`TIMESTAMPTZ`). Queried via `ReviewJobRepository` (`findByDeliveryId`, `existsByDeliveryId`).
- **`pull_request_file` (`V2__create_pull_request_file_table.sql` -> `PullRequestFile.java`):** Stores `id` (`BIGSERIAL` PK), `review_job_id` (FK to `review_job(id)` with `ON DELETE CASCADE`), `filename` (`VARCHAR(1000)`, not null), `file_status` (`VARCHAR(50)`), `additions` (`INT`, default `0`), `deletions` (`INT`, default `0`), `patch` (`TEXT`), and `created_at` (`TIMESTAMPTZ`). Queried via `PullRequestFileRepository` (`findByReviewJobId`).

---

## 4. Configuration & Environment Variables

Defined in `src/main/resources/application.properties`:
- `DB_PASSWORD` — PostgreSQL password for `jdbc:postgresql://localhost:5432/reviewbot_db` (user `postgres`).
- `GITHUB_WEBHOOK_SECRET` — Secret used for HMAC-SHA256 webhook signature verification.
- `GITHUB_APP_ID` — GitHub App ID used as the JWT `iss` claim.
- `GITHUB_PRIVATE_KEY_PATH` — File path to the GitHub App RSA private key PEM file.
