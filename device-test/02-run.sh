#!/system/bin/sh
# 02-run.sh - run the wacom-native port on the phone.
# Run from a normal `adb shell` (uid 2000, u:r:shell:s0), NOT from su/root.
#
# Usage:
#   sh 02-run.sh probe        # read-only readiness check
#   sh 02-run.sh leak         # KASLR slide only (no UAF, no writes)
#   sh 02-run.sh write        # one UAF + oracle-verified sysctl_bootid store
#   sh 02-run.sh run          # full chain: cred, caps, SELinux, ksud late-load
#
# Safety:
#   * write/run are one-run-per-boot; the marker is $D/.last-run-boot.
#   * run refuses if kernelsu is already in /proc/modules (late-load no-op).
#   * every store is oracle-confirmed; a miss aborts before firing.
#
# Environment (optional):
#   LPE_KSUD=/path/to/ksud          explicit ksud override (default: lpe resolves
#                                   it from the manager app, then base.apk, then
#                                   /data/adb/ksud and friends)
#   LPE_PKG=me.weishu.kernelsu      manager package baked into the stage script
#   ALLOW_KSU_LOADED=1              run even if kernelsu is already loaded
#   ALLOW_SECOND=1                  ignore the one-run-per-boot marker
#   SPRAY=4096                      spray count passed as --spray N
#   CPU=0                           CPU passed as --cpu N
#   LOG=0                           do not write a log file
#   LOGDIR=...                      log directory (default $D/logs)

D=${D:-/data/local/tmp/lpe}
MODE=${1:-run}
[ $# -gt 0 ] && shift
LOGDIR=${LOGDIR:-$D/logs}
LOG=${LOG:-1}
FAIL=0
warn() { echo "WARN  $*"; }
die()  { echo "ERROR: $*"; exit 2; }

case "$MODE" in
  probe|leak|write|run) ;;
  *) die "unknown mode '$MODE' (probe|leak|write|run)" ;;
esac

[ "$(id -u)" = 2000 ] || die "run from adb shell (uid 2000), not uid $(id -u)"
ctx=$(cat /proc/self/attr/current 2>/dev/null)
case "$ctx" in *u:r:shell:s0*) ;; *) die "SELinux context=$ctx, need u:r:shell:s0" ;; esac
en=$(cat /sys/fs/selinux/enforce 2>/dev/null)
[ "$en" = 1 ] || warn "enforcing=$en (expected 1)"
[ -x "$D/lpe" ] || die "$D/lpe missing/not executable"

# No implicit /data/local/tmp/ksud any more: lpe itself resolves ksud from the
# manager app (lib/arm64/libksud.so, skipping the antimagica shim, or the
# pristine entry inside base.apk) and stages it as /data/local/tmp/.ksud_app.
# LPE_KSUD stays as an explicit override only.
[ -n "${LPE_KSUD:-}" ] && export LPE_KSUD
[ -n "${LPE_PKG:-}" ] && export LPE_PKG

if [ "$MODE" = run ]; then
  if [ -r /proc/modules ] && grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
    if [ "${ALLOW_KSU_LOADED:-0}" != 1 ]; then
      die "kernelsu is already loaded; cold reboot for a real late-load test (or ALLOW_KSU_LOADED=1)"
    fi
    warn "kernelsu already loaded; late-load will be a no-op"
  fi
fi

bootid=$(cat /proc/sys/kernel/random/boot_id 2>/dev/null)
if [ "$MODE" = write ] || [ "$MODE" = run ]; then
  if [ "${ALLOW_SECOND:-0}" != 1 ] && [ -f "$D/.last-run-boot" ] \
     && [ "$(cat "$D/.last-run-boot" 2>/dev/null)" = "$bootid" ]; then
    die "write/run already ran on this boot ($bootid); reboot first (or ALLOW_SECOND=1)"
  fi
  [ -n "$bootid" ] && echo "$bootid" > "$D/.last-run-boot" 2>/dev/null
fi

set -- "$MODE" "$@"
[ -n "${SPRAY:-}" ] && set -- "$@" --spray "$SPRAY"
[ -n "${CPU:-}" ] && set -- "$@" --cpu "$CPU"

LOGF=""
if [ "$LOG" = 1 ] && mkdir -p "$LOGDIR" 2>/dev/null; then
  LOGF="$LOGDIR/run-$(date +%Y%m%d-%H%M%S)-$$.log"
  : > "$LOGF" || LOGF=""
fi

if [ -n "$LOGF" ]; then
  {
    echo "=== 02-run log: $LOGF ==="
    echo "when: $(date 2>/dev/null)"
    echo "kernel: $(uname -r 2>/dev/null)"
    echo "uid=$(id -u) ctx=$ctx enforce=$en boot_id=$bootid"
    echo "mode=$MODE ksud=${LPE_KSUD:-<auto:app/apk/adb>} pkg=${LPE_PKG:-<default>} spray=${SPRAY:-default} cpu=${CPU:-default}"
  } >>"$LOGF"
  tail -f "$LOGF" & TP=$!
  "$D/lpe" "$@" >>"$LOGF" 2>&1
  rc=$?
  sync 2>/dev/null
  sleep 1
  kill "$TP" 2>/dev/null
  wait "$TP" 2>/dev/null
  ln -sf "$(basename "$LOGF")" "$LOGDIR/last-run.log" 2>/dev/null
  echo "LOG: $LOGF"
else
  "$D/lpe" "$@"
  rc=$?
fi

echo "=== lpe exit rc=$rc ==="
echo "enforce=$(cat /sys/fs/selinux/enforce 2>/dev/null) ring=$(cat /sys/kernel/tracing/buffer_size_kb 2>/dev/null) KB"
if [ -r /proc/modules ] && grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
  echo "kernelsu: live"
else
  echo "kernelsu: not loaded"
fi

# Post-run hygiene: nothing of ours may survive the run.
left=0
for p in /proc/[0-9]*; do
  e=$(readlink "$p/exe" 2>/dev/null)
  [ "$e" = "$D/lpe" ] && left=$((left+1))
done
[ "$left" = 0 ] && echo "clean: no leftover lpe process" \
                 || { warn "$left leftover lpe process(es)"; FAIL=1; }

uhid=$(grep -c 'wacom-pair' /proc/bus/input/devices 2>/dev/null)
[ -z "$uhid" ] && uhid=0
[ "$uhid" = 0 ] && echo "clean: no virtual wacom-pair input device" \
                || warn "$uhid virtual wacom input device(s) still registered"

if [ -e /data/local/tmp/ksu_stage.sh ]; then
  warn "stage script remains: /data/local/tmp/ksu_stage.sh (parent cleanup failed?)"
fi
if [ -e /data/local/tmp/.ksud_app ]; then
  warn "staged ksud remains: /data/local/tmp/.ksud_app (parent cleanup failed?)"
fi
exit "$rc"
