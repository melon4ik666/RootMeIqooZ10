# Target profile report — `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k`

Deliverable: `target-6.6.127-g74f250df.h` (binary `lpe-g74f250df`, profile tag
`g74f250df`).

This profile targets the kernel shipped in the full OTA
`PD2453_A_16.1.22.0.W10` for the vivo **iQOO Z10 Turbo Pro** (`PD2453`,
`V2453A`). It is a 6.6 kernel and is independent from the two 6.1.145 profiles
of the iQOO Z10 5G: text symbols, allocation call-sites, `struct input_dev`,
`struct cred`, `struct task_struct`, `struct tracepoint` and the SELinux window
all differ from 6.1. It must not be mixed with the 6.1 profiles or with the
PD2507 (Z10 Turbo+) 6.6.127 profile.

## 0. Target identification

| item | value | source |
|---|---|---|
| uts release | `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k` | `init_uts_ns.release` / `linux_banner` inside the Image |
| version banner | `#1 SMP PREEMPT Thu Nov 19 20:38:03 UTC 2026` | `linux_banner` |
| compiler | Android clang 18.0.0 (`+pgo +bolt +lto +mlgo`, LLD 18.0.0) | `linux_banner` |
| OTA | `PD2453_A_16.1.22.0.W10_full.zip` → `payload.bin` (`9,186,196,943` B, sha256 `c39c8186ea2c1adeb9c01004ca30951561cbc3d22988f303f12c767a3e72cc14`) → `boot.img` v4 | `payload_properties.txt`, payload dump |
| Image | raw arm64 `Image`, `36,997,632` B (`kernel_size = 0x2348a00`) | boot header v4 |
| arch / pages | arm64, 4 KiB pages (`CONFIG_ARM64_4K_PAGES=y`, `CONFIG_ARM64_PAGE_SHIFT=12`) | embedded `kernel.config` |
| CFI / KASAN / SLUB | `CONFIG_CFI_CLANG=y`, `CONFIG_RANDSTRUCT_NONE=y`, `CONFIG_KASAN=y` + `KASAN_HW_TAGS=y` (`kasan=off` in DTB), `CONFIG_SLUB=y`, `CONFIG_SLUB_DEBUG=y` (not `SLUB_DEBUG_ON`) | `kernel.config`, `vendor.dtb` |
| BTF / kallsyms | `CONFIG_DEBUG_INFO_BTF=y`, `CONFIG_KALLSYMS_ALL=y` | `kernel.config` |
| `_text` | `0xffffffc080000000` | recovered vmlinux / kallsyms |
| raw Image mapping | file offset `== addr - 0xffffffc080000000` | recovered vmlinux `.kernel` matches the Image |

The ODM SELinux policy used for the QEMU validation is
`odm_root/etc/selinux/precompiled_sepolicy` (policydb v30) extracted from
`odm.img` of the same OTA.

## 1. Address space

All addresses in the profile are **link-time** addresses of this build:

```
_text        = 0xffffffc080000000   _stext = 0xffffffc080010000
_etext       = 0xffffffc0810b0000
_sdata       = 0xffffffc082140000   _edata = 0xffffffc082348a00
__bss_start  = 0xffffffc082349000   __bss_stop = 0xffffffc0823db1d8
_end         = 0xffffffc0823e0000
```

At runtime `trace.c` reads the recorded allocation return address
(`runtime_site`) and computes

```
slide = runtime_site - TIMER_SITE_STATIC
```

and every target is `SYM_X + slide`. `wacom.h:is_writable()` subtracts the
slide before comparing with `TARGET_BOUNDS_LO/HI`
(`0xffffffc082140000 .. 0xffffffc0823db1d8`). Every store target in the profile
falls inside those bounds.

## 2. Symbols (link-time, recovered `nm -n` + raw Image checks)

