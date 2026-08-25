# Platform review — response and disposition

A review of the platform raised 41 points about the migration engine, the mapping model and the
safety of the built surfaces. This file records what each one means for this codebase: what was
already true, what changed because of it, and what it binds a future slice to.

It is a decision record, not a plan. The plan is the slice table in the project plan; where a point
changes a slice, the change is written into that slice's row here so it cannot be quietly forgotten
when the slice is picked up.

Three statuses are used:

- **Built** — already true in the code, with the file named.
- **Changed** — the review found something in built code that was wrong or missing, and it was
  fixed in this pass. Every one of these is listed again in the summary at the end.
- **Slice N** — correct, not built, and now part of the definition of that slice.

---

## The one thing to get right

> *Build the engine around a migration graph, not around source-table → destination-table mapping.*

Accepted, and it is already the direction of `docs/RELATIONSHIPS.md` — `logical_entity` is exactly
the "node identity" a graph needs, and the identity map is the edge store. What that document calls
fan-out, fan-in and many-to-many are configurations of one engine, not three code paths.

The part the review adds that `RELATIONSHIPS.md` did not say out loud: **the source side is a node
type, not a table**. A source node is a dataset — a table, a join of tables, a spreadsheet, later a
CSV or an API — and the mapping layer must not be able to tell which. That has one consequence for
already-built schema and it is recorded under §8 below.

---

## Mapping shapes and identity (§1–§7, §12, §29, §31, §36, §37)

These are the subject of `docs/RELATIONSHIPS.md`, written before this review and unchanged by it.
The mapping is:

| Review point | Where it lives |
|---|---|
| §1 four mapping shapes modelled explicitly | RELATIONSHIPS "The four shapes"; `logical_entity` is what makes them explicit rather than incidental |
| §2 one source → many destinations, and the id problem | RELATIONSHIPS §3, `migration_id_map` |
| §3 configurable primary key strategy | RELATIONSHIPS §7, profile-level `key_strategy` — see the refinement below |
| §4 FK dependency graph, topological order | Slice 8 `TableOrderResolver` |
| §5 circular foreign keys | RELATIONSHIPS §4 — two-phase write via `resolve_phase`, **never** a global constraint disable |
| §6 many sources → one destination (widening) | RELATIONSHIPS §5, `profile_source_joins` |
| §7 many → many | RELATIONSHIPS §6, split into its three genuinely different cases |
| §12 natural keys instead of primary keys | `ProfileLookupRule` (built, slice 6) + `source_business_key` (slice 6.5) |
| §29 composite keys | RELATIONSHIPS §3 — the destination key is stored as JSON precisely so a composite key is not a special case. `key_columns` on the table mapping is already a list. |
| §31 many-to-many ordering | Falls out of §4 + §2; no separate mechanism |
| §37 one source row can produce several destination entities | RELATIONSHIPS — this is why the unit is `logical_entity` and not "row" |

**Refinement the review forces on §3.** `key_strategy` was designed as one choice for the whole
profile. The review is right that it belongs **per destination table**: a run very often preserves
ids for small reference tables and generates them for the large ones. Slice 6.5 therefore puts
`key_strategy` on `ProfileTableMapping` with the profile-level value as the default, and the value
set is:

| Strategy | Meaning |
|---|---|
| `PRESERVE_SOURCE` | copy the source key; today's `WriteMode.INSERT_WITH_IDS` |
| `DESTINATION_GENERATED` | let the destination assign it, capture with `RETURNING`, record in the identity map. **The default** |
| `DETERMINISTIC_UUID` | UUIDv5 over `logical_entity` + business key; no map needed (RELATIONSHIPS §7) |
| `FROM_SOURCE_COLUMN` | a different source column becomes the key |

"Database generated" and "generate destination key" in the review are the same case here and are
not split: from this platform's side both mean *we do not choose it, we read it back*.

---

## §8 Excel is a source dataset, not a second migration system

**This is the one architectural point that contradicts already-built schema**, so it is recorded
plainly rather than agreed with in passing.

