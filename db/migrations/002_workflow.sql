-- =====================================================================
--  Migration 002: borrowing workflow, accountability and login throttling
--  Additive and safe to run more than once, on a database with live rows.
--
--  Run:
--    mysql -u root -p < db/migrations/002_workflow.sql
--
--  Nothing is dropped and no existing row is changed apart from widening two
--  ENUM columns, which keeps every stored value valid.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_workflow_upgrade$$

CREATE PROCEDURE chemlab_workflow_upgrade()
BEGIN
    -- ---------------------------------------------------------------
    -- Apparatus may also be under repair or condemned.
    -- ---------------------------------------------------------------
    IF (SELECT COLUMN_TYPE
          FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'apparatus_items'
           AND COLUMN_NAME = 'condition_status') NOT LIKE '%UNDER_REPAIR%' THEN
        ALTER TABLE apparatus_items
            MODIFY condition_status
                ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR','CONDEMNED')
                NOT NULL DEFAULT 'INTACT';
    END IF;

    -- ---------------------------------------------------------------
    -- Returns can also record repair, condemnation and loss. MISSING is
    -- a return outcome, not a condition of a usable item, so it is only
    -- added to the two return columns.
    -- ---------------------------------------------------------------
    IF (SELECT COLUMN_TYPE
          FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'transaction_details'
           AND COLUMN_NAME = 'condition_on_return') NOT LIKE '%MISSING%' THEN
        ALTER TABLE transaction_details
            MODIFY condition_on_return
                ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR','CONDEMNED','MISSING')
                NULL;
    END IF;

    IF (SELECT COLUMN_TYPE
          FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE()
           AND TABLE_NAME = 'returns'
           AND COLUMN_NAME = 'condition_on_return') NOT LIKE '%MISSING%' THEN
        ALTER TABLE returns
            MODIFY condition_on_return
                ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR','CONDEMNED','MISSING')
                NOT NULL;
    END IF;

    -- ---------------------------------------------------------------
    -- Login throttling counters (checked by UserDao.authenticate).
    -- ---------------------------------------------------------------
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'users'
                      AND COLUMN_NAME = 'failed_login_attempts') THEN
        ALTER TABLE users
            ADD COLUMN failed_login_attempts INT NOT NULL DEFAULT 0,
            ADD COLUMN locked_until DATETIME NULL;
    END IF;

    -- ---------------------------------------------------------------
    -- In-app notifications (no email is sent by this system).
    -- ---------------------------------------------------------------
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'notifications') THEN
        CREATE TABLE notifications (
            notification_id INT AUTO_INCREMENT PRIMARY KEY,
            user_id         INT NOT NULL,
            title           VARCHAR(120) NOT NULL,
            message         VARCHAR(500) NOT NULL,
            category        ENUM('REQUEST','DECISION','RELEASE','RETURN','OVERDUE',
                                 'CLEARANCE','INVENTORY','SYSTEM')
                            NOT NULL DEFAULT 'SYSTEM',
            transaction_id  INT NULL,
            is_read         BOOLEAN NOT NULL DEFAULT FALSE,
            created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
            CONSTRAINT fk_notification_user FOREIGN KEY (user_id)
                REFERENCES users(user_id) ON DELETE CASCADE,
            CONSTRAINT fk_notification_tx FOREIGN KEY (transaction_id)
                REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE
        ) ENGINE=InnoDB;
    END IF;

    -- ---------------------------------------------------------------
    -- Inventory movement ledger: every stock change keeps its own row,
    -- so history never has to be reconstructed from balances.
    -- ---------------------------------------------------------------
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'inventory_movements') THEN
        CREATE TABLE inventory_movements (
            movement_id       INT AUTO_INCREMENT PRIMARY KEY,
            item_type         ENUM('APPARATUS','REAGENT') NOT NULL,
            apparatus_item_id INT NULL,
            reagent_id        INT NULL,
            movement_type     ENUM('CREATED','RECEIVED','RELEASED','RETURNED','DISPENSED',
                                   'DISPOSED','DAMAGED','MISSING','ADJUSTED') NOT NULL,
            quantity          DECIMAL(10,2) NOT NULL,
            previous_quantity DECIMAL(10,2) NULL,
            new_quantity      DECIMAL(10,2) NULL,
            transaction_id    INT NULL,
            performed_by      INT NULL,
            remarks           VARCHAR(255) NULL,
            created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
            CONSTRAINT fk_movement_apparatus FOREIGN KEY (apparatus_item_id)
                REFERENCES apparatus_items(item_id),
            CONSTRAINT fk_movement_reagent FOREIGN KEY (reagent_id)
                REFERENCES reagents(reagent_id),
            CONSTRAINT fk_movement_tx FOREIGN KEY (transaction_id)
                REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE,
            CONSTRAINT fk_movement_user FOREIGN KEY (performed_by)
                REFERENCES users(user_id),
            CONSTRAINT chk_movement_qty CHECK (quantity > 0)
        ) ENGINE=InnoDB;
    END IF;

    -- ---------------------------------------------------------------
    -- Indexes used by the notification list and the movement report.
    -- ---------------------------------------------------------------
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'notifications'
                      AND INDEX_NAME = 'idx_notification_user') THEN
        ALTER TABLE notifications
            ADD INDEX idx_notification_user (user_id, is_read, created_at);
    END IF;

    IF NOT EXISTS (SELECT 1
                     FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'inventory_movements'
                      AND INDEX_NAME = 'idx_movement_item') THEN
        ALTER TABLE inventory_movements
            ADD INDEX idx_movement_item (item_type, apparatus_item_id, reagent_id),
            ADD INDEX idx_movement_created (created_at);
    END IF;
END$$

DELIMITER ;

CALL chemlab_workflow_upgrade();

DROP PROCEDURE chemlab_workflow_upgrade;
