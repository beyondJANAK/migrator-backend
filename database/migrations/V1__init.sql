-- Slice 0: users table + audit columns (Project_Requirement.md §1, §22-23).

CREATE SEQUENCE IF NOT EXISTS user_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS users (
    id              BIGINT PRIMARY KEY DEFAULT nextval('user_seq'),
    username        VARCHAR(100) NOT NULL UNIQUE,
    email           VARCHAR(150) NOT NULL UNIQUE,
    password_hash   TEXT NOT NULL,
    role            VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'USER')),

    -- audit columns (AuditActiveEntity)
    created_date    TIMESTAMP NOT NULL DEFAULT now(),
    created_by      BIGINT,
    modified_date   TIMESTAMP,
    modified_by     BIGINT,
    is_active       BOOLEAN NOT NULL DEFAULT true
);

CREATE INDEX IF NOT EXISTS idx_users_username ON users (username);
CREATE INDEX IF NOT EXISTS idx_users_email ON users (email);
