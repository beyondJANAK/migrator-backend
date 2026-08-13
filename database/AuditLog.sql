-- Generic row-level audit trail (Project_Requirement.md §23, BACKEND_PROJECT_PATTERN.md §15-16).
-- Hand-run SQL, applied once per environment (psql -f database/AuditLog.sql) - schema itself is
-- managed by Hibernate ddl-auto, but ddl-auto cannot create trigger functions, so this script is
-- separate, same as the reference project's approach. One audit_logs table + one trigger function
-- attached to every table that needs auditing; new tables must explicitly call
-- audit_table(regclass) below (no reference AuditLog.sql was found under the uniora reference
-- repo's docs/ or root at the time of writing, so this is a reasonably standard Postgres
-- implementation of the same idea: JSONB old/new diff, keyed by table + row id, actor resolved
-- from the app-written created_by/modified_by columns).
--
-- Run again (safe/idempotent) whenever a new table needs auditing - add a
-- `SELECT audit_table('<table>');` line at the bottom for it.

CREATE TABLE IF NOT EXISTS audit_logs (
    id                BIGSERIAL PRIMARY KEY,
    table_name        TEXT NOT NULL,
    reference_id      TEXT,
    rel_id            OID,
    action            TEXT NOT NULL CHECK (action IN ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE')),
    action_by         TEXT,
    action_date       TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    txid              BIGINT,
    application_name  TEXT,
    ip_address        INET,
    row_data          JSONB,
    changed_fields    JSONB,
    new_data          JSONB
);

CREATE INDEX IF NOT EXISTS idx_audit_history ON audit_logs (table_name, reference_id, action_date DESC);
CREATE INDEX IF NOT EXISTS idx_audit_row_data ON audit_logs USING GIN (row_data);

-- Redacts any JSON key that looks like a credential before it's persisted to audit_logs.
CREATE OR REPLACE FUNCTION audit_redact(data JSONB)
RETURNS JSONB
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    result JSONB := data;
    key TEXT;
BEGIN
    IF data IS NULL THEN
        RETURN NULL;
    END IF;
    FOR key IN SELECT jsonb_object_keys(data) LOOP
        IF key ~* '(password|token|secret|otp|credential|hash)' THEN
            result := jsonb_set(result, ARRAY[key], '"***REDACTED***"'::jsonb);
        END IF;
    END LOOP;
    RETURN result;
END;
$$;

CREATE OR REPLACE FUNCTION if_modified_func()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, public
AS $$
DECLARE
    v_old_data JSONB;
    v_new_data JSONB;
    v_changed JSONB := '{}'::jsonb;
    v_ref_id TEXT;
    v_actor TEXT;
    k TEXT;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        v_old_data := audit_redact(to_jsonb(OLD));
        v_new_data := audit_redact(to_jsonb(NEW));

        FOR k IN SELECT jsonb_object_keys(v_new_data) LOOP
            IF (v_old_data -> k) IS DISTINCT FROM (v_new_data -> k) THEN
                v_changed := v_changed || jsonb_build_object(k, v_new_data -> k);
            END IF;
        END LOOP;

        -- Skip no-op updates (save-without-changes) entirely.
        IF v_changed = '{}'::jsonb THEN
            RETURN NEW;
        END IF;

        v_ref_id := (to_jsonb(NEW) ->> 'id');
        v_actor := COALESCE((to_jsonb(NEW) ->> 'modified_by'), (to_jsonb(NEW) ->> 'created_by'), 'SYSTEM');

        INSERT INTO audit_logs (table_name, reference_id, rel_id, action, action_by, txid,
                                 application_name, ip_address, row_data, changed_fields, new_data)
        VALUES (TG_TABLE_NAME, v_ref_id, TG_RELID, 'UPDATE', v_actor, txid_current(),
                current_setting('application_name', true), inet_client_addr(),
                v_old_data, v_changed, v_new_data);
        RETURN NEW;

    ELSIF TG_OP = 'INSERT' THEN
        v_new_data := audit_redact(to_jsonb(NEW));
        v_ref_id := (to_jsonb(NEW) ->> 'id');
        v_actor := COALESCE((to_jsonb(NEW) ->> 'created_by'), 'SYSTEM');

        INSERT INTO audit_logs (table_name, reference_id, rel_id, action, action_by, txid,
                                 application_name, ip_address, new_data)
        VALUES (TG_TABLE_NAME, v_ref_id, TG_RELID, 'INSERT', v_actor, txid_current(),
                current_setting('application_name', true), inet_client_addr(), v_new_data);
        RETURN NEW;

    ELSIF TG_OP = 'DELETE' THEN
        v_old_data := audit_redact(to_jsonb(OLD));
        v_ref_id := (to_jsonb(OLD) ->> 'id');
        v_actor := COALESCE(current_setting('audit.app_user_id', true), 'SYSTEM');

        INSERT INTO audit_logs (table_name, reference_id, rel_id, action, action_by, txid,
                                 application_name, ip_address, row_data)
        VALUES (TG_TABLE_NAME, v_ref_id, TG_RELID, 'DELETE', v_actor, txid_current(),
                current_setting('application_name', true), inet_client_addr(), v_old_data);
        RETURN OLD;
    END IF;
    RETURN NULL;
END;
$$;

-- Prevent tampering with the audit trail itself.
CREATE OR REPLACE FUNCTION audit_logs_immutable()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF current_setting('audit.allow_mutation', true) = 'true' THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'audit_logs rows are immutable';
END;
$$;

DROP TRIGGER IF EXISTS audit_logs_immutable_trigger ON audit_logs;
CREATE TRIGGER audit_logs_immutable_trigger
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_immutable();

-- Attaches the row-level audit trigger to a given table. Call this for every table that
-- needs a change history (idempotent - safe to re-run).
CREATE OR REPLACE FUNCTION audit_table(target regclass)
RETURNS VOID
LANGUAGE plpgsql
AS $$
BEGIN
    EXECUTE format('DROP TRIGGER IF EXISTS audit_trigger_row ON %s', target);
    EXECUTE format(
        'CREATE TRIGGER audit_trigger_row AFTER INSERT OR UPDATE OR DELETE ON %s ' ||
        'FOR EACH ROW EXECUTE FUNCTION if_modified_func()', target);
END;
$$;

-- Retention helper: purge audit rows older than the given interval.
CREATE OR REPLACE FUNCTION purge_audit_logs(older_than INTERVAL)
RETURNS BIGINT
LANGUAGE plpgsql
AS $$
DECLARE
    v_count BIGINT;
BEGIN
    PERFORM set_config('audit.allow_mutation', 'true', true);
    DELETE FROM audit_logs WHERE action_date < (now() - older_than);
    GET DIAGNOSTICS v_count = ROW_COUNT;
    PERFORM set_config('audit.allow_mutation', 'false', true);
    RETURN v_count;
END;
$$;

-- Attach to every table that exists so far.
SELECT audit_table('users');
SELECT audit_table('roles');
SELECT audit_table('role_permissions');
SELECT audit_table('user_roles');
SELECT audit_table('projects');
SELECT audit_table('project_members');
SELECT audit_table('environments');
SELECT audit_table('db_connections');
