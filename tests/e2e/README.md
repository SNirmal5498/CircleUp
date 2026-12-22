# CircleUp — Isolated E2E Test Environment

Disposable, fully isolated Docker Compose environment for verifying Auth Service, NGINX Gateway, Redis token-version revocation, and Group Service end-to-end without touching Render PostgreSQL, `circleup-redis`, `circleup-net`, or existing running containers.

## Isolation Guarantees
- Compose project: `circleup-e2e`
- Network: `circleup-e2e-net` (separate bridge network)
- Gateway host port: `127.0.0.1:18085` (does not collide with `:8085`)
- PostgreSQL: disposable `tmpfs` `postgres:17.12-alpine3.24` (`circleup_e2e`) with `auth` and `group_service` schemas
- Redis: disposable `tmpfs` `redis:7-alpine`
- Secrets: randomly generated in memory per run by `run-e2e.ps1` (never printed or persisted)

## Run
```powershell
.\tests\e2e\run-e2e.ps1
```
The script automatically brings up the isolated stack, executes the authenticated E2E test suite, prints a sanitized PASS/FAIL summary, and tears down only the `circleup-e2e` containers and network in a `finally` block.
