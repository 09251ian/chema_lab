---
name: chemlab-system
description: Build, extend, review, or debug the Chemistry Laboratory Apparatus & Reagent Borrowing System (Java 21 Swing + MySQL, Maven). Use when adding borrowing requests, approvals, releases, returns, overdue/clearance checks, reagent disposal, reports, activity logs, or user management, and when changing schema, DAOs, or Swing screens in this repository.
metadata:
  project: chemistry-lab-system
  stack: java-21-swing, mysql-8, maven, flatlaf, jbcrypt
---

# Chemistry Laboratory System skill

Project root is the repository root. Sources live in `src/main/java/com/chemlab/`, schema in
`schema.sql`, extra migrations in `db/migrations/`, development connection settings in
`db.properties` (git-ignored). The installed application reads `%APPDATA%\ChemLab\db.properties`
through `Database`; the JAR must never contain credentials. Window icons live in
`src/main/resources/icons/`, and `packaging/build-installer.sh` produces `dist/ChemLab-Setup.exe`.

## What the system does

A desktop app for a chemistry laboratory that replaces a paper logbook:

- Role-based login (ADMIN, TECHNICIAN, STUDENT, INSTRUCTOR).
- Apparatus inventory with per-record condition and quantity accounting.
- Reagent inventory with expiry, low-stock and contamination monitoring.
- Multi-item borrowing requests: cart -> PENDING -> APPROVED/REJECTED -> BORROWED -> RETURNED.
- Returns with condition checking, damage/breakage reports, reagent dispensing and disposal.
- Overdue monitoring and a lab clearance checker.
- Reports, search, borrower history and activity logs.

The authoritative requirement document is `Chemistry_Laboratory_System_Development_Plan.md`.
Read it before adding a module; it defines the 10 modules, 9 tables and 12 business rules.

## Build and run

Maven is installed project-locally, not on PATH:

```bash
./.tools/apache-maven-3.9.16/bin/mvn compile
./.tools/apache-maven-3.9.16/bin/mvn test
./.tools/apache-maven-3.9.16/bin/mvn exec:java     # runs com.chemlab.Main
```

Apply schema and migrations with the local client:

```bash
"/c/Program Files/MySQL/MySQL Server 26.7/bin/mysql.exe" -u root -pYanyan12. < schema.sql
"/c/Program Files/MySQL/MySQL Server 26.7/bin/mysql.exe" -u root -pYanyan12. < db/migrations/001_hardening.sql
```

Java 21 bytecode (`maven.compiler.release=21`), JDK 26 installed. Keep code Java 21-compatible:
records, text blocks, switch expressions and pattern matching are fine.

## Code layout

| Package | Responsibility |
| --- | --- |
| `com.chemlab` | `Main` bootstrap, FlatLaf setup, connection smoke test |
| `com.chemlab.db` | `Database`: properties loading and `inTransaction` |
| `com.chemlab.model` | Immutable records/enums only, plus derived rule helpers |
| `com.chemlab.dao` | All SQL. One static DAO per table group. No SQL in UI |
| `com.chemlab.security` | `Passwords` (BCrypt) |
| `com.chemlab.ui` | Swing screens; `Ui` holds shared helpers |

Screens are `JPanel` cards registered in `MainFrame`'s `CardLayout`, with gating by
`user.isStaff()`. Add a module by adding a card and its label to the `moduleNames` list in
`MainFrame`; keep the label identical to the card key.

## Non-negotiable invariants

Break one of these and the app is wrong, even if it compiles:

1. **Availability is re-checked inside the approving/releasing transaction**, with
   `SELECT ... FOR UPDATE`. A cart check is advisory only. Two requests must never consume the
   same stock.
2. **Every multi-row write runs in `Database.inTransaction`** (auto-commit off, commit or
   rollback). A request plus its details plus its log entry succeed together or not at all.
3. **Apparatus accounting**: `available_quantity + borrowed_quantity <= total_quantity`
   (enforced by `chk_apparatus_qty`). Never set `available_quantity` directly from user input;
   derive it as `total - borrowed`, and force `0` for `BROKEN`.
4. **Release moves stock**: on release, decrement apparatus `available` and increment `borrowed`;
   on return, do the inverse and add to `quantity_returned`. Never deduct silently — record a
   `returns` row and, for damage/loss, a `damage_reports` row.
5. **Reagent dispensing validates expiry, contamination and quantity in the same transaction**
   as the deduction. `LockoutReason`/`status()` are UI previews, not the authority.
6. **Every important change writes `activity_logs`** on the same connection and inside the same
   transaction (`ActivityLogDao.log(connection, actorId, ...)`). This includes account
   activation and password resets, not just inventory edits.
7. **Authorization is enforced server-side**, not only by hiding buttons. Staff-only DAO
   operations still receive an actor id so the log is attributable.
8. **Damage, loss and disposal are recorded as records**, never as an unexplained quantity edit.

## Schema rules

Tables: `users`, `apparatus_items`, `reagents`, `borrow_transactions`, `transaction_details`,
`returns`, `damage_reports`, `reagent_disposals`, `activity_logs`.

- `transaction_details.item_type` is `APPARATUS` or `REAGENT`; exactly one of
  `apparatus_item_id` / `reagent_id` is set (enforced by `chk_detail_item`).
- Unique keys stop the same item being added twice to one request: `uq_detail_apparatus`,
  `uq_detail_reagent`.
- Status flow: `PENDING -> APPROVED -> BORROWED -> PARTIALLY_RETURNED -> RETURNED`, plus
  `REJECTED` and `CANCELLED`. Do not invent new statuses; extend the ENUM and `Status` enum together.