| macro | address | evidence |
|---|---|---|
| `SYM_UHID_WORKER` | `0xffffffc080c3730c` | `uhid_device_add_worker` |
| `SYM_INJECT_EVENT` | `0xffffffc080adf808` | `input_inject_event`; KCFI `0xf756b983` at `-4` |
| `SYM_SELINUX_STATE` | `0xffffffc08239a170` | `selinux_state` |
| `SYM_INIT_CRED` | `0xffffffc082170670` | `init_cred`; equals `init_task.real_cred`/`cred` pointers |
| `SYM_PER_CPU_OFFSET` | `0xffffffc08214b468` | `__per_cpu_offset` |
| `SYM_RUNQUEUES` | `0xffffffc08212a540` | `runqueues` (informational) |
| `SYM_INPUT_DEV_LIST` | `0xffffffc08229dbe0` | `input_dev_list`; self-linked empty `list_head` |
| `SYM_INIT_TASK` | `0xffffffc08215e080` | `init_task`; `real_cred`@`+0x818` == `cred`@`+0x820` == `init_cred`, `comm`@`+0x830` == `"swapper"` |
| `SYM_ROOT_USER` | `0xffffffc08216f108` | `root_user` |
| `SYM_INIT_USER_NS` | `0xffffffc08216ee78` | `init_user_ns` |
| `SYM_INIT_UCOUNTS` | `0xffffffc082170bd8` | `init_ucounts` |
| `SYM_TP_SYS_EXIT` | `0xffffffc0822f3760` | `__tracepoint_sys_exit`; parse: name → `"sys_exit"`, iterator `__traceiter_sys_exit` (`0xffffffc08001a840`), probestub `0xffffffc08001a8b8`, regfunc `syscall_regfunc` (`0xffffffc0801e2f90`), unregfunc `syscall_unregfunc` (`0xffffffc0801e3064`), funcs = NULL |
| `SYM_PANIC_ON_WARN` | `0xffffffc08214ac0c` | `panic_on_warn` |
| `SYM_SYSCTL_BOOTID` | `0xffffffc0823bb178` | `sysctl_bootid`; its link address occurs once in the Image as `->data` of the `ctl_table` named `"boot_id"` |

Only `SYM_INJECT_EVENT`, `SYM_SELINUX_STATE`, `SYM_SYSCTL_BOOTID` and
`SYM_TP_SYS_EXIT` are dereferenced directly by the exploit; the remaining
symbols are kept for completeness and cross-checking.

Note that relative to the PD2507 6.6.127 build, `__tracepoint_sys_exit` is
shifted by `+0x40`, `uhid_device_add_worker` by `+0xa54` and
`input_inject_event` by `+0xa08`; the data symbols happen to coincide. This is
why the profile is derived from this Image and not copied from the PD2507
header.

## 3. Struct offsets (BTF from this Image)

`struct input_dev` — **sizeof 1632 (`0x660`)**; `input_allocate_device()`
passes `w2 = 0x660` to `kmalloc_trace`.

| macro | value | macro | value |
|---|---|---|---|
| `IDEV_EVBIT` | `0x028` | `IDEV_HLIST` | `0x5e8` |
| `IDEV_SWBIT` | `0x0c8` | `IDEV_NUM_VALS` | `0x608` |
| `IDEV_SW` | `0x1d0` | `IDEV_MAX_VALS` | `0x60c` |
| `IDEV_EVENT` | `0x1f0` | `IDEV_VALS` | `0x610` |
| `IDEV_GRAB` | `0x1f8` | `IDEV_ABSBIT` | `0x098` |
| `IDEV_EVENT_LOCK` | `0x200` | `IDEV_ABSINFO` | `0x158` |
| `IDEV_INHIBITED` | `0x638` | | |

