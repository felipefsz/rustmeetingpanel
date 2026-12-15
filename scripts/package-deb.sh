#!/bin/sh
# Build a .deb from the release binary: scripts/package-deb.sh [binary]
set -eu
BIN="${1:-target/release/meetingpanel}"
VERSION="$(grep -m1 '^version' Cargo.toml | cut -d'"' -f2)"
ROOT="$(mktemp -d)"
trap 'rm -rf "$ROOT"' EXIT
mkdir -p "$ROOT/DEBIAN" && chmod 755 "$ROOT" "$ROOT/DEBIAN" "$ROOT/usr/bin" "$ROOT/usr/share/applications"
install -m 755 "$BIN" "$ROOT/usr/bin/meetingpanel"
cat > "$ROOT/DEBIAN/control" <<EOF
Package: meetingpanel
Version: $VERSION
Section: utils
Priority: optional
Architecture: amd64
Maintainer: Meeting Panel
Description: Local panel for JW meetings in OBS Studio
EOF
cat > "$ROOT/usr/share/applications/meetingpanel.desktop" <<EOF
[Desktop Entry]
Name=Meeting Panel
Exec=meetingpanel
Type=Application
Categories=Utility;
EOF
dpkg-deb --build "$ROOT" "meetingpanel_${VERSION}_amd64.deb"
echo "meetingpanel_${VERSION}_amd64.deb"
