# migrator-backend

Spring Boot modular monolith for the database migration platform (Postgres->Postgres and
Excel->Postgres). Built in vertical slices; delivered so far: foundation + auth, user and role
administration, project management, per-project environments, database connections, the SQL
console, and migration profiles - table and column mapping, primary key handling,
transformations, validation and foreign-key lookups. See
`Project_Requirement.md` and `BACKEND_PROJECT_PATTERN.md` in the `migrator/` docs folder for
the full spec and architecture this project follows.

## Run locally

1. Start the local services with `docker compose up -d` from this directory. PostgreSQL uses port **5433**.
2. Run `APP_PROFILE=dev mvn spring-boot:run`. Flyway creates a fresh schema, then Hibernate validates it.
3. Sign in as `admin` / `admin123` only in this explicit development profile.

For an existing database, baseline/upgrade it as described in [the implementation guide](../IMPLEMENTATION_GUIDE.md) before starting. Do not reapply the historical SQL scripts to a new Flyway-managed database.

Production supplies its own secrets and initial administrator password. See the guide for execution-journal permissions, supported mapping limits, approval, recovery and test commands.

## Structure

Layer-first packages, with the feature as a sub-package inside each layer:

```
com.migrator.app/
├── core/          cross-cutting framework code (envelope, exceptions, security,
│                  JWT, permissions guard, MinIO, MyBatis, audit, utils)
├── constants/     ApiConstants (URLs)
├── controller/    <feature>/  - thin, delegate-only
├── service/       <feature>/  - business logic + assert* guards
├── dto/req/       <feature>/  - request DTOs
├── dto/res/       <feature>/  - response DTOs
├── entity/        <feature>/  - JPA entities
├── repo/          <feature>/  - Spring Data repositories
├── mapper/        <feature>/  - MyBatis @Mapper interfaces (list/search SQL)
└── enums/         <feature>/
```

Reference data (the module catalogue, the `ADMINISTRATOR` role and its grants) is **not** seeded
from code. It lives in `src/main/resources/db/migration/V7__rbac_seed.sql` and is applied by Flyway,
like every other schema change.

**The first administrator is created by hand**, on each installation - no migration and no startup
code creates a user. A fresh database therefore has the role and its permissions but nobody holding
them, and nobody can sign in until a user row and its `user_roles` assignment are inserted manually.

Every request carries a `URN` header (a trace id) and a `deviceId`; `AuthInterceptor` requires both
on non-whitelisted paths. The URN is **not** a method parameter: `RequestUrnFilter` puts it in the
logging MDC once per request and `LOG` reads it from `RequestUrn`, so controllers and services do
not thread it through their signatures and it cannot be dropped halfway down a call chain. Requests
that arrive without one (login, health probes) get a generated id so their lines still correlate.
MDC is thread-local, so `migrationExecutor` carries it across explicitly via a task decorator.

## Roles and permissions

Authorization answers two separate questions, and a project-scoped check is the **conjunction**
of them.

- `app_modules` - one row per frontend screen, with a `scope` of `SYSTEM` (Dashboard, Users,
  Roles, Projects, Audit Logs) or `PROJECT` (Environments, Connections, Profiles, Migrations,
  Excel Import, Failed Records, History, Reports). Populated by Flyway (`V7__rbac_seed.sql`).
  **A new module needs its own migration** to insert the row and grant it to `ADMINISTRATOR` - the
  old startup seeder used to do that implicitly on every boot, and a migration runs once.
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
- **`access_mode`** (`READ_ONLY` / `READ_WRITE`) says what this platform may do through the
  connection, whatever the credential would allow and whatever anyone has been granted. A genuinely
  read-only database role is still the better control and this does not replace it; this is the
  control that exists on our side, for the very common case where the only credential anyone has is
  one that can write. **No permission overrides it** - a caller with DELETE on the console cannot
  run a DELETE through a read-only connection - and new connections default to `READ_ONLY`.
