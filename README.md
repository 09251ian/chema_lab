# Chemistry Laboratory Apparatus & Reagent Borrowing System

Desktop application for a chemistry laboratory: apparatus and reagent inventory,
multi-item borrowing requests, technician approval and release, return inspection,
overdue monitoring, laboratory clearance, notifications, reports and audit history.

- **Java 21** (Swing UI with FlatLaf), built with **Maven**
- **MySQL 8.0+** through JDBC
- BCrypt password hashing, role-based authorization enforced in the DAO layer
- Verified with `mvn test`: 49 automated tests, including live database workflow and sign-up tests

---

## 1. Roles

| Role | What they can do |
| --- | --- |
| **SciLab Manager** | Everything a Front Desk user can do, plus user accounts (create, activate/deactivate, reset password) and the system activity log. The last active SciLab Manager cannot be deactivated. |
| **Front Desk** | Manage apparatus and reagents, review/approve/reject requests, release approved items, inspect returns, record damage, record reagent disposal, monitor overdue loans, produce reports. |
| **Student** | Browse inventory, build a multi-item cart, submit requests, follow status, see outstanding items and clearance, receive notifications. |
| **Instructor / Faculty** | Same as student. |

Accounts can also be created from the sign-in screen. Self sign-up offers **Student** and
**Instructor** only; technician and administrator accounts must be created by an
administrator, so laboratory staff permissions cannot be self-granted.

Authorization is checked inside the DAO transactions (`Authorization.requireStaff` /
`requireAdmin`), not only by hiding sidebar entries. A technician also cannot approve or
release their own request.

---

## 2. Prerequisites

- JDK 21 or newer (`java -version`)
- MySQL 8.0 or newer, running locally
- Maven 3.9+ (this workspace has one at `.tools/apache-maven-3.9.16/bin/mvn`)
- The MySQL command-line client (or MySQL Workbench)

---

## 3. Database setup (first install)

Run these from the project root. The scripts are safe to re-run.

```bash
# 1. Schema + demo data
mysql -u root -p < schema.sql

# 2. Hardening indexes (unique item lines, status/date indexes)
mysql -u root -p < db/migrations/001_hardening.sql

# 3. Workflow schema: repair/condemned states, notifications,
#    inventory movements, login throttling
mysql -u root -p < db/migrations/002_workflow.sql
```

Create the least-privilege application account. The password is **not** stored in the
repository; pass it at run time (12+ characters, no single quote):

```bash
mysql -u root -p --init-command="SET @app_password='<choose a password>';" \
      < db/create_app_user.sql
```

### Creating the database from inside the application

The first-run window (and **Settings → Change database connection...**) offers **Create
tables…**. Give it a MySQL administrator account and a new password for `chemlab_app`; the
application runs `schema.sql`, the four migrations and `create_app_user.sql` from its own
resources, then verifies the new account can open the database. It needs an account that may
create databases, tables and users (the application account cannot do this), and the scripts
only add what is missing, so it is safe on a database that already holds records.

Create the connection file in the project root. `db.properties` is git-ignored; never commit it.

```bash
cp db.properties.example db.properties
# edit db.properties and set db.password to the password chosen above
```

A development build reads **and writes** `db.properties` in the working directory, so the
file next to `pom.xml` is the one that counts; `%APPDATA%\ChemLab\db.properties` is used only
when no working-directory file exists. The distributed folder instead reads and writes
`config\db.properties` next to the executable, and falls back to
`%APPDATA%\ChemLab\db.properties` when that folder is read-only. Either way the file is
written through the first-run database window, and a password is never packaged in the JAR.
`-Dchemlab.config.dir=<folder>` overrides the location for both.

### Upgrading an existing database

Run migrations `001` and `002`, in that order. They only add indexes, widen ENUM columns
and create new tables; no row is deleted and no column is dropped.

---

## 4. Build and run

```bash
# Compile and run the automated tests
./.tools/apache-maven-3.9.16/bin/mvn clean test

# Build the runnable jar (dependencies copied to target/libs)
./.tools/apache-maven-3.9.16/bin/mvn clean package
java -jar target/chemistry-lab-system.jar
```

During development you can also run directly from Maven:

```bash
./.tools/apache-maven-3.9.16/bin/mvn exec:java
```

If the database cannot be reached, the application opens the database setup window with a
message naming the MySQL service, instead of failing later.

### Distributable Windows folder

```bash
bash packaging/build-my-app.sh
```

