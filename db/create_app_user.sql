-- =====================================================================
--  Least-privilege account for the desktop application
--
--  The application only reads and writes rows, so it must not connect as root:
--  root can drop the schema and manage other databases.
--  Workbench administration still uses root on the same server.
--
--  The password is NOT stored in this file. Supply it at run time:
--
--    mysql -u root -p --init-command="SET @app_password='<new password>';" \
--          < db/create_app_user.sql
--
--  Then put the same value in db.properties (see db.properties.example).
--  Choose at least 12 characters and avoid a single quote (').
--
--  Safe to re-run: the password is re-applied and the grants are additive.
--  If this account was ever created with a password that was committed to
--  source control, run this again with a new password to rotate it.
-- =====================================================================

USE chemlab;

-- Fail before touching any account when no strong password was supplied.
-- (The guard lives in a procedure because SIGNAL is only valid in stored programs;
--  CREATE USER / ALTER USER / GRANT run outside it, as account statements are not
--  permitted inside stored programs.)
DELIMITER $$

DROP PROCEDURE IF EXISTS chemlab_require_app_password$$

CREATE PROCEDURE chemlab_require_app_password()
BEGIN
    IF @app_password IS NULL OR CHAR_LENGTH(@app_password) < 12 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Set @app_password to at least 12 characters before running this script.';
    END IF;
END$$

DELIMITER ;

CALL chemlab_require_app_password();
DROP PROCEDURE chemlab_require_app_password;

SET @ddl = CONCAT('CREATE USER IF NOT EXISTS ''chemlab_app''@''localhost'' IDENTIFIED BY ''',
                  @app_password, '''');
PREPARE create_local FROM @ddl;
EXECUTE create_local;
DEALLOCATE PREPARE create_local;

SET @ddl = CONCAT('CREATE USER IF NOT EXISTS ''chemlab_app''@''127.0.0.1'' IDENTIFIED BY ''',
                  @app_password, '''');
PREPARE create_loopback FROM @ddl;
EXECUTE create_loopback;
DEALLOCATE PREPARE create_loopback;

SET @ddl = CONCAT('ALTER USER ''chemlab_app''@''localhost'' IDENTIFIED BY ''',
                  @app_password, '''');
PREPARE rotate_local FROM @ddl;
EXECUTE rotate_local;
DEALLOCATE PREPARE rotate_local;

SET @ddl = CONCAT('ALTER USER ''chemlab_app''@''127.0.0.1'' IDENTIFIED BY ''',
                  @app_password, '''');
PREPARE rotate_loopback FROM @ddl;
EXECUTE rotate_loopback;
DEALLOCATE PREPARE rotate_loopback;

GRANT SELECT, INSERT, UPDATE, DELETE ON chemlab.* TO 'chemlab_app'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON chemlab.* TO 'chemlab_app'@'127.0.0.1';

FLUSH PRIVILEGES;
