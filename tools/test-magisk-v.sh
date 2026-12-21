#!/usr/bin/env bash
# Offline integration fixture. No device or bootable kernel is involved.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
libs="$root/app/build-engine/jni/arm64-v8a"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
cp "$root"/app/build-engine/assets/magisk-v/*.sh .
for name in magisk magiskinit init-ld; do cp "$libs/lib$name.so" "$name"; done
export VR_BOOT_TOOL="$libs/libmagiskboot.so"
cat > magiskboot <<'EOF'
#!/bin/sh
exec qemu-aarch64 "$VR_BOOT_TOOL" "$@"
EOF
chmod +x magiskboot
mkdir fixture
printf 'synthetic init\n' > fixture/init
(cd fixture && printf 'init\n' | cpio -o -H newc) | gzip -n > ramdisk.gz
python3 - <<'PY'
import pathlib, struct
kernel = b'VRoot fixture' + bytes(4096 - 13)
ramdisk = pathlib.Path("ramdisk.gz").read_bytes()
header = struct.pack('<8s10I', b'ANDROID!', len(kernel), len(ramdisk), 0, 1580, 0, 0, 0, 0, 3, 0)
pathlib.Path("input.img").write_bytes((header.ljust(4096, b'\0') + kernel + ramdisk).ljust(33554432, b'\0'))
PY
sha256sum input.img > original.sha256
mkdir before after
(cd before && ../magiskboot unpack ../input.img && ../magiskboot cpio ramdisk.cpio test)
# Skip the hardware-specific preinit lookup on this host.
BOOTMODE=true PREINITDEVICE=fixture KEEPVERITY=true KEEPFORCEENCRYPT=true PATCHVBMETAFLAG=false RECOVERYMODE=false LEGACYSAR=false bash ./boot_patch.sh input.img
sha256sum -c original.sha256
test -s new-boot.img
cd after
../magiskboot unpack ../new-boot.img
cmp ../before/kernel kernel
result=0
../magiskboot cpio ramdisk.cpio test || result=$?
test "$result" = 1
echo "ARM64 offline fixture passed"
