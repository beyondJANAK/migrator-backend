-- One-time cleanup for slice 3, where project membership moved out of `user_roles`.
--
-- Until slice 3, a project member was a `user_roles` row carrying a `project_id`. Membership is now
-- a set of permissions in `project_access`, optionally confined to one environment, and roles are
-- app-wide only. Hibernate's ddl-auto adds the new tables by itself but never drops a column, so
-- the old ones have to go by hand.
--
-- This MATTERS rather than being cosmetic: a leftover row that used to mean "viewer on project 7"
-- would now be read as an app-wide role, silently widening that user's access. Run this once,
-- against each environment, before starting the app on the new code.
--
--   psql -d migrator -f database/Slice3_ProjectAccess.sql
--
-- Safe to re-run.

BEGIN;

-- Project-scoped assignments no longer have a meaning; the permissions they stood for are
-- re-granted per project from the Projects screen. Guarded on the column still being there, so a
-- second run is a no-op rather than an error.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
                WHERE table_name = 'user_roles' AND column_name = 'project_id') THEN
        DELETE FROM user_roles WHERE project_id IS NOT NULL;
        ALTER TABLE user_roles DROP COLUMN project_id;
    END IF;
END;
$$;

COMMIT;
