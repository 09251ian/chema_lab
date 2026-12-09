-- =====================================================================
--  Migration 004: contact number and ID number on every user account
--  Additive and safe to run more than once, on a database with live rows.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_user_contact_upgrade$$

CREATE PROCEDURE chemlab_user_contact_upgrade()
BEGIN
    IF NOT EXISTS (SELECT 1
                     FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'users'
                      AND COLUMN_NAME = 'contact_number') THEN
        ALTER TABLE users
            ADD COLUMN contact_number VARCHAR(30) NULL AFTER full_name;
    END IF;

    IF NOT EXISTS (SELECT 1
                     FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME = 'users'
                      AND COLUMN_NAME = 'id_number') THEN
        ALTER TABLE users
            ADD COLUMN id_number VARCHAR(50) NULL AFTER contact_number;
    END IF;
END$$

DELIMITER ;

CALL chemlab_user_contact_upgrade();

DROP PROCEDURE chemlab_user_contact_upgrade;
