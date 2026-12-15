#!/bin/sh
# SHA256SUMS for the release assets (free trust signal beside the
# in-panel update digest check): scripts/checksums.sh asset...
set -eu
[ "$#" -gt 0 ] || { echo "uso: scripts/checksums.sh arquivo..." >&2; exit 1; }
for file in "$@"; do
    sha256sum "$file"
done > SHA256SUMS
cat SHA256SUMS
