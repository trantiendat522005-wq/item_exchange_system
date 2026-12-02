SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;
SET XACT_ABORT ON;

BEGIN TRY
    BEGIN TRANSACTION;

    DECLARE @usersTableId int = OBJECT_ID(N'dbo.users', N'U');

    IF @usersTableId IS NOT NULL
    BEGIN
        DECLARE @usernameIndexName sysname;
        DECLARE @usernameConstraintName sysname;

        SELECT TOP (1)
            @usernameIndexName = i.name,
            @usernameConstraintName = kc.name
        FROM sys.indexes i
        JOIN sys.index_columns ic
          ON ic.object_id = i.object_id
         AND ic.index_id = i.index_id
        JOIN sys.columns c
          ON c.object_id = ic.object_id
         AND c.column_id = ic.column_id
        LEFT JOIN sys.key_constraints kc
          ON kc.parent_object_id = i.object_id
         AND kc.unique_index_id = i.index_id
        WHERE i.object_id = @usersTableId
          AND i.is_unique = 1
          AND i.is_primary_key = 0
          AND c.name = N'username'
          AND ic.key_ordinal = 1;

        IF @usernameConstraintName IS NOT NULL
        BEGIN
            DECLARE @dropConstraintSql nvarchar(max) =
                N'ALTER TABLE dbo.users DROP CONSTRAINT ' + QUOTENAME(@usernameConstraintName) + N';';
            EXEC sys.sp_executesql @dropConstraintSql;
        END
        ELSE IF @usernameIndexName IS NOT NULL
        BEGIN
            DECLARE @dropIndexSql nvarchar(max) =
                N'DROP INDEX ' + QUOTENAME(@usernameIndexName) + N' ON dbo.users;';
            EXEC sys.sp_executesql @dropIndexSql;
        END;

        ALTER TABLE dbo.users ALTER COLUMN username NVARCHAR(255) NOT NULL;
        ALTER TABLE dbo.users ALTER COLUMN full_name NVARCHAR(255) NULL;

        IF NOT EXISTS (
            SELECT 1
            FROM sys.indexes i
            JOIN sys.index_columns ic
              ON ic.object_id = i.object_id
             AND ic.index_id = i.index_id
            JOIN sys.columns c
              ON c.object_id = ic.object_id
             AND c.column_id = ic.column_id
            WHERE i.object_id = @usersTableId
              AND i.is_unique = 1
              AND i.is_primary_key = 0
              AND c.name = N'username'
              AND ic.key_ordinal = 1
        )
        BEGIN
            ALTER TABLE dbo.users
            ADD CONSTRAINT UQ_users_username UNIQUE (username);
        END;
    END;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF @@TRANCOUNT > 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;
