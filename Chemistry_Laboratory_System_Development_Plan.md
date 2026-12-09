# Chemistry Laboratory Apparatus & Reagent Borrowing System

## Project Development Plan

**Document Type:** System Proposal and Development Plan\
**Project:** Chemistry Laboratory Apparatus & Reagent Borrowing System\
**Version:** 1.0

> **Implementation status (2026-12-06):** the workflows specified here are implemented in the
> application: multi-item cart and submission, technician review, release, partial/full
> returns with condition inspection, safety lockouts, overdue monitoring, clearance,
> notifications, inventory movements, reports and role dashboards. Setup, policy defaults
> and verification evidence are in `README.md` and `DESIGN_REVIEW.md`; this document remains
> the original requirements specification.

------------------------------------------------------------------------

## 1. Project Overview

The Chemistry Laboratory Apparatus & Reagent Borrowing System is a
computerized inventory and borrowing management application for a
chemistry laboratory. It is intended to replace manual paper-based
logbooks with a centralized system for managing laboratory apparatus,
chemical reagents, borrowing requests, returns, inventory conditions,
and transaction history.

The system aims to reduce missing or unreturned apparatus, breakage
disputes, inaccurate inventory records, and the accidental borrowing or
use of expired, contaminated, damaged, or unavailable laboratory
resources.

## 2. Project Objectives

The project aims to:

1.  Centralize laboratory apparatus and reagent inventory records.
2.  Allow students and faculty members to submit borrowing requests.
3.  Provide laboratory personnel with tools to review, approve, reject,
    and process requests.
4.  Record borrowing, returning, damage, reagent dispensing, and
    disposal transactions.
5.  Monitor overdue returns, reagent expiration dates, and low-stock
    levels.
6.  Improve accountability through borrower histories and activity logs.
7.  Generate reports that support laboratory inventory and transaction
    monitoring.

## 3. Scope of the System

### 3.1 Included in the Project

-   User login and role-based access.
-   User account management.
-   Apparatus inventory management.
-   Reagent inventory and stock monitoring.
-   Multi-item borrowing requests.
-   Request approval and rejection.
-   Borrowing and returning transactions.
-   Apparatus condition checking.
-   Overdue transaction monitoring.
-   Reagent expiration and low-stock alerts.
-   Damage and breakage recording.
-   Reagent disposal records.
-   Lab clearance checking.
-   Search, filtering, reports, and transaction history.
-   Activity logging for important operations.

### 3.2 Outside the Initial Scope

The following are not required for the first working version unless the
project adviser or laboratory requests them:

-   Online payment or automated collection of replacement fees.
-   Integration with external school information systems.
-   Barcode or RFID scanning.
-   Mobile application.
-   Automated chemical compatibility analysis.
-   Automatic purchasing from chemical suppliers.

These may be considered as future enhancements.

## 4. Users and Responsibilities

  -----------------------------------------------------------------------
  User Role                           Main Responsibilities
  ----------------------------------- -----------------------------------
  Administrator                       Manage user accounts, roles,
                                      access, and overall system records.

  Laboratory Technician               Manage inventory, review requests,
                                      release items, process returns,
                                      record damage, and monitor
                                      reagents.

  Student                             Browse available resources, submit
                                      borrowing requests, check request
                                      status, and view personal borrowing
                                      history.

  Instructor/Faculty                  Browse resources, submit borrowing
                                      requests, and view personal
                                      transaction history.
  -----------------------------------------------------------------------

Access should be restricted according to each role. For example,
students should not be able to approve their own requests or modify
inventory quantities.

## 5. Main System Modules

### Module 1: Login and User Management

**Purpose:** Control access to the system.

**Planned functions:** - Log in and log out. - Create and manage user
accounts. - Assign roles: Administrator, Laboratory Technician, Student,
and Instructor/Faculty. - Activate or deactivate accounts. - Restrict
functions based on user role.

**Expected result:** Only authorized users can access the functions
assigned to their roles.

### Module 2: Apparatus Inventory Management

**Purpose:** Maintain accurate records of laboratory apparatus and
glassware.

**Planned data:** - Apparatus name and description. - Category or
type. - Capacity or volume, when applicable. - Total quantity. -
Available quantity. - Borrowed quantity. - Condition: Intact,
Chipped/Cracked, Broken, or another laboratory-approved status.

**Planned functions:** - Add, view, edit, and archive apparatus
records. - Search and filter apparatus. - Update item condition. -
Monitor available and borrowed quantities. - Prevent damaged or
unavailable apparatus from being requested.

### Module 3: Reagent Inventory Management

**Purpose:** Monitor chemical reagent information and quantities.