- Deleting an environment or project hard-deletes its connections; leaving credentials behind
  inside something nobody can see would be worse than losing the row.

A single environment holds as many connections as it needs - uniqueness is `(environment_id, code)`,
so Production can carry `CRM_DB`, `BILLING_DB` and `ARCHIVE_DB` side by side.

An environment can be marked **`production`**. The flag grants and removes nothing on its own: it is
what the console reads to insist on a confirmation before any write behind it, and what the
migration engine will read to require an approval before a run writes there. It is a flag rather
than a match on the code, because `LIVE`, `PROD` and `PRODUCTION` are all things people type and
none of them is a contract.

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
  (including MERGE and VACUUM) maps to the *most* privileged action, never the least. The whole
  script is refused if any statement in it is not allowed - a partly executed script is worse than
  a rejected one.
- **Which statements it will not run at all.** Server administration is refused before permissions
  are even consulted: `GRANT`, `REVOKE`, role/user/group management, `SET ROLE`, database and
  tablespace DDL, `ALTER SYSTEM`. No grant in this application is supposed to mean "may create
  database accounts", and the console's credential is very often a shared superuser. Where these are
  genuinely needed they belong with whoever administers the database, under their own credentials.
- **Which connection.** A write of any kind through a connection marked `READ_ONLY` is refused,
  above and before any permission check.
- **Which are worth stopping for.** An UPDATE or DELETE with no WHERE *at bracket depth zero* - a
  WHERE inside a subquery narrows the subquery, not the rows being written - plus every TRUNCATE,
  DROP and unrecognised statement, come back as a refusal listing what each one would do. Against a
  **production** environment that widens to *every* write, however carefully written: the dangerous
  statement there is the correct one aimed at the wrong database, and it looks exactly like the one
  somebody meant to run. Only a second request carrying `confirmed: true` runs them. The editor draws the same warnings, but the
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

## Migration profiles

A profile (`controller/profile`, `service/profile`) is a reusable configuration: which database
feeds which, which tables and columns line up, and how a run is paced (§5, §8, §9, §24).

- `migration_profiles` names two **connections**, so a profile is inherently tied to the pair of
  environments those live in. Reusing one across environments is a duplicate-and-repoint, not a
  hidden late binding - a profile that silently followed whichever environment the user was in
  would make "run this against Production" a guess rather than a decision. Changing either
  connection on a saved profile **clears its mappings** and returns it to draft; a mapping kept
  against a different database would describe a schema that may not exist while still looking
  configured.
- Status is `DRAFT / ACTIVE / INACTIVE` rather than a boolean: "never finished" and "deliberately
  retired" are different situations, and only ACTIVE may be run. Activation is refused with the
  reasons - no included tables, an included table with no columns mapped, a deleted connection -
  computed from the mappings on every read rather than stored, so the answer cannot go stale.
- `profile_table_mappings` pairs source and destination tables. `included = false` is §8's "Ignore
  Tables" and "Include Only Selected" seen from two sides: the row and its column work survive
  while a run skips it. The stored `execution_order` is the user's stated order; slice 8's
  `TableOrderResolver` will still reorder by foreign-key dependency at run time.
- `profile_column_mappings` is keyed by the **destination** column, because that is the side that
  must come out complete - every non-nullable column needs an answer, while an unwanted source
  column simply has no row. It is also what makes §9's merge and split expressible without a second
  table: a merge is one row naming several sources, a split is several rows naming one source with
  different part indexes. `mapping_type` decides which optional fields are read; the others are
  kept rather than cleared, so trying Constant and switching back loses nothing.
- Both mappings are saved as a **whole list**. Rows carrying an id are updated in place - which is
  what preserves a table's column mappings - rows without one are created, and anything absent is
  deleted. Pairings that are added, reordered and dropped have no sensible per-row save, and a
  half-applied batch would leave the profile in a state nobody chose. The UI edits a working copy
  and posts the whole list, which is also why both mapping screens have an explicit save.
