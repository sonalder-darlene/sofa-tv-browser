#!/usr/bin/env bash
# Rebuilds Sofa's copy of DuckDuckGo's autoconsent (MPL-2.0, see NOTICE.md) from npm, at the versions pinned in
# tools/autoconsent/package-lock.json, so anyone can check that the committed files match their source:
#   app/src/main/assets/autoconsent.js            the engine, bundled unchanged into one script
#   app/src/main/assets/autoconsent-rules.json.gz its rules (compact-rules.json)
#   app/src/test/resources/autoconsent-filter.json what autoconsent's own rule filter gives, for ConsentRulesTest
#   LICENSE-MPL-2.0.txt                            its licence, shipped in the APK
# Usage: nix develop .#tools -c tools/update-autoconsent.sh   (from the repository root; needs node and npm)
# To move to a newer autoconsent, change the versions in tools/autoconsent/package.json and pass --update.
set -euo pipefail
root=$(pwd)
[ -f "$root/tools/autoconsent/entry.js" ] || { echo "Run from the repository root" >&2; exit 1; }
# npm works in a folder of its own under build/, kept between runs; nothing is deleted here.
work="$root/build/autoconsent-npm"
mkdir -p "$work"
cp "$root/tools/autoconsent/package.json" "$root/tools/autoconsent/entry.js" "$root/tools/autoconsent/fixtures.mjs" "$work/"
if [ "${1:-}" = "--update" ]; then
  (cd "$work" && npm install --ignore-scripts --no-audit --no-fund)
  cp "$work/package-lock.json" "$root/tools/autoconsent/package-lock.json"
else
  cp "$root/tools/autoconsent/package-lock.json" "$work/"
  (cd "$work" && npm ci --ignore-scripts --no-audit --no-fund)
fi
pkg="$work/node_modules/@duckduckgo/autoconsent"
version=$(node -p "require('$pkg/package.json').version")
assets="$root/app/src/main/assets"
{
  echo "/* DuckDuckGo autoconsent $version, MPL-2.0, https://github.com/duckduckgo/autoconsent (unmodified)."
  echo "   Built by tools/update-autoconsent.sh. */"
  (cd "$work" && node_modules/.bin/esbuild entry.js --bundle --format=iife --global-name=SofaAutoconsent \
    --target=chrome80 --minify --legal-comments=none --log-level=warning)
} > "$assets/autoconsent.js"
gzip -9n < "$pkg/rules/compact-rules.json" > "$assets/autoconsent-rules.json.gz"
cp "$pkg/LICENSE" "$root/LICENSE-MPL-2.0.txt"
mkdir -p "$root/app/src/test/resources"
(cd "$work" && node fixtures.mjs "$pkg/rules/compact-rules.json" "$root/app/src/test/resources/autoconsent-filter.json")
echo "autoconsent $version"
sha256sum "$assets/autoconsent.js" "$assets/autoconsent-rules.json.gz" | sed "s|$root/||"
ls -l "$assets/autoconsent.js" "$assets/autoconsent-rules.json.gz" | awk '{ print $5, $9 }' | sed "s|$root/||"
