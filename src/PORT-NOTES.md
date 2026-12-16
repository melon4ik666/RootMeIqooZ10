# wacom-native port notes

Source tree copied from the upstream `wacom-native` reference into `src/`.
Unmodified from reference: `wacom.h`, `util.c`, `trace.c`, `uaf.c`, `cred.c`,
`selinux.c`, `vr.c`. `vr.c` contains `safemode_disable()` as required for the
`main.c` link.

`target.h` was not present in `src/` at port time.  All files passed
`aarch64-linux-gnu-gcc -O2 -std=gnu11 -fsyntax-only -Wall -Wextra -Werror`
against a scratch copy using the target profile as `target.h`.

## Changes

### ksu.c
- Kept the primary `/data/local/tmp/su_manager_pkg` + `/data/local/tmp/ksud_path`
  contract and the staged `/data/local/tmp/ksu_stage.sh` flow (0755, complete
  write loop with partial-write/EINTR handling, chmod, cleanup on failure,
  controlled `execve("/system/bin/sh", ..., envp)`).
- Manager package: `LPE_PKG`, else the first line of `su_manager_pkg`, else
  `me.weishu.kernelsu`.  The script itself still prefers `su_manager_pkg` and
  falls back to the baked `LPE_PKG`/default.
- `LPE_APP_ROOT` is a test-only prefix for the absolute `/data` paths
  (absolute, no `..`, short).  It is unset on the phone and exists so the
  resolver can be exercised outside the device.
- ksud source: `ksud_path` first line, else `LPE_KSUD` baked into the script,
  else the manager app itself.  The app is resolved before the exploit
  (`pm path`, or a `/data/app/*/<pkg>-*` scan): `lib/arm64/libksud.so` is used
  only when it is a real ELF; the antimagica shim (any file containing
  `libksud_real`) and empty/zero files are rejected, then
  `lib/arm64/libksud_real.so`, then the pristine `lib/arm64-v8a/libksud.so`
  entry extracted from `base.apk` with `unzip -p`.  The winner is staged as
  `/data/local/tmp/.ksud_app` (0755, shell-owned, so the uid-0 child can exec
  it) and baked into the script as `KSUD_BAKED`; `ksu_cleanup()` removes it.
  `/data/local/tmp/ksud` is no longer part of the default search.
- Root-time fallback in the script: `KSUD_BAKED`, then the first candidate that
  passes `ksud_usable()` (ELF magic, `-x`, no `libksud_real`) among
  `/data/adb/ksud`, `/data/adb/ksu/bin/ksud`, `/system/bin/ksud`.  A stale,
  zeroed or shim entry falls through to the next fallback with a log line.
  The parent does not stat `/data/adb`.
- Env defaults are shell-single-quote escaped (`'` -> `'\''`); control bytes,
  CR/LF, and values over 1024 bytes are rejected and cause script write failure.
- Preserved full-cap gate (`CapBnd == 000001ffffffffff`), `late-load
  --allow-shell --package-name "$PKG"`, `^kernelsu ` wait in `/proc/modules`,
  `debug version` check, and final `echo 1 > /sys/fs/selinux/enforce`.
- Added `trap 'rm -f .../ksu_stage.sh' 0` in the script in addition to parent
  `ksu_cleanup()`, plus clearer source/version/error logging.
- `ksu_late_load()` now retries `waitpid` on EINTR and returns failure if the
  script exits nonzero or is signalled (previously returned 0 whenever fork
  succeeded).

### main.c
- `probe` resolves the ksud source without writing anything (`env`, `ksud_path`,
  `app-lib`, `app-real`, `apk`, `none`) and reports it; missing manager files do
  not fail the probe (they never did, and fallbacks exist).
- `mode_run` no longer aborts solely because `/data/local/tmp/su_manager_pkg`
  or `/data/local/tmp/ksud_path` is missing; it materializes ksud from the
  manager app before the exploit, logs the chosen source, and proceeds to
  `ksu_write_script()`, which fails on invalid env or write errors.  The staged
  script reports the ksud it actually ends up using after root.
- Signal ignoring (`SIGPIPE`, `SIGINT`, `SIGTERM`), unbuffered stdout,
  completion-file/atexit behavior, modes/help, and all exploit ordering are
  unchanged.  `LPE_POWEROFF` was intentionally not added.