- The mapping UI is a **two-pane canvas** - both schemas listed in full, curves drawn between them -
  rather than a grid of paired dropdowns. The list of pairs was never the hard part; what a grid
  cannot show is what is *left over*, and an unfed destination column is exactly the row a
  pair-per-row grid does not contain. It also gives fan-out and fan-in a picture, which matters for
  the shapes in `docs/RELATIONSHIPS.md`.
- **Auto-mapping never writes** (§8, §9, §25). `NameMatcher` normalises case, separators, noise
  prefixes and plurals, then scores by edit distance; `MappingService` assigns best-score-first
  across the whole grid rather than row by row, so `customer_id` cannot claim the `id` column a
  later row needed. The result is a proposal with a confidence, and only what the client posts back
  becomes the profile - a guess that saved itself would afterwards be indistinguishable from a
  decision the user made.
- `TypeCompatibility` flags a source and destination type in different families. It is a **warning,
  never a gate**: Postgres accepts far more than a type-name comparison predicts, and the dry run
  in slice 7 is what answers "does this actually work" against real values.
### Rules on a mapping (§10-§13)

- **Primary key handling (§10)** lives on the table mapping: `write_mode` is one of INSERT,
  INSERT_WITH_IDS, UPDATE or UPSERT. UPDATE and UPSERT are **refused without `key_columns`** rather
  than defaulting to the primary key - a table keyed on something the source does not carry would
  match nothing, or worse match a column that happens to be named `id` and rewrite the wrong rows.
  There is no safe guess, so the profile has to say. `reset_sequence` exists because a serial's
  sequence does not advance when a value is supplied explicitly, so the first ordinary insert after
  an insert-with-ids collides with a migrated row.
- **Foreign keys (§11)** are a sixth column mapping type, `LOOKUP`, completed by one
  `profile_lookup_rules` row: which destination table to search, which column to match on (any
  unique one, not only the key), which to bring back. All five of the spec's missing-value actions
  are supported, and `CREATE_MISSING` is never the default - it writes rows nobody asked for.
- **Transformations (§12)** are an ordered pipeline of `profile_transformations` rows, each step
  receiving what the previous produced, so the order is configuration and not an implementation
  detail. Merge, split and default-value are deliberately *not* steps: they are properties of where
  the value comes from and already live on the column mapping, and having them in two places would
  mean two answers to one question. Every step carries at most two arguments in the same two
  generic fields, documented per type on `TransformationType`.
- **Validation (§13)** runs on the **transformed** value, not the raw source - the question is
  whether what would actually be written is acceptable, and a rule against the raw value would fail
  rows the transformations were about to fix. Each rule has a `severity`, which is what makes a dry
  run worth running twice: add a rule as a WARNING to learn how much data breaks it, promote it to
  ERROR once that is known. Table-scoped checks - duplicate rows, foreign keys - sit on the table
  mapping, where the key columns that define them already are.
- All three travel **nested inside the column mapping** and are saved in the same request and
  transaction. Separate endpoints would allow a column to be stored as a LOOKUP with no rule to
  resolve it: a profile that passes validation and cannot run.

- The schema endpoints (`/source-tables`, `/destination-columns`, …) are the profile's own rather
  than the connections API's. Building a profile must not require holding `CONNECTIONS:VIEW`, and a
  mapping screen that cannot list the tables it maps is not a screen. They read through the same
  guarded `ConnectionService`.

**The UI gating is only an affordance - the backend enforces independently.** Endpoints carry
`@RequiresPermission` (or `@RequiresSavePermission`), checked by Spring method security via
`AppPermissionEvaluator` before the method runs:

```java
@RequiresPermission(module = ModuleCode.PROJECTS, action = PermissionAction.VIEW)
@RequiresPermission(module = ModuleCode.CONNECTIONS, action = PermissionAction.VIEW, project = "#projectId")
@RequiresPermission(module = ModuleCode.CONNECTIONS, project = "#projectId",
                    action = {PermissionAction.CREATE, PermissionAction.UPDATE})   // either is enough
@RequiresSavePermission(module = ModuleCode.CONNECTIONS, project = "#projectId")   // CREATE or UPDATE, by body id
```

