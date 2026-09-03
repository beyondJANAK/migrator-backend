-- Slice 15 - Audit trail (Project_Requirement.md §23).
--
-- The trigger machinery already exists (database/AuditLog.sql); this widens what it covers and
-- teaches audit_logs to hold the one tracked event that is not a row change at all - a login.
-- Idempotent: safe to re-run.
--
--   psql -h localhost -p 5433 -U postgres -d migrator_db -f database/Slice15_AuditTrail.sql


-- 1. Sign-in events -------------------------------------------------------------------------------
--
-- §23 asks for "User Login" alongside six kinds of change. A login changes no row, so no trigger can
-- see it - the application writes these itself. That means audit_logs holds two sorts of fact now:
-- what changed, and who came in. Keeping them in one table is deliberate; the question anybody asks
-- of an audit trail is "what happened around 14:30 on Tuesday", and answering it from two tables
-- with two orderings is how you end up with two half-answers.
--
-- LOGIN_FAILED is here for the same reason the other two are: a run of them is the only signal this
-- application has that somebody is guessing at an account, and it is worthless if it is not stored
-- beside the login that eventually succeeded.
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_check;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_action_check
    CHECK (action IN ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE',
                      'LOGIN', 'LOGOUT', 'LOGIN_FAILED'));

-- The audit screen's default view is "everything, newest first", which the existing index cannot
-- serve - it leads with table_name. One column, because that one ordering is the whole screen.
CREATE INDEX IF NOT EXISTS idx_audit_recent ON audit_logs (action_date DESC);


-- 2. A trigger that ignores updates ---------------------------------------------------------------
--
-- migration_runs must be audited on creation and deletion but NOT on update: the engine rewrites the
-- counters on that row after every batch, so the ordinary trigger would write an audit row per batch
-- - hundreds of thousands on a large migration, all of them saying "processed_rows went up". That is
-- not a trail, it is the progress bar written down twice.
--
-- What a run did is already recorded properly, in migration_runs itself and in migration_run_tables,
-- and the History screen (slice 10) is the place it is read. The audit trail's job here is narrower
-- and worth having: somebody started a migration, and somebody removed one.
CREATE OR REPLACE FUNCTION audit_table_lifecycle(target regclass)
RETURNS VOID
LANGUAGE plpgsql
AS $$
BEGIN
    EXECUTE format('DROP TRIGGER IF EXISTS audit_trigger_row ON %s', target);
    EXECUTE format('DROP TRIGGER IF EXISTS audit_trigger_lifecycle ON %s', target);
    EXECUTE format(
        'CREATE TRIGGER audit_trigger_lifecycle AFTER INSERT OR DELETE ON %s ' ||
        'FOR EACH ROW EXECUTE FUNCTION if_modified_func()', target);
END;
$$;


-- 3. Coverage -------------------------------------------------------------------------------------
--
-- Configuration tables get the full trigger. Every row in them is something a person decided, and
-- "who changed this mapping, and to what" is the question the trail exists to answer.
SELECT audit_table('migration_profiles');
SELECT audit_table('profile_table_mappings');
SELECT audit_table('profile_column_mappings');
SELECT audit_table('profile_lookup_rules');
SELECT audit_table('profile_validation_rules');
SELECT audit_table('profile_transformations');
SELECT audit_table('profile_source_joins');
SELECT audit_table('excel_sources');
SELECT audit_table('excel_sheets');
SELECT audit_table('system_metadata');
SELECT audit_table('app_modules');

-- Lifecycle only - see the note above.
SELECT audit_table_lifecycle('migration_runs');

-- Deliberately NOT audited, and each for its own reason rather than by oversight:
--
--   migration_failed_records  written per rejected row, up to 50,000 a run. The record is the
--                             audit; slice 9's migration_record_events is its append-only history.
--   migration_record_events   append-only already. Auditing it would store every row twice.
--   migration_run_tables      counters rewritten per batch, like migration_runs.
--   migration_id_map          one row per migrated row. The largest table in the database.
--   notifications             read_at flips on every glance; nobody audits who read their mail.
--   query_history/query_tabs  the console's own scratch space, already a history of itself.
--   audit_logs                immutable by trigger. Auditing the audit is a loop.