## Macros required from `src/target.h`

Required (no fallback default in `wacom.h`):
- Identity/build: `TARGET_PROFILE`, `TARGET_BUILD_TAG`
- Trace/calibration: `TIMER_BURST`, `TIMER_SITE_STATIC`, `TIMER_SITE_LOW21`,
  `TIMER_ALLOC`
- Symbols: `SYM_INJECT_EVENT`, `SYM_SELINUX_STATE`, `SYM_TP_SYS_EXIT`,
  `SYM_SYSCTL_BOOTID`
- UAF/input_dev offsets: `IDEV_EVBIT`, `IDEV_SWBIT`, `IDEV_SW`, `IDEV_EVENT`,
  `IDEV_GRAB`, `IDEV_EVENT_LOCK`, `IDEV_NUM_VALS`, `IDEV_MAX_VALS`,
  `IDEV_VALS`, `IDEV_HLIST`, `IDEV_INHIBITED`
- input_handle/handler offsets: `IH_OPEN`, `IH_DEV`, `IH_HANDLER`,
  `IHANDLER_EVENT`, `IHANDLER_EVENTS`
- UHID: `UHID_INPUT_DATA`, `UHID_DEV_REQ`, `UHID_DEV_ALLOC`
- Cred: `CRED_UID`, `CRED_CAP_EFFECTIVE`, `CRED_CAP_BSET`
- vr: `TP_FUNCS`, `TI_FLAGS`, `TI_CPU`
- Task scan: `TASK_SITE_LOW21`, `TASK_ALLOC_BYTES`, `TASK_ALLOC_MAX`

Optional but expected to be set by real profiles (defaults in `wacom.h` or
`#if` guarded; should be defined in `target.h` for each kernel):
- `DEV_ALLOC_REQ` (default `1616ULL`), `DEV_ALLOC_SIZE` (default `2048ULL`)
- `CRED_SECUREBITS` (default `0x24U`)
- `SELINUX_WINDOW_BACK` (default `7`), `SELINUX_WINDOW_SYN_ZERO` (default `1`),
  `SELINUX_WINDOW_VIA_CHAIN` (default `0`), `SELINUX_WINDOW_CODE`
  (default `0x0001U`)
- `TARGET_BOUNDS_LO`, `TARGET_BOUNDS_HI` (bounds check enabled only if
  `TARGET_BOUNDS_LO` is defined)

Other macros in `ref/target-6.1.145.h` not referenced by the current sources:
`SYM_UHID_WORKER`, `SYM_INIT_CRED`, `SYM_PER_CPU_OFFSET`, `SYM_RUNQUEUES`,
`SYM_INPUT_DEV_LIST`, `SYM_INIT_TASK`, `SYM_ROOT_USER`, `SYM_INIT_USER_NS`,
`SYM_INIT_UCOUNTS`, `SYM_PANIC_ON_WARN`, `IDEV_ABSBIT`, `IDEV_ABSINFO`,
`UHID_INPUT_BUF`, `UHID_WAITQ`, `UHID_OUTQ`, `UHID_WORKER`, `CRED_EUID`,
`CRED_FSUID`, `CRED_CAP_PERMITTED`, `CRED_SECURITY`, `TS_REAL_CRED`, `TS_CRED`,
`TS_COMM`, `CRED_SITE_LOW21`, `CRED_SITE_STATIC`, `KCFI_HANDLE_EVENTS`,
`KCFI_HANDLER_EVENT`, `KCFI_INJECT_EVENT`, `TARGET_BOUNDS` (unused directly).


## Build fixes (host aarch64-linux-gnu-gcc -Werror)

- `cred.c`: `CRED_REQ_SIZE`/`CRED_ALLOC_SIZE` are now `#ifndef`-guarded and
  come from `target.h` (`0xb0`/`0xc0` on this kernel; the reference hardcoded
  `0xb8` would never match here).
- `main.c`, `util.c`, `uaf.c`: checked/ignored `write()` return values to
  satisfy `_FORTIFY_SOURCE` `warn_unused_result`.
- `uaf.c`: made the `sw_state` 8-byte copy a real 64-bit object (matching
  `unsigned long sw[1]`), and bounded `%s` copies with explicit precision to
  silence format-truncation warnings. No behavior change.
