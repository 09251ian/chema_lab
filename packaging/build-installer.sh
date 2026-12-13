#!/usr/bin/env bash
# Builds a one-file Windows installer (.exe) from the assembled "My App" folder.
#
#   bash packaging/build-installer.sh
#
# Output: dist/Chemistry Laboratory System-<version>.exe
# The installer contains the application, its bundled Java runtime, the database scripts and
# the documentation. It installs per user (no administrator prompt), adds a Start-menu entry
# and a desktop shortcut, and registers itself in "Apps & features" for uninstalling.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

APP_NAME="Chemistry Laboratory System"
APP_VERSION="1.0.0"
IMAGE="$ROOT/My App"
DIST="$ROOT/dist"
WIX="$ROOT/.tools/wix"
# Fixed identity, so a later build upgrades the installed copy instead of adding a second one.
UPGRADE_UUID="7c4f0d3a-2b1e-4a55-9a2f-1c6b8e5d4a70"

if [[ ! -f "$IMAGE/$APP_NAME.exe" ]]; then
    echo "error: \"My App\" is missing. Run packaging/build-my-app.sh first." >&2
    exit 1
fi
if [[ ! -x "$WIX/candle.exe" || ! -x "$WIX/light.exe" ]]; then
    echo "error: the WiX toolset is needed for --type exe; expected in .tools/wix." >&2
    echo "       Download WiX 3.14, extract it there, and run this script again." >&2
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

echo "jpackage: $JPACKAGE ($("$JPACKAGE" --version 2>/dev/null || echo unknown))"
echo "WiX:      $WIX"

mkdir -p "$DIST"
rm -f "$DIST/$APP_NAME-$APP_VERSION.exe"

echo
echo "==> Building the installer"
# jpackage looks for candle.exe/light.exe on PATH.
PATH="$WIX:$PATH" "$JPACKAGE" \
    --type exe \
    --app-image "$IMAGE" \
    --name "$APP_NAME" \
    --app-version "$APP_VERSION" \
    --vendor "Chemistry Department" \
    --description "Chemistry Laboratory Apparatus & Reagent Borrowing System" \
    --icon "$ROOT/packaging/chemlab.ico" \
    --win-per-user-install \
    --win-dir-chooser \
    --win-menu \
    --win-menu-group "ChemLab" \
    --win-shortcut \
    --win-upgrade-uuid "$UPGRADE_UUID" \
    --dest "$DIST"

SETUP="$DIST/$APP_NAME-$APP_VERSION.exe"
[[ -f "$SETUP" ]] || { echo "error: jpackage produced no installer." >&2; exit 1; }

echo
echo "Installer ready: $SETUP"
du -h "$SETUP"
