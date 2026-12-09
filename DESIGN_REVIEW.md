# Design review — Chemistry Laboratory System

Reviewed against `Chemistry_Laboratory_System_Development_Plan.md` and the live `chemlab`
schema on 2026-12-03. Severity reflects impact on correctness, safety and auditability, not
effort. Status is updated as items are closed.

Legend: **[C]** critical, **[H]** high, **[M]** medium, **[L]** low.

---

## C1. Core borrowing workflow does not exist yet, so stock accounting is one-way

**Evidence.** `borrowed_quantity` is only ever read (`ApparatusDao.update` preserves it), never
incremented. `ReagentDao` has no dispensing path wired to a transaction. The seeded
`TXN-0001` is `BORROWED` with two apparatus lines and one reagent line, but no code could have
produced it.

**Impact.** Rules 4, 5, 8 and 10 of the plan (re-check at approval/release, reconcile returns,
overdue) cannot be satisfied. A dashboard that counts `PENDING`/overdue rows currently describes
data no workflow can create.

**Fix.** Implement the request cart, approval, release and return modules as one unit:

- Cart validates against `model` helpers, then inserts `borrow_transactions` + details in one
  `inTransaction`.
- Approval and release each re-read items `FOR UPDATE` and re-validate.
- Release: `available -= qty`, `borrowed += qty` for apparatus; `quantity_available -= qty` for
  reagents with expiry/contamination re-checked.
- Return: append `returns`, update `quantity_returned`, `borrowed -= qty`, `available += qty`,
  and write `damage_reports` for broken/missing quantities.

**Status: fixed (2026-12-06).** Implemented in `BorrowDao` (`submit`, `decide`, `cancel`,
`release`, `processReturn`) with the exact locking and re-validation described above, plus
`BorrowPanel`, `BorrowingDeskPanel`, `OverduePanel` and `ClearancePanel` in the UI.

---

## H1. Application connects as MySQL `root`

**Evidence.** `src/main/resources/db.properties` used `db.user=root` and the root password sat in
the source tree. Any project copy leaks a database superuser, and the app has DDL rights it never
needs.

**Impact.** Full database compromise from a leaked source folder; no least-privilege boundary
between the app and schema administration (Workbench still needs root, the app does not).

**Fix.** Added `db/create_app_user.sql` creating `chemlab_app` with `SELECT, INSERT, UPDATE,
DELETE` on `chemlab.*` only; switched `db.properties` to that account; added
`db.properties.example` and `.gitignore` so the real credentials file stops being committed.

**Status: fixed.**

---

## H2. Account activation and password reset were untraced and non-transactional

**Evidence.** `UserDao.setActive` and `UserDao.resetPassword` ran with auto-commit on, wrote no
`activity_logs` row, ignored the affected-row count (a missing user id silently "succeeded"),
and `Passwords.hash(null)` threw an unhandled `NullPointerException`.

**Impact.** Violates business rule 12 (important changes traceable) and the plan's requirement
that activity logs cover account changes. A failed audit trail on access control is the worst
place for one.

**Fix.** Both methods now run in `Database.inTransaction`, log old/new state through
`ActivityLogDao` on the same connection, throw a readable `SQLException` when the account does
not exist, and validate the password before hashing. `UserDao.create` is transactional too, logs
inside it, and maps duplicate usernames to a specific message.

**Status: fixed.**

---

## H3. No last-administrator protection

**Evidence.** `setActive` could deactivate every `ADMIN` account; nothing prevented it.

**Impact.** The system becomes permanently unadministrable without manual SQL recovery.

**Fix.** `setActive` locks the admin rows and refuses to deactivate the last active
administrator.

**Status: fixed.**

---

## M1. Duplicate line items allowed in one request

**Evidence.** `transaction_details` had no unique key over `(transaction_id, item)`; only the
`chk_detail_item` XOR check. A cart bug or double-click could add Beaker twice and double-count
stock.

**Impact.** Inflated quantities, incorrect release/return reconciliation.

**Fix.** Migration adds `uq_detail_apparatus (transaction_id, apparatus_item_id)` and
`uq_detail_reagent (transaction_id, reagent_id)` (two indexes because MySQL treats `NULL`s as
distinct in a composite unique key, so one combined key would not catch apparatus rows).

**Status: fixed (migration `db/migrations/001_hardening.sql`).**

---

## M2. Search terms were interpreted as LIKE patterns