`MigrationProfile.source_connection_id` is `NOT NULL` and points at `db_connections`. That builds
"the source is a PostgreSQL database" into the profile table. Slice 11 (Excel import) would then
either need a parallel profile table or a nullable-in-practice column that the code pretends is not
nullable — both are the outcome the review is warning about.

**Decision, binding on slice 6.5 and slice 11:**

- `MigrationProfile` gains `source_kind` (`DATABASE` | `EXCEL`, later `CSV`, `API`) with
  `source_connection_id` becoming nullable and required only when `source_kind = DATABASE`.
- The reader interface the engine consumes is defined in terms of *rows with named columns*, and
  the database reader and the Excel reader are two implementations of it. The engine must contain
  no branch on source kind.
- Everything downstream of the reader — mappings, transformations, validation, lookups, identity —
  is already source-agnostic and stays that way.

It is **not** done now, because a nullable column and an enum nothing sets would be dead schema
until slice 11. It is written here so slice 11 starts by widening the profile rather than by
copying it. This also matches the standing intent to keep vendor seams open for a second SQL
dialect: a MySQL source is another reader behind the same interface.

---

## Transformation and mapping expressiveness (§9, §10, §11, §30)

**Built.** `TransformationType` already carries TRIM, UPPERCASE, LOWERCASE, TITLE_CASE, REPLACE,
REGEX_REPLACE, PREFIX, SUFFIX, SUBSTRING, TO_DATE, TO_NUMBER, TO_BOOLEAN, FORMAT and
CUSTOM_EXPRESSION. `ColumnMappingType` carries DIRECT, CONSTANT, MERGE, SPLIT, EXPRESSION and
LOOKUP. Between them, every mapping form in §10 is expressible today except one, and every parsing
rule in §9 has a step.

Three refinements, all owned by **slice 8** (the engine that executes them), because adding an
option the engine cannot honour would put a control in the wizard that does nothing:

- **§10 conditional mapping** is currently only reachable through `CUSTOM_EXPRESSION`. A
  `CONDITIONAL` mapping type with an explicit when/then list is worth having — a mapping most
  people need should not require writing an expression.
- **§9 null tokens.** `blank_as_null` handles `""`. The spreadsheet reality is `N/A`, `NULL`, `-`
  and `n/a`. This becomes a profile-level null-token list applied by the reader, not a
  per-transformation step — it is a property of the source, not of the column.
- **§9 number cleaning.** `TO_NUMBER` must strip grouping separators and a leading currency symbol
  rather than failing the row, and the decision has to be locale-explicit, not guessed.

**§9 ambiguous dates** (`10/02/2025`) is the one where the correct behaviour is to refuse to guess:
`TO_DATE` already takes an explicit pattern, and it must stay required. A date format inferred from
the first hundred rows is how a migration silently swaps months and days for the other nine hundred.

**§11 conflict strategy.** `WriteMode` (INSERT / INSERT_WITH_IDS / UPDATE / UPSERT),
`key_columns` and `DuplicateAction` (FAIL / SKIP) already express most of the review's list, and
`key_columns` is exactly the "match destination by email, not by PK" the review asks for.
`DuplicateAction` gains `UPDATE_EXISTING` and `INSERT_ANYWAY` in slice 8 to complete it.

**§30 missing FK targets.** Fully built: `LookupMissingAction` is FAIL_ROW / SKIP_ROW / LEAVE_NULL /
USE_DEFAULT / CREATE_MISSING, which is the review's list including the dangerous ones. The UI marks
`CREATE_MISSING` and `LEAVE_NULL` as the ones that change data nobody asked to change.

---

## Runs, execution and durability (§15–§19, §28, §38)

