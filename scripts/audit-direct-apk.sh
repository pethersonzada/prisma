#!/usr/bin/env bash
set -euo pipefail
[[ $# -ge 1 ]] || { echo "Provide APK path(s)"; exit 1; }
ANALYZER="$(find "$ANDROID_HOME/cmdline-tools" -name apkanalyzer -type f | sort -V | tail -n 1)"
test -x "$ANALYZER"
mkdir -p app/build/reports/manifest-audit
for apk in "$@"; do
  test -s "$apk"
  variant="$(basename "$(dirname "$apk")")"
  output="app/build/reports/manifest-audit/${variant}-$(basename "$apk" .apk).xml"
  "$ANALYZER" manifest print "$apk" > "$output"
  python3 scripts/check-direct-apk-manifest.py "$output"
done
# Also examine the merged / packaged manifests produced by AGP, not just source.
mapfile -d '' manifests < <(find app/build/intermediates -type f -name AndroidManifest.xml \
  \( -path '*/merged_manifests/*' -o -path '*/packaged_manifests/*' \) -print0)
(( ${#manifests[@]} > 0 )) || { echo "Merged manifests not found"; exit 1; }
for file in "${manifests[@]}"; do
  python3 scripts/check-direct-apk-manifest.py "$file"
done
