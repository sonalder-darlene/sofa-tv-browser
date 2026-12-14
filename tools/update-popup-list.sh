#!/usr/bin/env bash
# Refreshes the bundled pop-up and redirect domain list from HaGeZi's DNS blocklists (GPL-3.0, see NOTICE.md).
# It is one of the two filter lists bundled with Sofa. Usage: tools/update-popup-list.sh (from the repository root)
set -euo pipefail
src="https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/popupads-onlydomains.txt"
out="app/src/main/assets/blocklist-popups.txt.gz"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
curl -fsSL "$src" -o "$tmp"
{
  echo "# Source: $src"
  grep -m1 '^# Version:' "$tmp" || true
  echo "# License: GPL-3.0, HaGeZi (https://github.com/hagezi/dns-blocklists)"
  # Sorted by reversed name, so neighbouring lines share their endings and compress well (the order is never read).
  grep -v '^#' "$tmp" | grep -v '^$' | rev | LC_ALL=C sort | rev
} | gzip -9n > "$out"
echo "$(zcat "$out" | grep -vc '^#') domains -> $out ($(stat -c %s "$out") bytes)"
