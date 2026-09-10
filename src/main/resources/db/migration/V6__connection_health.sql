create table connection_checks (
    id bigserial primary key,
    connection_id bigint not null references db_connections(id) on delete cascade,
    checked_at timestamp not null default current_timestamp,
    reachable boolean not null,
    elapsed_ms bigint not null check (elapsed_ms >= 0),
    trigger_kind varchar(20) not null check (trigger_kind in ('MANUAL', 'SCHEDULED', 'FORM_TEST')),
    message varchar(500) not null,
    checked_by bigint references users(id) on delete set null
);
create index connection_checks_recent on connection_checks(connection_id, id desc);
create index connection_checks_retention on connection_checks(checked_at);
create index connection_checks_window on connection_checks(connection_id, checked_at desc);
