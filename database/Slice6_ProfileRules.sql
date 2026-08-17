-- Slice 6 - primary key handling, transformations, validation and FK lookups (§10-§13).
--
-- Run this ONCE per database that already has migration profiles from slice 5, BEFORE starting
-- the app on this code. On a database with no `profile_table_mappings` rows it is unnecessary but
-- harmless.
--
-- Why it exists: slice 6 adds NOT NULL columns to `profile_table_mappings`. Hibernate's
-- `ddl-auto: update` emits a plain `ALTER TABLE ... ADD COLUMN ... not null`, which PostgreSQL
-- rejects on a table that already has rows because the existing ones would have no value. Adding
-- the columns here with a DEFAULT first means the ALTER succeeds and Hibernate then finds them
-- already present and does nothing.
--
-- Every statement is idempotent, so re-running it is safe.
--
--   psql "postgresql://postgres:postgres@localhost:5433/migrator_db" -f database/Slice6_ProfileRules.sql

begin;

-- §10 Primary key handling ---------------------------------------------------------------------

alter table profile_table_mappings
    add column if not exists write_mode varchar(25) not null default 'INSERT';

-- Which columns identify an existing row. Nullable: only UPDATE and UPSERT need it, and the
-- application refuses to save those without it.
alter table profile_table_mappings
    add column if not exists key_columns varchar(500);

alter table profile_table_mappings
    add column if not exists duplicate_action varchar(20) not null default 'FAIL';

-- §10 "Sequence handling" - resync a serial after an insert-with-ids, which does not advance it.
alter table profile_table_mappings
    add column if not exists reset_sequence boolean not null default false;

-- §13 table-scoped validation --------------------------------------------------------------------

alter table profile_table_mappings
    add column if not exists detect_duplicate_rows boolean not null default false;

alter table profile_table_mappings
    add column if not exists validate_foreign_keys boolean not null default false;

commit;

-- The three rule tables (`profile_lookup_rules`, `profile_transformations`,
-- `profile_validation_rules`) and their sequences are new, so `ddl-auto: update` creates them on
-- the next startup with nothing to migrate. They are listed here only so this file is a complete
-- record of what slice 6 added to the schema.
--
-- Once the app has started and created them, add the three to database/AuditLog.sql alongside the
-- other audited tables and re-run it:
--
--   select audit_table('profile_lookup_rules');
--   select audit_table('profile_transformations');
--   select audit_table('profile_validation_rules');
