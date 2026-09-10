alter table migration_runs add column rejected_by bigint references users(id);
alter table migration_runs add column rejected_at timestamp;
alter table migration_runs add column rejection_reason varchar(1000);
alter table migration_runs drop constraint migration_runs_status_check;
alter table migration_runs add constraint migration_runs_status_check
    check (status in ('PENDING', 'AWAITING_APPROVAL', 'REJECTED', 'RUNNING', 'PAUSING',
                      'PAUSED', 'CANCELLING', 'CANCELLED', 'COMPLETED', 'FAILED'));
alter table migration_runs add constraint migration_runs_rejection_check
    check (status <> 'REJECTED' or (rejected_by is not null and rejected_at is not null
           and rejection_reason is not null and length(trim(rejection_reason)) > 0
           and approved_by is null and started_at is null));
