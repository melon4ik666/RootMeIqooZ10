#!/bin/bash
# Build wacom-native-style exploit for the iQOO Z10 5G kernel profile.
set -euo pipefail
cd "$(dirname "$0")"
PROFILE="target-6.1.145-g74d1702.h"
SRC="src"
OUT="${1:-lpe}"
CC="${CC:-aarch64-linux-gnu-gcc}"
cp -f "$PROFILE" "$SRC/target.h"
"$CC" -O2 -std=gnu11 -static -fno-stack-protector -fno-pic -I"$SRC" \
  -Wall -Wextra -Werror \
  "$SRC"/main.c "$SRC"/util.c "$SRC"/uaf.c "$SRC"/trace.c \
  "$SRC"/cred.c "$SRC"/ksu.c "$SRC"/vr.c "$SRC"/selinux.c \
  -o "$OUT" \
  -Wl,--gc-sections -Wl,-s -Wl,--build-id=none -Wl,-z,norelro
file "$OUT"
sha256sum "$OUT"
