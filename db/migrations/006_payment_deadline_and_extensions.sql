-- =====================================================================
--  Migration 006: payment deadlines and extension history
--  Additive and safe to run more than once.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_fine_deadline_add_column$$

CREATE PROCEDURE chemlab_fine_deadline_add_column()
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'fines'
          AND COLUMN_NAME = 'payment_deadline'
    ) THEN
        ALTER TABLE fines ADD COLUMN payment_deadline DATE NULL AFTER waiver_reason;
    END IF;
END$$

DELIMITER ;

CALL chemlab_fine_deadline_add_column();
DROP PROCEDURE chemlab_fine_deadline_add_column;

CREATE TABLE IF NOT EXISTS fine_payment_extensions (
    extension_id     INT AUTO_INCREMENT PRIMARY KEY,
    fine_id          INT NOT NULL,
    previous_deadline DATE NULL,
    new_deadline     DATE NOT NULL,
    reason           VARCHAR(500) NOT NULL,
    extended_by      INT NOT NULL,
    extended_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_fpe_fine FOREIGN KEY (fine_id)
        REFERENCES fines(fine_id) ON DELETE CASCADE,
    CONSTRAINT fk_fpe_user FOREIGN KEY (extended_by)
        REFERENCES users(user_id),
    INDEX idx_fpe_fine (fine_id, extended_at)
) ENGINE=InnoDB;
