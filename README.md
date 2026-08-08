# migrator-backend

Spring Boot modular monolith for the database migration platform (Postgres->Postgres and
Excel->Postgres). This is Slice 0: foundation only (`common/` package, JWT login). See
`Project_Requirement.md` and `BACKEND_PROJECT_PATTERN.md` in the `migrator/` docs folder for
the full spec and architecture this project follows.

## Run locally

1. Copy `.env.example` to `.env` and fill in `JWT_SECRET_KEY`, `JWT_REFRESH_KEY`, and
   `APP_ENCRYPTION_KEY` (each a base64-encoded 32-byte value - `openssl rand -base64 32`).
   Export them into your shell (or use an env-loading tool); Spring Boot does not read `.env`
   files itself.

2. Start infrastructure:

   ```bash
   docker-compose up -d
   ```

   This brings up Postgres (`localhost:5432`, db `migrator_db`), Redis (`localhost:6379`),
   and MinIO (API `localhost:9000`, console `localhost:9001`).

3. Apply the audit-trigger script once per environment (schema tables themselves are handled
   automatically by Hibernate `ddl-auto: update`; this script only adds the trigger functions,
   which Hibernate cannot create):

   ```bash
   psql "postgresql://postgres:postgres@localhost:5432/migrator_db" -f database/AuditLog.sql
   ```

4. Run the app:

   ```bash
   mvn spring-boot:run
   ```

5. Log in with the seeded default admin:

   ```bash
   curl -s -X POST http://localhost:8080/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"data": {"username": "admin", "password": "admin123"}}'
   ```

   Default admin credentials: `admin` / `admin123`. Change or seed real users once the user
   management slice lands.

## Notes

- Schema is Hibernate-managed (`ddl-auto: update`); the audit-trigger system
  (`database/AuditLog.sql`) is separate hand-run SQL, re-run whenever a new table needs a
  `SELECT audit_table('<table>');` line added.
- `docker-compose down` (without `-v`) stops containers but keeps the named volumes.
