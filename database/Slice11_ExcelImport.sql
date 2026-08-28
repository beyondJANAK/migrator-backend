-- =================================================================================================
-- Slice 11 — Excel import: a workbook becomes a source kind, not a second migration system
-- =================================================================================================
--
-- Run this once against the application database BEFORE starting the backend with slice 11 in it.
--
-- This is the schema half of the platform review's §8, which is the one architectural point in that
-- review that contradicted already-built schema. Recorded here in full, because the change below
-- looks small and is not:
--
--   `migration_profiles.source_connection_id` was NOT NULL and referenced `db_connections`. That
--   builds "the source is a PostgreSQL database" into the profile table itself. Excel import would
--   then have had two options, and both are the outcome the review warns about: a parallel profile
--   table (a second migration system, with its own mappings, its own transformations, its own bugs),
--   or a column the schema calls mandatory that the code quietly treats as optional.
--
-- So the column becomes nullable and `source_kind` says which of the two references applies. The
-- requirement is enforced in ProfileService rather than by a check constraint, deliberately: a
-- constraint spanning two nullable columns would have to be rewritten for every source kind added
-- after this one, and CSV and API are already named as the direction.
--
-- Everything is idempotent: running it twice changes nothing the second time.
-- =================================================================================================


-- --- 1. uploaded workbooks -----------------------------------------------------------------------
--
-- The file itself lives in MinIO, not here. What is stored is the handle plus the facts a mapping
-- editor needs before anybody opens the file — sheet names, column names, row counts — so building
-- a mapping never touches object storage.

create sequence if not exists excel_source_seq increment by 1;

create table if not exists excel_sources
(
    id            bigint       not null primary key,
    project_id    bigint       not null,
    file_name     varchar(255) not null,
    -- Generated, never derived from the file name: two people uploading customers.xlsx must not
    -- overwrite each other, and a user-supplied name can contain a path separator.
    object_key    varchar(255) not null,
    size_bytes    bigint       not null default 0,
    extension     varchar(10)  not null,
    sheet_count   integer      not null default 0,
    -- The upload succeeds and the parse is what fails. A file sitting in the list with no sheets and
    -- no explanation is the most confusing possible outcome, so the reason lives on the row.
    parse_error   text,
    created_date  timestamp,
    created_by    bigint,
    modified_date timestamp,
    modified_by   bigint,
    is_active     boolean      not null default true
);

create index if not exists idx_excel_source_project on excel_sources (project_id);


-- --- 2. sheets — a sheet is a source dataset, exactly as a table is ---------------------------------
--
-- Modelled as its own row rather than as a name inside the workbook, so `source_table` on a table
-- mapping can hold a sheet name and mean it. That is what lets the whole mapping layer work on a
-- spreadsheet with no second mapping table and no nullable columns for the Excel case.

create sequence if not exists excel_sheet_seq increment by 1;

create table if not exists excel_sheets
(
    id              bigint       not null primary key,
    excel_source_id bigint       not null,
    sheet_name      varchar(128) not null,
    sheet_index     integer      not null default 0,
    -- Configurable, not assumed to be the first row. Real spreadsheets routinely carry a title row,
    -- a blank, then the headers — and reading the title as the header names every column after the
    -- report the file came from, which fails at mapping time pointing nowhere near the cause.
    header_row      integer      not null default 0,
    columns_json    text,
    row_count       bigint       not null default 0,
    created_date    timestamp,
    created_by      bigint,
    modified_date   timestamp,
    modified_by     bigint,
    is_active       boolean      not null default true
);

create index if not exists idx_excel_sheet_source on excel_sheets (excel_source_id);


-- --- 3. widening the profile (the §8 change) --------------------------------------------------------

alter table migration_profiles
    add column if not exists source_kind     varchar(20),
    add column if not exists excel_source_id bigint;

-- Backfill BEFORE the not-null, in that order. Hibernate cannot add a NOT NULL column to a populated
-- table — `ddl-auto` emits a plain ALTER TABLE ADD COLUMN ... not null and PostgreSQL rejects it on
-- a table with rows. This is the same trap slice 6 and slice 6.5 hit; doing it by hand is why this
-- file exists rather than trusting ddl-auto to work it out.
update migration_profiles set source_kind = 'DATABASE' where source_kind is null;

alter table migration_profiles alter column source_kind set not null;
alter table migration_profiles alter column source_kind set default 'DATABASE';

alter table migration_profiles
    drop constraint if exists migration_profiles_source_kind_check;
alter table migration_profiles
    add constraint migration_profiles_source_kind_check
        check (source_kind in ('DATABASE', 'EXCEL'));

-- The point of the whole slice: the source connection is no longer mandatory.
alter table migration_profiles alter column source_connection_id drop not null;


-- --- 4. what you should see afterwards ---------------------------------------------------------------
--
--   select is_nullable from information_schema.columns
--    where table_name = 'migration_profiles' and column_name = 'source_connection_id';
--     -> YES
--
--   select source_kind, count(*) from migration_profiles group by source_kind;
--     -> every existing profile is DATABASE; none is left null
--
--   select count(*) from excel_sources;   -> 0 on a first run