**Planned data:** - Chemical name and formula. - Concentration or
grade. - Available quantity. - Unit of measurement, such as mL, L, g, or
kg. - Expiration date. - Minimum stock level. - Storage or handling
notes, if required by the laboratory.

**Planned functions:** - Add and update reagent records. - Record
reagent quantity received. - Record quantities dispensed. - Monitor
low-stock levels. - Identify near-expiration and expired reagents. -
Block expired, contaminated, or empty reagents from borrowing or
dispensing.

### Module 4: Borrowing Request Management

**Purpose:** Allow students and faculty members to request laboratory
resources.

**Planned process:** 1. The borrower logs in. 2. The borrower browses
available apparatus and reagents. 3. The borrower adds one or more items
and quantities to a request cart. 4. The borrower reviews and submits
the request. 5. The system records the request as Pending. 6. A
laboratory technician reviews the request. 7. The technician approves or
rejects the request. 8. The borrower can view the request status.

**Planned request statuses:** - Pending - Approved - Rejected -
Borrowed - Partially Returned, if supported - Returned - Cancelled

**Important rule:** Availability must be checked again when the
technician approves or releases the request. This prevents two requests
from using the same available stock.

### Module 5: Borrowing and Returning Management

**Purpose:** Record the actual release and return of laboratory
resources.

**Planned borrowing records:** - Transaction number. - Borrower. -
Requested items and quantities. - Approval information. - Borrowing or
release date. - Expected return date. - Technician who released the
items.

**Planned return process:** 1. The technician opens the borrowing
transaction. 2. The technician records the quantity returned. 3. The
technician checks the physical condition of returned apparatus. 4.
Missing, broken, chipped, or contaminated items are recorded. 5. The
system updates inventory quantities and transaction status. 6. Reagent
quantities are reconciled according to the laboratory's dispensing and
return policy.

### Module 6: Overdue Monitoring

**Purpose:** Identify borrowing transactions that have passed their
expected return dates.

**Planned functions:** - Compare expected return dates with the current
date. - Display overdue transactions. - Show borrower details and
affected items. - Track whether overdue items have been returned. -
Provide dashboard alerts or notifications.

**Expected result:** Laboratory personnel can identify and follow up on
overdue items.

### Module 7: Safety and Condition Lockout

**Purpose:** Prevent unsafe or unusable resources from being selected
for borrowing.

**Planned rules:** - Broken or condemned apparatus cannot be borrowed. -
Chipped or cracked apparatus must follow the laboratory's approved
safety policy. - Unavailable apparatus cannot be requested. - Expired,
contaminated, or empty reagents cannot be borrowed or dispensed. -
Restricted items may require additional approval.

The system should display the reason an item is unavailable rather than
simply hiding the record.

### Module 8: Lab Clearance and Breakage Checker

**Purpose:** Help laboratory personnel check a borrower's outstanding
responsibilities.

**Planned checks:** - Unreturned apparatus. - Overdue transactions. -
Missing items. - Unresolved breakage or damage reports. - Unsettled
replacement obligations, if the laboratory formally uses them.

**Expected result:** The technician can review outstanding records
before approving laboratory clearance. The system should display the
records supporting the clearance decision.

### Module 9: Reports, Search, and History

**Purpose:** Support monitoring, accountability, and laboratory
administration.

**Planned reports:** - Current apparatus inventory. - Current reagent
inventory. - Borrowing transactions. - Returned transactions. - Overdue
transactions. - Damaged or missing apparatus. - Reagent consumption and
disposal. - Low-stock and expired reagents. - Borrowing history per
student or faculty member.

**Planned search filters:** - Borrower name or ID. - Item name or
category. - Transaction number. - Date range. - Request or transaction
status. - Apparatus condition. - Reagent expiration status.

### Module 10: Activity Logs

**Purpose:** Maintain a record of important system actions.

**Planned log details:** - User who performed the action. - Action
performed. - Affected record. - Date and time. - Previous and updated
values, when appropriate.

Activity logs should help authorized personnel review inventory
adjustments, approvals, returns, and other important changes.

## 6. Five Key Features

1.  **Multi-Item Lab Request Cart**\
    Allows students and instructors to add multiple apparatus items and
    reagent quantities to one borrowing request. The system should save
    the request consistently using a database transaction. In a JDBC
    implementation, this can use `setAutoCommit(false)`, `commit()`, and
    `rollback()`.

2.  **Safety & Condition Lockout**\
    Excludes unsafe, damaged, unavailable, expired, contaminated, or
    empty resources from active borrowing selections according to
    laboratory policy. It also allows technicians to record repair,
    condemnation, and disposal.

3.  **Lab Clearance & Breakage Checker**\
    Checks for unreturned apparatus, overdue transactions, missing
    items, and unresolved breakage or replacement obligations before a
    clearance decision.

