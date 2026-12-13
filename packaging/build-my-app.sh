#!/usr/bin/env bash
# Builds the distributable "My App" folder for Windows.
#
#   bash packaging/build-my-app.sh
#
# Output: "My App/" at the project root, containing the launcher executable, the bundled
# Java runtime, the application jars, the database scripts and the documentation. The
# folder is self-contained: copy it to another Windows PC and run the .exe.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

APP_NAME="Chemistry Laboratory System"
APP_VERSION="1.0.0"
OUT="$ROOT/My App"
WORK="$ROOT/build"
DIST="$ROOT/packaging/distribution"

# ---------------------------------------------------------------- toolchain lookup
MVN="${MVN:-}"
if [[ -z "$MVN" && -x "$ROOT/.tools/apache-maven-3.9.16/bin/mvn" ]]; then
    MVN="$ROOT/.tools/apache-maven-3.9.16/bin/mvn"
fi
if [[ -z "$MVN" ]] && command -v mvn >/dev/null 2>&1; then
    MVN="$(command -v mvn)"
fi
if [[ -z "$MVN" ]]; then
    echo "error: Maven not found. Set MVN=/path/to/mvn and try again." >&2
    exit 1
fi

JPACKAGE="${JPACKAGE:-}"
if [[ -z "$JPACKAGE" && -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/jpackage" ]]; then
    JPACKAGE="$JAVA_HOME/bin/jpackage"
fi
if [[ -z "$JPACKAGE" ]] && command -v jpackage >/dev/null 2>&1; then
    JPACKAGE="$(command -v jpackage)"
fi
if [[ -z "$JPACKAGE" ]]; then
    echo "error: jpackage not found. Install a JDK 21+ and set JAVA_HOME, or set JPACKAGE." >&2
    exit 1
fi

echo "Maven:    $MVN"
echo "jpackage: $JPACKAGE ($("$JPACKAGE" --version 2>/dev/null || echo unknown))"

# ---------------------------------------------------------------- 1. compile and package
echo
echo "==> Building the runnable JAR"
"$MVN" -q -B clean package

JAR="$ROOT/target/chemistry-lab-system.jar"
if [[ ! -f "$JAR" ]]; then
    echo "error: $JAR was not produced." >&2
    exit 1
fi

# jpackage copies everything from --input into the image's app folder. The JAR manifest
# points at libs/, so the dependencies must keep that name.
rm -rf "$WORK"
mkdir -p "$WORK/input/libs"
cp "$JAR" "$WORK/input/"
cp "$ROOT"/target/libs/*.jar "$WORK/input/libs/"

# ---------------------------------------------------------------- 2. bundled-runtime image
echo
echo "==> Building the application image with its own Java runtime"
# The module list covers Swing/FlatLaf (java.desktop), JDBC (java.sql), the MySQL
# connector's Kerberos/JMX/TLS code paths and BCrypt (java.base only).
"$JPACKAGE" \
    --type app-image \
    --name "$APP_NAME" \
    --app-version "$APP_VERSION" \
    --vendor "Chemistry Department" \
    --description "Chemistry Laboratory Apparatus & Reagent Borrowing System" \
    --icon "$ROOT/packaging/chemlab.ico" \
    --input "$WORK/input" \
    --main-jar "chemistry-lab-system.jar" \
    --main-class "com.chemlab.Main" \
    --java-options "-Dfile.encoding=UTF-8" \
    --add-modules "java.desktop,java.sql,java.naming,java.management,java.security.jgss,java.logging,java.xml,java.instrument,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.unsupported" \
    --dest "$WORK/image"

IMAGE="$WORK/image/$APP_NAME"
if [[ ! -f "$IMAGE/$APP_NAME.exe" || ! -d "$IMAGE/runtime" || ! -d "$IMAGE/app" ]]; then
    echo "error: jpackage did not produce the expected launcher/runtime/app layout." >&2
    exit 1
fi

# ---------------------------------------------------------------- 3. assemble "My App"
echo
echo "==> Assembling \"My App\""
rm -rf "$OUT"
mkdir -p "$OUT"
cp -R "$IMAGE/." "$OUT/"

# Database scripts: schema, the versioned migrations and the least-privilege account.
mkdir -p "$OUT/database/migrations"
cp "$ROOT/schema.sql" "$OUT/database/"
cp "$ROOT"/db/migrations/*.sql "$OUT/database/migrations/"
cp "$ROOT/db/create_app_user.sql" "$OUT/database/"
cp "$DIST/database/"*.txt "$DIST/database/"*.bat "$OUT/database/"

# Portable configuration folder and documentation.
mkdir -p "$OUT/config"
cp "$DIST/config/"* "$OUT/config/"
cp "$DIST/README.txt" "$OUT/README.txt"

# ---------------------------------------------------------------- 4. sanity checks
echo
echo "==> Checking the package"
fail() { echo "error: $*" >&2; exit 1; }

[[ -f "$OUT/$APP_NAME.exe" ]] || fail "launcher executable is missing"
# An app image ships the launcher instead of java.exe; the JVM itself is
# runtime/bin/server/jvm.dll with the runtime/modules library.
[[ -f "$OUT/runtime/bin/server/jvm.dll" ]] || fail "bundled runtime is missing"
[[ -f "$OUT/runtime/lib/modules" ]] || fail "bundled runtime modules are missing"
[[ -f "$OUT/runtime/release" ]] || fail "runtime/release is missing"
[[ -f "$OUT/app/chemistry-lab-system.jar" ]] || fail "application JAR is missing"
[[ -d "$OUT/app/libs" ]] || fail "application libraries are missing"
[[ -f "$OUT/README.txt" ]] || fail "README.txt is missing"
[[ -f "$OUT/database/schema.sql" ]] || fail "database/schema.sql is missing"

# No development material may travel with the build.
for unwanted in src pom.xml .git .gitignore target db.properties "My App/README.md"; do
    if [[ -e "$OUT/$unwanted" ]]; then
        fail "development file present in the package: $unwanted"
    fi
done
# Credentials must never be packaged: no connection file inside the JAR.
if command -v unzip >/dev/null 2>&1; then
    if unzip -l "$OUT/app/chemistry-lab-system.jar" 2>/dev/null | grep -qi "db\.properties"; then
        fail "the JAR contains a db.properties file"
    fi
fi
if [[ -f "$OUT/config/db.properties" ]]; then
    fail "config/db.properties must not be shipped (it would contain a password)"
fi

echo
echo "Package ready: $OUT"
echo "  launcher : $APP_NAME.exe"
du -sh "$OUT" 2>/dev/null || true
