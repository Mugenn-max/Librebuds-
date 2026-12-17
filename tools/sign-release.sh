#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?Set ANDROID_HOME to the SDK directory}"
: "${1:?Pass the path to your private release keystore}"
: "${2:?Pass the signing alias}"
bt="$ANDROID_HOME/build-tools/34.0.0"
dir=app/build/outputs/apk/release
apk=LibreBuds-release.apk
"$bt/apksigner" sign --ks "$1" --ks-key-alias "$2" --out "$dir/$apk" "$dir/app-release-unsigned.apk"
"$bt/apksigner" verify --verbose --print-certs "$dir/$apk"
permissions=$("$bt/aapt" dump permissions "$dir/$apk")
echo "$permissions"
actual=$(echo "$permissions" | sed -n "s/^uses-permission[^:]*: name='\\([^']*\\)'.*/\\1/p" | LC_ALL=C sort)
[[ "$actual" == $'android.permission.BLUETOOTH\nandroid.permission.BLUETOOTH_CONNECT' ]] ||
    { echo 'Unexpected APK permissions' >&2; exit 1; }
(cd "$dir" && sha256sum "$apk" > "$apk.sha256")