4.  **Automated Inventory and Stock Monitoring**\
    Updates apparatus availability and reagent quantities after approved
    releases, returns, dispensing, and disposal. It also identifies
    low-stock and expiration conditions.

5.  **Borrowing History and Accountability Tracking**\
    Maintains the borrowing and returning history of each student or
    faculty member, including dates, quantities, item conditions, and
    reported damage.

## 7. Proposed Database Structure

The following tables are a starting design. Final columns, data types,
keys, and relationships should be confirmed during database design.

  -----------------------------------------------------------------------
  Table                               Purpose
  ----------------------------------- -----------------------------------
  Users                               Stores user accounts, role, and
                                      account status.

  Apparatus_Items                     Stores apparatus descriptions,
                                      quantities, and condition
                                      information.

  Reagents                            Stores chemical details,
                                      quantities, units, and expiration
                                      information.

  Borrow_Transactions                 Stores the main borrowing request
                                      and transaction information.

  Transaction_Details                 Stores the individual apparatus and
                                      reagent lines in each transaction.

  Returns                             Stores return dates, quantities,
                                      and return processing information.

  Damage_Reports                      Stores reports about broken,
                                      damaged, or missing apparatus.

  Reagent_Disposals                   Records expired, contaminated, or
                                      otherwise disposed reagent
                                      quantities.

  Activity_Logs                       Records important user and system
                                      actions.
  -----------------------------------------------------------------------

### Database design notes

-   Use a unique primary key for each record.
-   Link borrowing transactions to the borrower who submitted them.
-   Link transaction details to their parent borrowing transaction.
-   Store multiple requested items as separate transaction-detail
    records rather than as one text field.
-   Use database transactions when saving a multi-item request or
    processing a group of inventory changes.
-   Validate available quantities before approval and again before
    release.
-   Keep a traceable record of inventory adjustments.
-   Define how partial returns and partial reagent consumption will be
    represented before implementation.

## 8. Core Business Rules

1.  Only authorized users can approve requests and modify inventory.
2.  A borrowing request must have at least one valid item.
3.  Requested quantities must be greater than zero.
4.  A request cannot be approved if the required quantity is
    unavailable.
5.  Item availability must be checked again before release.
6.  Damaged or restricted apparatus must follow the laboratory's safety
    policy.
7.  Expired, contaminated, or empty reagents cannot be dispensed.
8.  Borrowed apparatus quantities must be reconciled when items are
    returned.
9.  Damage, loss, and disposal must be recorded rather than silently
    deducted from inventory.
10. Overdue status is based on the expected return date and the actual
    return status.
11. Clearance results must show the outstanding records that affect the
    decision.
12. Important inventory and transaction changes must be traceable.

## 9. Development Plan and Phases

### Phase 1: Requirements Confirmation

**Tasks:** - Confirm the laboratory's actual borrowing and return
procedures. - Confirm user roles and permissions. - Identify apparatus
and reagent information that must be recorded. - Confirm condition
categories and safety restrictions. - Confirm the rules for overdue
items, damage, replacement, and clearance. - Agree on the first-version
scope with the project adviser or laboratory representative.

**Deliverables:** - Approved system requirements. - User-role list. -
Business rules. - Initial project scope.

### Phase 2: System and Database Design

**Tasks:** - Create use-case diagrams. - Create activity diagrams for
borrowing and returning. - Create an entity-relationship diagram
(ERD). - Define database tables, primary keys, foreign keys, and
relationships. - Design login, dashboard, inventory, request, return,
and report screens. - Plan validation and error messages.

**Deliverables:** - System diagrams. - ERD and data dictionary. -
Interface prototype. - Database design.

### Phase 3: Database and Login Development

**Tasks:** - Create the database and tables. - Implement database
connection. - Implement login and logout. - Implement role-based
access. - Create account management functions. - Test account
permissions.

**Deliverables:** - Working database. - Working authentication. -
Role-specific access.

### Phase 4: Inventory Development

**Tasks:** - Implement apparatus inventory management. - Implement
reagent inventory management. - Add quantity and condition validation. -
Add expiration and low-stock monitoring. - Test inventory search and
updates.

**Deliverables:** - Working apparatus module. - Working reagent
module. - Inventory validation.

### Phase 5: Borrowing Request Development

**Tasks:** - Create the item-browsing interface. - Implement the
multi-item request cart. - Save requests and transaction details. -
Implement Pending, Approved, and Rejected statuses. - Implement
technician review and approval. - Add availability checks and database
rollback handling.

**Deliverables:** - Working borrowing request process. - Multi-item
transaction handling. - Request status tracking.

### Phase 6: Return, Safety, and Clearance Development

