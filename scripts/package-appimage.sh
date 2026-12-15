#!/bin/sh
# Build an AppImage from the release binary:
#   scripts/package-appimage.sh [binary]
# Needs appimagetool (free, from github.com/AppImage/appimagetool) on PATH
# or APPIMAGETOOL=/path/to/appimagetool. Nothing is downloaded by this
# script and the app itself gains no dependency.
set -eu
BIN="${1:-target/release/meetingpanel}"
VERSION="$(grep -m1 '^version' Cargo.toml | cut -d'"' -f2)"
ARCH="${ARCH:-x86_64}"
TOOL="${APPIMAGETOOL:-appimagetool}"
if ! command -v "$TOOL" >/dev/null 2>&1 && [ ! -x "$TOOL" ]; then
    echo "appimagetool não encontrado. Baixe grátis de" >&2
    echo "https://github.com/AppImage/appimagetool/releases (continuous)" >&2
    echo "e rode de novo, ou aponte APPIMAGETOOL=/caminho/appimagetool." >&2
    exit 1
fi
[ -x "$BIN" ] || { echo "binário não executável: $BIN" >&2; exit 1; }
APPDIR="$(mktemp -d)/MeetingPanel.AppDir"
trap 'rm -rf "$(dirname "$APPDIR")"' EXIT
mkdir -p "$APPDIR/usr/bin" "$APPDIR/usr/share/applications" \
    "$APPDIR/usr/share/icons/hicolor/scalable/apps"
install -m 755 "$BIN" "$APPDIR/usr/bin/meetingpanel"
install -m 644 packaging/meetingpanel.desktop \
    "$APPDIR/usr/share/applications/meetingpanel.desktop"
install -m 644 packaging/meetingpanel.desktop "$APPDIR/meetingpanel.desktop"
install -m 644 packaging/meetingpanel.svg \
    "$APPDIR/usr/share/icons/hicolor/scalable/apps/meetingpanel.svg"
install -m 644 packaging/meetingpanel.svg "$APPDIR/meetingpanel.svg"
ln -s usr/bin/meetingpanel "$APPDIR/AppRun"
chmod -R a+rX "$APPDIR"
OUT="MeetingPanel-${VERSION}-${ARCH}.AppImage"
ARCH="$ARCH" "$TOOL" "$APPDIR" "$OUT"
echo "$OUT"
