#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
pin=abfc69364d5b8b9ea39c4cd2f0b3e13c534bc3d6
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
git init -q "$tmp/engine"
cd "$tmp/engine"
git remote add origin https://github.com/Victorious93/Magisk-V.git
git fetch --depth=1 origin "$pin"
git checkout --detach FETCH_HEAD
test "$(git rev-parse HEAD)" = "$pin"
git submodule update --init --recursive --depth=1
printf 'abiList=arm64-v8a\n' > config.prop
python3 build.py -v ndk
python3 build.py -vr native magisk magiskinit magiskboot
out="$root/app/build-engine"
libs="$out/jni/arm64-v8a"
assets="$out/assets/magisk-v"
mkdir -p "$libs" "$assets"
cd native/out/arm64-v8a
ls -lh
for name in magisk magiskinit magiskboot; do
  install -m755 "$name" "$libs/lib$name.so"
done
install -m755 libinit-ld.so "$libs/libinit-ld.so"
cd "$tmp/engine"
cp scripts/{boot_patch,util_functions}.sh LICENSE "$assets/"
printf '%s\n' "$pin" > "$assets/revision"