* `input_handle`: `IH_OPEN 0x008`, `IH_DEV 0x018`, `IH_HANDLER 0x020`.
* `input_handler`: `IHANDLER_EVENT 0x008`, `IHANDLER_EVENTS 0x010`.
* `uhid_device`: **sizeof 9264 (`0x2430`)**; `uhid_char_open()` passes
  `w0 = 0x2430` to `kmalloc_large`. `UHID_INPUT_BUF 0x050`,
  `UHID_INPUT_DATA 0x056`, `UHID_WAITQ 0x1170`, `UHID_OUTQ 0x1190`,
  `UHID_WORKER 0x2400`. `uhid_event` is packed (`type@0`, `u@4`),
  `uhid_input2_req.size@0`, `.data@2` → `input_buf + 0x56`.
* `cred`: **sizeof 184 (`0xb8`)**; `prepare_creds()` copies `mov w2, #0xb8`.
  `CRED_UID 0x008`, `CRED_EUID 0x018`, `CRED_FSUID 0x020`,
  `CRED_SECUREBITS 0x028`, `CRED_CAP_PERMITTED 0x038`,
  `CRED_CAP_EFFECTIVE 0x040`, `CRED_CAP_BSET 0x048`, `CRED_SECURITY 0x080`.
* `task_struct`: **sizeof 4800 (`0x12c0`)**; `TS_REAL_CRED 0x818`,
  `TS_CRED 0x820`, `TS_COMM 0x830`.
* `tracepoint`: **sizeof 80 (`0x50`)**; `TP_FUNCS 0x048`
  (`name@0`, `key@8`, `static_call_key@24`, `static_call_tramp@32`,
  `iterator@40`, `probestub@48`, `regfunc@56`, `unregfunc@64`, `funcs@72`).
* `thread_info` at `task_struct + 0`: `TI_FLAGS 0x000`, `TI_CPU 0x028`.
* `selinux_state`: `enforcing@0`, `initialized@1`, `policycap[8]@2`
  (`checkreqprot` is gone in 6.6).
* `skb_shared_info`: 360 bytes (aligned 384); `k_itimer`: 264 (`0x108`).

## 4. Slab geometry

The kernel uses 4 KiB pages with `CONFIG_SLUB=y`, `CONFIG_SLUB_DEBUG=y` (not
`SLUB_DEBUG_ON`), `CONFIG_MEMCG_KMEM=y`, and at runtime `kasan=off`
(`KASAN_HW_TAGS`, no generic redzone).

| object | request | slab alloc | evidence |
|---|---|---|---|
| `input_dev` | 1632 (`0x660`) | 2048 (`kmalloc-2k`) | BTF sizeof + `mov w2,#0x660` in `input_allocate_device` |
| `uhid_device` | 9264 (`0x2430`) | 16384 (order-2) | `mov w0,#0x2430` + `kmalloc_large` in `uhid_char_open` |
| `cred` | 184 (`0xb8`) | 192 (`0xc0`) | BTF; `cred_jar` HWCACHE_ALIGN |
| `task_struct` | 4800 (`0x12c0`) | 4800 | BTF; `arch_task_struct_size` |
| `k_itimer` | 264 (`0x108`) | 264 | BTF / `posix_timers_cache` |

`SPRAY_LEN = 1664` gives `SKB_DATA_ALIGN(1664) + SKB_DATA_ALIGN(360) =
1664 + 384 = 2048`, exactly matching `DEV_ALLOC_SIZE` (`kmalloc-2k`).

`vendor.dtb` contains 13 FDTs for several SoC variants: every variant sets
`kasan=off`; Kera/Tuna also set `cgroup.memory=nokmem,nosocket`; Sun/SunP also
set `slub_debug=-`. The live boot's `/proc/cmdline` and
`/sys/kernel/slab/kmalloc-2k` vs `kmalloc-cg-2k` must be checked on the actual
PD2453 unit before running (the QEMU validation used all three flags:
`kasan=off slub_debug=- cgroup.memory=nokmem,nosocket`).

## 5. Allocation call-sites

