#!/system/bin/sh
# 04-cleanup.sh - post-run hygiene on the phone.
# Run from adb shell (uid 2000).  Does not reset the one-run-per-boot marker.
D=${D:-/data/local/tmp/lpe}

echo "=== 04-cleanup ==="
if [ -e /data/local/tmp/ksu_stage.sh ]; then
  rm -f /data/local/tmp/ksu_stage.sh 2>/dev/null
  if [ -e /data/local/tmp/ksu_stage.sh ]; then
    echo "WARN: cannot remove /data/local/tmp/ksu_stage.sh (owner/root?)"
    ls -l /data/local/tmp/ksu_stage.sh 2>/dev/null
  else
    echo "removed stale ksu_stage.sh"
  fi
fi

# ksud staged from the manager app (lib/arm64 or base.apk entry).
if [ -e /data/local/tmp/.ksud_app ]; then
  rm -f /data/local/tmp/.ksud_app 2>/dev/null
  if [ -e /data/local/tmp/.ksud_app ]; then
    echo "WARN: cannot remove /data/local/tmp/.ksud_app (owner/root?)"
    ls -l /data/local/tmp/.ksud_app 2>/dev/null
  else
    echo "removed staged .ksud_app"
  fi
fi

n=$(grep -c 'wacom-pair\|wacom-chain' /proc/bus/input/devices 2>/dev/null)
[ -z "$n" ] && n=0
if [ "$n" != 0 ]; then
  echo "WARN: $n virtual wacom input device(s) still registered"
  echo "      they disappear on reboot; unbind needs root"
else
  echo "clean: no virtual wacom input devices"
fi

left=0
for p in /proc/[0-9]*; do
  e=$(readlink "$p/exe" 2>/dev/null)
  [ "$e" = "$D/lpe" ] && left=$((left+1))
done
[ "$left" = 0 ] && echo "clean: no leftover lpe process" \
                 || echo "WARN: $left leftover lpe process(es)"
echo "ring=$(cat /sys/kernel/tracing/buffer_size_kb 2>/dev/null) KB enforce=$(cat /sys/fs/selinux/enforce 2>/dev/null)"
echo "=== 04-cleanup done ==="
