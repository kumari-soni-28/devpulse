# DevPulse — Developer Productivity & Code Quality Platform

> Enterprise SaaS engineering intelligence platform built with **Spring Boot 3**, **PostgreSQL + Flyway (V1–V5)**, **JWT + BCrypt + RBAC**, **GitHub OAuth2 & REST API Sync**, and **React + Vite + Tailwind CSS + Recharts**.

---

## 1. Project Overview

DevPulse unifies source-control telemetry (commits, pull requests, contributors), issue and task tracking, transparent **Smart Project Health Scoring**, multi-dimensional developer analytics, and downloadable CSV/JSON reporting into a single Linear/GitHub-inspired workspace.

## 2. Problem Statement

Software engineering teams often rely on disconnected spreadsheets, raw commit counts, and fragmented Git hosting views that obscure delivery bottlenecks:
- Commit counts alone incentivize noisy commits rather than merged PRs and resolved defects.
- Managers lack a transparent, explainable signal for *why* a project is drifting (stale issues, overdue tasks, unmerged PRs, or failing syncs).
- Reporting sprint health and developer contributions manually is time-consuming and error-prone.

## 3. Objectives

- Deliver an industry-grade REST backend with RBAC (`ADMIN`, `PROJECT_MANAGER`, `DEVELOPER`) and project-membership scoping.
- Automate GitHub repository synchronization (commits, pull requests, issues) with OAuth2 token encryption, persistent one-time state tokens, pagination, per-token rate-limit isolation, and duplicate prevention.
- Provide an explainable **Smart Project Health Score (0–100)** with scheduled and manual historical snapshots.
- Replace raw commit counting with balanced, multi-factor engineering analytics and date-scoped exportable reports.

## 4. Key Features

- **Authentication & Security:** Stateless JWT (`HS256`, `devpulse` issuer), `BCryptPasswordEncoder(12)`, `LoginRateLimiter` (sliding window, proxy headers untrusted by default), `ProductionSecurityValidator` (`@Profile("prod")`), `AES-256-GCM` GitHub token encryption via dedicated `GITHUB_TOKEN_ENCRYPTION_KEY`, persistent single-use expiring `github_oauth_states`, Jakarta Bean Validation, and HTTP security headers.
- **Smart Project Health Score:** Transparently scores Issue Resolution Rate (25%), PR Activity (15%), Issue Freshness / Stale Issues (15%), Repository Activity (15%), Task Completion Rate (15%), and On-Time Task Delivery (15%), re-normalizing when data is missing and recording periodic historical snapshots via `ProjectHealthScheduler`.
- **Advanced Issue & Task Tracking:** Issue aging (`ageDays`), overdue detection, resolution latency (`resolutionHours`), developer assignment history, status transition timeline (`issue_histories`), and task deadline management scoped by project membership.
- **GitHub Integration:** Secure backend-only OAuth2 flow, paginated repository browser/importer, scheduled background sync, per-token rate-limit tracking, and committed `FAILED` sync status recording.
- **Advanced Analytics & Reporting:** Recharts dashboards for weekly commits (including additions/deletions), monthly repository activity, PR merge trends, issue resolution trends, project progress comparison, repository activity history, and downloadable CSV/JSON reports (period-scoped with CSV formula-injection neutralization).

## 5. Technology Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 17+, Spring Boot 3.2.5, Spring Security 6, Spring Data JPA, Hibernate 6, Flyway (`V1`–`V5`), JJWT `0.11.5`, RestClient |
| **Database** | PostgreSQL, H2 (test profile) |
| **Frontend** | React 18, Vite 5, Tailwind CSS 3, React Router 6, Axios, Recharts, Lucide React |
| **Testing** | JUnit 5, Mockito, Spring Boot Test, MockMvc, MockRestServiceServer, Vitest, React Testing Library |
| **DevOps** | Docker, Multi-stage Dockerfiles, Nginx (`BACKEND_API_UPSTREAM` template), Docker Compose, Render Blueprint |

## 6. System Architecture

```mermaid
flowchart LR
    UI["React + Vite + Tailwind SPA\n(Recharts, React Router, Axios)"] -->|"REST / Bearer JWT"| Sec["Spring Security 6\nJwtAuthenticationFilter + RBAC"]
    Sec --> Ctrl["REST Controllers (/api/v1/*)"]
    Ctrl --> Svc["Service Layer\n(Auth, Project, Health, Repo,\nIssue, Task, Analytics, Report)"]
    Svc --> Repo["Spring Data JPA + @EntityGraph\n+ SQL Projections"]
    Repo --> DB[("PostgreSQL + Flyway V1–V5")]
    Svc --> GH["GitHubIntegrationClient & Schedulers"]
    GH -->|"OAuth2 / REST v3"| GitHub["GitHub API"]
```

