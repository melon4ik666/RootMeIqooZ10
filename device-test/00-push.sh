#!/bin/bash
# 00-push.sh - push the wacom-native port to the phone (host side).
# Requires adb on the host and an authorized device.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
DEST=${DEST:-/data/local/tmp/lpe}
LOGDIR=${LOGDIR:-$HERE/logs}
mkdir -p "$LOGDIR"
LOG="$LOGDIR/push-$(date +%Y%m%d-%H%M%S).log"
exec > >(tee -a "$LOG") 2>&1

echo "=== 00-push log: $LOG ==="
adb wait-for-device
adb shell "mkdir -p '$DEST' '$DEST/logs'"
adb push "$HERE/lpe" "$HERE/01-check.sh" "$HERE/02-run.sh" \
         "$HERE/04-cleanup.sh" "$HERE/README.md" "$DEST/"
adb shell "chmod 755 '$DEST/lpe' '$DEST/01-check.sh' '$DEST/02-run.sh' '$DEST/04-cleanup.sh'; \
           chmod 644 '$DEST/README.md'"
echo "--- device-side hashes:"
adb shell "cd '$DEST' && sha256sum lpe" || true
cat <<'EOF'
--- expected lpe:
128042b1f405774f45977e3d36e3b378aeccbd6fc27ca57a6b39b66cbe0b442c  lpe
--- next (cold boot recommended):
adb shell sh /data/local/tmp/lpe/01-check.sh
adb shell sh /data/local/tmp/lpe/02-run.sh probe
EOF
echo "host log: $LOG"
