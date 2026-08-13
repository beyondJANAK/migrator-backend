-- One-time cleanup for slice 4, where per-project permissions were removed.
--
-- Slice 3 stored a permission per project (and optionally per environment) in `project_access`.
-- Slice 4 splits the question in two: roles say WHAT a user may do and are app-wide, while
-- `project_members` says WHERE that applies - which projects, and which environments inside them.
--
-- This script carries the "where" half across and drops the old table. Hibernate's ddl-auto creates
-- `project_members` by itself but never drops anything, so the old table would otherwise sit there
-- holding stale grants nothing reads.
--
--   psql -d migrator_db -f database/Slice4_ProjectMembers.sql
--
-- Safe to re-run.
--
-- IMPORTANT - what this script CANNOT do: the permissions that used to live in `project_access`
-- have no equivalent to migrate into. A member's abilities now come from a role, and there is no
-- way to guess which role matches a hand-built set of per-project grants. After running this,
-- check that every migrated member holds a role with the module permissions they need - the
-- Projects > Members dialog flags anyone with no role at all.

BEGIN;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name = 'project_access') THEN

        -- Membership is the distinct (user, project, environment) triple behind the old grants.
        -- A user who held any project-wide grant becomes a whole-project member, and their
        -- environment-specific rows are then redundant - hence the NOT EXISTS guard on the second
        -- insert, which would otherwise leave a member both assigned to everything and to one
        -- environment.
        INSERT INTO project_members (id, user_id, project_id, environment_id, is_active,
                                     created_by, created_date)
        SELECT nextval('project_member_seq'), pa.user_id, pa.project_id, NULL, true,
               NULL, now()
        FROM (SELECT DISTINCT user_id, project_id FROM project_access
               WHERE environment_id IS NULL AND is_active = true) pa
        WHERE NOT EXISTS (SELECT 1 FROM project_members pm
                           WHERE pm.user_id = pa.user_id AND pm.project_id = pa.project_id);

        INSERT INTO project_members (id, user_id, project_id, environment_id, is_active,
                                     created_by, created_date)
        SELECT nextval('project_member_seq'), pa.user_id, pa.project_id, pa.environment_id, true,
               NULL, now()
        FROM (SELECT DISTINCT user_id, project_id, environment_id FROM project_access
               WHERE environment_id IS NOT NULL AND is_active = true) pa
        WHERE NOT EXISTS (SELECT 1 FROM project_members pm
                           WHERE pm.user_id = pa.user_id AND pm.project_id = pa.project_id);

        DROP TABLE project_access;
    END IF;
END;
$$;

COMMIT;
