-- =====================================================================
--  Chemistry Laboratory Apparatus & Reagent Borrowing System
--  Database schema  (MySQL 8.0+ / MySQL Workbench)
--
--  How to use in MySQL Workbench:
--    File > Open SQL Script... > this file > Execute (lightning icon)
--  Safe to re-run: tables use IF NOT EXISTS and seeds use INSERT IGNORE.
-- =====================================================================

CREATE DATABASE IF NOT EXISTS chemlab
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE chemlab;

-- ---------------------------------------------------------------------
-- Module 1: users and roles
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    user_id       INT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    contact_number VARCHAR(30) NULL,
    id_number      VARCHAR(50) NULL,
    role          ENUM('ADMIN','TECHNICIAN','STUDENT','INSTRUCTOR') NOT NULL,
    is_active     BOOLEAN NOT NULL DEFAULT TRUE,
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until  DATETIME NULL,
    created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 2: apparatus inventory
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS apparatus_items (
    item_id            INT AUTO_INCREMENT PRIMARY KEY,
    name               VARCHAR(120) NOT NULL,
    category           VARCHAR(60)  NOT NULL,
    description        VARCHAR(255) NULL,
    capacity           VARCHAR(50)  NULL,
    condition_status   ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR','CONDEMNED')
                       NOT NULL DEFAULT 'INTACT',
    total_quantity     INT NOT NULL DEFAULT 0,
    available_quantity INT NOT NULL DEFAULT 0,
    borrowed_quantity  INT NOT NULL DEFAULT 0,
    is_archived        BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at         DATETIME NULL,
    deleted_by         INT NULL,
    created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_apparatus_qty CHECK (
        total_quantity >= 0 AND available_quantity >= 0 AND borrowed_quantity >= 0
        AND available_quantity + borrowed_quantity <= total_quantity
    )
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 3: reagent inventory
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS reagents (
    reagent_id       INT AUTO_INCREMENT PRIMARY KEY,
    name             VARCHAR(120) NOT NULL,
    formula          VARCHAR(80)  NULL,
    concentration    VARCHAR(80)  NULL,
    quantity_available DECIMAL(10,2) NOT NULL DEFAULT 0,
    unit             ENUM('mL','L','g','kg') NOT NULL,
    expiration_date  DATE NULL,
    min_stock_level  DECIMAL(10,2) NOT NULL DEFAULT 0,
    is_contaminated  BOOLEAN NOT NULL DEFAULT FALSE,
    storage_notes    VARCHAR(255) NULL,
    is_archived      BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at       DATETIME NULL,
    deleted_by       INT NULL,
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_reagent_qty CHECK (quantity_available >= 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Modules 4 & 5: borrowing requests and transactions
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS borrow_transactions (
    transaction_id   INT AUTO_INCREMENT PRIMARY KEY,
    transaction_no   VARCHAR(20) NOT NULL UNIQUE,
    borrower_id      INT NOT NULL,
    status           ENUM('PENDING','APPROVED','REJECTED','BORROWED',
                          'PARTIALLY_RETURNED','RETURNED','CANCELLED')
                     NOT NULL DEFAULT 'PENDING',
    requested_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by      INT NULL,
    reviewed_at      DATETIME NULL,
    release_date     DATETIME NULL,
    expected_return_date DATE NULL,
    released_by      INT NULL,
    remarks          VARCHAR(255) NULL,
    is_deleted       BOOLEAN NOT NULL DEFAULT FALSE,
    is_archived      BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at       DATETIME NULL,
    deleted_by       INT NULL,
    CONSTRAINT fk_tx_borrower FOREIGN KEY (borrower_id) REFERENCES users(user_id),
    CONSTRAINT fk_tx_reviewer FOREIGN KEY (reviewed_by) REFERENCES users(user_id),
    CONSTRAINT fk_tx_releaser FOREIGN KEY (released_by) REFERENCES users(user_id),
    INDEX idx_tx_status_return (status, expected_return_date),
    INDEX idx_tx_borrower_status (borrower_id, status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS transaction_details (
    detail_id          INT AUTO_INCREMENT PRIMARY KEY,
    transaction_id     INT NOT NULL,
    item_type          ENUM('APPARATUS','REAGENT') NOT NULL,
    apparatus_item_id  INT NULL,
    reagent_id         INT NULL,
    quantity           DECIMAL(10,2) NOT NULL,
    quantity_returned  DECIMAL(10,2) NOT NULL DEFAULT 0,
    condition_on_return ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR',
                             'CONDEMNED','MISSING') NULL,
    CONSTRAINT fk_detail_tx FOREIGN KEY (transaction_id)
        REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE,
    CONSTRAINT fk_detail_apparatus FOREIGN KEY (apparatus_item_id)
        REFERENCES apparatus_items(item_id),
    CONSTRAINT fk_detail_reagent FOREIGN KEY (reagent_id)
        REFERENCES reagents(reagent_id),
    CONSTRAINT chk_detail_qty CHECK (quantity > 0 AND quantity_returned >= 0),
    CONSTRAINT chk_detail_item CHECK (
        (item_type = 'APPARATUS' AND apparatus_item_id IS NOT NULL AND reagent_id IS NULL)
        OR
        (item_type = 'REAGENT'   AND reagent_id IS NOT NULL AND apparatus_item_id IS NULL)
    ),
    UNIQUE KEY uq_detail_apparatus (transaction_id, apparatus_item_id),
    UNIQUE KEY uq_detail_reagent (transaction_id, reagent_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS returns (
    return_id        INT AUTO_INCREMENT PRIMARY KEY,
    transaction_id   INT NOT NULL,
    detail_id        INT NOT NULL,
    returned_quantity DECIMAL(10,2) NOT NULL,
    condition_on_return ENUM('INTACT','CHIPPED_CRACKED','BROKEN','UNDER_REPAIR',
                             'CONDEMNED','MISSING') NOT NULL,
    returned_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_by     INT NOT NULL,
    remarks          VARCHAR(255) NULL,
    CONSTRAINT fk_return_tx FOREIGN KEY (transaction_id)
        REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE,
    CONSTRAINT fk_return_detail FOREIGN KEY (detail_id)
        REFERENCES transaction_details(detail_id) ON DELETE CASCADE,
    CONSTRAINT fk_return_user FOREIGN KEY (processed_by) REFERENCES users(user_id),
    CONSTRAINT chk_return_qty CHECK (returned_quantity > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 7/8: damage, breakage and loss reports
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS damage_reports (
    report_id         INT AUTO_INCREMENT PRIMARY KEY,
    transaction_id    INT NULL,
    detail_id         INT NULL,
    apparatus_item_id INT NOT NULL,
    quantity          INT NOT NULL,
    damage_type       ENUM('BROKEN','CHIPPED_CRACKED','MISSING','LOST') NOT NULL,
    notes             VARCHAR(255) NULL,
    reported_by       INT NOT NULL,
    reported_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_settled        BOOLEAN NOT NULL DEFAULT FALSE,
    assessed_by       INT NULL,
    assessed_at       DATETIME NULL,
    assessment_notes  VARCHAR(500) NULL,
    is_archived       BOOLEAN NOT NULL DEFAULT FALSE,
    archived_at       DATETIME NULL,
    archived_by       INT NULL,
    CONSTRAINT fk_dmg_tx FOREIGN KEY (transaction_id)
        REFERENCES borrow_transactions(transaction_id),
    CONSTRAINT fk_dmg_detail FOREIGN KEY (detail_id)
        REFERENCES transaction_details(detail_id),
    CONSTRAINT fk_dmg_item FOREIGN KEY (apparatus_item_id)
        REFERENCES apparatus_items(item_id),
    CONSTRAINT fk_dmg_user FOREIGN KEY (reported_by) REFERENCES users(user_id),
    CONSTRAINT fk_damage_archiver FOREIGN KEY (archived_by)
        REFERENCES users(user_id),
    CONSTRAINT chk_dmg_qty CHECK (quantity > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Fines and settlement management
-- ---------------------------------------------------------------------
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
    payment_deadline  DATE NULL,
    is_archived       BOOLEAN NOT NULL DEFAULT FALSE,
    archived_at       DATETIME NULL,
    archived_by       INT NULL,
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
    CONSTRAINT fk_fine_archiver FOREIGN KEY (archived_by)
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

-- ---------------------------------------------------------------------
-- Module 3/9: reagent disposal records
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS reagent_disposals (
    disposal_id  INT AUTO_INCREMENT PRIMARY KEY,
    reagent_id   INT NOT NULL,
    quantity     DECIMAL(10,2) NOT NULL,
    unit         ENUM('mL','L','g','kg') NOT NULL,
    reason       ENUM('EXPIRED','CONTAMINATED','SPILLAGE','OTHER') NOT NULL,
    notes        VARCHAR(255) NULL,
    disposed_by  INT NOT NULL,
    disposed_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_disp_reagent FOREIGN KEY (reagent_id) REFERENCES reagents(reagent_id),
    CONSTRAINT fk_disp_user FOREIGN KEY (disposed_by) REFERENCES users(user_id),
    CONSTRAINT chk_disp_qty CHECK (quantity > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 10: activity logs
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS activity_logs (
    log_id      INT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT NULL,
    action      VARCHAR(60) NOT NULL,
    entity_type VARCHAR(40) NOT NULL,
    entity_id   INT NULL,
    old_value   TEXT NULL,
    new_value   TEXT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_log_user FOREIGN KEY (user_id) REFERENCES users(user_id),
    INDEX idx_log_created (created_at),
    INDEX idx_log_entity (entity_type, entity_id)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 14: in-app notifications (no email is sent)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notifications (
    notification_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id         INT NOT NULL,
    title           VARCHAR(120) NOT NULL,
    message         VARCHAR(500) NOT NULL,
    category        ENUM('REQUEST','DECISION','RELEASE','RETURN','OVERDUE',
                         'CLEARANCE','INVENTORY','SYSTEM')
                    NOT NULL DEFAULT 'SYSTEM',
    transaction_id  INT NULL,
    is_read         BOOLEAN NOT NULL DEFAULT FALSE,
    is_deleted      BOOLEAN NOT NULL DEFAULT FALSE,
    is_archived     BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at      DATETIME NULL,
    deleted_by      INT NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notification_user FOREIGN KEY (user_id)
        REFERENCES users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_notification_tx FOREIGN KEY (transaction_id)
        REFERENCES borrow_transactions(transaction_id) ON DELETE CASCADE,
    INDEX idx_notification_user (user_id, is_read, created_at)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Module 13: inventory movement ledger
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS inventory_movements (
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
    CONSTRAINT chk_movement_qty CHECK (quantity > 0),
    INDEX idx_movement_item (item_type, apparatus_item_id, reagent_id),
    INDEX idx_movement_created (created_at)
) ENGINE=InnoDB;

-- =====================================================================
--  Seed data (demo accounts use BCrypt hashes)
--    admin     / admin123
--    tech1     / tech123
--    student1  / student123
--    faculty1  / faculty123
--  CHANGE THESE PASSWORDS FOR REAL USE.
-- =====================================================================
INSERT IGNORE INTO users (username, password_hash, full_name, contact_number, id_number, role) VALUES
('admin',    '$2a$10$mn5FkzSuR0jahIt3OCDZkuJ1..x2J8r6uMeuTrb0.A6s8BAixZG0u', 'System Administrator', '0917-000-0001', 'ADM-0001', 'ADMIN'),
('tech1',    '$2a$10$MrYuB1xS7.Hf52mEovj3WOFsMlTit8D6iliFo9GVPYVp9ChRJVzZW', 'Liza Reyes (Lab Technician)', '0917-000-0002', 'TECH-0001', 'TECHNICIAN'),
('student1', '$2a$10$KaIsC/aPy9R8l6rsPkwoDeRNk13UagAz7XFOw40baUUl10qeL9I/q', 'Maria Santos', '0917-000-0003', 'STU-0001', 'STUDENT'),
('faculty1', '$2a$10$otbesbl7KRwn2TlVa92/dOO5oxRIfeQFnqcQseufpudl6zFxYQaLC', 'Dr. Jose Cruz', '0917-000-0004', 'FAC-0001', 'INSTRUCTOR');

INSERT IGNORE INTO apparatus_items
    (item_id, name, category, description, capacity, condition_status,
     total_quantity, available_quantity, borrowed_quantity) VALUES
(1,  'Beaker', 'Beakers', 'Borosilicate glass beaker', '250 mL', 'INTACT',           20, 18, 2),
(2,  'Graduated Cylinder', 'Cylinders', 'Measuring cylinder', '100 mL', 'INTACT',   10, 10, 0),
(3,  'Erlenmeyer Flask', 'Flasks', 'Conical flask', '250 mL', 'INTACT',             12, 12, 0),
(4,  'Volumetric Flask', 'Flasks', 'Volumetric flask with stopper', '500 mL', 'INTACT', 5, 5, 0),
(5,  'Burette', 'Burettes', 'Glass burette with stopcock', '50 mL', 'INTACT',        6,  5, 1),
(6,  'Pipette', 'Pipettes', 'Serological pipette', '10 mL', 'CHIPPED_CRACKED',      15, 15, 0),
(7,  'Test Tube', 'Test Tubes', 'Borosilicate test tube', '18x150 mm', 'INTACT',    40, 40, 0),
(8,  'Glass Funnel', 'Funnels', 'Funnel with stem', '75 mm', 'BROKEN',                4,  0, 0),
(9,  'Petri Dish', 'Others', 'Glass Petri dish', '90 mm', 'INTACT',                 30, 30, 0),
(10, 'Thermometer', 'Others', 'Laboratory thermometer', '0-100 C', 'INTACT',         8,  8, 0);

INSERT IGNORE INTO reagents
    (reagent_id, name, formula, concentration, quantity_available, unit,
     expiration_date, min_stock_level, is_contaminated, storage_notes) VALUES
(1, 'Hydrochloric Acid', 'HCl', '1 M', 500.00, 'mL', '2027-06-30', 100.00, FALSE, 'Store in acid cabinet'),
(2, 'Sodium Hydroxide', 'NaOH', '0.1 M', 150.00, 'mL', '2027-03-15', 200.00, FALSE, 'Store in base cabinet'),
(3, 'Ethanol', 'C2H5OH', '95%', 1.00, 'L', '2026-09-01', 0.50, FALSE, 'Flammable cabinet'),
(4, 'Copper(II) Sulfate', 'CuSO4', '0.5 M', 250.00, 'mL', '2026-10-15', 50.00, FALSE, 'Shelf B'),
(5, 'Sodium Chloride', 'NaCl', '0.9%', 0.00, 'mL', '2028-01-01', 100.00, FALSE, 'Shelf A'),
(6, 'Potassium Permanganate', 'KMnO4', '0.02 M', 300.00, 'mL', '2027-01-10', 100.00, TRUE, 'Contaminated - for disposal');

-- One open (overdue) borrowing transaction so the overdue view has data
INSERT IGNORE INTO borrow_transactions
    (transaction_id, transaction_no, borrower_id, status, requested_at,
     reviewed_by, reviewed_at, release_date, expected_return_date, released_by) VALUES
(1, 'TXN-0001', 3, 'BORROWED', '2026-11-20 08:00:00', 2, '2026-11-20 09:00:00',
    '2026-11-20 09:30:00', '2026-11-27', 2);

INSERT IGNORE INTO transaction_details
    (detail_id, transaction_id, item_type, apparatus_item_id, reagent_id, quantity) VALUES
(1, 1, 'APPARATUS', 1, NULL, 2),
(2, 1, 'APPARATUS', 5, NULL, 1),
(3, 1, 'REAGENT', NULL, 1, 100);

-- Note: the seeded reagent quantities are the balances *after* the demo transaction
-- was dispensed, so TXN-0001 is already reflected in reagents.quantity_available.
-- ---------------------------------------------------------------------
-- Module: first-time borrower tutorial completion tracking
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tutorial_completions (
    completion_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    feature_key VARCHAR(60) NOT NULL,
    completed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tutorial_user FOREIGN KEY (user_id)
        REFERENCES users(user_id) ON DELETE CASCADE,
    UNIQUE KEY uq_tutorial_user_feature (user_id, feature_key)
) ENGINE=InnoDB;

-- Seed statements use INSERT IGNORE so the script can be re-run; that also means a
-- rejected seed row is skipped silently. Check the row counts above after seeding.

