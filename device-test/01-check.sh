#!/system/bin/sh
# 01-check.sh - read-only preflight for the wacom-native port on this phone.
# Run from a normal `adb shell` (uid 2000, u:r:shell:s0).
# LOG=0 keeps it strictly read-only without writing its own log.
D=${D:-/data/local/tmp/lpe}
LOG=${LOG:-1}
LOGDIR=${LOGDIR:-$D/logs}
FAIL=0
WARN=0
pass() { printf 'PASS  %s\n' "$*"; }
fail() { printf 'FAIL  %s\n' "$*"; FAIL=1; }
warn() { printf 'WARN  %s\n' "$*"; WARN=1; }
info() { printf 'INFO  %s\n' "$*"; }

main() {
  echo "=== 01-check: preflight (wacom-native port) ==="
  echo "when: $(date 2>/dev/null)"
  echo "kernel: $(uname -r 2>/dev/null)"

  u=$(id -u 2>/dev/null)
  [ "$u" = 2000 ] && pass "uid=2000 (shell)" || fail "uid=$u - run from adb shell, not su/root"

  ctx=$(cat /proc/self/attr/current 2>/dev/null)
  case "$ctx" in
    *u:r:shell:s0*) pass "SELinux context=$ctx" ;;
    *) fail "SELinux context=$ctx - need u:r:shell:s0" ;;
  esac

  en=$(cat /sys/fs/selinux/enforce 2>/dev/null)
  [ "$en" = 1 ] && pass "SELinux enforcing=1" || fail "SELinux enforcing=$en"

  grp=$(id -G 2>/dev/null)
  [ -z "$grp" ] && grp=$(sed -n 's/^Groups:[[:space:]]*//p' /proc/self/status 2>/dev/null)
  for g in 3011 3012; do
    case " $grp " in
      *" $g "*) pass "supplementary group $g" ;;
      *) fail "supplementary group $g missing (id -G: $grp)" ;;
    esac
  done

  un=$(uname -r 2>/dev/null)
  [ "$un" = "6.1.145-android14-11-g74d1702dab4d-ab14669069" ] \
    && pass "kernel profile matches" \
    || fail "kernel $un does not match target profile"

  cmdline=$(cat /proc/cmdline 2>/dev/null)
  case " $cmdline " in
    *" cgroup.memory=nokmem,nosocket "*) pass "cmdline: cgroup.memory=nokmem,nosocket" ;;
    *) warn "cmdline missing cgroup.memory=nokmem,nosocket (skb spray may use kmalloc-cg-2k)" ;;
  esac
  case " $cmdline " in
    *" kasan=off "*) pass "cmdline: kasan=off" ;;
    *) warn "kasan is not off; slab size keys may not match" ;;
  esac

  if [ -c /dev/uhid ]; then
    [ -r /dev/uhid ] && [ -w /dev/uhid ] && pass "/dev/uhid rw" \
      || fail "/dev/uhid not rw (DAC/SELinux)"
  else
    fail "/dev/uhid missing"
  fi

  T=/sys/kernel/tracing
  for f in events/kmem/rss_stat/enable events/kmem/rss_stat/trigger \
           trace tracing_on buffer_size_kb; do
    if [ -r "$T/$f" ] && [ -w "$T/$f" ]; then
      pass "$T/$f rw"
    elif [ -r "$T/$f" ]; then
      fail "$T/$f readable but not writable"
    else
      fail "$T/$f missing/unreadable"
    fi
  done
  [ -r "$T/per_cpu/cpu0/trace_pipe_raw" ] \
    && pass "trace_pipe_raw readable" \
    || fail "trace_pipe_raw unreadable"
  [ -r "$T/buffer_size_kb" ] && info "trace ring: $(cat "$T/buffer_size_kb" 2>/dev/null) KB"

  sh=$(command -v sha256sum 2>/dev/null)
  if [ -x "$D/lpe" ]; then
    pass "$D/lpe executable"
    if [ -n "$sh" ]; then
      h=$($sh "$D/lpe" 2>/dev/null | cut -d' ' -f1)
      if [ "$h" = "128042b1f405774f45977e3d36e3b378aeccbd6fc27ca57a6b39b66cbe0b442c" ]; then
        pass "lpe sha256"
      else
        fail "lpe sha256=$h"
      fi
    else
      warn "sha256sum not found; binary hash not verified"
    fi
  else
    fail "$D/lpe missing/not executable (run 00-push.sh)"
  fi

  if [ -r /proc/modules ] && grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
    warn "kernelsu is already loaded: a full 'run' would be a no-op late-load"
  else
    pass "kernelsu not loaded"
  fi

  # uid 2000 cannot stat inside 0700 /data/adb, so only report what is visible.
  if [ -n "${LPE_KSUD:-}" ]; then
    if [ -x "$LPE_KSUD" ]; then
      pass "LPE_KSUD=$LPE_KSUD executable"
    else
      fail "LPE_KSUD=$LPE_KSUD missing/not executable"
    fi
  else
    aplib=0
    for d in /data/app/*/me.weishu.kernelsu-*/lib/arm64; do
      [ -f "$d/libksud.so" ] || continue
      aplib=1
      if [ ! -s "$d/libksud.so" ]; then
        warn "app libksud.so is empty: $d/libksud.so"
      elif grep -qa 'libksud_real' "$d/libksud.so" 2>/dev/null; then
        info "app libksud.so is the antimagica shim (skipped; base.apk will be used)"
      elif [ "$(head -c 4 "$d/libksud.so" 2>/dev/null | tr -d '\000-\037\177')" != ELF ]; then
        warn "app libksud.so is not an ELF: $d/libksud.so"
      else
        info "app libksud.so usable: $d/libksud.so"
      fi
      break
    done
    [ "$aplib" = 0 ] && info "manager app lib dir not visible to uid 2000 (normal)"
    apk=""
    for f in /data/app/*/me.weishu.kernelsu-*/base.apk; do
      [ -f "$f" ] && { apk=$f; break; }
    done
    if [ -n "$apk" ]; then
      info "manager base.apk: $apk"
    else
      warn "manager base.apk not found; apk extraction fallback unavailable"
    fi
    if command -v unzip >/dev/null 2>&1; then
      info "unzip present: base.apk extraction available"
    else
      warn "no unzip: base.apk extraction unavailable"
    fi
  fi
  if [ -r /data/local/tmp/su_manager_pkg ]; then
    info "manager pkg file: $(head -n 1 /data/local/tmp/su_manager_pkg 2>/dev/null)"
  else
    info "manager pkg file absent; LPE_PKG/default me.weishu.kernelsu will be used"
  fi
  if [ -r /data/local/tmp/ksud_path ]; then
    info "ksud path file: $(head -n 1 /data/local/tmp/ksud_path 2>/dev/null)"
  else
    info "ksud path file absent; LPE_KSUD/app resolution will be used"
  fi

  bootid=$(cat /proc/sys/kernel/random/boot_id 2>/dev/null)
  info "boot_id=$bootid"
  if [ -f "$D/.last-run-boot" ] && [ "$(cat "$D/.last-run-boot" 2>/dev/null)" = "$bootid" ]; then
    warn "write/run already happened on this boot; reboot before another full run"
  fi

  [ -w /data/local/tmp ] && pass "/data/local/tmp writable" || fail "/data/local/tmp not writable"
  echo "=== 01-check result: FAIL=$FAIL WARN=$WARN ==="
}

rc=0
if [ "$LOG" = 1 ] && mkdir -p "$LOGDIR" 2>/dev/null; then
  LOGF="$LOGDIR/check-$(date +%Y%m%d-%H%M%S)-$$.log"
  : > "$LOGF" || LOGF=""
else
  LOGF=""
fi
if [ -n "$LOGF" ]; then
  echo "LOG: $LOGF"
  main >>"$LOGF" 2>&1
  rc=$?
  cat "$LOGF"
else
  main
  rc=$?
fi
[ "$FAIL" = 1 ] && rc=1
exit "$rc"