This produces `My App/` at the project root: `Chemistry Laboratory System.exe`, the bundled
Java runtime (`runtime/`), the jars (`app/`), the database scripts (`database/`) and a
portable `config/` folder. The folder is self-contained; copy it to another Windows PC and
double-click the executable. The receiving PC still needs its own MySQL 8.0+ server, which
`database/setup-database.bat` prepares once. It needs Maven and a JDK 21+ with `jpackage`.

### One-file Windows installer

```bash
bash packaging/build-installer.sh
```

Wraps `My App/` into `dist/Chemistry Laboratory System-1.0.0.exe`, the single file to send to
someone. It installs per user (no administrator prompt) into `%LOCALAPPDATA%`, adds a Start
menu entry under `ChemLab` and an entry in **Settings → Apps → Installed apps** for
uninstalling, and carries the bundled runtime, the database scripts and `README.txt`. It
needs the WiX toolset 3.x in `.tools/wix` (used by `jpackage --type exe`).

---

## 5. Demo accounts

The schema seeds four accounts (all passwords are hashed with BCrypt):

| Username | Password | Role |
| --- | --- | --- |
| `admin` | `admin123` | SciLab Manager |
| `tech1` | `tech123` | Front Desk |
| `student1` | `student123` | Student |
| `faculty1` | `faculty123` | Instructor |

**Change these passwords before real use** (SciLab Manager → *User accounts* → *Reset
password*). They are demo seeds, not production credentials.

The seed also contains one open transaction (`TXN-0001`) that is already overdue, one
broken funnel, one contaminated reagent, two expired reagents and one empty reagent, so
every dashboard and lockout path has real data to show on first login.

---

## 6. Using the system

### Borrower: submit a request

0. No account yet? On the sign-in screen press **Create an account**, choose **Student** or
   **Instructor**, and pick a username, full name and password (at least 6 characters).
   Sign in with the new account afterwards.
1. **Borrow items → New request**. Search the combined apparatus/reagent catalogue.
2. Select a row, enter a quantity, press **Add to cart** (or double-click).
3. Adjust with `+` / `-`, remove lines, choose the expected return date and add remarks.
4. **Submit request**. The whole cart is saved as one `PENDING` transaction or nothing is
   saved; staff receive an in-app notification.
5. **My requests** shows status, due date, item lines and outstanding quantities. A pending
   request can be cancelled there.

The cart refuses zero/negative quantities, fractional apparatus units, duplicate lines,
more than the available stock, and archived / broken / condemned / under-repair apparatus
or expired / contaminated / empty reagents, with the reason.

### Technician: review, release, return

- **Borrowing desk → Pending review**: select a request to see its lines; **Approve** or
  **Reject** (rejection requires a reason). A decision can only be made once.
- **Ready to release**: choose an approved request, set the expected return date, and
  release. Apparatus moves from available to borrowed, reagents are dispensed, both are
  written to the inventory movement ledger, and the borrower is notified.
- **Returns**: select an active loan, press **Process return**, then enter each returned
  quantity and its inspected condition (`Intact`, `Chipped / Cracked`, `Broken`,
  `Under repair`, `Condemned`, `Missing`). Partial returns are supported; the transaction
  becomes `PARTIALLY_RETURNED` until all apparatus is accounted for, then `RETURNED`.
- **Damage reports**: broken, condemned, under-repair, chipped and missing units are
  recorded here until the obligation is settled.

### Overdue, clearance and reports

- **Overdue** lists active loans past their due date with days overdue and outstanding
  units; **Send reminder** stores a notification for the borrower.
- **Clearance** checks unreturned apparatus, overdue loans, unresolved damage reports and
  requests that have not been released yet. Staff can check any borrower; everyone can
  check themselves.
- **Reports** builds inventory, borrowing, accountability, movement and audit reports from
  live rows, with optional date filters and CSV export.
- **Notifications** stores request decisions, releases, returns, overdue reminders and
  stock alerts. Unread/read state is per user.

---

## 7. Business rules and lab-policy defaults

These defaults were chosen because the original specification leaves them to the
laboratory. They are documented in `DESIGN_REVIEW.md` as well.

1. **Apparatus quantities are whole units.** `transaction_details.quantity` is `DECIMAL`
   because reagents share the table, but apparatus lines are rejected unless integral.
2. **Chipped/cracked glassware remains borrowable** (existing lab policy); a damage report
   is still recorded when it comes back chipped. `BROKEN`, `UNDER_REPAIR` and `CONDEMNED`
   apparatus is never borrowable.
3. **Reagents are consumables.** Reagent lines are dispensed at release and are never
   restored by a return; they also do not create `returns` rows. A request containing only
   reagents becomes `RETURNED` immediately at release.
