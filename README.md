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

3. Run the app (Flyway migrations under `database/migrations/` run automatically on startup):

   ```bash
   mvn spring-boot:run
   ```

4. Log in with the seeded default admin:

   ```bash
   curl -s -X POST http://localhost:8080/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"data": {"username": "admin", "password": "admin123"}}'
   ```

   Default admin credentials: `admin` / `admin123`. Change or seed real users once the user
   management slice lands.

## Notes

- Schema is Flyway-managed only (`ddl-auto: validate`); never let Hibernate auto-generate DDL.
- `docker-compose down` (without `-v`) stops containers but keeps the named volumes.
