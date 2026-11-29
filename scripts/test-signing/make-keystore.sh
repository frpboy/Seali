#!/usr/bin/env bash
# Rebuild the test-only PKCS12 keystore in $RUNNER_TEMP from two masked secrets.
# Inputs (env): SEALI_TEST_KEY_SCALAR (64 hex chars), SEALI_TEST_STORE_PASSWORD.
# Prints only the signer SHA-256 fingerprint. Fails if it differs from the committed cert.
set -euo pipefail
umask 077
d="${RUNNER_TEMP:?}/seali-test-ks"; mkdir -p "$d"
cert="$(dirname "$0")/seali-test-cert.der"
[[ "${SEALI_TEST_KEY_SCALAR}" =~ ^[0-9a-f]{64}$ ]] || { echo "bad scalar format" >&2; exit 1; }
{ printf '3041020100301306072a8648ce3d020106082a8648ce3d030107042730250201010420%s' "$SEALI_TEST_KEY_SCALAR" | xxd -r -p; } > "$d/k.der"
want=$(openssl x509 -inform DER -in "$cert" -pubkey -noout | openssl pkey -pubin -pubout -outform DER | sha256sum | cut -d' ' -f1)
got=$(openssl pkey -inform DER -in "$d/k.der" -pubout -outform DER | sha256sum | cut -d' ' -f1)
[ "$want" = "$got" ] || { echo "key does not match committed cert" >&2; rm -rf "$d"; exit 1; }
openssl x509 -inform DER -in "$cert" -out "$d/c.pem"
openssl pkey -inform DER -in "$d/k.der" -out "$d/k.pem"
openssl pkcs12 -export -inkey "$d/k.pem" -in "$d/c.pem" -name seali-test -passout env:SEALI_TEST_STORE_PASSWORD -out "$d/seali-test.p12"
shred -u "$d/k.der" "$d/k.pem" 2>/dev/null || rm -f "$d/k.der" "$d/k.pem"
echo "signer sha256: $(openssl x509 -inform DER -in "$cert" -noout -fingerprint -sha256 | cut -d= -f2)"
echo "keystore: $d/seali-test.p12"
