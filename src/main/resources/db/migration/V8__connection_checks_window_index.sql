-- Backs ConnectionCheckMapper.summary, which filters connection_id with a 24-hour checked_at window.
-- Added in V6 after V6 had already been applied, so it exists on fresh databases but not on any
-- installation created before this migration.
create index if not exists connection_checks_window
    on connection_checks(connection_id, checked_at desc);
