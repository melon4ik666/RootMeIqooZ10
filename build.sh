#!/bin/bash
# Build cve-2026-99491 wacom-native exploit for an iQOO Z10 5G kernel profile.
#
# Usage:
#   ./build.sh                                        # old g74d1702 profile -> ./lpe
#   ./build.sh lpe-g0f62335d target-6.1.145-g0f62335d.h
#   PROFILE=target-6.1.145-g0f62335d.h OUT=lpe-new ./build.sh
set -euo pipefail
cd "$(dirname "$0")"
PROFILE=${PROFILE:-target-6.1.145-g74d1702.h}
OUT=${OUT:-lpe}
if [ $# -ge 1 ]; then OUT=$1; fi
if [ $# -ge 2 ]; then PROFILE=$2; fi
[ -f "$PROFILE" ] || { echo "build: profile not found: $PROFILE" >&2; exit 1; }
SRC="src"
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
