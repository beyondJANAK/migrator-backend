alter table users add column if not exists session_version bigint not null default 0;
alter table migration_runs add column if not exists lock_version bigint not null default 0;
alter table migration_runs add column if not exists execution_id varchar(36);
alter table migration_runs drop constraint if exists migration_runs_status_check;
alter table migration_runs add constraint migration_runs_status_check check (status in ('PENDING','AWAITING_APPROVAL','RUNNING','PAUSING','PAUSED','CANCELLING','CANCELLED','COMPLETED','FAILED'));
create unique index if not exists uk_run_execution on migration_runs(execution_id) where execution_id is not null;
-- Deliberately fails if an installation already contains competing active runs. Reconcile them first.
create unique index if not exists uk_profile_active_run on migration_runs(profile_id) where is_active=true and status in ('PENDING','AWAITING_APPROVAL','RUNNING','PAUSING','CANCELLING');
