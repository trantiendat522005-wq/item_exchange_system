SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    DECLARE @notificationsTableId int = OBJECT_ID(N'dbo.notifications', N'U');

    IF @notificationsTableId IS NULL
        THROW 51000, 'Table dbo.notifications does not exist.', 1;

    IF EXISTS
    (
        SELECT 1
        FROM dbo.notifications
        WHERE [type] NOT IN
        (
            'NEW_OFFER', 'OFFER_ACCEPTED', 'OFFER_REJECTED',
            'DEAL_COMPLETED', 'NEW_MESSAGE', 'SYSTEM',
            'DEAL_REQUEST', 'DEAL_ACCEPTED', 'DEAL_REJECTED'
        )
    )
        THROW 51001, 'dbo.notifications contains unsupported notification types.', 1;

    DECLARE @constraintName sysname;
    DECLARE @dropConstraintSql nvarchar(max);

    WHILE EXISTS
    (
        SELECT 1
        FROM sys.check_constraints
        WHERE parent_object_id = @notificationsTableId
          AND definition LIKE N'%type%'
    )
    BEGIN
        SELECT TOP (1) @constraintName = name
        FROM sys.check_constraints
        WHERE parent_object_id = @notificationsTableId
          AND definition LIKE N'%type%'
        ORDER BY name;

        SET @dropConstraintSql =
            N'ALTER TABLE dbo.notifications DROP CONSTRAINT '
            + QUOTENAME(@constraintName) + N';';
        EXEC sys.sp_executesql @dropConstraintSql;
    END;

    ALTER TABLE dbo.notifications WITH CHECK
        ADD CONSTRAINT CK_notifications_type
        CHECK
        (
            [type] IN
            (
                'NEW_OFFER', 'OFFER_ACCEPTED', 'OFFER_REJECTED',
                'DEAL_COMPLETED', 'NEW_MESSAGE', 'SYSTEM',
                'DEAL_REQUEST', 'DEAL_ACCEPTED', 'DEAL_REJECTED'
            )
        );

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
