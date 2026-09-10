alter table profile_transformations
    drop constraint profile_transformations_transformation_type_check;

alter table profile_transformations
    add constraint profile_transformations_transformation_type_check
    check (transformation_type in (
        'TRIM', 'UPPERCASE', 'LOWERCASE', 'TITLE_CASE', 'REPLACE', 'REGEX_REPLACE',
        'PREFIX', 'SUFFIX', 'SUBSTRING', 'TO_DATE', 'TO_NUMBER', 'TO_BOOLEAN',
        'FORMAT', 'CUSTOM_EXPRESSION', 'REDACT', 'HASH', 'NULLIFY', 'FAKE_NAME', 'FAKE_EMAIL'
    ));
