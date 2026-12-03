# Backend

## Database

The backend is configured for PostgreSQL 14+ (including Neon). The project
includes the PostgreSQL JDBC driver; it does not currently include the SQL
Server JDBC driver.

Hibernate uses `ddl-auto=none`, so starting the application does not create or
update the database schema. For a new PostgreSQL database, apply
`database/postgres_schema.sql` first. The script creates the application's
tables, indexes, functions, view, procedure, roles, and categories.

Run it from the `backend` directory with `psql`; PostgreSQL prompts for the
password because it is not included in the connection string:

```powershell
psql "host=<NEON_HOST> port=5432 dbname=<DATABASE> user=<DATABASE_USER> sslmode=require" `
  -v ON_ERROR_STOP=1 -f .\database\postgres_schema.sql
```

Use the exact host, database, and user shown by the PostgreSQL provider. Back up
an existing database before applying the script: it preserves table rows, but
also updates selected constraints and seed data.

The scripts under `database/patches` are SQL Server/T-SQL patches. Do not run
them against PostgreSQL or Neon. The PostgreSQL schema file already includes
the current activity timestamp column and the related schema changes.

## Configure the database connection

`src/main/resources/application.properties` reads `DB_URL`, `DB_USERNAME`, and
`DB_PASSWORD`. Its default JDBC driver and Hibernate dialect are PostgreSQL.
For local development, create `backend/.env` from `.env.example` and set the
credentials for a local PostgreSQL database. For Neon, use a JDBC URL in this
form:

```text
jdbc:postgresql://<NEON_HOST>:5432/<DATABASE>?sslmode=require
```

Set these variables in the Render service's **Environment** settings when
deploying. The local `.env` file is ignored by Git and is not uploaded to
Render. Never commit or share database passwords.

Optional connection settings:

```text
DB_DRIVER_CLASS=org.postgresql.Driver
SPRING_JPA_HIBERNATE_DIALECT=org.hibernate.dialect.PostgreSQLDialect
SPRING_JPA_HIBERNATE_DDL_AUTO=none
```

Spring Boot imports `.env` from the backend directory or workspace root, plus
an optional `application-local.properties`. Operating-system environment
variables take precedence over values loaded from these files. Avoid setting
stale `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, or
`SPRING_DATASOURCE_PASSWORD` values alongside the `DB_*` variables, since they
can override the resolved datasource settings.

## Run locally

Requirements: JDK 22, PostgreSQL 14+, and Node.js/npm.

From the repository root, start the backend in one PowerShell window:

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

From the repository root, start the frontend in a second PowerShell window:

```powershell
Set-Location .\frontend
npm ci
npm run dev
```

The API defaults to `http://localhost:8080`; Vite defaults to
`http://localhost:5173`.

## Tests

Run backend tests from the repository root:

```powershell
Set-Location .\backend
.\mvnw.cmd test
```

Run frontend tests and build from the repository root:

```powershell
Set-Location .\frontend
npm test
npm run build
```

## SMTP for password reset

Set `SMTP_USERNAME` and `SMTP_PASSWORD` in the local `.env` or Render
Environment settings if password-reset email is needed. For Gmail, use an App
Password (requires 2-Step Verification), not the normal account password.

The password-reset endpoint reports an error if SMTP is missing or mail
delivery fails.

## Troubleshooting database connection

- PostgreSQL `28P01` / `password authentication failed`: verify the Neon
  database user and update `DB_PASSWORD` in Render Environment settings.
- `Unable to obtain JDBC connection` or Hibernate cannot read JDBC metadata:
  check the connection credentials and URL first; these messages can be
  downstream errors caused by the failed connection.
- Missing table/column errors: confirm `database/postgres_schema.sql` was
  applied to the same database used by `DB_URL`.