**Evidence.** `ApparatusDao.list` and `ReagentDao.list` bound `% + search + %` without escaping
`%`, `_` or `\`.

**Impact.** Searching for `%` returns the whole table, `_` matches any character, and a term
ending in `\` can produce a malformed pattern. Confusing but not exploitable (values are bound).

**Fix.** Added a shared `Sql.likePattern` escaper (`ESCAPE '\\'`) used by both DAOs.

**Status: fixed.**

---

## M3. Low-stock alert counted unusable stock

**Evidence.** `DashboardPanel` counted `quantity_available < min_stock_level` for every
non-archived reagent, so an empty, expired or contaminated container still raised a low-stock
alert — and an expired reagent with plenty of volume could be counted correctly but sit next to
an "empty" one that should read `Empty`, not `Low stock`.

**Impact.** Inflated alert count; staff cannot tell restock needs from disposal needs.

**Fix.** The count now includes only non-archived, non-contaminated, unexpired reagents with
`quantity_available > 0` below the minimum. Empty and expired reagents remain visible in the
reagent table and their own counters.

**Status: fixed.**

---

## M4. Archiving apparatus with units on loan

**Evidence.** `ApparatusDao.setArchived` archived any row regardless of `borrowed_quantity`.

**Impact.** The record disappears from active inventory while units are still with a borrower,
so staff cannot see what is outstanding and clearance checks lose their anchor.

**Fix.** `setArchived` now locks the row and refuses to archive while `borrowed_quantity > 0`,
with a message naming the count.

**Status: fixed.**

---

## M5. Mixed quantity types between apparatus and reagents

**Evidence.** `transaction_details.quantity` is `DECIMAL(10,2)` for both item types, while
`apparatus_items` quantities are `INT` and `damage_reports.quantity` is `INT`.

**Impact.** A request can legally hold `2.5` beakers; partial-apparatus returns become
representable before the lab has decided whether they are allowed (plan section 14).

**Fix.** Not changed in the schema (it would require a type migration and a policy decision).
Guard when writing apparatus details: require a whole number. Documented in the skill.

**Status: fixed (2026-12-06).** `BorrowDao.requireWholeUnits` rejects fractional apparatus
quantities at submission, release and return, and the cart/return dialogs validate before
calling it. Reagent lines keep two decimals.

---

## M6. Two sources of truth for returned quantities

**Evidence.** `returns` is a ledger, but `transaction_details.quantity_returned` caches the same
information. Nothing enforces that they agree.

**Impact.** Any future return bug can leave the cached total disagreeing with the ledger, and
clearance/reporting would then be wrong.

**Fix.** Declared the ledger authoritative and required the cached column to be updated in the
same transaction. Return module not yet built.

**Status: fixed (2026-12-06).** `BorrowDao.processReturn` inserts the `returns` row and
increments `transaction_details.quantity_returned` in one transaction, after locking the line
and the apparatus row. `BorrowWorkflowTest` asserts both values agree after a partial and a
full return.

---

## L1. Missing indexes on status/date filters

**Evidence.** Overdue and pending queries filter `status` and `expected_return_date`; only
foreign-key indexes exist.

**Impact.** Negligible at demo scale, grows linearly with transaction history.

**Fix.** Migration adds `idx_tx_status_return`, `idx_tx_borrower_status` and
`idx_log_created`.

**Status: fixed.**

---

## L2. `INSERT IGNORE` in seed data hides errors

**Evidence.** `schema.sql` seeds use `INSERT IGNORE`, so a bad hash or violated constraint is
silently skipped.

**Impact.** A fresh install can look seeded but be missing rows.

**Fix.** Kept for re-runnability (documented trade-off) and added a post-seed count comment; not
used for any application write.

**Status: accepted risk (documented).**

---

## L3. No automated tests for the safety rules

**Evidence.** Lockout rules, expiry boundaries and password hashing had no tests.

**Impact.** A refactor can silently make a broken item borrowable or an expiring-today reagent
unusable.

**Fix.** Added JUnit 5 tests for `Reagent` status/lockout (including the expiry boundary),
`ApparatusItem` lockout and `Passwords`.

**Status: fixed.**

---

## L4. No login throttling

**Evidence.** `UserDao.authenticate` allows unlimited attempts.

**Impact.** Offline brute force of demo accounts. Low exposure for a single-lab desktop app; BCrypt
cost 10 limits throughput.

**Fix.** Deferred. If the app is ever exposed beyond a lab workstation, add failed-attempt
tracking to `users` and a delay/lockout.

**Status: fixed (2026-12-06).** Migration `002_workflow.sql` adds `failed_login_attempts` and
`locked_until`. `UserDao.authenticate` counts consecutive failures, locks for five minutes
after five failures, resets the counters on success, logs `LOGIN_LOCKED`, and reports the
lockout to the sign-in screen through SQLState `28000` instead of a connection error.

---

## L5. Condition model lacks repair/condemnation states

**Evidence.** `condition_status` is `INTACT | CHIPPED_CRACKED | BROKEN`; the plan also mentions
"another laboratory-approved status", repair and condemnation (modules 2 and 7).

**Impact.** No way to represent "under repair" or "condemned, awaiting disposal" distinctly from
"broken".

**Fix.** Deferred until the lab confirms categories (plan section 14). Extending the ENUM and
`ApparatusCondition` together is a small change; the skill documents the pairing rule.

**Status: fixed (2026-12-06).** Migration `002_workflow.sql` widens `condition_status` to
`INTACT | CHIPPED_CRACKED | BROKEN | UNDER_REPAIR | CONDEMNED`; `ApparatusCondition` matches
and `isUsable()` allows only intact and chipped units. Both new states are rejected at cart,
submission and release.

---

## Verification performed for this review

- `mvn clean test` passes: 26 JUnit tests across `SqlTest` (6), `ApparatusItemTest` (5),
  `ReagentTest` (9) and `PasswordsTest` (6).
- Migration `001_hardening.sql` applied twice; second run exited 0 and
  `information_schema.statistics` shows all six indexes.
- Live smoke test against `chemlab` through the `chemlab_app` account confirmed:
  literal `%`/`_` searches no longer match everything; archiving Beaker with 2 units on loan is
  refused; duplicate username, short password and last-admin deactivation are refused; a password
  reset invalidates the old password; a deactivated account cannot log in. The temporary account
  and its log rows were removed afterwards and `admin` is still active.
- Staff/non-staff gating unchanged: students still see read-only inventory screens.

## Deliverables from this pass

- `.agents/skills/chemlab-system/SKILL.md` + `references/schema-and-rules.md`.
- `db/migrations/001_hardening.sql`, `db/create_app_user.sql`.
- `db.properties.example`, `.gitignore`.
- `Sql`, `Passwords` policy, transactional `UserDao`, archive guard, dashboard alert fix.
- 4 test classes (26 tests).

## Completion pass — 2026-12-06

The borrowing workflow and every supporting module are implemented and verified.

### Modules added

- `BorrowDao`: submission with per-line locking and re-validation, review (approve/reject,
  self-review refused, duplicate decisions refused), cancellation, release (apparatus
  available→borrowed, reagent dispensed, movement rows, borrower notification), returns
  (partial and full, over-return refused, condition inspection, damage reports), overdue
  list and reminder, clearance, borrower history.
- `NotificationDao`, `InventoryMovementDao`, `DamageReportDao`, `ReagentDisposalDao`,
  `ReportDao`, `DashboardDao`, plus `Authorization` for DAO-level role checks.
- UI: `BorrowPanel` (cart, my requests), `BorrowingDeskPanel` (pending, release, returns,
  damage), `OverduePanel`, `ClearancePanel`, `NotificationsPanel`, `ReportsPanel`,
  `UsersPanel`; `DashboardPanel` rewritten to read role-specific numbers from SQL.
- Migration `002_workflow.sql`: condition/return ENUMs, `notifications`,
  `inventory_movements`, login-throttling columns and their indexes. `schema.sql` updated to
  match for fresh installs.

### Lab-policy defaults adopted

1. Reagents are consumables: dispensed at release, never restored, no `returns` rows. A
   reagent-only request becomes `RETURNED` at release.
2. Chipped/cracked glassware stays borrowable (existing policy) but the return records a
   damage report.
3. Broken, condemned, under-repair and missing units are not restored to available stock;
   they remain counted as `unavailable` and in the damage ledger. The record's total and
   condition are not mutated destructively by a return.
4. Approval does not reserve stock. Stock is re-validated under `FOR UPDATE` at release.
5. Clearance counts unreturned apparatus, overdue loans, unresolved damage reports and
   requests that have not been released.

### Verification (2026-12-06)

- `mvn clean test`: **49 tests, 0 failures, 0 errors, 0 skipped**. `BorrowWorkflowTest` ran
  against live MySQL and covered submit → self-approval refusal → approve → duplicate
  approval refusal → release → stock values → over-return refusal → partial return → broken
  return → damage report → clearance blocked → settle → clearance clears; it also covered
  oversized, zero, fractional and duplicate cart lines and an expired reagent.
- Test rows were removed afterwards: zero test apparatus/reagents/transactions,
  `inventory_movements` and `notifications` empty, no open damage reports.
- Migration `002_workflow.sql` applied to the live `chemlab` database; column types and the
  two new tables were confirmed from `information_schema`.
- `mvn clean package` produces `target/chemistry-lab-system.jar`; startup was smoke-tested
  against the live database.

### Self-registration (2026-12-06)

The sign-in screen can create an account directly (`SignUpDialog` → `UserDao.register`).
Only `STUDENT` and `INSTRUCTOR` are offered: `UserDao.selfServiceRoles()` is the single list
used by both the DAO guard and the form. Technician and administrator accounts remain
administrator-created, because self-granting staff rights would bypass the approval, release
and inventory controls documented above. Each sign-up is logged (`SELF_REGISTER`) and staff
are notified. `UserDaoTest` covers both allowed roles, duplicate usernames and every
rejection path.

### Still open / deliberate limits

- No automated Swing UI test: workflows are tested at the DAO layer where the rules live.
- No scheduler: overdue is derived on read, and reminders are sent manually per transaction.
- `transaction_details.quantity` remains `DECIMAL` for reagent compatibility; apparatus is
  guarded in code rather than by a column type.
- The previously committed database password must be rotated; see `README.md` section 9.
