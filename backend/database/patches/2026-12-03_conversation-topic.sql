SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    IF OBJECT_ID(N'dbo.conversations', N'U') IS NULL
        THROW 51000, 'Table dbo.conversations does not exist.', 1;

    IF COL_LENGTH(N'dbo.conversations', N'topic') IS NULL
        ALTER TABLE dbo.conversations ADD topic NVARCHAR(200) NULL;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
