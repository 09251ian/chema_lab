SET FOREIGN_KEY_CHECKS = 0;
START TRANSACTION;

-- Remove borrower-related transaction and fine history.
DELETE FROM fine_payment_extensions;
DELETE FROM fine_payments;
DELETE FROM fines;
DELETE FROM damage_reports;
DELETE FROM returns;
DELETE FROM transaction_details;
DELETE FROM notifications WHERE user_id IN (SELECT user_id FROM users WHERE role IN ('STUDENT','INSTRUCTOR'))
   OR transaction_id IS NOT NULL;
DELETE FROM borrow_transactions;
DELETE FROM reagent_disposals;
DELETE FROM inventory_movements;
DELETE FROM activity_logs
 WHERE user_id IN (SELECT user_id FROM users WHERE role IN ('STUDENT','INSTRUCTOR'))
    OR entity_type IN ('BORROW_TRANSACTION','FINE','DAMAGE_REPORT');
DELETE FROM tutorial_completions
 WHERE user_id IN (SELECT user_id FROM users WHERE role IN ('STUDENT','INSTRUCTOR'));

-- Remove all existing borrower accounts.
DELETE FROM users WHERE role IN ('STUDENT','INSTRUCTOR');

-- Replace inventory with exactly 20 sample apparatus and 20 sample reagents.
DELETE FROM apparatus_items;
DELETE FROM reagents;

-- Create exactly two demo borrower accounts.
INSERT INTO users (username, password_hash, full_name, contact_number, id_number, role, is_active)
VALUES
('student_demo', '$2a$10$KaIsC/aPy9R8l6rsPkwoDeRNk13UagAz7XFOw40baUUl10qeL9I/q', 'Demo Student', '0917-100-0001', 'STU-DEMO', 'STUDENT', TRUE),
('faculty_demo', '$2a$10$otbesbl7KRwn2TlVa92/dOO5oxRIfeQFnqcQseufpudl6zFxYQaLC', 'Demo Faculty', '0917-100-0002', 'FAC-DEMO', 'INSTRUCTOR', TRUE);

-- 20 sample apparatus records.
INSERT INTO apparatus_items
 (name, category, description, capacity, condition_status, total_quantity, available_quantity, borrowed_quantity)
VALUES
('Beaker', 'Beakers', 'Borosilicate glass beaker for general mixing', '250 mL', 'INTACT', 20, 20, 0),
('Graduated Cylinder', 'Cylinders', 'Precision measuring cylinder', '100 mL', 'INTACT', 10, 10, 0),
('Erlenmeyer Flask', 'Flasks', 'Conical flask for titrations', '250 mL', 'INTACT', 12, 12, 0),
('Volumetric Flask', 'Flasks', 'Volumetric flask with stopper', '500 mL', 'INTACT', 5, 5, 0),
('Burette', 'Burettes', 'Glass burette with stopcock', '50 mL', 'INTACT', 6, 6, 0),
('Serological Pipette', 'Pipettes', 'Pipette with chipped tip', '10 mL', 'CHIPPED_CRACKED', 15, 15, 0),
('Test Tube', 'Test Tubes', 'Borosilicate test tube', '18x150 mm', 'INTACT', 40, 40, 0),
('Glass Funnel', 'Funnels', 'Funnel with broken stem', '75 mm', 'BROKEN', 4, 0, 0),
('Petri Dish', 'Others', 'Glass Petri dish', '90 mm', 'INTACT', 30, 30, 0),
('Laboratory Thermometer', 'Others', 'Mercury-free thermometer', '0-100 C', 'INTACT', 8, 8, 0),
('Crucible with Lid', 'Crucibles', 'Porcelain crucible', '30 mL', 'INTACT', 6, 6, 0),
('Mortar and Pestle', 'Others', 'Ceramic mortar with chipped rim', '100 mL', 'CHIPPED_CRACKED', 4, 4, 0),
('Wire Gauze', 'Supports', 'Wire gauze under repair', '150 mm', 'UNDER_REPAIR', 10, 0, 0),
('Tripod Stand', 'Supports', 'Iron tripod stand', 'N/A', 'INTACT', 8, 8, 0),
('Evaporating Dish', 'Dishes', 'Dish with cracked base', '100 mm', 'BROKEN', 5, 0, 0),
('Watch Glass', 'Others', 'Circular watch glass', '100 mm', 'INTACT', 12, 12, 0),
('Spatula', 'Tools', 'Stainless steel spatula under repair', 'N/A', 'UNDER_REPAIR', 10, 0, 0),
('Buchner Funnel', 'Funnels', 'Condemned funnel', '120 mm', 'CONDEMNED', 3, 0, 0),
('Iron Clamp', 'Supports', 'Double burette clamp', 'N/A', 'INTACT', 6, 6, 0),
('Retort Stand', 'Supports', 'Stand with cracked base', 'N/A', 'CONDEMNED', 5, 0, 0);

