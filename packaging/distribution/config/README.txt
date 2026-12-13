CONFIGURATION
=============

The program keeps its MySQL connection settings in this folder as:

    db.properties

That file is created automatically the first time you complete the
"Connect ChemLab to MySQL" window (host, port, database, user,
password). It is never shipped with the application, because it holds
a password. Each person who installs the program gets their own copy.

You can also create it yourself: copy db.properties.example to
db.properties and replace the placeholders. Do not rename the example
file itself, and do not send your finished db.properties to anyone.

Where the program looks for the file, in order:

  1. config\db.properties next to Chemistry Laboratory System.exe
  2. %APPDATA%\ChemLab\db.properties
     (used automatically when this folder is read-only, for example
     when the program is placed under C:\Program Files)

The connection can also be changed inside the program:
Settings > Change database connection.
