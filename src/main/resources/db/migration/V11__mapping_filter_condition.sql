alter table profile_table_mappings
    add column if not exists filter_condition varchar(1000);
