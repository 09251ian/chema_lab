-- =====================================================================
--  Migration 007: soft archive columns for fines and damage reports
--  Additive and safe to run more than once.
-- =====================================================================

USE chemlab;

DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_add_archive_fines$$
CREATE PROCEDURE chemlab_add_archive_fines()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fines'
          AND COLUMN_NAME = 'is_archived'
    ) THEN
        ALTER TABLE fines ADD COLUMN is_archived BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fines'
          AND COLUMN_NAME = 'archived_at'
    ) THEN
        ALTER TABLE fines ADD COLUMN archived_at DATETIME NULL;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fines'
          AND COLUMN_NAME = 'archived_by'
    ) THEN
        ALTER TABLE fines ADD COLUMN archived_by INT NULL;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fines'
          AND CONSTRAINT_NAME = 'fk_fine_archiver'
    ) THEN
        ALTER TABLE fines
            ADD CONSTRAINT fk_fine_archiver
            FOREIGN KEY (archived_by) REFERENCES users(user_id);
    END IF;
END$$

DROP PROCEDURE IF EXISTS chemlab_add_archive_damage$$
CREATE PROCEDURE chemlab_add_archive_damage()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'damage_reports'
          AND COLUMN_NAME = 'is_archived'
    ) THEN
        ALTER TABLE damage_reports ADD COLUMN is_archived BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'damage_reports'
          AND COLUMN_NAME = 'archived_at'
    ) THEN
        ALTER TABLE damage_reports ADD COLUMN archived_at DATETIME NULL;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'damage_reports'
          AND COLUMN_NAME = 'archived_by'
    ) THEN
        ALTER TABLE damage_reports ADD COLUMN archived_by INT NULL;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'damage_reports'
          AND CONSTRAINT_NAME = 'fk_damage_archiver'
    ) THEN
        ALTER TABLE damage_reports
            ADD CONSTRAINT fk_damage_archiver
            FOREIGN KEY (archived_by) REFERENCES users(user_id);
    END IF;
END$$

DELIMITER ;

CALL chemlab_add_archive_fines();
CALL chemlab_add_archive_damage();

DROP PROCEDURE chemlab_add_archive_fines;
DROP PROCEDURE chemlab_add_archive_damage;