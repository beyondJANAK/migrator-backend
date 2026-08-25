-- Safety flags on environments and connections, from the platform review (§21, §22, §23).
--
-- Run this ONCE per database that already has environments or connections, BEFORE starting the
-- app on this code. On an empty database it is unnecessary but harmless.
--
-- Why it exists: both columns are NOT NULL. Hibernate's `ddl-auto: update` emits a plain
-- `ALTER TABLE ... ADD COLUMN ... not null`, which PostgreSQL rejects on a table that already has
-- rows because the existing ones would have no value. Adding them here with a DEFAULT first means
-- the ALTER succeeds and Hibernate then finds them already present and does nothing.
--
-- Every statement is idempotent, so re-running it is safe.
--
--   psql "postgresql://postgres:postgres@localhost:5433/migrator_db" -f database/Slice6_5_SafetyFlags.sql

begin;

-- §23 Environment protection --------------------------------------------------------------------
-- Marks the environment that gets an extra confirmation before anything is written to it. Defaults
-- to false, and is deliberately NOT inferred from the code: "LIVE", "PROD" and "PRODUCTION" are all
-- things people type, and guessing wrong here fails in the direction that matters.

alter table environments
    add column if not exists production boolean not null default false;

-- §22 / §21 Connection access mode ---------------------------------------------------------------
-- What this platform may do through the connection, whatever the credential would allow and
-- whatever anyone has been granted. New rows default to READ_ONLY.
--
-- Existing rows are backfilled to READ_WRITE rather than to the default: they were created when
-- every connection could be written to, and silently narrowing them would break profiles and
-- consoles that already work. Review them afterwards and set the ones that should not be written
-- to - this query lists them:
--
--   select e.code as environment, c.code, c.name, c.access_mode
--   from db_connections c join environments e on e.id = c.environment_id
--   order by e.display_order, c.name;

alter table db_connections
    add column if not exists access_mode varchar(20) not null default 'READ_WRITE';

-- The default flips to READ_ONLY only after the backfill above has run, so rows that existed
-- before this file keep the behaviour they had and rows created after it start closed. Splitting
-- it this way is also what makes the file safe to re-run: a second run adds nothing and therefore
-- overwrites nothing, so a connection somebody has since set to READ_ONLY stays that way.
alter table db_connections
    alter column access_mode set default 'READ_ONLY';

commit;
