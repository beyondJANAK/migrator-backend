-- Connections carry their own production flag. Environments still have one; nothing reads it after
-- this migration, and it is dropped with the table itself in a later change.
alter table db_connections add column if not exists production boolean not null default false;

update db_connections c
   set production = e.production
  from environments e
 where e.id = c.environment_id
   and e.production = true;


-- Who may run and manage one profile. A row here is the whole assignment: a profile names both
-- connections, so reaching it is reaching across whatever environments they sit in.
create table profile_members (
    id            bigint primary key,
    profile_id    bigint not null references migration_profiles(id) on delete cascade,
    user_id       bigint not null references users(id) on delete cascade,
    is_active     boolean default true,
    created_by    bigint,
    created_date  timestamp,
    modified_by   bigint,
    modified_date timestamp
);

create sequence if not exists profile_member_seq start with 1 increment by 1;

create unique index profile_members_unique on profile_members(profile_id, user_id);
create index profile_members_user on profile_members(user_id) where is_active;

select audit_table('profile_members');


-- A production destination always needs approval; the flag lets a non-production profile ask for it
-- too. MigrationRunService reads the flag, so turning it off on a production profile does not skip
-- approval - the destination is checked independently.
alter table migration_profiles add column if not exists approval_required boolean not null default false;

update migration_profiles p
   set approval_required = true
  from db_connections c
 where c.id = p.destination_connection_id
   and c.production = true;