| Point | Status |
|---|---|
| §15 definition vs run | **Built as a model.** `MigrationProfile` *is* the definition; `MigrationRun` (slice 8) is the immutable execution record. The separation exists already. |
| §16 never one HTTP request | **Built.** `AsyncConfig.migrationExecutor` is a bounded pool with a queue, and progress goes over STOMP. The API creates a run and returns. |
| §17 chunking | **Partly built.** `MigrationProfile.batch_size` exists (default 1000). Slice 8 owes the reader: **keyset pagination on the source key, never `OFFSET`** — deep OFFSET on a ten-million-row table degrades quadratically. |
| §18 transaction per batch + checkpoint | Slice 8, already in the plan (checkpoint after every batch, resume reads it). |
| §19 idempotency | Slice 8. The identity map does this job as well as its own: before writing an entity, look up its business key; present means skip or update. This makes the map load-bearing for restart, not only for foreign keys — so the "drop the map after a successful run" note in RELATIONSHIPS applies only *after* success, never mid-run. |
| §28 PostgreSQL specifics | **Partly built.** `reset_sequence` is already a flag on the table mapping, which covers the review's worked example (preserved ids leaving the sequence behind). The type list — arrays, JSONB, enums, BYTEA, tz-aware timestamps, generated columns, domains — is slice 7's preflight job: a type the reader/writer does not handle must be refused at validation time, with the column named, not discovered mid-run. |
| §38 partial success | Slice 8. **Decision: atomic per logical source record.** One source record producing a customer, an address and a phone commits as one transaction or not at all, and the failed-record entry is for the record, not the fragment. Per-fragment retry is a later refinement and is not worth the reasoning cost now. |

---

## Validation, dry run, preview, reconciliation (§20, §25, §26, §27, §41)

**§20 preflight** is the correction the review makes to the plan. Dry run (slice 7) was planned as
its own mode; preflight has to be **its own step that runs before every execution, including real
ones**, because the failure it catches — a destination column renamed after the profile was written
— is not a data problem and must not require a full dry run to surface. Slice 7 builds both: the
preflight check list (connections reachable, tables exist, mapped columns exist, types compatible,
FK graph acyclic, caller permitted) and the dry run that follows it.

**§25 dry run** is slice 7 as planned. **§27's five levels** map onto it directly: level 1 (schema)
is preflight, levels 2 and 4 (data and business) are the built `ProfileValidationRule` types, level
3 (relationship) is lookup resolution, level 5 (destination) is the write itself. The part that is
not yet designed and now is required: **every failure carries a category, not a PostgreSQL string**
— `SCHEMA`, `TYPE`, `VALIDATION`, `RELATIONSHIP`, `CONSTRAINT`, `TRANSFORM`, `CONNECTION` — because
"failed" grouped by category is actionable and grouped by message is not.

**§26 preview** is a gap: the built wizard maps columns but never shows what a value becomes.
Slice 7 owes a preview endpoint — read N source rows, run the transformation chain, return
before/after plus the count of rows that would fail — served by the same code path the dry run uses,
so the preview cannot drift from the outcome.

**§41 reconciliation** is new and accepted: slice 12 (reports) gains a post-migration verification —
source count vs destination count per logical entity, plus configurable checksum columns (a sum over
an amount column being the case that matters). A run that reports success without reconciling has
only proved that no statement raised an error.

---

## Failed records and retry (§13, §14, §39, §40)

Slice 9, and the review's specification is adopted as written. Recording it here because the shape
of `migration_failed_record` is the difference between a failed-record screen that is useful and one
that is a list of error strings.

- **§13** stores enough to recreate the attempt: run id, step id, source reference and primary key,
  the **source payload**, the **transformed payload**, destination table, error type / code /
  message / column, retry count, status.
- **§14 dependency failures are a different kind of failure from primary ones.** A child that failed
  only because its parent did is marked as such, and retrying the parent re-queues its children
  automatically. Making a user retry a thousand orders by hand because one customer had a bad email
  address is the failure mode this prevents.
- **§39 an edit in the failed queue must never write to the source database.** The correction is
  stored as an *override* on the failed record, and the retry reads
  `effective value = override ?? original`. The source database is read-only to this platform in
  every flow, and the connection's `access_mode` now enforces that where it is set (see below).
