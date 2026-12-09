-- =====================================================================
--  Migration 003: system-wide soft delete / archive support
--  Additive and safe to run more than once, on a database with live rows.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_add_column$$

CREATE PROCEDURE chemlab_add_column(
    IN p_table  VARCHAR(64),
    IN p_column VARCHAR(64),
    IN p_ddl    VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = p_table
          AND COLUMN_NAME = p_column
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN ', p_ddl);
        PREPARE add_column_statement FROM @ddl;
        EXECUTE add_column_statement;
        DEALLOCATE PREPARE add_column_statement;
    END IF;
END$$

DELIMITER ;

-- borrow_transactions: soft delete (also keep is_archived as an alias for compatibility)
CALL chemlab_add_column('borrow_transactions', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('borrow_transactions', 'is_archived',
    'is_archived BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('borrow_transactions', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('borrow_transactions', 'deleted_by',
    'deleted_by INT NULL');

-- notifications
CALL chemlab_add_column('notifications', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('notifications', 'is_archived',
    'is_archived BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('notifications', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('notifications', 'deleted_by',
    'deleted_by INT NULL');

-- activity_logs
CALL chemlab_add_column('activity_logs', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('activity_logs', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('activity_logs', 'deleted_by',
    'deleted_by INT NULL');

-- inventory_movements
CALL chemlab_add_column('inventory_movements', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('inventory_movements', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('inventory_movements', 'deleted_by',
    'deleted_by INT NULL');

-- damage_reports
CALL chemlab_add_column('damage_reports', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('damage_reports', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('damage_reports', 'deleted_by',
    'deleted_by INT NULL');

-- reagent_disposals
CALL chemlab_add_column('reagent_disposals', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('reagent_disposals', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('reagent_disposals', 'deleted_by',
    'deleted_by INT NULL');

-- returns
CALL chemlab_add_column('returns', 'is_deleted',
    'is_deleted BOOLEAN NOT NULL DEFAULT FALSE');
CALL chemlab_add_column('returns', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('returns', 'deleted_by',
    'deleted_by INT NULL');

-- apparatus_items and reagents: archive audit metadata
CALL chemlab_add_column('apparatus_items', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('apparatus_items', 'deleted_by',
    'deleted_by INT NULL');
CALL chemlab_add_column('reagents', 'deleted_at',
    'deleted_at DATETIME NULL');
CALL chemlab_add_column('reagents', 'deleted_by',
    'deleted_by INT NULL');

DROP PROCEDURE chemlab_add_column;
