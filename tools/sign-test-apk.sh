#!/usr/bin/env bash
# Private development builds only. Never load a production key with this helper.
set -euo pipefail
umask 077
export LC_ALL=C
die() { printf '%s\n' "$*" >&2; exit 1; }
home="${XDG_DATA_HOME:-$HOME/.local/share}/victorroot"
key="$home/test.p12"
pin="$home/test.sha256"
alias_name=victorroot-test
if [[ ${1:-} == init && $# == 1 ]]; then
    mkdir -p -- "$home"
    [[ ! -e "$key" && ! -e "$pin" ]] || die "Key or pin already exists. Refusing replacement."
    scratch=$(mktemp -d -- "$home/.init.XXXXXXXX")
    trap 'rm -rf -- "$scratch"' EXIT
    keytool -genkeypair -alias "$alias_name" -keystore "$scratch/test.p12" -storetype PKCS12 \
        -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=VictorRoot local test'
    keytool -exportcert -alias "$alias_name" -keystore "$scratch/test.p12" -storetype PKCS12 -file "$scratch/test.der"
    sha256sum "$scratch/test.der" | cut -d ' ' -f 1 > "$scratch/test.sha256"
    ln -- "$scratch/test.p12" "$key"
    ln -- "$scratch/test.sha256" "$pin"
    printf 'Back up %s and %s privately. Keep your password separately.\n' "$key" "$pin"
    exit 0
fi
[[ $# == 2 || $# == 3 ]] || die "Usage: bash tools/sign-test-apk.sh init | INPUT.apk OUTPUT.apk [EXPECTED_SHA256]"
[[ -s "$key" && -s "$pin" ]] || die "Initialize once or restore your previous key and pin."
[[ -f "$1" && ! -e "$2" && ! -L "$2" ]] || die "Supply a readable APK and an unused destination."
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
tools="$sdk/build-tools/37.0.0"
[[ -x "$tools/apksigner" && -x "$tools/aapt" ]] || die "Set ANDROID_HOME and install Android build tools 37.0.0."
work=$(mktemp -d -- "$(dirname -- "$2")/.victorroot.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
cp -- "$1" "$work/input.apk"
if [[ $# == 3 ]]; then
    [[ "$3" =~ ^[0-9a-fA-F]{64}$ ]] || die "Expected a 64-character APK SHA-256."
    digest=$(sha256sum < "$work/input.apk" | cut -d ' ' -f 1)
    [[ "$digest" == "${3,,}" ]] || die "APK checksum mismatch. Signing canceled."
fi
"$tools/apksigner" verify "$work/input.apk"
"$tools/aapt" dump badging "$work/input.apk" > "$work/info"
grep -q "^package: name='com\.victorious\.victorroot' " "$work/info" || die "Unexpected package."
grep -q '^application-debuggable' "$work/info" || die "Only VictorRoot debug APKs are supported."
expected=$(cat "$pin")
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || die "Invalid certificate pin."
"$tools/apksigner" sign --ks "$key" --ks-type PKCS12 --ks-key-alias "$alias_name" \
    --v4-signing-enabled false --out "$work/signed.apk" "$work/input.apk"
"$tools/apksigner" verify --print-certs "$work/signed.apk" > "$work/certs"
actual=$(awk '/certificate SHA-256 digest:/ {print $NF}' "$work/certs")
[[ "$actual" == "$expected" ]] || die "Certificate mismatch. Restore the correct signing identity."
ln -- "$work/signed.apk" "$2"
printf 'Verified test certificate %s\n' "$actual"
sha256sum -- "$2"
