-- Slice 8 - the migration engine: runs, per-table checkpoints, the identity map, failed records.
--
-- Run this ONCE per database, BEFORE starting the app on this code.
--
-- Unlike the earlier slice files this one creates tables rather than adding columns, so on an empty
-- database Hibernate's `ddl-auto: update` would produce most of it anyway. It is here for the parts
-- `ddl-auto` does not do and that this slice genuinely depends on: the composite indexes. The
-- identity map is read once per foreign key per row, so on a ten-million-row migration the
-- difference between an index seek and a sequential scan is the difference between a migration and
-- a hang.
--
-- Every statement is idempotent, so re-running it is safe.
--
--   psql "postgresql://postgres:postgres@localhost:5433/migrator_db" -f database/Slice8_MigrationEngine.sql

begin;

-- Repair: a stale enum check constraint from slice 6 -----------------------------------------------
--
-- Found while running the engine end to end. Hibernate writes a CHECK constraint listing an enum's
-- values when it first creates the column, and `ddl-auto: update` never revises one afterwards. So
-- `profile_column_mappings.mapping_type` still permits only the five values ColumnMappingType had
-- when the column was created, and LOOKUP - added in slice 6, with a whole rule table behind it -
-- has never been saveable on a database created before it. The symptom is a 500 reading
-- "Data violates a database constraint" when saving a lookup column mapping.
--
-- Rebuilt rather than dropped: the constraint is worth having, it was simply written once and left.
-- Anything reaching it has already been through the enum on the way in, so this is a backstop
-- against a hand-edited row rather than the application's own validation.

alter table profile_column_mappings
    drop constraint if exists profile_column_mappings_mapping_type_check;

alter table profile_column_mappings
    add constraint profile_column_mappings_mapping_type_check
    check (mapping_type in ('DIRECT', 'CONSTANT', 'MERGE', 'SPLIT', 'EXPRESSION', 'LOOKUP'));

-- Sequences ---------------------------------------------------------------------------------------
-- The id map and failed records allocate in blocks (100 and 50), because a run inserts them by the
-- million and a sequence round trip per row would be most of the write time.

create sequence if not exists migration_run_seq start with 1 increment by 1;
create sequence if not exists migration_run_table_seq start with 1 increment by 1;
create sequence if not exists migration_id_map_seq start with 1 increment by 100;
create sequence if not exists migration_failed_record_seq start with 1 increment by 50;

-- Runs --------------------------------------------------------------------------------------------

create table if not exists migration_runs (
    id                      bigint primary key,
    project_id              bigint       not null,
    profile_id              bigint       not null,
    profile_name            varchar(100) not null,
    profile_version         integer      not null default 1,
    -- The resolved mapping as it was at start (platform review §33). A run has to be explicable
    -- years later, and reconstructing a mapping from a chain of edits is the kind of thing that
    -- turns out to be impossible on the day it matters.
    mapping_snapshot        text,
    status                  varchar(20)  not null default 'PENDING',
    trigger_kind            varchar(20)  not null default 'MANUAL',
    resumed_from_run_id     bigint,
    started_at              timestamp,
    finished_at             timestamp,
    total_rows              bigint       not null default 0,
    processed_rows          bigint       not null default 0,
    success_rows            bigint       not null default 0,
    failed_rows             bigint       not null default 0,
    skipped_rows            bigint       not null default 0,
    current_table           varchar(256),
    -- §23. Recorded on the run rather than read back from the environment later: whether this run
    -- needed confirmation is a fact about the run, and reclassifying the environment afterwards
    -- must not rewrite its history in either direction.
    destination_production  boolean      not null default false,
    approved_by             bigint,
    approved_at             timestamp,
    error_message           text,
    is_active               boolean      not null default true,
    created_by              bigint,
    created_date            timestamp,
    modified_by             bigint,
    modified_date           timestamp
);

create index if not exists idx_run_project on migration_runs (project_id, id desc);
-- The "is a run of this profile already going" guard, checked on every start.
create index if not exists idx_run_profile_status on migration_runs (profile_id, status);

-- Per-table progress, and the checkpoint ------------------------------------------------------------

create table if not exists migration_run_tables (
    id                  bigint primary key,
    run_id              bigint       not null,
    table_mapping_id    bigint       not null,
    source_table        varchar(128) not null,
    destination_table   varchar(128) not null,
    run_order           integer      not null default 0,
    status              varchar(20)  not null default 'PENDING',
    estimated_rows      bigint       not null default 0,
    processed_rows      bigint       not null default 0,
    success_rows        bigint       not null default 0,
    failed_rows         bigint       not null default 0,
    skipped_rows        bigint       not null default 0,
    -- Keyset checkpoint: the source key of the last row committed, as text so one column serves a
    -- bigint key, a uuid key and a natural string key.
    last_key            varchar(512),
    key_column          varchar(128),
    deferred_done       boolean      not null default false,
    started_at          timestamp,
    finished_at         timestamp,
    error_message       text,
    is_active           boolean      not null default true,
    created_by          bigint,
    created_date        timestamp,
    modified_by         bigint,
    modified_date       timestamp
);

create index if not exists idx_run_table_run on migration_run_tables (run_id, run_order);

-- The identity map ------------------------------------------------------------------------------------
-- No audit columns and no is_active, deliberately: there is one row per migrated entity, and four
-- audit values plus a soft-delete flag on each would be tens of millions of values recording that
-- nobody has ever edited a hash. They live and die with their run.

create table if not exists migration_id_map (
    id                    bigint primary key,
    run_id                bigint        not null,
    logical_entity        varchar(100)  not null,
    business_key_hash     varchar(64)   not null,
    business_key_text     varchar(1000) not null,
    destination_table     varchar(128)  not null,
    destination_key       varchar(512)  not null,
    destination_key_type  varchar(64)
);

-- Not an optimisation - this is the access path. Every foreign key resolved during a run is one
-- lookup on exactly these three columns.
create index if not exists idx_id_map_lookup
    on migration_id_map (run_id, logical_entity, business_key_hash);
create index if not exists idx_id_map_run on migration_id_map (run_id);

-- Failed records ----------------------------------------------------------------------------------------
-- The full shape from the platform review §13, written by the engine from the first run. Slice 9
-- adds the correction overrides and retry history on top; settling the shape now means those are
-- new columns on a table that already means the right thing.

create table if not exists migration_failed_records (
    id                   bigint primary key,
    run_id               bigint       not null,
    run_table_id         bigint,
    table_mapping_id     bigint       not null,
    source_table         varchar(128) not null,
    destination_table    varchar(128) not null,
    source_reference     varchar(512),
    -- Enough to retry without the source database, which is often switched off soon after a
    -- migration - a failed record that can only be explained by going back to it is one that can
    -- never be explained.
    source_payload       text,
    transformed_payload  text,
    error_category       varchar(25)  not null,
    error_column         varchar(128),
    error_message        text,
    error_code           varchar(20),
    failure_kind         varchar(20)  not null default 'PRIMARY',
    status               varchar(20)  not null default 'OPEN',
    retry_count          integer      not null default 0,
    is_active            boolean      not null default true,
    created_by           bigint,
    created_date         timestamp,
    modified_by          bigint,
    modified_date        timestamp
);

create index if not exists idx_failed_run on migration_failed_records (run_id);
create index if not exists idx_failed_run_status on migration_failed_records (run_id, status);

commit;
