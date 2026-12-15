#!/usr/bin/env bash
# Real cryptographic verification on disposable JARs, NOT Android bundles or Play transactions.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
TMP="$(mktemp -d)"
trap 'unset SYNC3D_FIXTURE_PASSWORD; rm -rf "$TMP"' EXIT
export SYNC3D_FIXTURE_PASSWORD="$(openssl rand -hex 24)"
# A private temporary test key; never fetched from or uploaded to any signing environment.
keytool -genkeypair -alias fixture -keyalg RSA -keysize 2048 -validity 2 \
  -dname 'CN=Sync3D disposable signature fixture' -storetype PKCS12 \
  -keystore "$TMP/test.p12" -storepass:env SYNC3D_FIXTURE_PASSWORD >/dev/null 2>&1
keytool -exportcert -alias fixture -keystore "$TMP/test.p12" \
  -storepass:env SYNC3D_FIXTURE_PASSWORD -file "$TMP/certificate.der" >/dev/null 2>&1
EXPECTED="$(sha256sum "$TMP/certificate.der" | cut -d' ' -f1)"
mkdir "$TMP/payload"
printf 'Original innocuous test payload\n' > "$TMP/payload/payload.txt"
jar --create --file "$TMP/unsigned.jar" -C "$TMP/payload" payload.txt
cp "$TMP/unsigned.jar" "$TMP/signed.jar"
jarsigner -keystore "$TMP/test.p12" -storepass:env SYNC3D_FIXTURE_PASSWORD \
  "$TMP/signed.jar" fixture >/dev/null 2>&1
verify() { java "$HERE/VerifySignedJar.java" "$1" "$2"; }
reject() {
  if verify "$1" "$2" >"$TMP/rejection.txt" 2>&1; then
    echo "Expected rejection failed: $3"; exit 1
  fi
  echo "Rejected $3"
}
verify "$TMP/signed.jar" "$EXPECTED"
reject "$TMP/unsigned.jar" "$EXPECTED" "unsigned archive"
reject "$TMP/signed.jar" "$(printf '%064d' 0)" "wrong expected public certificate"
cp "$TMP/signed.jar" "$TMP/tampered.jar"
printf 'Changed content\n' > "$TMP/payload/payload.txt"
jar --update --file "$TMP/tampered.jar" -C "$TMP/payload" payload.txt
reject "$TMP/tampered.jar" "$EXPECTED" "tampered signed entry"
cp "$TMP/signed.jar" "$TMP/extra.jar"
printf 'Unsigned addition\n' > "$TMP/payload/extra.txt"
jar --update --file "$TMP/extra.jar" -C "$TMP/payload" extra.txt
reject "$TMP/extra.jar" "$EXPECTED" "extra unsigned entry"
reject "$TMP/signed.jar" "29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335" "historical personal certificate as expected signer"
echo "Six actual signature checks (one accepted, five rejected); no real upload key or AAB used."
