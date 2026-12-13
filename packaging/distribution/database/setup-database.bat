@echo off
rem =====================================================================
rem  ChemLab - first-time database setup for this computer.
rem
rem  Imports schema.sql and the migrations into the local MySQL server,
rem  then creates the limited "chemlab_app" account the program uses.
rem  Nothing is dropped and no record is deleted; every script only adds
rem  what is missing, so this may be run again.
rem =====================================================================
setlocal EnableExtensions
title ChemLab database setup
cd /d "%~dp0."

echo ============================================================
echo  ChemLab - database setup
echo ============================================================
echo.
echo This creates (or upgrades) the laboratory database on this
echo computer's MySQL server. Existing records are never deleted.
echo.

rem --- 1. Find the MySQL command-line client -------------------------
set "MYSQL="
for %%I in (mysql.exe) do if not "%%~$PATH:I"=="" set "MYSQL=%%~$PATH:I"
if not defined MYSQL for /d %%D in ("%ProgramFiles%\MySQL\MySQL Server *") do if exist "%%~fD\bin\mysql.exe" set "MYSQL=%%~fD\bin\mysql.exe"
if not defined MYSQL for /d %%D in ("%ProgramFiles(x86)%\MySQL\MySQL Server *") do if exist "%%~fD\bin\mysql.exe" set "MYSQL=%%~fD\bin\mysql.exe"
if not defined MYSQL if exist "C:\xampp\mysql\bin\mysql.exe" set "MYSQL=C:\xampp\mysql\bin\mysql.exe"
if not defined MYSQL if exist "%ProgramFiles%\MariaDB 11.4\bin\mysql.exe" set "MYSQL=%ProgramFiles%\MariaDB 11.4\bin\mysql.exe"
if defined MYSQL goto have_mysql

echo mysql.exe was not found automatically.
echo.
echo Install MySQL Server 8.0+ first (https://dev.mysql.com/downloads/installer/),
echo or type the full path to mysql.exe below, for example:
echo    C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe
echo.
set /p MYSQL=Path to mysql.exe: 
if not exist "%MYSQL%" goto no_mysql

:have_mysql
echo Using: %MYSQL%
echo.
echo Make sure the MySQL service is running (Windows key + R, services.msc).
echo.

rem --- 2. Import the schema and the migrations -----------------------
set /p ROOTPW=MySQL root password (press Enter if root has none): 
set "MYSQL_PWD=%ROOTPW%"

echo.
echo Importing schema.sql ...
call :run "schema.sql"
if errorlevel 1 goto failed
echo Importing migrations\001_hardening.sql ...
call :run "migrations\001_hardening.sql"
if errorlevel 1 goto failed
echo Importing migrations\002_workflow.sql ...
call :run "migrations\002_workflow.sql"
if errorlevel 1 goto failed
echo Importing migrations\003_soft_delete.sql ...
call :run "migrations\003_soft_delete.sql"
if errorlevel 1 goto failed
echo Importing migrations\004_user_contact_and_id.sql ...
call :run "migrations\004_user_contact_and_id.sql"
if errorlevel 1 goto failed
echo Importing migrations\005_fines.sql ...
call :run "migrations\005_fines.sql"
if errorlevel 1 goto failed
if errorlevel 1 goto failed

echo.
echo Tables imported.
echo.
echo Now choose the password for the application's MySQL account
echo "chemlab_app". It must be at least 12 characters. Use letters,
echo digits and punctuation, but avoid %% ^& " and \ in the password.
echo.
set /p APPPW=New chemlab_app password: 
rem An unset or empty variable would expand "%APPPW:~11%" to the literal text, so
rem it needs its own check before the length test.
if "%APPPW%"=="" goto short_password
if "%APPPW:~11%"=="" goto short_password

echo Creating the chemlab_app account ...
"%MYSQL%" -u root --default-character-set=utf8mb4 --init-command="SET @app_password='%APPPW%';" < "create_app_user.sql"
if errorlevel 1 goto failed

set "MYSQL_PWD="
set "ROOTPW="
echo.
echo ============================================================
echo  Done. The laboratory database is ready.
echo.
echo  Start "Chemistry Laboratory System.exe" and enter:
echo      MySQL host     localhost
echo      Port           3306
echo      Database name  chemlab
echo      User name      chemlab_app
echo      Password       the password you just typed
echo.
echo  If the database is on another computer, use that computer's
echo  name or IP address as the host instead of localhost.
echo ============================================================
echo.
pause
exit /b 0

rem ---------------------------------------------------------------------
:run
"%MYSQL%" -u root --default-character-set=utf8mb4 < "%~1"
if errorlevel 1 exit /b 1
exit /b 0

:failed
set "MYSQL_PWD="
set "ROOTPW="
echo.
echo Setup stopped: MySQL reported an error above, so the rest was
rem The usual causes are listed here because the MySQL message is terse.
echo skipped. A wrong root password, a stopped MySQL service, or a new
echo password shorter than 12 characters is the usual cause. Fix it and
echo run this file again.
echo.
pause
exit /b 1

:no_mysql
echo.
echo mysql.exe was not found, so nothing was changed.
echo Install MySQL Server 8.0+ and run this file again, or follow the
echo manual steps in README.txt in this folder.
echo.
pause
exit /b 1

:short_password
set "MYSQL_PWD="
set "ROOTPW="
echo.
echo That password is shorter than 12 characters, so the account was not
echo created. The tables are already imported; run this file again and
echo choose a longer password.
echo.
pause
exit /b 1
