-- Slice 6.5 - cross-table identity and joined sources (docs/RELATIONSHIPS.md).
--
-- Run this ONCE per database that already has migration profiles, BEFORE starting the app on this
-- code. On an empty database it is unnecessary but harmless.
--
-- Why it exists: this slice adds NOT NULL columns to tables that already have rows, and relaxes
-- three that were NOT NULL and can no longer be. Hibernate's `ddl-auto: update` emits a plain
-- `ALTER TABLE ... ADD COLUMN ... not null`, which PostgreSQL rejects on a populated table, and it
-- never drops a NOT NULL constraint at all - so the second half of this file is the only thing
-- that will do it.
--
-- Every statement is idempotent, so re-running it is safe.
--
--   psql "postgresql://postgres:postgres@localhost:5433/migrator_db" -f database/Slice6_5_Identity.sql

begin;

-- §7 Key strategy --------------------------------------------------------------------------------
-- Where the destination row's primary key comes from. The profile carries the default and a table
-- mapping may override it, which is why one column is NOT NULL and the other is not: a run
-- routinely preserves ids for small reference tables and generates them for the large ones.
--
-- DESTINATION_GENERATED is the safe backfill. It is what every profile written before this slice
-- was implicitly doing on any table not set to INSERT_WITH_IDS.

alter table migration_profiles
    add column if not exists key_strategy varchar(30) not null default 'DESTINATION_GENERATED';

alter table profile_table_mappings
    add column if not exists key_strategy varchar(30);

alter table profile_table_mappings
    add column if not exists key_source_column varchar(128);

-- Existing mappings that carry the source's ids already made this decision through their write
-- mode; the two now have to agree, and the application refuses to save a mapping where they do
-- not. Setting it here means those profiles keep saving rather than failing on the next edit.
update profile_table_mappings
set key_strategy = 'PRESERVE_SOURCE'
where write_mode = 'INSERT_WITH_IDS' and key_strategy is null;

-- §2 The business key ----------------------------------------------------------------------------
-- What identifies one instance of the thing this mapping produces, in data terms rather than
-- storage terms. Both nullable: a table nothing references needs neither, and requiring them
-- everywhere would be ceremony on the common case.

alter table profile_table_mappings
    add column if not exists logical_entity varchar(100);

alter table profile_table_mappings
    add column if not exists source_business_key varchar(500);

-- §4 Two-phase writes ----------------------------------------------------------------------------
-- IMMEDIATE for everything that exists: nothing written before this slice was deferred, and
-- deferring is only possible on a nullable column anyway.

alter table profile_column_mappings
    add column if not exists resolve_phase varchar(20) not null default 'IMMEDIATE';

-- §3 Identity-map lookups -------------------------------------------------------------------------
-- Existing rules all query the destination, which is the behaviour built in slice 6.

alter table profile_lookup_rules
    add column if not exists resolve_via varchar(25) not null default 'DESTINATION_QUERY';

alter table profile_lookup_rules
    add column if not exists source_entity varchar(100);

-- A rule resolving through the identity map has no table to search and no column to match on, so
-- these three stop being required. Hibernate will not drop a NOT NULL of its own accord - without
-- this, saving such a rule fails at the insert with a constraint violation rather than being
-- stored with the columns empty.

alter table profile_lookup_rules alter column lookup_table drop not null;
alter table profile_lookup_rules alter column match_column drop not null;
alter table profile_lookup_rules alter column return_column drop not null;

-- §5 Joined sources -------------------------------------------------------------------------------
-- One destination row drawing its columns from more than one source table. Created here rather
-- than left to `ddl-auto` only so the sequence and the indexes are right; on a fresh database
-- Hibernate would produce the table but not these.

create sequence if not exists profile_source_join_seq start with 1 increment by 1;

create table if not exists profile_source_joins (
    id                  bigint primary key,
    table_mapping_id    bigint       not null,
    profile_id          bigint       not null,
    join_type           varchar(20)  not null default 'LEFT',
    join_schema         varchar(128),
    join_table          varchar(128) not null,
    alias               varchar(60)  not null,
    join_on             varchar(1000) not null,
    execution_order     integer      not null default 0,
    is_active           boolean      not null default true,
    created_by          bigint,
    created_date        timestamp,
    modified_by         bigint,
    modified_date       timestamp
);

-- Every read of this table is "the joins for one mapping" or "the joins for one profile"; both are
-- covered here rather than by a scan that grows with every profile in the database.
create index if not exists idx_source_join_table_mapping
    on profile_source_joins (table_mapping_id);
create index if not exists idx_source_join_profile
    on profile_source_joins (profile_id);

commit;
