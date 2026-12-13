-- =====================================================================
--  Migration 005: fines and settlement management
--  Additive and safe to run more than once, on a database with live rows.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_fine_add_column$$

CREATE PROCEDURE chemlab_fine_add_column(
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
        PREPARE fine_add_column_statement FROM @ddl;
        EXECUTE fine_add_column_statement;
        DEALLOCATE PREPARE fine_add_column_statement;
    END IF;
END$$

DELIMITER ;

CALL chemlab_fine_add_column('damage_reports', 'assessed_by',
    'assessed_by INT NULL');
CALL chemlab_fine_add_column('damage_reports', 'assessed_at',
    'assessed_at DATETIME NULL');
CALL chemlab_fine_add_column('damage_reports', 'assessment_notes',
    'assessment_notes VARCHAR(500) NULL');

DROP PROCEDURE chemlab_fine_add_column;

CREATE TABLE IF NOT EXISTS fine_settings (
    setting_id            TINYINT PRIMARY KEY DEFAULT 1,
    overdue_rate_per_day  DECIMAL(10,2) NOT NULL DEFAULT 20.00,
    updated_by            INT NULL,
    updated_at            DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                          ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT chk_fine_settings_single CHECK (setting_id = 1),
    CONSTRAINT chk_fine_rate_nonnegative CHECK (overdue_rate_per_day >= 0),
    CONSTRAINT fk_fine_settings_user FOREIGN KEY (updated_by)
        REFERENCES users(user_id)
) ENGINE=InnoDB;

INSERT IGNORE INTO fine_settings (setting_id, overdue_rate_per_day)
VALUES (1, 20.00);

CREATE TABLE IF NOT EXISTS fines (
    fine_id           INT AUTO_INCREMENT PRIMARY KEY,
    borrower_id       INT NOT NULL,
    transaction_id    INT NULL,
    detail_id         INT NULL,
    apparatus_item_id INT NULL,
    damage_report_id  INT NULL,
    source_id         INT NOT NULL DEFAULT 0,
    fine_type         ENUM('OVERDUE','DAMAGED','BROKEN') NOT NULL,
    item_name         VARCHAR(200) NOT NULL DEFAULT '',
    description       VARCHAR(500) NOT NULL,
    amount            DECIMAL(10,2) NOT NULL,
    amount_paid       DECIMAL(10,2) NOT NULL DEFAULT 0,
    status            ENUM('UNPAID','PARTIALLY_PAID','PAID','WAIVED')
                      NOT NULL DEFAULT 'UNPAID',
    issued_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assessed_by       INT NULL,
    waived_by         INT NULL,
    waived_at         DATETIME NULL,
    waiver_reason     VARCHAR(500) NULL,
    CONSTRAINT fk_fine_borrower FOREIGN KEY (borrower_id)
        REFERENCES users(user_id),
    CONSTRAINT fk_fine_tx FOREIGN KEY (transaction_id)
        REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE,
    CONSTRAINT fk_fine_detail FOREIGN KEY (detail_id)
        REFERENCES transaction_details(detail_id) ON DELETE CASCADE,
    CONSTRAINT fk_fine_apparatus FOREIGN KEY (apparatus_item_id)
        REFERENCES apparatus_items(item_id) ON DELETE SET NULL,
    CONSTRAINT fk_fine_damage FOREIGN KEY (damage_report_id)
        REFERENCES damage_reports(report_id) ON DELETE SET NULL,
    CONSTRAINT fk_fine_assessor FOREIGN KEY (assessed_by)
        REFERENCES users(user_id),
    CONSTRAINT fk_fine_waiver FOREIGN KEY (waived_by)
        REFERENCES users(user_id),
    CONSTRAINT chk_fine_amounts CHECK (
        amount >= 0 AND amount_paid >= 0 AND amount_paid <= amount
    ),
    UNIQUE KEY uq_fine_source (transaction_id, fine_type, source_id),
    UNIQUE KEY uq_fine_damage_report (damage_report_id),
    INDEX idx_fine_borrower_status (borrower_id, status),
    INDEX idx_fine_issued (issued_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS fine_payments (
    payment_id     INT AUTO_INCREMENT PRIMARY KEY,
    fine_id        INT NOT NULL,
    amount         DECIMAL(10,2) NOT NULL,
    method         ENUM('CASH','OTHER') NOT NULL DEFAULT 'CASH',
    payment_date   DATE NOT NULL,
    reference_no   VARCHAR(40) NOT NULL UNIQUE,
    balance_after  DECIMAL(10,2) NOT NULL,
    received_by    INT NOT NULL,
    remarks        VARCHAR(500) NULL,
    recorded_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_payment_fine FOREIGN KEY (fine_id)
        REFERENCES fines(fine_id),
    CONSTRAINT fk_payment_receiver FOREIGN KEY (received_by)
        REFERENCES users(user_id),
    CONSTRAINT chk_payment_amount CHECK (amount > 0),
    INDEX idx_payment_fine (fine_id),
    INDEX idx_payment_date (payment_date)
) ENGINE=InnoDB;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_fine_payment_upgrade$$

CREATE PROCEDURE chemlab_fine_payment_upgrade()
BEGIN
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'fine_payments'
                      AND COLUMN_NAME = 'balance_after') THEN
        ALTER TABLE fine_payments
            ADD COLUMN balance_after DECIMAL(10,2) NOT NULL DEFAULT 0.00
            AFTER reference_no;
    END IF;
END$$

DELIMITER ;

CALL chemlab_fine_payment_upgrade();

DROP PROCEDURE chemlab_fine_payment_upgrade;
