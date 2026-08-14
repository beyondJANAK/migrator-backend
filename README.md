# migrator-backend

Spring Boot modular monolith for the database migration platform (Postgres->Postgres and
Excel->Postgres). Built in vertical slices; delivered so far: foundation + auth, user and role
administration, project management, per-project environments, and database connections. See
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

Authorization answers two separate questions, and a project-scoped check is the **conjunction**
of them.

- `app_modules` - one row per frontend screen, with a `scope` of `SYSTEM` (Dashboard, Users,
  Roles, Projects, Audit Logs) or `PROJECT` (Environments, Connections, Profiles, Migrations,
  Excel Import, Failed Records, History, Reports). Seeded and kept up to date on startup.
- **What may they do?** Their **roles** say so (`roles` + `role_permissions` + `user_roles`), and
  roles are app-wide. A role grants any of `VIEW / CREATE / UPDATE / DELETE` per module, edited
  once on the Roles screen - never restated per project.
- **Where does it apply?** Their **membership** says so (`project_members`). A user reaches a
  project only if assigned to it, and only the environments that assignment covers: one row per
  environment, or a single row with a null `environment_id` meaning the whole project, including
  environments added later.

Anyone holding `PROJECTS:VIEW` - whoever administers the set of projects - bypasses the membership
half, since being enrolled by hand in every project to administer it would defeat the point.

Keeping the two apart is the point: a permission is defined once instead of per project, and the
project screen only ever asks who and where. It also means a role's abilities are the same in
every project a user is on - "admin here, read-only there" is not expressible, by design.

The frontend learns what to render from **one** endpoint:

| Endpoint | Returns |
|---|---|
| `GET /api/v1/init` | current user, every module they hold an action on (both scopes), and every project they may work in with the environments they reach |

It used to be split in two because permissions were resolved per project, so the payload grew with
the number of projects. Now a project contributes only its name and environments, and a single call
means the frontend never has a half-loaded picture of what the user may do.

## Database connections

`db_connections` rows belong to an **environment**, not to a project directly: "the CRM database in
QA" and "the CRM database in Production" are different servers with different credentials, and a
profile written against one has to be runnable against the other.

- Passwords are AES-GCM encrypted (`core/crypto/CredentialEncryptionUtil`, key from
  `APP_ENCRYPTION_KEY`), never logged, and never present in any response DTO. An update with a
  blank password keeps the stored one - the client was never given it to send back.
- `DynamicDataSourceService` owns connections to those user-supplied databases: a small cached
  `HikariDataSource` per connection id, evicted whenever the row is edited, disabled or deleted so
  a revoked credential cannot keep working from a warm pool. Ad-hoc tests bypass the cache.
- Schema introspection (`/tables`, `/columns`) reads `information_schema` and `pg_class` over raw
  JDBC. There are no entities to map - the destination schema is whatever the user built.
- Deleting an environment or project hard-deletes its connections; leaving credentials behind
  inside something nobody can see would be worse than losing the row.

A single environment holds as many connections as it needs - uniqueness is `(environment_id, code)`,
so Production can carry `CRM_DB`, `BILLING_DB` and `ARCHIVE_DB` side by side.

## SQL console

Ad-hoc SQL against any connection in a project (`controller/console`, `service/console`). This is
the one place where a user's text reaches a database unparameterised, so the design starts from
what constrains it.

- **Which database.** Only through `ConnectionService.requireUsableConnection`, the same gate
  introspection uses: in this project, in an environment the caller is assigned to, and enabled.
  The console can never reach a database its user could not already see on the connections screen.
- **Which statements.** `SqlStatementAnalyzer` splits the script - tracking string literals, quoted
  identifiers, nested block comments and dollar-quoted function bodies, so a semicolon inside any
  of them is not a boundary - and classifies each statement. The kind decides the permission:
  `SQL_CONSOLE:VIEW` runs reads, `CREATE` runs INSERT/CREATE, `UPDATE` runs UPDATE/ALTER, `DELETE`
  runs DELETE/TRUNCATE/DROP. **Granting VIEW alone is a read-only console.** Anything unrecognised
  (including MERGE, GRANT, VACUUM) maps to the *most* privileged action, never the least. The whole
  script is refused if any statement in it is not allowed - a partly executed script is worse than
  a rejected one.
- **Which are worth stopping for.** An UPDATE or DELETE with no WHERE *at bracket depth zero* - a
  WHERE inside a subquery narrows the subquery, not the rows being written - plus every TRUNCATE,
  DROP and unrecognised statement, come back as a refusal listing what each one would do. Only a
  second request carrying `confirmed: true` runs them. The editor draws the same warnings, but the
  client-side check is a courtesy; this flag is the control.
- **What it can cost.** Reads are capped (default 200 rows, ceiling 5000) and read one row past the
  limit so "truncated" is a fact rather than a guess; every statement gets a 30s query timeout.
- Statements run sequentially on one pooled connection with autocommit on, so an explicit `BEGIN`
  behaves as it would in any other client. A failure abandons the rest and the response reports how
  far it got - the statements before it have already committed.
- `query_tabs` holds each user's editor tabs and their text, private to them, so a half-written
  query survives a restart, a different machine and a cleared cache. Tabs are scoped to the
  **project**, not to a connection, and each one stores the connection it runs against - so the
  same query can be run against dev and then prod without being rewritten, and the tab bar labels
  every tab with its own connection so which database is being hit is never inferred from the
  toolbar.
- `query_history` records every statement per user, successes and failures alike - an attempted
  DROP is exactly as interesting as a successful one. It is written and served
  (`POST /console/history`) but has **no UI**: the console screen deliberately has no history
  button, and the natural home for this data is the Audit Trail screen in slice 15.

**The UI gating is only an affordance - the backend enforces independently.** Endpoints are
annotated `@PreAuthorize("hasPermission('MODULE', 'ACTION')")` (three-argument form
`hasPermission(#projectId, 'MODULE', 'ACTION')` for PROJECT-scope modules) and checked by Spring
method security via `AppPermissionEvaluator` before the method runs.

An annotation only ever sees the **project** in the path, so anything targeting one environment's
contents is additionally narrowed in the service - see `ConnectionService`, where every method
checks `permissionService.canReachEnvironment(...)`. Without that, a member assigned to QA could
read Production's credentials by naming its environment id.

Resolution goes through `PermissionService`: the role half is Redis-cached per user (it no longer
varies by project) and evicted immediately when roles or grants change; the membership half is a
single indexed existence check.

## Notes

- Schema is Hibernate-managed (`ddl-auto: update`); the audit-trigger system
  (`database/AuditLog.sql`) is separate hand-run SQL, re-run whenever a new table needs a
  `SELECT audit_table('<table>');` line added.
- `database/Slice3_ProjectAccess.sql` and `database/Slice4_ProjectMembers.sql` are one-time
  hand-run cleanups for databases created before project membership moved out of `user_roles`, and
  then out of per-project permissions. `ddl-auto` never drops anything, so both are needed on an
  existing database - run them in order before starting the app on this code. Slice 4's script
  cannot migrate the old per-project permissions (there is no role to guess), so re-check that
  every migrated member holds a role with what they need.
- `docker-compose down` (without `-v`) stops containers but keeps the named volumes.
