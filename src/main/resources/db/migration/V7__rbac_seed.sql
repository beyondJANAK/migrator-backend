-- A migration that adds a module must also evict the cached permission sets: grants are cached in
-- Redis, Redis outlives a restart, and a stale set makes /init offer a screen whose endpoint refuses.

-- Codes must match enums.rbac.ModuleCode and the frontend's ModuleConstant. Never do update here:
-- an administrator may have renamed or reordered a screen.
insert into app_modules (id, code, name, route, icon, scope, display_order, is_active, created_date)
values
    (nextval('app_module_seq'), 'DASHBOARD',          'Dashboard',          '/dashboard',     'dashboard', 'SYSTEM',  10, true, now()),
    (nextval('app_module_seq'), 'PROJECTS',           'Projects',           '/projects',      'folder',    'SYSTEM',  20, true, now()),
    (nextval('app_module_seq'), 'USERS',              'Users',              '/users',         'users',     'SYSTEM',  30, true, now()),
    (nextval('app_module_seq'), 'ROLES',              'Roles',              '/roles',         'shield',    'SYSTEM',  40, true, now()),
    (nextval('app_module_seq'), 'AUDIT_LOGS',         'Audit Logs',         '/audit-logs',    'history',   'SYSTEM',  50, true, now()),
    (nextval('app_module_seq'), 'SETTINGS',           'Company Settings',   '/settings',      'settings',  'SYSTEM',  60, true, now()),

    (nextval('app_module_seq'), 'ENVIRONMENTS',       'Environments',       '/environments',  'layers',    'PROJECT', 10, true, now()),
    (nextval('app_module_seq'), 'CONNECTIONS',        'Connections',        '/connections',   'database',  'PROJECT', 20, true, now()),
    (nextval('app_module_seq'), 'SQL_CONSOLE',        'SQL Console',        '/console',       'terminal',  'PROJECT', 25, true, now()),
    (nextval('app_module_seq'), 'MIGRATION_PROFILES', 'Migration Profiles', '/profiles',      'settings',  'PROJECT', 30, true, now()),
    (nextval('app_module_seq'), 'MIGRATIONS',         'Migrations',         '/migrations',    'play',      'PROJECT', 40, true, now()),
    (nextval('app_module_seq'), 'EXCEL_IMPORT',       'Excel Import',       '/excel-import',  'upload',    'PROJECT', 50, true, now()),
    (nextval('app_module_seq'), 'FAILED_RECORDS',     'Failed Records',     '/failed-records','alert',     'PROJECT', 60, true, now()),
    (nextval('app_module_seq'), 'MIGRATION_HISTORY',  'Migration History',  '/history',       'clock',     'PROJECT', 70, true, now()),
    (nextval('app_module_seq'), 'REPORTS',            'Reports',            '/reports',       'chart',     'PROJECT', 80, true, now())
on conflict (code) do nothing;


-- ProjectAccess matches this exact code to decide who reaches every project.
insert into roles (id, code, name, description, is_system, is_active, created_date)
values (nextval('role_seq'), 'ADMINISTRATOR', 'Administrator',
        'Full access to every module. Seeded and protected.', true, true, now())
on conflict (code) do nothing;


insert into role_permissions (id, role_id, module_id, action, is_active, created_date)
select nextval('role_permission_seq'), r.id, m.id, a.action, true, now()
from roles r
cross join app_modules m
cross join (values ('VIEW'), ('CREATE'), ('UPDATE'), ('DELETE')) as a(action)
where r.code = 'ADMINISTRATOR'
on conflict (role_id, module_id, action) do nothing;
