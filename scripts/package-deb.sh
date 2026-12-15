#!/bin/sh
# Build a .deb from the release binary: scripts/package-deb.sh [binary]
set -eu
BIN="${1:-target/release/meetingpanel}"
VERSION="$(grep -m1 '^version' Cargo.toml | cut -d'"' -f2)"
ROOT="$(mktemp -d)"
trap 'rm -rf "$ROOT"' EXIT
mkdir -p "$ROOT/DEBIAN" "$ROOT/usr/bin" "$ROOT/usr/share/applications" \
    "$ROOT/usr/share/icons/hicolor/scalable/apps"
chmod 755 "$ROOT" "$ROOT/DEBIAN"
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
install -m 644 packaging/meetingpanel.desktop \
    "$ROOT/usr/share/applications/meetingpanel.desktop"
install -m 644 packaging/meetingpanel.svg \
    "$ROOT/usr/share/icons/hicolor/scalable/apps/meetingpanel.svg"
# --root-owner-group: without it the .deb records the builder's uid, and
# /usr/bin/meetingpanel would be replaceable by that uid on the target.
dpkg-deb --root-owner-group --build "$ROOT" "meetingpanel_${VERSION}_amd64.deb"
echo "meetingpanel_${VERSION}_amd64.deb"
