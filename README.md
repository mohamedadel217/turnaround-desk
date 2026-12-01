# Turnaround Desk

A ground operations queue for reporting, triaging and resolving turnaround issues. An operator can report late equipment at a gate, search by flight or airport, and hand the case over without overwriting someone else's work.

**Java 21 · Spring Boot · PostgreSQL · React · TypeScript · Docker Compose**

[![Checks](https://github.com/mohamedadel217/turnaround-desk/actions/workflows/checks.yml/badge.svg)](https://github.com/mohamedadel217/turnaround-desk/actions/workflows/checks.yml)

![Incident queue with priority filters, queue totals and an active case](docs/workspace.png)

## Try it locally

Requires Docker with Compose. The optional smoke test also uses Node 22+ and curl.

```sh
cp .env.example .env
docker compose up --build -d
```

Open [localhost:8088](http://localhost:8088). Report an incident for flight `ZX204` at `LIS`, set it to high priority, find it in the queue, then start and resolve it. The summary counts the whole queue while search and filters apply only to the list.

```sh
./ops/smoke.sh
docker compose down
```

The smoke test creates a synthetic case, sends two concurrent status updates with the same revision, verifies one succeeds and one returns HTTP 409, then resolves the case. `docker compose down` keeps the PostgreSQL volume.

## Inside the app

```mermaid
flowchart LR
    Browser[React workspace] --> Gateway[Nginx]
    Gateway --> Api[Spring Boot API]
    Api --> Db[(PostgreSQL)]
```

The API, incident workflow and persistence are packaged as one Spring Boot deployment. The queue uses parameterized SQL for filtering and an index for its sort. Results are ordered by recent activity and then ID, with 12 records per page. This is a mutable work queue, so updates may move cases between offset pages.

The workflow is `OPEN → IN_PROGRESS → RESOLVED`. Every update carries the revision the operator last read. A conditional SQL update changes the status and increments the revision in the same statement. When another request wins, the API returns 409 and the UI fetches the latest case. The optimistic check avoids holding a lock across the time an operator spends reading the case.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/summary` | Counts for open, active, high priority unresolved and resolved cases |
| GET | `/api/incidents` | Queue with optional `q`, `status`, `severity` and `offset` |
| POST | `/api/incidents` | Create an open case and return its location |
| GET | `/api/incidents/{id}` | Read a case and the latest revision |
| PATCH | `/api/incidents/{id}/status` | Advance with `{"status":"IN_PROGRESS","revision":0}` |

## Development

Use Java 21 and Node 22.12+ (CI uses Node 24). Run `./gradlew test bootJar` for the HTTP and persistence tests. Run `npm ci && npm run build` in `web/` for the typed production frontend. To work on the UI, start the Compose stack and run `npm run dev` in `web/`. Vite expects the API on port 8080 by default; set `BACKEND_PROXY=http://localhost:8088` to use the running stack.

Compose binds to loopback and uses disposable credentials. The backend has Spring Actuator health probes. An AWS rollout could use an HTTPS load balancer, ECS Fargate and RDS PostgreSQL with credentials from Secrets Manager. Before enabling network access, add authenticated operator roles, audit history, controlled database migrations and alarms for request latency and errors.
