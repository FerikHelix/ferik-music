#!/usr/bin/env bash
# Release size gate (lightweight-platform spec): every per-ABI release APK <= 30 MiB.
set -euo pipefail
LIMIT_BYTES=$((30 * 1024 * 1024))
fail=0
found=0
shopt -s nullglob
for apk in app/build/outputs/apk/release/*.apk; do
  found=1
  size=$(stat -c %s "$apk")
  mib=$(awk -v s="$size" 'BEGIN{printf "%.2f", s/1048576}')
  abi=$(basename "$apk")
  if [ "$size" -gt "$LIMIT_BYTES" ]; then
    echo "FAIL $abi: ${mib} MiB exceeds 30 MiB"
    fail=1
  else
    echo "OK   $abi: ${mib} MiB (<= 30 MiB)"
  fi
done
if [ "$found" -eq 0 ]; then
  echo "No release APKs found under app/build/outputs/apk/release/"
  exit 1
fi
exit $fail
