# Backend

## Prepare SQL Server

The database script requires SQL Server 2016 SP1 or later. Run
`Databasexaydunghethongtraodoidodung.sql` in SSMS, or from PowerShell with
`sqlcmd` (use a Windows account that can create databases):

```powershell
$sqlServer = "localhost"
$sqlFile = "C:\path\to\Databasexaydunghethongtraodoidodung.sql"
sqlcmd -S $sqlServer -E -C -f 65001 -i $sqlFile
```

For SQL Server Express, set `$sqlServer` to the installed instance name, such
as `localhost\SQLEXPRESS`. The script creates or updates `GoodsExchangeDB`;
it does not drop existing tables or rows.
The backend uses SQL authentication; create a SQL login on the target server
and map it to `GoodsExchangeDB` with the required data access. The schema
script intentionally does not create server logins or store credentials.

## Apply database patches

After the initial database setup, apply required scripts from
`database\patches` to `GoodsExchangeDB`. The activity-status feature requires
`2026-12-03_user-last-activity.sql` before running the updated backend.

## Configure SQL Server connection

Copy `.env.example` to `.env`, then set `DB_URL`, `DB_USERNAME`, and
`DB_PASSWORD` for the SQL Server instance on this machine. `DB_URL` defaults
to a local SQL Server on port 1433; for a different host, port, or database,
edit the full JDBC URL. Keep `.env` local and do not commit it.

Spring Boot automatically imports `.env` as a properties file whether the
current working directory is the backend directory or the workspace root. Start
the application from the backend directory:

```powershell
.\mvnw.cmd spring-boot:run
```

## Configure SMTP for password reset

Set `SMTP_USERNAME` and `SMTP_PASSWORD` in `.env` if password-reset email is
needed. For Gmail, use an App Password (requires 2-Step Verification), not
your normal account password.

The password-reset endpoint reports an error if SMTP is missing or mail
delivery fails.
