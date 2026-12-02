SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    DECLARE @itemsTableId int = OBJECT_ID(N'dbo.items', N'U');

    IF @itemsTableId IS NOT NULL
    BEGIN
        DECLARE @constraintName sysname;

        SELECT TOP (1) @constraintName = name
        FROM sys.check_constraints
        WHERE parent_object_id = @itemsTableId
          AND definition LIKE N'%trade_method%';

        IF @constraintName IS NOT NULL
        BEGIN
            DECLARE @dropSql nvarchar(max) =
                N'ALTER TABLE dbo.items DROP CONSTRAINT ' + QUOTENAME(@constraintName) + N';';
            EXEC sys.sp_executesql @dropSql;
        END;

        ALTER TABLE dbo.items WITH CHECK
        ADD CONSTRAINT CK_items_trade_method
        CHECK (
            trade_method IS NULL
            OR trade_method IN (N'BOTH', N'EXCHANGE', N'SELL', N'SHIPPING', N'DIRECT')
        );
    END;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
