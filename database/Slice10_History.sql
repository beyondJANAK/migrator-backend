-- =================================================================================================
-- Slice 10 — migration history: recording where each run actually read from and wrote to
-- =================================================================================================
--
-- Run this once against the application database BEFORE starting the backend with slice 10 in it.
--
-- Requirement §17 asks history to store the source and the destination of every run. Until now the
-- run row stored neither — only the two connection ids on the *profile*, reachable by a join. That
-- join is the problem this file fixes, and it is worth being precise about why, because "just join
-- to the connection" is the obvious answer and it is wrong:
--
--   * a profile can be repointed at a different connection tomorrow,
--   * a connection can be renamed,
--   * a connection can be deleted,
--   * an environment can be reclassified from staging to production or back.
--
-- After any one of those, a history that joined out would quietly begin describing somewhere the
-- data never went. That is worse than having no answer, because it is a confident wrong one — and
-- "where did this actually go" is the single question a migration has to be able to answer years
-- later. So the run records the names as they stood when it ran, exactly as it already does for
-- `profile_name` and `destination_production`.
--
-- Everything here is idempotent: running it twice changes nothing the second time.
-- =================================================================================================


-- --- 1. the snapshot columns ---------------------------------------------------------------------
--
-- All nullable, so `ddl-auto` could in principle add them itself. They are here anyway because the
-- backfill in step 2 cannot be, and a database where the columns exist but are empty for every
-- historical run is the outcome this file exists to avoid.

alter table migration_runs
    add column if not exists source_connection_id          bigint,
    add column if not exists source_connection_name        varchar(100),
    add column if not exists source_environment_name       varchar(100),
    add column if not exists destination_connection_id     bigint,
    add column if not exists destination_connection_name   varchar(100),
    add column if not exists destination_environment_name  varchar(100);


-- --- 2. backfill for runs that already happened ---------------------------------------------------
--
-- Best effort, and honestly so. These runs are reconstructed from the profile as it stands TODAY,
-- which is precisely the thing the columns exist to stop relying on — if a profile was repointed
-- since a run, this writes the wrong connection for it. It is still better than leaving the column
-- empty, because for the overwhelming majority of rows the profile has not moved.
--
-- `where source_connection_id is null` keeps it idempotent and, more importantly, means it can
-- never overwrite a value a real run recorded for itself. Only rows that predate this slice are
-- touched.

update migration_runs r
set source_connection_id         = p.source_connection_id,
    source_connection_name       = sc.name,
    source_environment_name      = se.name,
    destination_connection_id    = p.destination_connection_id,
    destination_connection_name  = dc.name,
    destination_environment_name = de.name
from migration_profiles p
         left join db_connections sc on sc.id = p.source_connection_id
         left join environments se on se.id = sc.environment_id
         left join db_connections dc on dc.id = p.destination_connection_id
         left join environments de on de.id = dc.environment_id
where r.profile_id = p.id
  and r.source_connection_id is null
  and r.destination_connection_id is null;


-- --- 3. the index the history screen reads through -------------------------------------------------
--
-- History is filtered by project and date and always ordered newest first, so the index carries the
-- ordering column. `started_at desc` rather than `id desc` is deliberate even though the query
-- orders by id: a resumed run keeps its original id and gets a later start, and a date filter is
-- the commonest thing asked of this screen.

create index if not exists idx_runs_project_started
    on migration_runs (project_id, started_at desc)
    where is_active = true;

-- Runs that wrote to production, which are the ones asked about by name. Partial, because they are
-- a small minority of rows and the whole point of the filter is to isolate them.
create index if not exists idx_runs_production
    on migration_runs (started_at desc)
    where is_active = true and destination_production = true;


-- --- 4. what you should see afterwards --------------------------------------------------------------
--
--   select count(*) filter (where destination_connection_name is null) as unnamed,
--          count(*)                                                    as total
--     from migration_runs;
--     -> unnamed should be 0, unless a run's profile has since been deleted
--
--   select id, profile_name, source_connection_name, destination_connection_name,
--          destination_environment_name, status
--     from migration_runs order by id desc limit 5;
