#!/usr/bin/env bash
# Renders the app's banner and the store graphics from the SVGs in art/.
# Needs rsvg-convert, oxipng, cwebp and the Inter font. Usage: tools/render-art.sh   (run from the repository root)
set -euo pipefail
img=fastlane/metadata/android/en-US/images
render() { rsvg-convert -w "$2" -h "$3" "art/$1" -o "$4" && oxipng -q -o 4 --strip all "$4" && echo "$4"; }
# The app's own banner is lossless WebP: the same pixels as the PNG, 40 % smaller.
png=$(mktemp --suffix=.png)
trap 'rm -f "$png"' EXIT
rsvg-convert -w 640 -h 360 art/banner.svg -o "$png"
cwebp -quiet -lossless -z 9 -metadata none "$png" -o app/src/main/res/drawable-xhdpi/banner.webp
echo app/src/main/res/drawable-xhdpi/banner.webp
render banner.svg 1280 720 "$img/tvBanner.png"
render icon.svg 512 512 "$img/icon.png"
render feature-graphic.svg 1024 500 "$img/featureGraphic.png"
# The README's download badges, at 3× so they stay sharp on any screen.
for b in github downloader freesail; do render "badges/$b.svg" 600 180 "docs/badges/$b.png"; done