Record layout for `kmem:kmalloc`/`kmem_cache_alloc`:
`[i-4] pid, [i] call_site, [i+8] ptr, [i+16] bytes_req, [i+24] bytes_alloc`.

### TIMER — `TIMER_SITE_STATIC = 0xffffffc080198000`, `TIMER_SITE_LOW21 = 0x198000`

`do_timer_create` at `0xffffffc080197f58`; `alloc_posix_timer()` is inlined:

```
ffffffc080197ff0  adrp x20, 0xffffffc08237c000
ffffffc080197ff4  mov  w1, #0xdc0            // GFP_KERNEL|__GFP_ZERO
ffffffc080197ff8  ldr  x0, [x20,#1568]        // posix_timers_cache
ffffffc080197ffc  bl   kmem_cache_alloc
ffffffc080198000  cbz  x0, ...                // recorded return address
```

### CRED — `CRED_SITE_STATIC = 0xffffffc0800e5770`, `CRED_SITE_LOW21 = 0xe5770`

`prepare_creds` at `0xffffffc0800e574c`:

```
ffffffc0800e5760  adrp x8, 0xffffffc082356000
ffffffc0800e5764  mov  w1, #0xcc0
ffffffc0800e5768  ldr  x0, [x8,#1648]         // cred_jar
ffffffc0800e576c  bl   kmem_cache_alloc
ffffffc0800e5770  mov  x19, x0                // recorded return address
...
ffffffc0800e5784  mov  w2, #0xb8              // sizeof(struct cred)
```

### TASK — `TASK_SITE_LOW21 = 0xac790`

`copy_process` at `0xffffffc0800ac650`; `alloc_task_struct_node()` is inlined
(there is no separate `dup_task_struct` symbol in this kallsyms):

```
ffffffc0800ac77c  adrp x27, 0xffffffc082355000
ffffffc0800ac780  mov  w1, #0xcc0
ffffffc0800ac784  mov  w2, w25
ffffffc0800ac788  ldr  x0, [x27,#1944]        // task_struct_cachep
ffffffc0800ac78c  bl   kmem_cache_alloc_node
ffffffc0800ac790  cbz  x0, ...                // recorded return address, low21 0xac790
```

## 6. KCFI hashes (checked at indirect calls in `input_pass_values()`)

| macro | value | type |
|---|---|---|
| `KCFI_INJECT_EVENT` | `0xf756b983` | `input_handler.event` (also at `input_inject_event-4`) |
| `KCFI_HANDLER_EVENT` | `0xc9803d90` | `input_handler.events` (also at `evdev_events-4`) |
| `KCFI_HANDLE_EVENTS` | `0xbc3223e1` | `input_handler.filter` |
| `KCFI_DEV_EVENT` | `0xa094c33b` | `input_dev.event` (informational) |

`KCFI_INJECT_EVENT` is the one placed into the fake handler's `event` slot so
the KCFI check at the `blr` accepts `input_inject_event`.

## 7. SELinux window

On 6.6 `selinux_state` is `enforcing@0, initialized@1, policycap[8]@2` (no
`checkreqprot`). `security_sid_to_context_core()` tests bit 0 of
`initialized`, so the old 6.1 "switch" word (`0x0e`) leaves the policy looking
unloaded. The 6.6 profile uses the EV_PWR chain path:

```
SELINUX_WINDOW_BACK      1
SELINUX_WINDOW_SYN_ZERO  0
SELINUX_WINDOW_VIA_CHAIN 1
SELINUX_WINDOW_CODE      0x0001
```

The chain writes `16 00 01 00 00 00 00 00` at `selinux_state - 1`: the leading
`0x16` lands in the padding byte after a 4-byte spinlock, `enforcing = 0`,
`initialized = 1` (the exact bool value), and `policycap[]` is zeroed. In QEMU
the child then reports `selinux=Permissive`, `uid=0 euid=0` and full
`CapEff=000001ffffffffff`.