4. **Approval does not reserve stock.** Stock is re-validated under a row lock at release.
   If another release consumed it first, the release fails with a clear message.
5. **Returned broken/missing units stay unavailable.** The apparatus record's total and
   condition are left as they are, and the units are accounted for as `unavailable`
   (`total - available - borrowed`) plus a damage report. Settling the report records that
   the obligation was resolved.
6. **`returns` is the authoritative return ledger.** `transaction_details.quantity_returned`
   is a cache updated in the same transaction; both always agree.
7. **No reservations or background jobs.** Overdue is derived from `expected_return_date <
   CURDATE()` for `BORROWED` / `PARTIALLY_RETURNED` rows, never stored as a status.

### Transaction safety

All multi-row operations run in `Database.inTransaction`. Submission, review, release and
return lock the transaction row with `SELECT ... FOR UPDATE` and lock every inventory row
they change. This prevents duplicate releases, duplicate returns, over-borrowing and
partial writes. Device/apparatus availability is derived from `apparatus_items`, never
duplicated in another table.

---

## 8. Testing

```bash
./.tools/apache-maven-3.9.16/bin/mvn clean test
```

- 49 JUnit 5 tests: status transitions, return conditions, cart identity, apparatus
  lockout (including repair/condemnation), reagent expiry/contamination, SQL LIKE escaping,
  BCrypt hashing, self-registration (allowed roles, duplicate username, invalid input) and
  the complete borrowing workflow.
- `BorrowWorkflowTest` runs against the real database configured in `db.properties`:
  submit → reject self-approval → approve → duplicate-approval refusal → release → stock
  check → over-return refusal → partial return → broken return → damage report → clearance
  → settle → clearance clears. It creates its own apparatus/reagent and deletes every row
  it created afterwards.
- If MySQL is unreachable the workflow test is **skipped**, not failed, so the rest of the
  suite still runs on a machine without the lab database.

The GUI is not covered by automated tests; the workflows are exercised through the DAO
layer, which is where the rules live.

---

## 9. Security notes

- Passwords are BCrypt hashes; no password or hash is logged. Password changes and
  sign-in lockouts are recorded in `activity_logs`.
- Five consecutive failed sign-ins lock the account for five minutes
  (`users.failed_login_attempts`, `users.locked_until`). The sign-in screen reports the
  lockout instead of a generic connection error.
- The application connects as `chemlab_app`, which has only `SELECT, INSERT, UPDATE,
  DELETE` on the `chemlab` schema.
- **Credential rotation required:** an earlier version of `db/create_app_user.sql` contained
  a database password in plain text. That value must be treated as compromised: re-run
  `db/create_app_user.sql` with a new password, update `db.properties`, and remember that
  deleting the line from the working tree does not remove it from Git history.
- Self-registration is limited to borrower roles and is enforced in `UserDao.register`, not
  only by the form. Each sign-up is written to `activity_logs` (`SELF_REGISTER`) and staff
  receive a notification.
- Demo account passwords must be changed before real use.

---

## 10. Project layout

```
src/main/java/com/chemlab/
  Main.java                 application entry point and database pre-flight
  db/                       Database (connections, transactions), Sql (LIKE escaping)
  model/                    immutable records and enums (no SQL)
  dao/                      all SQL: users, apparatus, reagents, borrowing, notifications,
                            inventory movements, damage, disposal, reports, dashboard
  security/                 BCrypt hashing and DAO-level authorization
  ui/                       Swing screens registered in MainFrame
src/test/java/com/chemlab/  model, security and DAO workflow tests
db/migrations/              versioned, repeatable schema upgrades
schema.sql                  fresh-install schema and demo seeds
DESIGN_REVIEW.md            audit findings, decisions and verification evidence
```

Every screen is registered in `MainFrame` and shown according to role. Each visible button
performs a real database operation; there are no placeholder actions.

---

## 11. Troubleshooting

| Symptom | Cause / fix |
| --- | --- |
| "Cannot connect to MySQL" at startup | MySQL service not running, or `%APPDATA%\ChemLab\db.properties` missing/incorrect (development: `db.properties` in the project root). |
| "Access denied for user 'chemlab_app'" | Re-run `db/create_app_user.sql` with `@app_password` and copy the same password into `db.properties`. |
| "Unknown column ... failed_login_attempts" | Migration `002_workflow.sql` has not been applied. |
| "Table 'chemlab.notifications' doesn't exist" | Same: run migration `002_workflow.sql`. |
| "Too many failed sign-in attempts" | Wait five minutes, or reset the password from another administrator account. |
| Report export fails | Choose a folder the current user can write to. |
