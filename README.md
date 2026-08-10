# migrator-backend

Spring Boot modular monolith for the database migration platform (Postgres->Postgres and
Excel->Postgres). This is Slice 0: foundation only (`common/` package, JWT login). See
`Project_Requirement.md` and `BACKEND_PROJECT_PATTERN.md` in the `migrator/` docs folder for
the full spec and architecture this project follows.

## Run locally

1. Copy `.env.example` to `.env` and fill in `JWT_SECRET_KEY`, `JWT_REFRESH_KEY`, and
   `APP_ENCRYPTION_KEY` (each a base64-encoded 32-byte value - `openssl rand -base64 32`).
   Export them into your shell (or use an env-loading tool); Spring Boot does not read `.env`
   files itself.

2. Start infrastructure:

   ```bash
   docker-compose up -d
   ```

   This brings up Postgres (`localhost:5433`, db `migrator_db`), Redis (`localhost:6379`),
   and MinIO (API `localhost:9010`, console `localhost:9011`).

   Postgres and MinIO use non-default host ports on purpose - 5432 and 9000/9001 are often
   already taken on a dev machine (a native Postgres install, an SSH tunnel to a remote MinIO).
   The containers still listen on the standard ports internally.

3. Apply the audit-trigger script once per environment (schema tables themselves are handled
   automatically by Hibernate `ddl-auto: update`; this script only adds the trigger functions,
   which Hibernate cannot create):

   ```bash
   psql "postgresql://postgres:postgres@localhost:5432/migrator_db" -f database/AuditLog.sql
   ```

4. Run the app:

   ```bash
   mvn spring-boot:run
   ```

5. Log in with the seeded default admin:

   ```bash
   curl -s -X POST http://localhost:8080/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"data": {"username": "admin", "password": "admin123"}}'
   ```

   Default admin credentials: `admin` / `admin123`. Change or seed real users once the user
   management slice lands.

## Structure

Layer-first packages, with the feature as a sub-package inside each layer:

```
com.migrator.app/
├── core/          cross-cutting framework code (envelope, exceptions, security,
│                  JWT, permissions guard, MinIO, MyBatis, audit, utils)
├── constants/     ApiConstants (URLs), ModuleCodes (RBAC module codes)
├── controller/    <feature>/  - thin, delegate-only
├── service/       <feature>/  - business logic + assert* guards
├── dto/req/       <feature>/  - request DTOs
├── dto/res/       <feature>/  - response DTOs
├── entity/        <feature>/  - JPA entities
├── repo/          <feature>/  - Spring Data repositories
├── mapper/        <feature>/  - MyBatis @Mapper interfaces (list/search SQL)
├── enums/         <feature>/
└── seed/          startup seeders
```

## Roles and permissions

Roles are **dynamic rows**, not an enum, and are assigned **per project**:

- `app_modules` - one row per frontend screen, with a `scope` of `SYSTEM` (Dashboard, Users,
  Roles, Projects, Audit Logs) or `PROJECT` (Environments, Connections, Profiles, Migrations,
  Excel Import, Failed Records, History, Reports). Seeded and kept up to date on startup.
- `roles` + `role_permissions` - a role grants any of `VIEW / CREATE / UPDATE / DELETE` per module.
- `user_roles` - assigns a role to a user, optionally scoped to one project. A null `project_id`
  means a system-level assignment. This is what lets a user administer one project and be
  read-only on another.

The frontend learns what to render from two endpoints, split so neither grows with account size:

| Endpoint | Returns |
|---|---|
| `GET /api/v1/init` | current user, SYSTEM-scope modules with permissions, and a slim id/name list of accessible projects |
| `GET /api/v1/init/projects/{projectId}` | PROJECT-scope modules with permissions for that one project |

**The UI gating is only an affordance - the backend enforces independently.** Endpoints are
annotated `@RequiresPermission(module = ..., action = ...)` and checked by `PermissionAspect`
before the method runs; permissions resolve through `PermissionService` (Redis-cached per
user+project, evicted immediately when roles or grants change).

## Notes

- Schema is Hibernate-managed (`ddl-auto: update`); the audit-trigger system
  (`database/AuditLog.sql`) is separate hand-run SQL, re-run whenever a new table needs a
  `SELECT audit_table('<table>');` line added.
- `docker-compose down` (without `-v`) stops containers but keeps the named volumes.
