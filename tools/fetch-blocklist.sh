#!/usr/bin/env bash
# Refreshes the bundled ad blocklist (Peter Lowe's, domains-only format).
set -euo pipefail
URL="https://pgl.yoyo.org/adservers/serverlist.php?hostformat=plain&showintro=0&mimetype=plaintext"
OUT="app/src/main/assets/ad_hosts.txt"
mkdir -p "$(dirname "$OUT")"
curl -fsSL "$URL" -o "$OUT"
count=$(grep -cv -e '^#' -e '^$' "$OUT")
[ "$count" -ge 3000 ] || { echo "list too small: $count"; exit 1; }
echo "ad_hosts.txt refreshed: $count hosts"