## 8. Validation

QEMU (`qemu-system-aarch64`, 4K pages, the real PD2453 Image, the extracted ODM
SELinux policy, `APPEND` with `kasan=off slub_debug=- cgroup.memory=nokmem,nosocket`):

* `probe`: READY, `uid/euid 2000/2000`, `u:r:shell:s0`, UHID ok, tracefs ok,
  ring 7 KB, exact profile accepted.
* `leak --cpu 0`: `timers=512`, runtime site found, slide computed.
* `write`: `boot_id` oracle confirmed a changed `boot_id` on attempt 1.
* `run` (`KSUD_MODE=plain`): cred and task scan succeeded, caps patched,
  SELinux permissive window opened, child `uid=0 euid=0`,
  `CapEff=000001ffffffffff`, `ksud late-load` accepted; with no module
  loaded the module-live step aborts as expected in plain mode.
* `run` (`KSUD_MODE=daemon-dummy`, lab-only 6.6.127 module stub): the 6.1
  lab dummy module was re-targeted for this build (vermagic
  `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k SMP preempt
  mod_unload modversions aarch64`, `module_layout` CRC `0x4e276f37`,
  `_printk` CRC `0x92997ed8`, `struct module` size `0x600` with
  `init`/`exit` at `0x188`/`0x5b8`). Full chain passes: `dummy insmod rc=0`,
  `kernelsu 12288 0 - Live`, `kernelsu: loading out-of-tree module taints
  kernel`, `lpe-kernelsu-dummy: loaded, uid=0`, `[ksu] module live`,
  `debug_version=Kernel Version: 1`, `modules_final=1`,
  `enforce=Enforcing`, `worker exit=0`, `child exit=0`.

Live device confirmation (2026-12-19, iQOO Z10 Turbo Pro PD2453, firmware
PD2453_A_16.1.22.0.W10, APK v1.6 built from this tree): the launcher matched
profile `g74f250df` by exact `uname -r`, installed `lpe-g74f250df`
(652312 B, sha256 OK), and `lpe run` completed with child `uid=0 euid=0`,
full caps, SELinux permissive window, `ksud=/data/adb/ksud` (`ksud
4.2.0-rc2-12-g487b32da (uapi: 4)`), `[ksu] late-load rc=0`, `[ksu] module
live`, `debug_version=Kernel Version: 35156`, `modules_final=1`,
`enforce=Enforcing`, worker/child `exit=0` in 6.2 s, and post-run `uid=2000`,
`ksu=1`, `enforce=1`. The friend's phone had no manager APK installed
(`ksu: manager apk not found for me.weishu.kernelsu`); the standard
`/data/adb/ksud` path was used successfully instead. `/proc/cmdline` flags
and the slab cache layout were not captured in this log, but the end-to-end
UHID reclaim oracle and `write`/`run` chain passed on the device.

## 9. Live-device checklist

1. `adb shell uname -r` must be exactly
   `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k` (the binary uses
   `strcmp`, including the `-4k` suffix).
2. `cat /proc/cmdline`: confirm `kasan=off`, `slub_debug=-` (Sun/SunP) and
   preferably `cgroup.memory=nokmem,nosocket` (Kera/Tuna).
3. Check `/sys/kernel/slab/kmalloc-2k` exists (and whether `kmalloc-cg-2k` is
   used); the UHID reclaim oracle in `write`/`run` is the end-to-end check.
4. Run through the APK (Shizuku ADB mode, uid 2000) or push
   `./build.sh lpe-g74f250df target-6.6.127-g74f250df.h` as
   `/data/local/tmp/lpe/lpe`.
5. A 6.6-compatible `ksud` is required for `late-load` — either already at
   `/data/adb/ksud` or extractable from a KernelSU-family manager APK; the
   exploit itself only delivers the `uid=0` cred and permissive window.
