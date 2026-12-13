=====================================================================
 CHEMISTRY LABORATORY APPARATUS & REAGENT BORROWING SYSTEM
 Version 1.0.0  -  Windows 10 / 11 (64-bit)
=====================================================================

START HERE
----------
Double-click:

    Chemistry Laboratory System.exe

That is the application. You do not need Java, Maven, an IDE, a
command prompt or the source code: this folder already contains
its own Java runtime and every library the program uses.

Everything you need is inside this folder. You may copy the whole
folder anywhere you like (Desktop, Documents, a USB drive) and run
it from there.


WHAT IS IN THIS FOLDER
----------------------
  Chemistry Laboratory System.exe   the application (double-click it)
  runtime\                          the bundled Java runtime, do not edit
  app\                              the program files and libraries, do not edit
  database\                         MySQL scripts for a new computer
  config\                           connection settings (created on first launch)
  README.txt                        this file


BEFORE THE FIRST LAUNCH: MYSQL
------------------------------
This program stores its records in MySQL. Java is bundled; MySQL is
NOT. The computer must already have a MySQL 8.0 (or newer) server
running on it, or be able to reach one over the network.

No MySQL server installed yet? Install "MySQL Server 8.0" (or newer)
from https://dev.mysql.com/downloads/installer/ . During the
installation remember the root password you choose. MySQL runs as a
Windows service and must be running before the program starts
(Windows key + R, type: services.msc, look for the MySQL service).

If the laboratory database already exists on that server, skip to
"FIRST LAUNCH". If it does not, set it up once:

  1. Open the "database" folder and read database\README.txt.
  2. Run  database\setup-database.bat  (double-click).
     It asks for the MySQL root password, imports the tables and
     creates the limited "chemlab_app" account the application uses.

     The program can do the same thing itself: on the first launch
     press "Create tables..." in the connection window, enter your
     MySQL administrator (root) password and choose a password for
     the "chemlab_app" account. It imports the same scripts and
     checks the new account before continuing.

The scripts only create what is missing. They never drop a table and
never delete a record, so they are safe to run twice and safe on a
database that already holds laboratory data.


FIRST LAUNCH
------------
1. Double-click Chemistry Laboratory System.exe.
2. On a computer that has never run the program, the window
   "Connect ChemLab to MySQL" opens. Enter:

        MySQL host      localhost
        Port            3306
        Database name   chemlab
        User name       chemlab_app
        Password        the password chosen in setup-database.bat

   If the database is on another computer, put that computer's name
   or IP address in "MySQL host" instead of localhost.

3. Press "Test connection". A green message means MySQL was reached
   and the laboratory tables were found.
   If it says the tables are missing, press "Create tables..."
   instead (see the previous section), then test again.
4. Press "Save and continue". The sign-in screen opens.

The settings are saved as:

        config\db.properties

next to the .exe, so this folder stays self-contained. If the folder
is read-only (for example under C:\Program Files), the program
automatically uses %APPDATA%\ChemLab\db.properties instead. You can
change the connection at any time from Settings > Change database
connection.


SIGNING IN
----------
The database import creates four demo accounts:

        admin      admin123      SciLab Manager
        tech1      tech123       Front Desk
        student1   student123    Student
        faculty1   faculty123    Instructor

CHANGE THESE PASSWORDS BEFORE REAL USE
(SciLab Manager > User accounts > Reset password).

New students and instructors can also create their own account from
the sign-in screen with "Create an account".


WHAT THE PROGRAM DOES
---------------------
  SciLab Manager / Front Desk
      inventory, approvals, release, returns, damage reports,
      reagent disposal, overdue list, clearance, reports,
      user accounts, dark and light mode

  Student / Instructor
      browse inventory, build a request, follow its status,
      notifications, clearance check

Nothing in the program needs an internet connection.


TROUBLESHOOTING
---------------
"MySQL could not be reached at localhost:3306"
    The MySQL service is not running. Start it in services.msc.

"MySQL rejected the user name or password"
    The database password is wrong. This is the MySQL password, not
    the Windows password. Re-enter it from Settings > Change
    database connection.

"The database chemlab does not exist"
    Run database\setup-database.bat, or correct the database name.

"ChemLab reached MySQL, but the laboratory tables are missing"
    Run database\setup-database.bat once, then start the program again.

Windows SmartScreen or antivirus warning
    This build is not code-signed. Choose "More info" > "Run anyway",
    or ask your administrator to allow it.

The program does not start at all
    Read the log file: %LOCALAPPDATA%\ChemLab\Logs\chemlab.log.0
    It never contains a password.

A note about file paths: nothing is hard-coded to one computer. The
program uses the folder it was started from and the Windows user
profile, so the same folder works from any directory.


MOVING THE PROGRAM TO ANOTHER COMPUTER
---------------------------------------
Copy this whole folder to the other computer. That computer still
needs its own MySQL server with the laboratory database (run
database\setup-database.bat there once), or the two computers can
share one MySQL server: enter that server's address as the host.

Keep the folder together. The .exe will not run on its own without
the runtime\ and app\ folders next to it.
