-- =================================================================================================
-- Slice 9 — failed records: corrections, retry history, and the spreadsheet round trip
-- =================================================================================================
--
-- Run this once against the application database BEFORE starting the backend with slice 9 in it.
--
-- Why by hand rather than letting Hibernate do it: `ddl-auto: update` can add a nullable column to a
-- populated table, and every column here is nullable, so in principle it could. It cannot create the
-- sequence with a sane allocation size, cannot create partial indexes, and — the reason that
-- actually matters — cannot widen the `status` check constraint on `migration_failed_records`. That
-- constraint was written in slice 8 from the enum as it stood; nothing in `ddl-auto` revisits an
-- existing check, so a value the enum gained later is refused at insert time by a constraint no one
-- remembers writing. Slice 8 hit exactly this with the `LOOKUP` mapping type and it had been
-- silently unsaveable for a whole slice. This file re-asserts every constraint it touches.
--
-- Everything is idempotent: running it twice changes nothing the second time.
-- =================================================================================================


-- --- 1. the columns a correction and its outcome need --------------------------------------------
--
-- `corrected_payload` sits BESIDE `source_payload`, never over it. A correction that made things
-- worse has to stay visible, and the original row as it was read is the only thing that can be
-- compared against. The retry reads the corrected one in preference; the source database is never
-- written to in any flow.

alter table migration_failed_records
    add column if not exists corrected_payload text,
    add column if not exists corrected_at      timestamp,
    add column if not exists corrected_by      bigint,
    add column if not exists last_retry_at     timestamp,
    add column if not exists resolved_at       timestamp,
    add column if not exists destination_key   varchar(512),
    add column if not exists discard_reason    varchar(500);


-- --- 2. the append-only history ------------------------------------------------------------------
--
-- No `is_active`. Every other table in the schema soft-deletes, and this one deliberately does not:
-- a history row you can hide is not a history anybody can rely on. Nothing ever updates or deletes
-- these except a project being removed entirely.

create sequence if not exists migration_record_event_seq increment by 50;

create table if not exists migration_record_events
(
    id               bigint       not null primary key,
    failed_record_id bigint       not null,
    run_id           bigint       not null,
    event_type       varchar(20)  not null,
    detail           text,
    payload          text,
    created_date     timestamp,
    created_by       bigint,
    modified_date    timestamp,
    modified_by      bigint
);

create index if not exists idx_record_event_record on migration_record_events (failed_record_id);
create index if not exists idx_record_event_run on migration_record_events (run_id);


-- --- 3. enum check constraints, re-asserted from the enums as they stand now ----------------------
--
-- Dropped and recreated rather than added conditionally. `add constraint if not exists` does not
-- exist in PostgreSQL, and an existing constraint written against an older enum is precisely the
-- failure this section is here to prevent — so the old one goes whatever it said.

alter table migration_record_events
    drop constraint if exists migration_record_events_event_type_check;
alter table migration_record_events
    add constraint migration_record_events_event_type_check
        check (event_type in ('CORRECTED', 'IMPORTED', 'RETRIED', 'RESOLVED', 'DISCARDED', 'REOPENED'));

alter table migration_failed_records
    drop constraint if exists migration_failed_records_status_check;
alter table migration_failed_records
    add constraint migration_failed_records_status_check
        check (status in ('OPEN', 'RETRYING', 'RESOLVED', 'DISCARDED'));

alter table migration_failed_records
    drop constraint if exists migration_failed_records_failure_kind_check;
alter table migration_failed_records
    add constraint migration_failed_records_failure_kind_check
        check (failure_kind in ('PRIMARY', 'DEPENDENCY'));

alter table migration_failed_records
    drop constraint if exists migration_failed_records_error_category_check;
alter table migration_failed_records
    add constraint migration_failed_records_error_category_check
        check (error_category in ('SCHEMA', 'TYPE', 'TRANSFORM', 'VALIDATION', 'RELATIONSHIP',
                                  'CONSTRAINT', 'CONNECTION'));


-- --- 4. the indexes the queue screen actually reads through --------------------------------------
--
-- Partial, on `status = 'OPEN'`. A completed migration's queue is nearly all RESOLVED within days of
-- anybody working through it, while every screen and every retry asks only for the open ones — so a
-- full index would grow with the history and be read for the small live part of it. The partial
-- index stays the size of the work remaining.
--
-- The retry's own ordering is (table_mapping_id, id): it opens one prepared insert per destination
-- table, and an interleaved order would reopen the same statement over and over.

create index if not exists idx_failed_open_by_table
    on migration_failed_records (run_id, table_mapping_id, id)
    where status = 'OPEN' and is_active = true;

create index if not exists idx_failed_open_kind
    on migration_failed_records (run_id, failure_kind)
    where status = 'OPEN' and is_active = true;


-- --- 5. what you should see afterwards ------------------------------------------------------------
--
--   select column_name from information_schema.columns
--    where table_name = 'migration_failed_records' and column_name like 'corrected%';
--     -> corrected_at, corrected_by, corrected_payload
--
--   select count(*) from migration_record_events;   -> 0 on a first run
--
--   select conname, pg_get_constraintdef(oid) from pg_constraint
--    where conrelid = 'migration_failed_records'::regclass and contype = 'c';
--     -> status, failure_kind and error_category checks, each listing every value of its enum
