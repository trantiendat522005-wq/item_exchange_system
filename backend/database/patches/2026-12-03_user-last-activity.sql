SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    IF OBJECT_ID(N'dbo.users', N'U') IS NULL
        THROW 51000, 'Table dbo.users does not exist.', 1;

    IF COL_LENGTH(N'dbo.users', N'last_activity_at') IS NULL
        ALTER TABLE dbo.users ADD last_activity_at DATETIME2 NULL;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
