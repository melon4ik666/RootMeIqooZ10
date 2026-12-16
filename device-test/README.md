# Phone test — wacom-native port (lpe2)

The phone currently has KSU loaded from the **old** `phone_evdev` binary on
this boot. For a clean result do a **cold reboot** first, then one full run.
Do not re-run `write`/`run` on the same boot.

## 0. Push (host)

```sh
cd device-test
./00-push.sh
```

Expected `lpe` hash:

```
128042b1f405774f45977e3d36e3b378aeccbd6fc27ca57a6b39b66cbe0b442c  lpe
```

## 1. Preflight (phone, normal adb shell, uid 2000)

```sh
adb shell sh /data/local/tmp/lpe/01-check.sh
```

Must pass: uid 2000, `u:r:shell:s0`, enforcing=1, groups 3011/3012, kernel
`6.1.145-android14-11-g74d1702dab4d-ab14669069`, `/dev/uhid` rw, tracefs
`rss_stat/{enable,trigger}` and `trace*` rw, `trace_pipe_raw` readable,
`cgroup.memory=nokmem,nosocket`, `kasan=off`, binary hash.

`kernelsu is already loaded` is a warning for `probe`/`leak`; for `run` it is
fatal until a cold reboot.

## 2. Read-only probe and KASLR leak

```sh
adb shell sh /data/local/tmp/lpe/02-run.sh probe
adb shell sh /data/local/tmp/lpe/02-run.sh leak
```

- `probe` → `[result] READY (environment)`
- `leak` → `[+] tracefs: timers=512 site=...`, `[+] slide=...` (2 MiB aligned)

Neither writes kernel memory and neither creates UHID devices.

## 3. One oracle-checked write (`write`)

Recommended only on a fresh cold boot:

```sh
adb shell sh /data/local/tmp/lpe/02-run.sh write
```

Expected:

```
[*] verify: boot_id=<uuid> target=... shape=switch
[*] uaf: 3 input_dev candidate(s), touch node /dev/input/eventN
[+] verify: attempt 1 boot_id=05000e00-... (changed)
```

This proves the UAF + spray + store primitive before touching credentials.
A miss prints `store not confirmed` and exits without firing a second time.

## 4. Full run (`run`, one per boot)

Cold reboot, unlock once, then:

```sh
adb shell sh /data/local/tmp/lpe/02-run.sh run
```

`lpe` resolves ksud itself, in this order: explicit `LPE_KSUD`, the first line
of `ksud_path` (absent on this phone), then the manager app —
`lib/arm64/libksud.so` when it is a real ELF, `lib/arm64/libksud_real.so`, or
the pristine `lib/arm64-v8a/libksud.so` entry extracted from `base.apk` with
`unzip -p`. The antimagica shim (any file containing `libksud_real`) and
zero-sized/zero-filled files are rejected. The winner is staged as
`/data/local/tmp/.ksud_app` (0755) and baked into the stage script; after root
the script can still fall back to `/data/adb/ksud`, `/data/adb/ksu/bin/ksud`
and `/system/bin/ksud`. `/data/local/tmp/ksud` is no longer used implicitly.

The log shows which source won, together with the version line:

```
[ksu] ksud baked: /data/local/tmp/.ksud_app
[ksu] ksud=/data/local/tmp/.ksud_app version=3.3.2 (uapi: 7)
```

Success criteria:

```
[+] cred: child=... cred=... task=... site_low=0xe4e10 recs=1
[+] chain: full cap_bset staged
[+] selinux: permissive window open
[+] child report uid=0 euid=0
[ksu] ksud baked: /data/local/tmp/.ksud_app
[ksu] ksud=/data/local/tmp/.ksud_app version=3.3.2 (uapi: 7)
[ksu] capbnd=000001ffffffffff capeff=000001ffffffffff
[ksu] module live
[ksu] debug_version=Kernel Version: ...
[ksu] enforce=Enforcing
[ksu] done
[+] ksu: worker exit=0
[+] child exit=0
=== lpe exit rc=0 ===
kernelsu: live
clean: no leftover lpe process
clean: no virtual wacom-pair input device
```

Then verify from the phone/ADB:

```sh
adb shell su -c id
# uid=0(root) ... CapEff=000001ffffffffff
adb shell su -c 'cat /sys/fs/selinux/enforce'   # 1
adb shell 'grep ^kernelsu /proc/modules'
```

If `run` aborts before `ksu` with `store not confirmed`, `reclaim not
confirmed`, `cred scan failed`, or `chain not confirmed`, stop. Do not retry
on the same boot; reboot and collect the log.

## 5. Soft-reboot regression checks

After the full run, do the same boot-survival matrix used for GhostLock /
wacom-native:

1. two soft reboots with modules disabled;
2. one soft reboot with Vector enabled;
3. after each: `boot_completed=1`, audioserver/audio HAL alive, no tombstone
   spike, no `corrupted preempt_count`, no Oops/WARNING in kmsg.

The old `phone_evdev` failure mode was dozens of orphaned children holding
uhid fds, so a soft reboot had to destroy a huge batch of HID devices. This
port has one child and destroys each UHID pair right after its store; the
post-run checks above must stay clean before soft-reboot testing.

## Logs

Device: `/data/local/tmp/lpe/logs/run-*.log` and `last-run.log`.
Host: `./03-run-from-host.sh` pulls them into `device-test/logs/device/`.

If the device reboots during the run, capture kmsg externally if possible
(`adb shell su -c dmesg` may be unavailable); otherwise the `run-*.log` tail
shows the last confirmed stage. Collect:

- the last `run-*.log`;
- `adb shell getprop sys.boot_completed` after reboot;
- `/proc/last_kmsg` if the kernel exposes it;
- whether `kernelsu` is in `/proc/modules` after reboot.

## Environment knobs

| var | default | meaning |
|---|---|---|
| `SPRAY` | binary default 4096 | skb spray count |
| `CPU` | binary default 0 | calibration CPU |
| `LPE_KSUD` | (unset) | explicit ksud path; overrides app/`base.apk` resolution |
| `LPE_PKG` | `me.weishu.kernelsu` | manager package |
| `ALLOW_KSU_LOADED` | 0 | permit `run` when KSU is already loaded |
| `ALLOW_SECOND` | 0 | ignore one-run-per-boot |
| `LOG` | 1 | write a device log |

## Cleanup

```sh
adb shell sh /data/local/tmp/lpe/04-cleanup.sh
```

Removes a stale `ksu_stage.sh` or staged `.ksud_app` and reports leftover
UHID devices/processes. It deliberately does **not** clear `.last-run-boot`;
reboot changes boot_id.
