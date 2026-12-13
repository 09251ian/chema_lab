DATABASE SETUP
==============

The application needs a MySQL 8.0 (or newer) server. Java travels with
the application; MySQL does not, so it must be installed separately on
the computer that stores the data.

FILES IN THIS FOLDER
--------------------
  setup-database.bat        guided setup, recommended (Windows)
  schema.sql                database, tables and demo data
  migrations\001..005*.sql  additive schema upgrades
  create_app_user.sql       the limited "chemlab_app" account

QUICK SETUP (RECOMMENDED)
-------------------------
The application can also do all of this itself: in its connection window press
"Create tables...", enter the MySQL administrator password and choose the password for the
chemlab_app account. It runs the same files from this folder. The steps below are the
manual alternative, and the only option when MySQL is on another computer.

1. Make sure the MySQL service is running (services.msc).
2. Double-click  setup-database.bat  in this folder.
3. Type the MySQL root password, then a new password for the
   application account (at least 12 characters).
4. Start the application and enter host localhost, port 3306,
   database chemlab, user chemlab_app and the password you chose.

The script asks before it changes anything and stops on the first
error, so a wrong root password changes nothing.

MANUAL SETUP
------------
From a command prompt in this folder, replace <root password> and
<app password>:

    mysql -u root -p < schema.sql
    mysql -u root -p < migrations\001_hardening.sql
    mysql -u root -p < migrations\002_workflow.sql
    mysql -u root -p < migrations\003_soft_delete.sql
    mysql -u root -p < migrations\004_user_contact_and_id.sql
    mysql -u root -p < migrations\005_fines.sql
    mysql -u root -p --init-command="SET @app_password='<app password>';" < create_app_user.sql

MySQL Workbench works too: File > Open SQL Script, then execute.

IS IT SAFE TO RUN TWICE?
------------------------
Yes. schema.sql creates the database and tables only when they do not
exist and inserts demo rows with INSERT IGNORE, so existing records are
never overwritten or deleted. The migrations check for each index,
column and table before adding it. The application itself never creates,
drops or resets a database.

UPGRADING AN EXISTING DATABASE
------------------------------
Run migrations\001 to 005 in order. They only add indexes, columns and
tables; no row is deleted and no column is dropped.

SHARED SERVER (SEVERAL COMPUTERS)
---------------------------------
All computers can use one MySQL server. Import the scripts once on the
server, then on every workstation enter the server's name or IP address
in the "MySQL host" field. create_app_user.sql creates chemlab_app for
localhost and 127.0.0.1 only; for a shared server, create the account
for the workstations (for example 'chemlab_app'@'%') with the same
grants: SELECT, INSERT, UPDATE, DELETE ON chemlab.* . Allow TCP 3306
through the server firewall.

DEMO ACCOUNTS CREATED BY schema.sql
-----------------------------------
         admin / admin123        SciLab Manager
     tech1 / tech123         Front Desk
    student1 / student123   Student
    faculty1 / faculty123   Instructor

Change these passwords before real use.
