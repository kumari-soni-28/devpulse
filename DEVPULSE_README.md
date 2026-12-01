# DevPulse — Developer Productivity & Code Quality Platform

> Enterprise SaaS engineering intelligence platform built with **Spring Boot 3**, **PostgreSQL + Flyway**, **JWT + BCrypt + RBAC**, **GitHub OAuth2 & REST API Sync**, and **React + Vite + Tailwind CSS + Recharts**.

---

## 1. Project Overview

DevPulse unifies source-control telemetry (commits, pull requests, contributors), issue and task tracking, transparent **Smart Project Health Scoring**, multi-dimensional developer analytics, and downloadable CSV/JSON reporting into a single Linear/GitHub-inspired workspace.

## 2. Problem Statement

Software engineering teams often rely on disconnected spreadsheets, raw commit counts, and fragmented Git hosting views that obscure delivery bottlenecks:
- Commit counts alone incentivize noisy commits rather than merged PRs and resolved defects.
- Managers lack a transparent, explainable signal for *why* a project is drifting (stale issues, overdue tasks, unmerged PRs, or failing syncs).
- Reporting sprint health and developer contributions manually is time-consuming and error-prone.

## 3. Objectives

- Deliver an industry-grade, multi-tenant-ready REST backend with strict RBAC (`ADMIN`, `PROJECT_MANAGER`, `DEVELOPER`).
- Automate GitHub repository synchronization (commits, pull requests, issues) with OAuth2 token encryption, pagination, rate-limit handling, and duplicate prevention.
- Provide an explainable **Smart Project Health Score (0–100)** with historical snapshot tracking.
- Replace raw commit counting with balanced, multi-factor engineering analytics and exportable reports.

## 4. Key Features

- **Authentication & Security:** Stateless JWT (`HS256`, issuer-validated), BCrypt (strength 12) password hashing, AES-256-GCM encrypted GitHub OAuth tokens, Jakarta Bean Validation, HTTP security headers, and strict CORS.
- **Smart Project Health Score:** Transparently scores Issue Resolution Rate (25%), PR Activity (15%), Issue Freshness / Stale Issues (15%), Repository Activity (15%), Task Completion Rate (15%), and On-Time Task Delivery (15%), re-normalizing gracefully when data is missing and persisting historical snapshots.
- **Advanced Issue & Task Tracking:** Issue aging (`ageDays`), overdue detection, resolution latency (`resolutionHours`), developer assignment history, status transition timeline (`issue_histories`), and task deadline management.
- **GitHub Integration:** Secure backend-only OAuth2 flow, paginated repository browser/importer, scheduled background sync, and rate-limit header awareness.
- **Advanced Analytics & Reporting:** Recharts dashboards for weekly/monthly commits, PR merge trends, issue resolution trends, project comparison, repository activity history, and downloadable CSV/JSON reports (with CSV formula-injection neutralization).

## 5. Technology Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 17+, Spring Boot 3.2.5, Spring Security 6, Spring Data JPA, Hibernate 6, Flyway, JJWT, RestClient |
| **Database** | PostgreSQL 16+, H2 (test profile) |
| **Frontend** | React 18, Vite 5, Tailwind CSS 3, React Router 6, Axios, Recharts, Lucide React |
| **Testing** | JUnit 5, Mockito, Spring Boot Test, MockMvc, Vitest, React Testing Library |
| **DevOps** | Docker, Multi-stage Dockerfiles, Nginx, Docker Compose, Render Blueprint |

## 6. System Architecture

```mermaid
flowchart LR
    UI["React + Vite + Tailwind SPA\n(Recharts, React Router, Axios)"] -->|"REST / Bearer JWT"| Sec["Spring Security 6\nJwtAuthenticationFilter + RBAC"]
    Sec --> Ctrl["REST Controllers (/api/v1/*)"]
    Ctrl --> Svc["Service Layer\n(Auth, Project, Health, Repo,\nIssue, Task, Analytics, Report)"]
    Svc --> Repo["Spring Data JPA + Specifications"]
    Repo --> DB[("PostgreSQL + Flyway V1–V4")]
    Svc --> GH["GitHubIntegrationClient & Scheduler"]
    GH -->|"OAuth2 / REST v3"| GitHub["GitHub API"]
```