- **§40** the record keeps the original, the correction, who made it, when, and the outcome of each
  retry attempt — an append-only history, not a mutated row.

---

## Security and operations (§21, §22, §23, §32, §33, §35)

### §21 SQL console — **Changed**

Already built: per-statement RBAC (`StatementKind` maps each statement to the action it needs on
`SQL_CONSOLE`, so VIEW alone is a read-only console), a confirmation prompt for unguarded and
destructive statements, a 60-second query timeout, a row limit, and `query_history` recording every
statement with its outcome — including the ones that failed.

Changed in this pass:

- **Server-administration statements are refused outright**, before permissions are even consulted:
  `GRANT`, `REVOKE`, role/user/group management, `SET ROLE`, database and tablespace creation and
  deletion, `ALTER SYSTEM`. No grant in this application is supposed to mean "may create database
  accounts", and the console's credential is very often a shared superuser. Where these are needed
  they belong with whoever administers the database, under their own credentials and audit trail.
  (`SqlStatementAnalyzer.PROHIBITED_PHRASES`)
- **Writes through a read-only connection are refused** — see §22 below.
- **Every write against a production environment now requires confirmation**, not only the careless
  ones. The dangerous statement against production is the *correct* statement aimed at the wrong
  database, and it looks exactly like the one somebody meant to run.

Still open, and deliberately not done here: **query cancellation**. A statement can be timed out but
not cancelled by the user, which needs a per-execution handle and a cancel endpoint. Small, but it
is a feature rather than a hole, and it is listed in the summary.

### §22 Credentials — **Built**

AES-GCM at rest via `CredentialEncryptionUtil` with the key from an environment variable;
`ConnectionRes` has no password field of any kind, not even a masked one, and the list query does
not select the column at all; a blank password on update means "keep the stored one" so an edit form
never round-trips a credential. Rotation is a connection edit. Nothing to change.

The review's *"don't pass the same superuser to every operation"* is answered by the new access mode
below, which is the control that exists on this side of the connection.

### §22/§23 Connection access mode and production environments — **Changed**

Two flags, and they are deliberately properties of the *thing*, not of the person:

- `Environment.production` — marks the environment nobody gets to be casual about. It grants and
  removes nothing on its own; it is what the console reads to insist on confirmation, and what the
  engine will read in slice 8 to require approval before a run writes to it. A flag rather than a
  match on the code, because `LIVE`, `PROD` and `PRODUCTION` are all things people type and none of
  them is a contract.
- `DbConnection.access_mode` — `READ_ONLY` or `READ_WRITE`. A genuinely read-only database role is
  still the better control and this does not replace it; this is the control that exists *here*, for
  the very common case where the only credential anyone has is one that can write. **No permission
  grant overrides it**: a caller with DELETE on the console cannot run a DELETE through a read-only
  connection. New connections default to `READ_ONLY`.

`database/Slice6_5_SafetyFlags.sql` adds both columns and backfills existing connections to
`READ_WRITE` — they were created when every connection could be written to, and silently narrowing
them would break profiles that already work. The default flips to `READ_ONLY` afterwards, so rows
created from now on start closed. Review existing connections after running it.

Slice 8 owes the rest of §23: a run whose **destination** is a production environment requires an
explicit approval, recorded against the run with who approved it.

### §32 Auditability — **Built, extended by slice 8**

Row-level history is automatic for every table via the database triggers (`database/AuditLog.sql`),
attributed through `created_by` / `modified_by`. The console keeps its own append-only statement
history. What is missing is only the migration-run half of the review's list — who ran it, who
approved it, which mapping version, how many rows, which failed, who corrected them — and that
belongs to the run record in slice 8 and the failed-record history in slice 9.

### §33 Mapping versions — **Partly built**

`MigrationProfile.version` exists and `ProfileService.bumpVersion` increments it on structural
changes, so a profile can already say which shape it is on. What does not exist is reproducibility:
nothing pins a run to the version it used, and an old version cannot be read back.

