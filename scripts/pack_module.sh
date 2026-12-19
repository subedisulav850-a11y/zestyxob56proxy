#!/usr/bin/env bash
# Pack Magisk module zip from module/
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/dist/zesty_capture_module.zip"
mkdir -p "$ROOT/dist"
rm -f "$OUT"
(
  cd "$ROOT/module"
  zip -r "$OUT" . -x "*.DS_Store"
)
chmod 755 "$ROOT/module/system/bin/zesty_proxy" 2>/dev/null || true
echo "module zip: $OUT"