## 7. Database ER Diagram

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : has
    ROLES ||--o{ USER_ROLES : assigned
    USERS ||--o| GITHUB_CONNECTIONS : links
    USERS ||--o{ GITHUB_OAUTH_STATES : initiates
    USERS ||--o{ PROJECTS : owns
    PROJECTS ||--o{ PROJECT_MEMBERS : includes
    PROJECTS ||--o{ REPOSITORIES : tracks
    PROJECTS ||--o{ PROJECT_HEALTH_SNAPSHOTS : records
    REPOSITORIES ||--o{ COMMITS : contains
    REPOSITORIES ||--o{ PULL_REQUESTS : contains
    PROJECTS ||--o{ ISSUES : tracks
    ISSUES ||--o{ ISSUE_HISTORIES : audits
    PROJECTS ||--o{ TASKS : schedules
    PROJECTS ||--o{ ACTIVITY_LOGS : logs
    PROJECTS ||--o{ REPORTS : generates
```

## 8. API Documentation

Base URL: `/api/v1`

- **Auth:** `POST /auth/register`, `POST /auth/login`
- **Users:** `GET /users/me`, `PUT /users/me`, `POST /users/me/change-password`, `GET /users`, `GET /users/{id}`, `PATCH /users/{id}/roles`
- **Projects & Health:** `POST /projects`, `GET /projects`, `GET /projects/{id}`, `PUT /projects/{id}`, `DELETE /projects/{id}`, `POST /projects/{id}/members`, `GET /projects/{id}/members`, `PATCH /projects/{id}/members/{userId}/role`, `DELETE /projects/{id}/members/{userId}`, `GET /projects/{id}/health`, `POST /projects/{id}/health/snapshot`, `GET /projects/{id}/health/history`
- **Repositories & GitHub:** `POST /repositories`, `GET /repositories`, `GET /repositories/{id}`, `GET /repositories/{id}/details`, `GET /repositories/{id}/contributors`, `GET /repositories/{id}/issues`, `PUT /repositories/{id}`, `DELETE /repositories/{id}`, `POST /repositories/{id}/sync`, `GET /repositories/{id}/commits`, `GET /repositories/{id}/pull-requests`, `GET /github/oauth/authorize`, `POST /github/oauth/callback`, `GET /github/oauth/status`, `DELETE /github/oauth/disconnect`, `GET /github/repositories/remote`, `POST /github/repositories/import`
- **Issues & Tasks:** `POST /issues`, `GET /issues`, `GET /issues/{id}`, `GET /issues/{id}/history`, `PUT /issues/{id}`, `PATCH /issues/{id}/assign`, `PATCH /issues/{id}/status`, `PATCH /issues/{id}/priority`, `DELETE /issues/{id}`, `POST /tasks`, `GET /tasks`, `GET /tasks/overdue`, `GET /tasks/{id}`, `PUT /tasks/{id}`, `PATCH /tasks/{id}/assign`, `PATCH /tasks/{id}/status`, `PATCH /tasks/{id}/deadline`, `DELETE /tasks/{id}`
- **Dashboard, Analytics, Activity & Reports:** `GET /dashboard/summary`, `GET /analytics/developers`, `GET /activity-logs`, `POST /reports/generate`, `GET /reports`, `GET /reports/{id}`, `GET /reports/{id}/export?format=csv|json`

## 9. Installation & Running Locally

### Local Development (PostgreSQL)
1. Create PostgreSQL database `devpulse` (and optional `devpulse_user`).
2. Copy `devpulse-backend/.env.example` to `devpulse-backend/.env` and set `SPRING_PROFILES_ACTIVE=dev`, `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. (`application.yml` defaults `spring.profiles.active` to `prod` and imports `optional:file:.env[.properties]` automatically.)
3. Start backend:
   ```bash
   cd devpulse-backend
   ./mvnw spring-boot:run
   ```
4. Start frontend:
   ```bash
   cd devpulse-frontend
   npm install
   npm run dev
   ```
Frontend: `http://localhost:5173` | Backend API: `http://localhost:8080`

### Quick Local Preview (In-Memory H2 Profile)
```bash
cd devpulse-backend
./mvnw spring-boot:test-run -Dspring-boot.run.profiles=test
```

### Docker Compose
```bash
cp .env.docker.example .env
# Edit .env with strong POSTGRES_PASSWORD, JWT_SECRET, and GITHUB_TOKEN_ENCRYPTION_KEY
docker compose up -d --build
```
Frontend: `http://localhost:3000` | Backend API: `http://localhost:8080`

## 10. Environment Configuration

| Variable | Description |
|---|---|
| `SPRING_PROFILES_ACTIVE` | Active Spring profile (`dev`, `prod`, `test`; defaults to `prod`) |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_POOL_SIZE` | PostgreSQL JDBC connection and Hikari pool size |
| `JWT_SECRET`, `JWT_EXPIRATION_MS` | Base64 >= 256-bit HS256 signing key and token TTL |
| `LOGIN_RATE_LIMIT_MAX_ATTEMPTS`, `LOGIN_RATE_LIMIT_WINDOW_SECONDS`, `TRUST_PROXY_HEADERS` | Login brute-force window and reverse-proxy header trust toggle (`false` by default) |
| `CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins |
| `GITHUB_TOKEN_ENCRYPTION_KEY` | Dedicated >= 256-bit key for AES-256-GCM OAuth token encryption |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `GITHUB_REDIRECT_URI` | GitHub OAuth app credentials (backend-only) |
| `GITHUB_API_TOKEN`, `GITHUB_AUTO_SYNC_ENABLED`, `GITHUB_SYNC_INTERVAL_MS`, `GITHUB_MAX_SYNC_PAGES` | Background GitHub sync configuration and pagination cap |
| `HEALTH_AUTO_SNAPSHOT_ENABLED`, `HEALTH_SNAPSHOT_INTERVAL_MS`, `HEALTH_SNAPSHOT_PERIOD_HOURS` | Automatic project health snapshot scheduling |
| `VITE_API_BASE_URL` | Frontend API base URL (`/api/v1` or deployed backend URL) |
| `BACKEND_API_UPSTREAM` | Frontend Nginx container upstream URL (defaults to `http://backend:8080`) |

## 11. Testing & Verification

- **Backend (`cd devpulse-backend && ./mvnw test`):** Runs unit tests (security, services, `MockRestServiceServer` GitHub client tests) and `DevPulseIntegrationTest` (`@SpringBootTest` + MockMvc + H2 `MODE=PostgreSQL` + Flyway `V1`–`V5`).
- **Frontend (`cd devpulse-frontend && npm test`):** Runs Vitest + React Testing Library suites across routing, auth, dashboard, analytics, projects, repositories, issues, tasks, developers, reports, profile, and settings.
- **Production Build (`cd devpulse-frontend && npm run build`):** Produces static bundle in `dist/`.

## 12. Screenshots

![DevPulse Engineering Command Center](docs/screenshots/dashboard.png)

## 13. Deployment

- **Render (`render.yaml`):** Blueprint defines `devpulse-db` (PostgreSQL), `devpulse-backend` (Docker Web Service with `/actuator/health`), and `devpulse-frontend` (Static Site with SPA rewrite). Populate `DB_URL`, `CORS_ALLOWED_ORIGINS`, `GITHUB_REDIRECT_URI`, `VITE_API_BASE_URL`, and optional `GITHUB_CLIENT_ID`/`GITHUB_CLIENT_SECRET` in the Render Dashboard after provisioning services.
- **AWS (ECS / EC2 + RDS):** Push `devpulse-backend` and `devpulse-frontend` images to ECR, provision RDS PostgreSQL, supply prod environment variables from Secrets Manager, and set `BACKEND_API_UPSTREAM` or route `/api/*` via ALB.

## 14. Known Limitations

- **Live PostgreSQL 18 Execution:** Migrations `V1`–`V5` and Hibernate `ddl-auto: validate` are verified in automated H2 (`MODE=PostgreSQL`) tests; live execution against PostgreSQL 18 requires configuring local `DB_PASSWORD` in `devpulse-backend/.env` and verifying Flyway compatibility with PostgreSQL 18.
- **Live GitHub OAuth & Sync:** GitHub OAuth exchange, pagination, rate-limit isolation, and error handling are verified via `MockRestServiceServer`; live OAuth callback testing requires configuring `GITHUB_CLIENT_ID` and `GITHUB_CLIENT_SECRET`. Moreover, GitHub's commit/PR list endpoints omit per-commit line additions/deletions unless per-item detail calls are added.
- **Docker Container Execution:** Multi-stage Dockerfiles, Nginx templating, and `docker-compose.yml` are prepared structurally, but require Docker Desktop to build and boot locally.
