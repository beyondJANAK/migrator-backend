-- =================================================================================================
-- Slice 12 — reports, and the post-migration reconciliation the platform review requires
-- =================================================================================================
--
-- Run this once against the application database BEFORE starting the backend with slice 12 in it.
--
-- One nullable column, so `ddl-auto` could add it on its own. It is here anyway for the reason every
-- other file in this directory is: a schema change that is only ever applied by `ddl-auto` is one
-- nobody can point at, review, or run against a second environment in a known order.
--
-- Idempotent: running it twice changes nothing the second time.
-- =================================================================================================


-- --- the checksum column (platform review §41) -----------------------------------------------------
--
-- Reconciliation compares the two databases after a run rather than believing this platform's own
-- counters. Row counts prove the right NUMBER of rows arrived; they cannot prove the values did. A
-- sum over an amount column can, and that is the case that matters — a migration that moved every
-- invoice but truncated the pennies passes a count check and fails an audit.
--
-- Nullable and opt-in per table, deliberately. A checksum is only meaningful over a column that is
-- numeric, not null-heavy, and carried across unchanged. Demanding one on every table would produce
-- mostly noise, and a check that is usually noise is a check people learn to ignore.

alter table profile_table_mappings
    add column if not exists reconcile_checksum_column varchar(128);


-- --- what you should see afterwards ------------------------------------------------------------------
--
--   select column_name from information_schema.columns
--    where table_name = 'profile_table_mappings' and column_name = 'reconcile_checksum_column';
--     -> one row


-- --- what this system calls itself -----------------------------------------------------------------
--
-- One row holding the platform's own identity: the name in the sidebar, the logo above it, the
-- address and contact details printed on every report that leaves the building.
--
-- It is *system* metadata, not a company profile, and that decides what belongs here. Anything
-- describing this installation belongs; anything describing a legal entity does not — so there is
-- no registration number and no tax id, because those are facts about a company on an invoice and
-- nothing here is an invoice.
--
-- `address` is one free-text column rather than line1 / line2 / city / state / postcode. That
-- five-field shape is one country's postal form imposed on everybody else's: it forces people to
-- split an address that was never structured that way, and every consumer rejoins it for display
-- anyway.
--
-- "Exactly one row" is enforced in SystemMetadataService rather than in DDL — it is awkward to state
-- as a constraint and is two lines of code. The row is created on first read with the name
-- 'Migrator', so a fresh installation always has an identity to show.

create sequence if not exists system_metadata_seq increment by 1;

create table if not exists system_metadata
(
    id                bigint       not null primary key,
    name              varchar(150) not null,
    address           varchar(500),
    email             varchar(150),
    phone             varchar(50),
    website           varchar(200),
    -- Printed at the foot of every report. A confidentiality notice is a legal decision rather
    -- than a design one, so it is configured rather than hardcoded.
    report_footer     varchar(500),
    logo_object_key   varchar(255),
    logo_content_type varchar(100),
    logo_file_name    varchar(255),
    created_date      timestamp,
    created_by        bigint,
    modified_date     timestamp,
    modified_by       bigint,
    is_active         boolean      not null default true
);

-- An earlier draft of this slice called it `company_profile` and split the address into numbered
-- lines. Dropped rather than migrated: it was never populated on any installation, and carrying a
-- rename plus a column merge for a table with no rows in it would be ceremony for nothing.
drop table if exists company_profile;
drop sequence if exists company_profile_seq;

-- The SETTINGS module is seeded by RbacSeeder on startup; no row is inserted here. Grant
-- SETTINGS:UPDATE to whoever should be able to change the system's identity — reading it needs no
-- permission at all, because the sidebar renders it on every page.
