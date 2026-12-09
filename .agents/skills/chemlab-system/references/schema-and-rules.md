# Schema and business-rule reference

## Tables

### `users`
`user_id` PK, `username` UNIQUE, `password_hash` (BCrypt), `full_name`,
`contact_number`, `id_number`, `role` ENUM(ADMIN, TECHNICIAN, STUDENT, INSTRUCTOR),
`is_active`, `created_at`.
Login requires `is_active = TRUE` (`UserDao.authenticate`). Deactivated accounts fail login with
the same message as a wrong password.

### `apparatus_items`
`item_id` PK, `name`, `category`, `description`, `capacity`, `condition_status`
ENUM(INTACT, CHIPPED_CRACKED, BROKEN), `total_quantity`, `available_quantity`,
`borrowed_quantity`, `is_archived`, `created_at`.
CHECK: all quantities `>= 0` and `available + borrowed <= total`.
`BROKEN` is condemned: `available` must be 0 and it cannot be requested.

### `reagents`
`reagent_id` PK, `name`, `formula`, `concentration`, `quantity_available` DECIMAL(10,2),
`unit` ENUM(mL, L, g, kg), `expiration_date`, `min_stock_level`, `is_contaminated`,
`storage_notes`, `is_archived`, `created_at`.
CHECK: `quantity_available >= 0`.

### `borrow_transactions`
`transaction_id` PK, `transaction_no` UNIQUE (`TXN-0001`), `borrower_id` FK users, `status`,
`requested_at`, `reviewed_by`, `reviewed_at`, `release_date`, `expected_return_date`,
`released_by`, `remarks`.

### `transaction_details`
`detail_id` PK, `transaction_id` FK (cascade), `item_type`, `apparatus_item_id`, `reagent_id`,
`quantity` DECIMAL(10,2), `quantity_returned` DECIMAL(10,2), `condition_on_return`.
CHECK: `quantity > 0`, `quantity_returned >= 0`; exactly one item id set.
Unique: `(transaction_id, apparatus_item_id)` and `(transaction_id, reagent_id)`.

### `returns`
Append-only ledger: `transaction_id`, `detail_id`, `returned_quantity`,
`condition_on_return`, `returned_at`, `processed_by`, `remarks`.

### `damage_reports`
`transaction_id`, `detail_id`, `apparatus_item_id`, `quantity` INT,
`damage_type` ENUM(BROKEN, CHIPPED_CRACKED, MISSING, LOST), `notes`, `reported_by`,
`reported_at`, `is_settled`. Unsettled reports block clearance.

### `reagent_disposals`
`reagent_id`, `quantity`, `unit`, `reason` ENUM(EXPIRED, CONTAMINATED, SPILLAGE, OTHER),
`notes`, `disposed_by`, `disposed_at`.

### `activity_logs`
`user_id` (nullable for system actions), `action`, `entity_type`, `entity_id`, `old_value`,
`new_value`, `created_at`.

## Business rules -> implementation

| Plan rule | Where it lives / must live |
| --- | --- |
| 1. Only authorized users approve/modify | `Role.isStaff`, UI gating, DAO actor checks |
| 2. Request has at least one item | cart validation + `borrow_transactions` write |
| 3. Quantities > 0 | UI parse check, `chk_detail_qty` |
| 4. No approval without stock | approval transaction, `FOR UPDATE` re-read |
| 5. Recheck before release | release transaction, `FOR UPDATE` re-read |
| 6. Damaged/restricted policy | `ApparatusCondition.isUsable`, `lockoutReason` |
| 7. No expired/contaminated/empty dispensing | `Reagent.lockoutReason` + dispensing transaction |
| 8. Reconcile returned apparatus | return transaction updates `borrowed`/`available` |
| 9. Record damage/loss/disposal | `damage_reports`, `reagent_disposals`, returns ledger |
| 10. Overdue from expected date + open status | `status IN (BORROWED, PARTIALLY_RETURNED) AND expected_return_date < CURDATE()` |
| 11. Clearance shows the records | clearance query returns rows, not just a yes/no |
| 12. Important changes traceable | `ActivityLogDao.log` in every write transaction |

## Derived status semantics

`Reagent.status()` precedence: Archived > Contaminated > Empty > Expired > Low stock > OK.
`Expired` means `expiration_date` is strictly before today. Low stock means
`quantity < min_stock_level` (a reagent at exactly the minimum is OK).

`ApparatusItem.lockoutReason()` precedence: archived, then BROKEN, then no availability.
`CHIPPED_CRACKED` is deliberately not blocked in code; the lab policy decision is still open
(plan section 14). If policy changes, change it here and in the apparatus screen only.

## Quantity types

Apparatus quantities are whole units (`INT` in `apparatus_items`, `INT` in `damage_reports`),
but `transaction_details.quantity` is `DECIMAL(10,2)` because reagent lines share the column.
When writing an `APPARATUS` detail, reject non-integer quantities in the application; do not rely
on the column type. Reagent quantities are decimal and must be compared with `BigDecimal`
(`compareTo`, never `equals`).