## 7. Database ER Diagram

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : has
    ROLES ||--o{ USER_ROLES : assigned
    USERS ||--o| GITHUB_CONNECTIONS : links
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
- **Users:** `GET /users/me`, `PUT /users/me`, `POST /users/me/change-password`, `GET /users`, `PATCH /users/{id}/roles`
- **Projects & Health:** `POST /projects`, `GET /projects`, `GET /projects/{id}`, `PUT /projects/{id}`, `DELETE /projects/{id}`, `POST /projects/{id}/members`, `PATCH /projects/{id}/members/{userId}/role`, `GET /projects/{id}/health`, `POST /projects/{id}/health/snapshot`, `GET /projects/{id}/health/history`
- **Repositories & GitHub:** `POST /repositories`, `GET /repositories`, `GET /repositories/{id}/details`, `GET /repositories/{id}/contributors`, `POST /repositories/{id}/sync`, `GET /repositories/{id}/commits`, `GET /repositories/{id}/pull-requests`, `GET /github/oauth/authorize`, `POST /github/oauth/callback`, `GET /github/oauth/status`, `GET /github/repositories/remote`, `POST /github/repositories/import`
- **Issues & Tasks:** `POST /issues`, `GET /issues`, `GET /issues/{id}/history`, `PATCH /issues/{id}/assign`, `PATCH /issues/{id}/status`, `PATCH /issues/{id}/priority`, `POST /tasks`, `GET /tasks`, `GET /tasks/overdue`, `PATCH /tasks/{id}/status`, `PATCH /tasks/{id}/deadline`
- **Dashboard, Analytics & Reports:** `GET /dashboard/summary`, `GET /analytics/developers`, `POST /reports/generate`, `GET /reports`, `GET /reports/{id}/export?format=csv`

## 9. Installation Instructions

### Local Development
1. Create PostgreSQL database `devpulse`.
2. Configure environment variables from `devpulse-backend/.env.example`.
3. Start backend:
   ```bash
   cd devpulse-backend
   mvn spring-boot:run
   ```
4. Start frontend:
   ```bash
   cd devpulse-frontend
   npm install
   npm run dev
   ```

### Docker Compose
```bash
cp .env.docker.example .env
# Edit .env with strong POSTGRES_PASSWORD and Base64 JWT_SECRET
docker compose up -d --build
```
Frontend: `http://localhost:3000` | Backend API: `http://localhost:8080`

## 10. Environment Configuration

| Variable | Description |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL JDBC connection |
| `JWT_SECRET`, `JWT_EXPIRATION_MS` | Base64 >= 256-bit HS256 signing key and TTL |
| `CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `GITHUB_REDIRECT_URI` | GitHub OAuth app credentials (backend-only) |
| `GITHUB_AUTO_SYNC_ENABLED`, `GITHUB_SYNC_INTERVAL_MS` | Background sync toggle and cadence |
| `VITE_API_BASE_URL` | Frontend API base URL |

## 11. Screenshots

> Run the application locally or deploy via Docker/Render and capture screenshots of:
> - Engineering Command Center (`/dashboard`)
> - Smart Project Health Score & Breakdown (`/projects/:id`)
> - Advanced Analytics & Repository Activity (`/analytics`)
> - Issue Aging & Timeline Modal (`/issues`)

## 12. Deployment

- **Render:** Use `render.yaml` Blueprint to deploy Managed PostgreSQL, Dockerized Spring Boot Web Service, and Vite Static Site.
- **AWS (ECS / EC2 + RDS):** Push `devpulse-backend` and `devpulse-frontend` images to ECR, provision RDS PostgreSQL, configure Secrets Manager env vars, and route `/api/*` via ALB or Nginx.

## 13. Future Enhancements

- GitHub Webhook receiver (`X-Hub-Signature-256`) for real-time push/PR events.
- Email/Slack alerting when Project Health drops below `AT_RISK` threshold.
- Sprint velocity forecasting and DORA metrics (Deployment Frequency, Change Failure Rate).