-- 20 sample reagent records.
INSERT INTO reagents
 (name, formula, concentration, quantity_available, unit, expiration_date, min_stock_level, is_contaminated, storage_notes)
VALUES
('Hydrochloric Acid', 'HCl', '1 M', 500.00, 'mL', '2027-06-30', 100.00, FALSE, 'Store in acid cabinet'),
('Sodium Hydroxide', 'NaOH', '0.1 M', 150.00, 'mL', '2027-03-15', 200.00, FALSE, 'Store in base cabinet'),
('Ethanol', 'C2H5OH', '95%', 1.00, 'L', '2026-09-01', 0.50, FALSE, 'Flammable cabinet'),
('Copper(II) Sulfate', 'CuSO4', '0.5 M', 250.00, 'mL', '2026-10-15', 50.00, FALSE, 'Shelf B'),
('Sodium Chloride', 'NaCl', '0.9%', 0.00, 'mL', '2028-01-01', 100.00, FALSE, 'Shelf A'),
('Potassium Permanganate', 'KMnO4', '0.02 M', 300.00, 'mL', '2027-01-10', 100.00, TRUE, 'Contaminated - for disposal'),
('Sulfuric Acid', 'H2SO4', '0.5 M', 800.00, 'mL', '2027-12-31', 200.00, FALSE, 'Acid cabinet'),
('Acetic Acid', 'CH3COOH', '5%', 50.00, 'mL', '2027-05-01', 100.00, FALSE, 'Shelf C'),
('Ammonia Solution', 'NH3', '0.1 M', 0.00, 'mL', '2027-04-01', 50.00, FALSE, 'Base cabinet'),
('Silver Nitrate', 'AgNO3', '0.1 M', 100.00, 'mL', '2025-12-01', 50.00, FALSE, 'Dark storage'),
('Iodine Solution', 'I2', '0.05 M', 200.00, 'mL', '2027-02-01', 50.00, TRUE, 'Contaminated - for disposal'),
('Phenolphthalein', 'C20H14O4', '1%', 50.00, 'mL', '2027-08-01', 20.00, FALSE, 'Indicator shelf'),
('Methyl Orange', 'C14H14N3NaO3S', '0.1%', 30.00, 'mL', '2027-08-01', 20.00, FALSE, 'Indicator shelf'),
('Starch Solution', 'C6H10O5', '1%', 0.00, 'mL', '2026-11-01', 50.00, FALSE, 'Refrigerate'),
('Benedict Reagent', 'CuSO4-Na2CO3', 'Qualitative', 120.00, 'mL', '2027-03-01', 100.00, FALSE, 'Shelf D'),
('Lime Water', 'Ca(OH)2', 'Saturated', 40.00, 'mL', '2027-03-01', 100.00, FALSE, 'Base cabinet'),
('Potassium Iodide', 'KI', '0.1 M', 250.00, 'mL', '2025-06-01', 50.00, FALSE, 'Shelf E'),
('Barium Chloride', 'BaCl2', '0.1 M', 180.00, 'mL', '2027-09-01', 50.00, TRUE, 'Contaminated - for disposal'),
('Distilled Water', 'H2O', 'Pure', 2000.00, 'mL', NULL, 500.00, FALSE, 'Carboy'),
('Glucose Solution', 'C6H12O6', '5%', 60.00, 'mL', '2027-01-15', 100.00, FALSE, 'Refrigerate');

COMMIT;
SET FOREIGN_KEY_CHECKS = 1;
