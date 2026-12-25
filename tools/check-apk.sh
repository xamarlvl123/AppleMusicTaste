#!/usr/bin/env bash
# Prüft eine fertige APK: gültig signiert, und falls Maschinencode drin ist, dann auch für 32-Bit-Fire-OS (armeabi-v7a).
set -euo pipefail
apk=$1
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$tools/apksigner" verify --print-certs "$apk" | grep -i 'SHA-256' | head -1
"$tools/aapt2" dump badging "$apk" | grep -E '^package|launchable|leanback|native-code'
if unzip -l "$apk" | grep -q ' lib/'; then
  unzip -l "$apk" | grep -q ' lib/armeabi-v7a/' || { echo "FEHLER: 32-Bit-Teil fehlt"; exit 1; }
fi
echo "32 Bit: ok, Größe: $(du -h "$apk" | cut -f1)"