These are meta-annotations over `@PreAuthorize` whose placeholders Spring Security fills in from
their attributes - still ordinary method security, but the module and action are enums, so a typo
is a compile error rather than a guard that silently never matches. `project` is SpEL for where a
PROJECT-scope grant resolves, and defaults to the literal `null`, meaning SYSTEM scope.

`@RequiresSavePermission` exists because the house pattern is one `POST` per resource that inserts
when the body has no id and updates when it does - so which permission applies is not known until
the body is read, and every save endpoint had been spelling the same two-branch expression out.

The templating is switched on by the `AnnotationTemplateExpressionDefaults` bean in
`MethodSecurityConfig`; without it the annotations would be applied literally, so it is
load-bearing.

An annotation only ever sees the **project** in the path, so anything targeting one environment's
contents is additionally narrowed in the service - see `ConnectionService`, where every method
checks `permissionService.canReachEnvironment(...)`. Without that, a member assigned to QA could
read Production's credentials by naming its environment id.

Resolution goes through `PermissionService`: the role half is Redis-cached per user (it no longer
varies by project) and evicted immediately when roles or grants change; the membership half is a
single indexed existence check.

## Historical implementation notes

These notes describe earlier slices. [IMPLEMENTATION_GUIDE.md](../IMPLEMENTATION_GUIDE.md) supersedes their manual-schema, token, execution and deployment claims.

- A profile currently maps **one source table to one destination table** at a time. That covers
  most migrations, and splitting a table across several destinations already works as several
  mappings sharing a source. What it does not yet cover is merging two sources into one
  destination *row*, many-to-many links built from denormalized columns, and the case that drives
  the whole design - source and destination primary keys of different types, where
  `INSERT_WITH_IDS` cannot apply and foreign keys have to be resolved from business keys through a
  run-scoped identity map. `docs/RELATIONSHIPS.md` is the design of record for that; it is planned
  as slices 6.5-8 and none of it is built.
- `docs/PLATFORM_REVIEW.md` records what a review of the whole platform changed: what was already
  true, what was fixed because of it (the console's refusal of server-administration statements,
  connection access modes, production environments, and a destination-column collision that was
  only being checked within one table mapping), and what each future slice now owes. Read it before
  starting slice 7 or later - several of its entries change the definition of those slices.
- Schema is Hibernate-managed (`ddl-auto: update`); the audit-trigger system
  (`database/AuditLog.sql`) is separate hand-run SQL, re-run whenever a new table needs a
  `SELECT audit_table('<table>');` line added.
- `database/Slice12_Reports.sql` adds `profile_table_mappings.reconcile_checksum_column`, the opt-in
  numeric column post-migration reconciliation totals on both sides (platform review §41). Row counts
  prove the right *number* of rows arrived; they cannot prove the values did, and a migration that
  moved every invoice but truncated the pennies passes a count check and fails an audit.
- **Reports return data, not documents.** There is no PDF library in this application, on either
  side. The report screen renders what the endpoints return and the browser prints that (see the
  `@media print` block in `migrator-frontend/src/styles/global.css`), so there is one layout — the
  one people have actually looked at. A server-side PDF would be a second rendering of the same
  report kept in step with the first by hand, and the two drift the first time either is edited.
  Excel is generated on the server because a spreadsheet is a grid rather than a rendering, and
  `core/utils/ExcelUtil` already exists for the failed-record export.
