#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
# Disposable fixture key only. Never substitute actual credentials.
generate() {
  keytool -genkeypair -alias "$2" -keyalg RSA -keysize "$3" -validity 1 -storetype PKCS12     -dname "$4" -keystore "$1" -storepass fixture-password -keypass fixture-password >/dev/null 2>&1
}
fingerprint() {
  keytool -exportcert -alias "$2" -keystore "$1" -storepass fixture-password 2>/dev/null | sha256sum | awk '{print $1}'
}
export SYNC3D_KEYSTORE_PASSWORD=fixture-password SYNC3D_KEY_PASSWORD=fixture-password
generate "$TMP/valid.p12" fixture-upload 2048 'CN=Sync3D Disposable Upload Fixture'
export SYNC3D_KEYSTORE_PATH="$TMP/valid.p12" SYNC3D_KEY_ALIAS=fixture-upload
export SYNC3D_UPLOAD_CERT_SHA256="$(fingerprint "$SYNC3D_KEYSTORE_PATH" "$SYNC3D_KEY_ALIAS")"
EXPECTED="$SYNC3D_UPLOAD_CERT_SHA256"
java "$ROOT/VerifyUploadKey.java" >/dev/null
echo 'Accepted matching disposable RSA upload key'
reject() {
  if java "$ROOT/VerifyUploadKey.java" >/dev/null 2>&1; then
    echo "Unexpected acceptance: $1" >&2; exit 1
  fi
  echo "Rejected $1"
}
export SYNC3D_UPLOAD_CERT_SHA256="$(printf '%064d' 0)"
reject 'mismatched expected fingerprint'
unset SYNC3D_UPLOAD_CERT_SHA256
reject 'missing independent expected fingerprint'
export SYNC3D_UPLOAD_CERT_SHA256="$EXPECTED" SYNC3D_KEY_ALIAS=wrong-alias
reject 'wrong alias'
export SYNC3D_KEY_ALIAS=fixture-upload SYNC3D_KEY_PASSWORD=wrong-fixture-password
reject 'wrong key password'
export SYNC3D_KEY_PASSWORD=fixture-password
generate "$TMP/debug.p12" fixture-debug 2048 'CN=Android Debug'
export SYNC3D_KEYSTORE_PATH="$TMP/debug.p12" SYNC3D_KEY_ALIAS=fixture-debug
export SYNC3D_UPLOAD_CERT_SHA256="$(fingerprint "$SYNC3D_KEYSTORE_PATH" "$SYNC3D_KEY_ALIAS")"
reject 'Android Debug certificate even with matching fingerprint'
generate "$TMP/weak.p12" fixture-weak 1024 'CN=Weak Disposable Fixture'
export SYNC3D_KEYSTORE_PATH="$TMP/weak.p12" SYNC3D_KEY_ALIAS=fixture-weak
export SYNC3D_UPLOAD_CERT_SHA256="$(fingerprint "$SYNC3D_KEYSTORE_PATH" "$SYNC3D_KEY_ALIAS")"
reject 'weak RSA certificate even with matching fingerprint'
echo 'Seven actual disposable keystore checks (one accepted, six rejected); no real key or AAB.'