**Decision for slice 8:** the run stores a **snapshot of the resolved mapping** — tables, columns,
transformations, rules — as it was at start, alongside the version number. A snapshot rather than a
version table because a run has to be explicable years later, and reconstructing one from a chain of
edits is exactly the kind of thing that turns out to be impossible on the day it matters.

### §35 Concept separation — **Built**

Project → Environment → Connection is the built hierarchy. `MigrationProfile` with its table
mappings, column mappings, transformations, lookup rules and validation rules is the definition
side. The run side (`MigrationRun`, batches, records, key mappings, failures) is slice 8 and is
already separated in the plan.

---

## Additionally found while reviewing

One thing not in the review, found in built code while checking §1 and §37 against it, and fixed
here: `assertDistinctDestinationColumns` in `MappingService` checked for a duplicated destination
column **only within one table mapping**. Two mappings writing to the same destination table could
each claim `email`, and neither guard noticed — each pass writes its own value and the last to run
wins, so the migrated data would depend on execution order and nothing downstream would catch it.
It now also checks the other included mappings that target the same destination table, and names the
one that already claims the column. This is the guard that fan-in (§6) depends on being correct, so
it had to be right before slice 6.5 rather than after.

---

## Summary of what changed in this pass

| # | Change | File |
|---|---|---|
| 1 | Server-administration SQL (GRANT/REVOKE, role and user management, SET ROLE, database and tablespace DDL, ALTER SYSTEM) refused by the console outright, whatever the caller holds | `service/console/SqlStatementAnalyzer.java`, `service/console/QueryConsoleService.java` |
| 2 | `DbConnection.access_mode` (READ_ONLY / READ_WRITE), enforced in the console above any grant; new connections default to READ_ONLY | `enums/connection/ConnectionAccessMode.java`, `entity/connection/DbConnection.java`, connection DTOs + service + mapper |
| 3 | `Environment.production`; every write against a production environment now needs confirmation, not only unguarded ones | `entity/environment/Environment.java`, environment DTOs + service + mapper, `service/console/QueryConsoleService.java` |
| 4 | Destination-column collisions detected **across** table mappings, not only within one | `service/profile/MappingService.java` |
| 5 | Schema migration for the two new NOT NULL columns, with the backfill reasoning | `database/Slice6_5_SafetyFlags.sql` |

Deliberately **not** changed, with the reason:

- **Excel as a source kind (§8)** — the right change, but a nullable column and an enum nothing sets
  would be dead schema until slice 11. Recorded above as binding on that slice.
- **New transformation and conflict options (§9, §10, §11)** — the engine that would honour them is
  slice 8. Adding them now puts controls in the built wizard that silently do nothing.
- **Console query cancellation (§21)** — a missing feature rather than a hole; the timeout already
  bounds the damage.
- **Per-table `key_strategy` (§3)** — slice 6.5 config, one slice away, and it needs the wizard
  screen that slice builds.

---

## What each future slice now owes

| Slice | Added by this review |
|---|---|
| 6.5 config | `key_strategy` moves to per-table with a profile default, and gains `FROM_SOURCE_COLUMN` |
| 7 dry run | preflight as its own step run before **every** execution; typed error categories; a mapping preview endpoint sharing the dry-run code path; refuse unsupported PostgreSQL types by name |
| 8 engine | keyset pagination, never OFFSET; identity map doubles as the idempotency ledger; atomic-per-logical-record commit; mapping snapshot on the run; production destinations require recorded approval; `CONDITIONAL` mapping type; `DuplicateAction.UPDATE_EXISTING` / `INSERT_ANYWAY`; profile-level null tokens; locale-explicit number cleaning |
| 9 failed records | the full `migration_failed_record` shape from §13; primary vs dependency failures; automatic re-queue of dependents on parent retry; corrections stored as overrides, never written to the source; append-only correction and retry history |
| 11 Excel | widen the profile with `source_kind` and a reader interface first; the engine must not branch on source kind |
| 12 reports | post-migration reconciliation — row counts per logical entity plus configurable checksum columns |