- `database/Slice11_ExcelImport.sql` is the schema half of the platform review's §8 — the one
  architectural point in that review that contradicted already-built schema.
  `migration_profiles.source_connection_id` was `NOT NULL` and referenced `db_connections`, which
  built "the source is a PostgreSQL database" into the profile table itself; Excel import would then
  have needed either a parallel profile table or a column the schema calls mandatory that the code
  quietly treats as optional. The script adds `source_kind`, backfills every existing profile to
  `DATABASE` **before** setting the column not-null (`ddl-auto` cannot do that on a populated table),
  drops the not-null from `source_connection_id`, and creates `excel_sources` / `excel_sheets`.
  Which of the two source references is required is enforced in `ProfileService`, not by a check
  constraint — a constraint spanning two nullable columns would have to be rewritten for every source
  kind added after this one, and CSV and API are already named as the direction.
- `database/Slice10_History.sql` records the source and destination **on each run** rather than
  leaving history to join out to the profile. §17 asks history to say where a run read from and
  wrote to, and a join cannot answer that honestly: profiles get repointed, connections get renamed
  and deleted, environments get reclassified — after any of which the join describes somewhere the
  data never went, which is worse than no answer because it is a confident wrong one. The script
  backfills existing runs from the profile as it stands today, which is best-effort by definition
  and is exactly the assumption the columns exist to stop making; it only ever fills rows that
  predate the slice, so it can never overwrite what a real run recorded for itself.
- `database/Slice9_FailedRecords.sql` adds the correction columns and the append-only
  `migration_record_events` history, and **re-asserts the enum check constraints on
  `migration_failed_records`**. That last part is the reason it is not optional even on a database
  where `ddl-auto` could have added the (all nullable) columns itself: `ddl-auto` never revisits an
  existing check constraint, so a value an enum gains after the constraint was written is refused at
  insert time by a constraint nobody remembers writing. Slice 8 hit exactly that with the `LOOKUP`
  mapping type, which had been silently unsaveable for a whole slice. Idempotent.
- `database/Slice8_MigrationEngine.sql` creates the engine's tables and indexes and carries the
  `LOOKUP` repair to `profile_column_mappings_mapping_type_check`.
- `database/Slice6_5_SafetyFlags.sql` is a one-time script adding `environments.production` and
  `db_connections.access_mode`, for the same `ddl-auto` reason as the one below. Existing
  connections are backfilled to `READ_WRITE` - they were created when every connection could be
  written to - and the column default flips to `READ_ONLY` afterwards, so rows created from now on
  start closed. **Review your existing connections after running it** and set the ones that are not
  ours to write to.
- `database/Slice6_ProfileRules.sql` is a one-time script for databases that already hold slice 5
  profiles: slice 6 adds NOT NULL columns to `profile_table_mappings`, and `ddl-auto` emits a plain
  `ALTER TABLE ADD COLUMN ... not null`, which Postgres rejects on a table with rows. The script
  adds them with defaults first, so the ALTER succeeds and Hibernate then finds them present. It is
  idempotent, and unnecessary but harmless on an empty database.
- `database/Slice3_ProjectAccess.sql` and `database/Slice4_ProjectMembers.sql` are one-time
  hand-run cleanups for databases created before project membership moved out of `user_roles`, and
  then out of per-project permissions. `ddl-auto` never drops anything, so both are needed on an
  existing database - run them in order before starting the app on this code. Slice 4's script
  cannot migrate the old per-project permissions (there is no role to guess), so re-check that
  every migrated member holds a role with what they need.
- **PostgreSQL is the only vendor supported today, and that is temporary.** Support for other
  popular SQL databases is planned, so the Postgres specifics are kept behind as few seams as
  possible rather than scattered: connection handling and `DynamicDataSourceService`, the
  `information_schema`/`pg_class` introspection, `SqlStatementAnalyzer`'s lexer, and
  `service/profile/TypeCompatibility`'s type-name table. Adding a vendor should mean a column on
  `db_connections` plus a dialect strategy, not a rewrite - avoid choices that would prevent that,
  and say so in a comment wherever a Postgres assumption is made.
- `docker-compose down` (without `-v`) stops containers but keeps the named volumes.
