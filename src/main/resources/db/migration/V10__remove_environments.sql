-- Environments are removed. They carried a name, an ordering and a production flag; the flag moved
-- to db_connections in V9, and what remained was a grouping that also acted as the access axis --
-- which is what made a profile reading production and writing development unreachable by the person
-- it was handed to. Assignment to a profile replaced that in V9.
--
-- migration_runs.source_environment_name and destination_environment_name are kept. They are text
-- snapshots of where a past run actually went, and a history that erased them would describe those
-- runs less accurately than it does now. Nothing writes them after this.

delete from role_permissions rp
 using app_modules m
 where m.id = rp.module_id and m.code = 'ENVIRONMENTS';

delete from app_modules where code = 'ENVIRONMENTS';


-- Connection codes were unique per environment; they become unique per project. A project holding
-- two connections with the same code in different environments fails here rather than silently
-- losing one - that is a name clash a person has to settle.
alter table db_connections drop constraint if exists uk_connection_environment_code;
alter table db_connections drop column if exists environment_id;
alter table db_connections add constraint uk_connection_project_code unique (project_id, code);


-- A member could hold one row per environment. Collapse them to one row per project, keeping the
-- oldest so created_by and created_date still describe when access was first granted.
delete from project_members outdated
 using project_members kept
 where outdated.project_id = kept.project_id
   and outdated.user_id = kept.user_id
   and outdated.id > kept.id;

alter table project_members drop column if exists environment_id;
alter table project_members add constraint uk_project_member unique (project_id, user_id);


drop table if exists environments cascade;
