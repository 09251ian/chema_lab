-- =====================================================================
--  Migration 001: hardening
--  Safe to run more than once, and safe on a database with existing rows.
--
--  Run:
--    mysql -u root -p < db/migrations/001_hardening.sql
-- =====================================================================

USE chemlab;

-- MySQL has no "ADD INDEX IF NOT EXISTS", so each index is added through a
-- helper procedure that checks information_schema first.
DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_add_index$$

CREATE PROCEDURE chemlab_add_index(
    IN p_table   VARCHAR(64),
    IN p_index   VARCHAR(64),
    IN p_columns VARCHAR(255),
    IN p_unique  TINYINT
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = p_table
          AND index_name = p_index
    ) THEN
        SET @ddl = CONCAT(
            'ALTER TABLE `', p_table, '` ADD ',
            IF(p_unique = 1, 'UNIQUE ', ''),
            'INDEX `', p_index, '` (', p_columns, ')'
        );
        PREPARE add_index_statement FROM @ddl;
        EXECUTE add_index_statement;
        DEALLOCATE PREPARE add_index_statement;
    END IF;
END$$

DELIMITER ;

-- One line per item in a request. Two indexes are needed because MySQL treats
-- NULLs as distinct in a composite unique key: the combined key would not catch a
-- duplicate apparatus row (its reagent_id is NULL), and vice versa.
CALL chemlab_add_index('transaction_details', 'uq_detail_apparatus',
                       'transaction_id, apparatus_item_id', 1);
CALL chemlab_add_index('transaction_details', 'uq_detail_reagent',
                       'transaction_id, reagent_id', 1);

-- Dashboards and the overdue screen filter on these columns.
CALL chemlab_add_index('borrow_transactions', 'idx_tx_status_return',
                       'status, expected_return_date', 0);
CALL chemlab_add_index('borrow_transactions', 'idx_tx_borrower_status',
                       'borrower_id, status', 0);
CALL chemlab_add_index('activity_logs', 'idx_log_created', 'created_at', 0);
CALL chemlab_add_index('activity_logs', 'idx_log_entity', 'entity_type, entity_id', 0);

DROP PROCEDURE chemlab_add_index;