- `returns` is the append-only ledger. `transaction_details.quantity_returned` is a cached total
  of it — update both in the same transaction so they cannot drift.
- Schema changes are additive and idempotent. `schema.sql` is safe to re-run; put new changes in
  `db/migrations/NNN_name.sql` and guard index/constraint creation with `information_schema`
  checks so re-running does not fail.

## Implementation recipe for a new module

1. Read the matching section of the development plan and list the business rules it touches.
2. Add or extend the DAO method. Signature takes `actorId` for anything staff-initiated.
3. Open one `Database.inTransaction`, lock the rows you read-then-write (`FOR UPDATE`), validate
   every quantity against freshly read values, perform all writes, then log.
4. Throw `SQLException` with a message written for a lab technician ("Only 3 unit(s) of Beaker
   are available."), not for a developer. The UI shows `e.getMessage()`.
5. Add the Swing screen. Load data off the EDT only if the query is slow; keep the current
   synchronous style for small tables. Refresh the table after every successful write.
6. Gate buttons with `user.isStaff()` (or stricter role checks for admin-only screens), and
   re-check the role in the DAO-facing path where it matters.
7. Verify against the live database, not only by compiling. Test the failure path (insufficient
   stock, expired reagent, duplicate submission) and confirm the transaction rolled back.

## Known pitfalls in this codebase

- **Java text blocks eat the trailing space.** `""" ... FROM reagents\n WHERE\s"""` needed the
  `\s` escape; without it the SQL became `WHEREis_archived`. When appending to a text block,
  end it with `\s` or build the string with explicit concatenation.
- **MySQL CHECK constraints are real.** `chk_apparatus_qty` rejects `available + borrowed > total`,
  and `chk_detail_item` rejects a detail with both or neither item id.
- **Revenue of `INSERT IGNORE`**: it hides duplicate-key errors. Do not use it for user-facing
  writes; catch `SQLIntegrityConstraintViolationException` and show a specific message.
- **`LocalDate.now()` in rules**: an item expiring today is still usable until tomorrow. Keep
  date comparisons in `model` so they are unit-testable.
- **Swing threading**: DAO calls run on the EDT in this app. Do not add blocking waits without
  moving work to a `SwingWorker`.
- **`Ui.selectedId` reads column 0 of the model**, so the ID column must stay at model index 0
  even when it is hidden from view.
- **Always bind LIKE patterns through `Sql.likePattern`** and use `LIKE ? ESCAPE '!'`.
  Raw `%term%` concatenation makes `%` and `_` behave as wildcards.
- **Password hashes are BCrypt cost 10.** Never log or return `password_hash`; `User` does not
  carry it.

## UI conventions

The look is a light admin dashboard: receding white sidebar, pale canvas, border-only white
cards, one teal accent, 13px body text and pill status badges.

- **Tokens only.** Colors, fonts and spacing come from `Ui` (`BRAND`, `CANVAS`, `SURFACE`,
  `BORDER`, `TEXT`, `MUTED`, semantic tints). Never hardcode a `Color` in a screen.
- **Shell owns the frame.** `MainFrame` draws the sidebar and page header; module panels are
  cards registered in its `modules` list and implement `Refreshable` so switching modules and
  the header refresh button reload data. Do not add a second page title inside a panel.
- **Cards:** `Ui.card(...)` / `Surface` for white bordered surfaces; `Ui.tile` for icon chips;
  `Ui.pill` for counts.
- **Tables:** `Ui.table(model)`, hide the ID column from the view but keep it at model index 0;
  `BadgeRenderer` on status/condition columns; `Ui.numericRenderer()` plus `Ui.alignHeader()` for
  numeric columns so headers and cells line up right.
- **Buttons:** `Ui.primary` for the single main action per screen, `Ui.secondary` for the rest,
  `Ui.iconButton` for shell actions. Secondary buttons need the rounded outline border or they
  vanish on white cards.
- **Exact-width labels clip.** Swing lays a label out at its measured width but paints slightly
  wider glyphs, so text in `BoxLayout`/`FlowLayout` must be wrapped with `Ui.slack(label)` (or
  given right padding). Do not set a label's preferred size to its text width.
- **Empty states:** switch a `CardLayout` between the scroll pane and `Ui.emptyState(...)`;
  never leave a blank table card.
- **Dialogs:** `Ui.dialogHeading` north, stacked `Ui.formField` rows centre, `Ui.buttonRow` south,
  22/24px padding, white background. Do not reuse the old label-beside-field grid.
- **Look before claiming it works.** Compile, render each screen to PNG (a throwaway harness in
  `target/preview` using `content.printAll(g)`), and inspect the image. The screenshot catches
  clipped labels, invisible buttons and leaked renderer state that compilation cannot.

## Definition of done

- `mvn compile` and `mvn test` pass.
- The new path was exercised against the live `chemlab` schema, including one failure path.
- Role gating verified for a non-staff account.
- `activity_logs` gained the expected row(s) for the action.
- No SQL string concatenation of user input; all values bound as parameters.
- `DESIGN_REVIEW.md` updated if the change closes or opens a listed finding.

## Reference

- `references/schema-and-rules.md` — table/column catalog, status enums, rule-to-code map.
  The visual system lives in `com.chemlab.ui.Ui`, `Surface`, `Icons` and `BadgeRenderer`.
- `Chemistry_Laboratory_System_Development_Plan.md` — original requirements.
- `DESIGN_REVIEW.md` — open design findings and their status.