**Tasks:** - Implement item release and return processing. - Record
returned quantities and item conditions. - Implement overdue
monitoring. - Implement safety and condition lockout. - Implement damage
and breakage reports. - Implement the lab clearance checker. - Record
reagent dispensing and disposal.

**Deliverables:** - Working borrowing and return process. - Safety and
condition controls. - Clearance and damage tracking.

### Phase 7: Reports and System Completion

**Tasks:** - Implement search and filtering. - Generate inventory and
transaction reports. - Generate overdue, damage, and reagent reports. -
Implement borrower history. - Implement activity logs. - Review the
interface and validation messages.

**Deliverables:** - Working reports. - Borrowing history. - Activity
logs. - Completed first-version system.

### Phase 8: Testing and Evaluation

**Tasks:** - Test login and role permissions. - Test inventory additions
and updates. - Test requests containing multiple items. - Test
insufficient stock and duplicate submissions. - Test approval,
rejection, release, and return. - Test partial returns if supported. -
Test damaged and unavailable apparatus. - Test expired and low-stock
reagents. - Test overdue monitoring and clearance checking. - Test
database rollback when a multi-item transaction fails. - Fix errors and
document test results.

**Deliverables:** - Test cases and results. - Corrected system. - User
documentation. - Final project demonstration.

## 10. Suggested Development Priority

Build the system in this order so the main workflow works before
advanced features are added.

  -----------------------------------------------------------------------
  Priority                Functionality           Reason
  ----------------------- ----------------------- -----------------------
  1                       Login and user roles    Establishes secure
                                                  access.

  2                       Apparatus and reagent   Provides the records
                          inventory               used by the system.

  3                       Multi-item borrowing    Implements the main
                          requests                borrowing function.

  4                       Approval and item       Controls who can borrow
                          release                 resources.

  5                       Returns and condition   Completes the borrowing
                          checking                cycle.

  6                       Safety and condition    Prevents unsafe
                          lockout                 selections.

  7                       Overdue and clearance   Improves
                          checking                accountability.

  8                       Reagent alerts and      Strengthens chemical
                          disposal                stock monitoring.

  9                       Reports, history, and   Supports administration
                          activity logs           and evaluation.
  -----------------------------------------------------------------------

## 11. Acceptance Criteria

The first version can be considered ready for demonstration when:

-   Users can log in and access only their permitted functions.
-   Authorized personnel can create and update apparatus and reagent
    records.
-   Students and faculty can submit multi-item borrowing requests.
-   Technicians can approve or reject requests.
-   The system prevents approval or release when required stock is
    insufficient.
-   Approved releases and returns update inventory correctly.
-   Damaged or restricted apparatus and expired or contaminated reagents
    are blocked according to the defined rules.
-   Overdue transactions can be identified.
-   The clearance checker displays outstanding borrowing and damage
    records.
-   Authorized users can search records and generate the planned
    reports.
-   Failed multi-item database operations do not leave incomplete
    transaction records.
-   Important actions are recorded in the activity log.

## 12. Risks and Controls

  -----------------------------------------------------------------------
  Possible Risk                       Planned Control
  ----------------------------------- -----------------------------------
  Incorrect inventory quantities      Validate quantities and record
                                      adjustments.

  Two requests competing for the same Recheck availability during
  stock                               approval and release.

  Incomplete multi-item transaction   Use database transactions with
                                      commit and rollback.

  Incorrect return condition          Require technician condition
                                      checking and damage recording.

  Expired reagent selected            Validate expiration status before
                                      approval and dispensing.

  Unauthorized inventory changes      Apply role-based permissions and
                                      activity logs.

  Unclear clearance decisions         Display the exact outstanding
                                      transactions and obligations.
  -----------------------------------------------------------------------

## 13. Expected Outcome

The completed system is expected to provide a centralized and organized
platform for chemistry laboratory inventory and borrowing management. It
should improve the accuracy of inventory records, make borrowing and
returning more accountable, help personnel monitor reagent quantities
and expiration dates, reduce missing or damaged equipment disputes, and
support safer laboratory operations.

## 14. Items to Confirm Before Finalizing the Plan

The following decisions should be confirmed with the laboratory or
project adviser:

-   Whether students and faculty use separate request and approval
    rules.
-   Whether reagents are borrowed as containers or dispensed in measured
    quantities.
-   Whether partially returned apparatus are allowed.
-   Which apparatus conditions are considered safe for borrowing.
-   How damaged, lost, or broken items affect laboratory clearance.
-   Whether notifications are in-system only or also sent by email.
-   Whether the application will be desktop-based or web-based.
-   Which database and programming language will be used.

------------------------------------------------------------------------

**Planning note:** This is a proposed development plan based on the
combined system concept. The database structure, workflows, and policies
should be finalized with the actual chemistry laboratory before
implementation.
