# Target profile report — `6.1.145-android14-11-g0f62335d867d-ab16017550`

Deliverable: `target-6.1.145-g0f62335d.h`

This profile targets the kernel shipped in the full OTA
`PD2456CF_EX_A_16.1.18.0.W30_full.zip` (build date 2026-08-04; boot header v4,
kernel size `0x21faa00` = 35,629,568 bytes). The other iQOO Z10 kernel
`6.1.145-android14-11-g74d1702dab4d-ab14669069` keeps its own separate profile
(`target-6.1.145-g74d1702.h`). The two builds have different text addresses,
different allocation call-sites and shifted link-time data.

## 0. Target identification

| item | value | source |
|---|---|---|
| uts release | `6.1.145-android14-11-g0f62335d867d-ab16017550` | `strings`/kernel banner inside `Image` |
| arch / pages | arm64, 4 KiB (`CONFIG_ARM64_4K_PAGES=y`) | embedded `kernel.config` |
| KASAN at runtime | off (`kasan=off` on vendor_boot cmdline; `CONFIG_KASAN_HW_TAGS=y` built-in) | `vendor_boot.img` bootconfig/cmdline |
| SLUB debug | `slub_debug=-` on vendor_boot cmdline | `vendor_boot.img` |
| CFI | `CONFIG_CFI_CLANG=y` | `kernel.config`, KCFI hashes below |
| SELinux | enforcing, entered as `u:r:shell:s0` (uid 2000) | same launcher/device model as old profile |
| `_text` | `0xffffffc008000000` | recovered vmlinux / kallsyms |
| raw Image mapping | `file_offset == addr - 0xffffffc008000000` | `Image` bytes match `vmlinux.new` `.kernel` at file offset `0x1c0` |

The new kernel's `.data`/`.bss` is shifted by `+0x10000` relative to the old
`g74d1702` build: `_sdata` is `0xffffffc00a000000` (old link
`0xffffffc009ff0000`), `__bss_stop` is `0xffffffc00a299938` (old link
`0xffffffc00a289938`). Every text/data address in the new profile was derived
from this `Image`; do not mix values between the two profiles.

## 1. Address space

Unlike the old profile, which stores addresses in the address space of one
observed boot (`_text = 0xffffffef43e00000`, slide `0x2f3be00000`), the new
profile stores **link-time addresses** directly:

```
_text            = 0xffffffc008000000
TIMER_SITE_STATIC = 0xffffffc008192448
```

At runtime `trace.c` finds the timer allocation's recorded return address
(`runtime_site`) and computes

```
slide = runtime_site - TIMER_SITE_STATIC
```

which is the actual KASLR slide for the running boot. All `SYM_*` targets are
then `SYM_X + slide`, and `wacom.h:is_writable(target, slide)` subtracts the
slide before comparing with the link-time `TARGET_BOUNDS_LO/HI`. This is
internally consistent and remains correct for any 2 MiB-aligned slide.

## 2. Symbols (link-time, from recovered kallsyms `nm -n vmlinux.new`)

| macro | address | evidence |
|---|---|---|
| `SYM_UHID_WORKER` | `0xffffffc008bd3ebc` | `uhid_device_add_worker`; Image at offset `0xbd3ebc` starts `paciasp` (`3f 23 03 d5`) |
| `SYM_INJECT_EVENT` | `0xffffffc008a78038` | `input_inject_event`; KCFI hash at `-4` is `0xf756b983` |
| `SYM_SELINUX_STATE` | `0xffffffc00a259400` | kallsyms `selinux_state` |
| `SYM_INIT_CRED` | `0xffffffc00a031a68` | kallsyms; equals `init_task.real_cred`/`cred` pointers |
| `SYM_PER_CPU_OFFSET` | `0xffffffc00a00b650` | kallsyms `__per_cpu_offset` |
| `SYM_RUNQUEUES` | `0xffffffc009fef600` | kallsyms `runqueues` (informational) |
| `SYM_INPUT_DEV_LIST` | `0xffffffc00a15c790` | kallsyms; list head points to itself (`next == prev == symbol`) |
| `SYM_INIT_TASK` | `0xffffffc00a01f600` | kallsyms; `comm` at `+0x848` is `"swapper"` |
| `SYM_ROOT_USER` | `0xffffffc00a030740` | kallsyms `root_user` |
| `SYM_INIT_USER_NS` | `0xffffffc00a0304b0` | kallsyms `init_user_ns` |
| `SYM_INIT_UCOUNTS` | `0xffffffc00a031fc8` | kallsyms `init_ucounts` |
| `SYM_TP_SYS_EXIT` | `0xffffffc00a1b10a0` | kallsyms; struct parse: `name -> "sys_exit"`, iterator/regfunc/unregfunc resolve to text, `funcs = NULL` |
| `SYM_PANIC_ON_WARN` | `0xffffffc00a00ae08` | kallsyms `panic_on_warn` |
| `SYM_SYSCTL_BOOTID` | `0xffffffc00a27a498` | kallsyms `sysctl_bootid`; link address occurs once in Image as `->data` of `ctl_table` named `"boot_id"` |

Data-layout sanity checks against the raw Image:

* `init_task+0x830` and `init_task+0x838` both contain
  `0xffffffc00a031a68` (`init_cred`); `init_task+0x848` contains `swapper`.
* `input_dev_list` is an empty self-linked `list_head`.
* `__tracepoint_sys_exit` parses with `name = "sys_exit"`, text
  `iterator/regfunc/unregfunc`, `funcs = 0`.
* `sysctl_bootid` address occurs exactly once (the `boot_id` ctl_table data
  pointer).

The only symbols used directly by the exploit are `SYM_SYSCTL_BOOTID`
(`main.c`), `SYM_SELINUX_STATE` (`selinux.c`), `SYM_INJECT_EVENT` (`uaf.c`) and
`SYM_TP_SYS_EXIT` (`vr.c`).

## 3. Struct offsets (BTF from the new Image)

`struct input_dev` — **sizeof 1608 (0x648)**, confirmed by
`input_allocate_device()`: `mov w2, #0x648` before `bl kmalloc_trace`.

| macro | value | macro | value |
|---|---|---|---|
| `IDEV_EVBIT` | `0x028` | `IDEV_HLIST` | `0x5d0` |
| `IDEV_SWBIT` | `0x0c8` | `IDEV_NUM_VALS` | `0x5f0` |
| `IDEV_SW` | `0x1d0` | `IDEV_MAX_VALS` | `0x5f4` |
| `IDEV_EVENT` | `0x1f0` | `IDEV_VALS` | `0x5f8` |
| `IDEV_GRAB` | `0x1f8` | `IDEV_ABSBIT` | `0x098` |
| `IDEV_EVENT_LOCK` | `0x200` | `IDEV_ABSINFO` | `0x158` |
| `IDEV_INHIBITED` | `0x620` | | |

These match the old `g74d1702` profile exactly (one qword smaller than the
reference header from `h_list` onward).

Other structures (all unchanged from the old profile):

* `input_handle`: `IH_OPEN 0x008`, `IH_DEV 0x018`, `IH_HANDLER 0x020`
  (sizeof 80).
* `input_handler`: `IHANDLER_EVENT 0x008`, `IHANDLER_EVENTS 0x010`
  (sizeof 128).
* `uhid_device`: sizeof 9264 (`0x2430`, confirmed by `uhid_char_open()`:
  `mov w0, #0x2430`); `UHID_INPUT_BUF 0x050`, `UHID_INPUT_DATA 0x056`,
  `UHID_WAITQ 0x1170`, `UHID_OUTQ 0x1190`, `UHID_WORKER 0x2400`.
  `uhid_event` is packed (`type@0`, `u@4`), `uhid_input2_req.size@0`,
  `.data@2` -> `input_buf + 0x56`.
* `cred`: sizeof 176 (`0xb0`; `prepare_creds` copies `mov w2, #0xb0`);
  `CRED_UID 0x004`, `CRED_EUID 0x014`, `CRED_FSUID 0x01c`,
  `CRED_CAP_PERMITTED 0x030`, `CRED_CAP_EFFECTIVE 0x038`,
  `CRED_CAP_BSET 0x040`, `CRED_SECURITY 0x078`, `CRED_SECUREBITS 0x024`.
* `task_struct`: sizeof 4800 (`0x12c0`); `TS_REAL_CRED 0x830`,
  `TS_CRED 0x838`, `TS_COMM 0x848` (also proven by `init_task` contents).
* `tracepoint`: `TP_FUNCS 0x040`.
* `thread_info`: `TI_FLAGS 0x000`, `TI_CPU 0x028` (same layout: flags@0,
  ttbr0@8, preempt_count@16, scs_base@24, scs_sp@32, cpu@40).
* `selinux_state`: `enforcing@0`, `checkreqprot@1`, `initialized@2`, so the
  existing 6.1 zero-word window at `state-7` still clears only `enforcing`.
* `skb_shared_info`: 344 bytes; `k_itimer`: 264 (`0x108`).

## 4. Allocation sizes / slab keys

The OTA `vendor_boot.img` command line contains `kasan=off`, `slub_debug=-`,
`cgroup.memory=nokmem,nosocket`, and the embedded config has
`CONFIG_ARM64_4K_PAGES=y`, `CONFIG_SLUB=y`, `CONFIG_KASAN_HW_TAGS=y` (no
generic redzone), so the same object/slab geometry as the old live device
applies:

| object | request | slab alloc | evidence |
|---|---|---|---|
| `input_dev` | 1608 | 2048 (`kmalloc-2k`) | BTF sizeof + `mov w2,#0x648` in `input_allocate_device` |
| `uhid_device` | 9264 | 16384 | `mov w0,#0x2430` + `kmalloc_large` in `uhid_char_open`; 4 KiB pages |
| `cred` | 176 (`0xb0`) | 192 (`0xc0`) | `cred_init`: `mov w1,#0xb0`, `SLAB_HWCACHE_ALIGN` (64 B) |
| `task_struct` | 4800 (`0x12c0`) | 4800 | `fork_init`: `kmem_cache_create_usercopy(..., 0x12c0, 0x40, ...)` |
| `k_itimer` | 264 (`0x108`) | 264 | BTF sizeof; `posix_timers_cache` |

`SPRAY_LEN 1664` still yields `SKB_DATA_ALIGN(1664) +
SKB_DATA_ALIGN(344) = 1664 + 384 = 2048`, matching `DEV_ALLOC_SIZE`.
`uhid_device` goes through the page allocator and produces
`req=9264 / alloc=16384`.

## 5. Allocation call-sites

Record layout (`include/trace/events/kmem.h`): `[i-4] pid, [i] call_site,
[i+8] ptr, [i+16] bytes_req, [i+24] bytes_alloc`.

### TIMER — `TIMER_SITE_STATIC = 0xffffffc008192448`, LOW21 `0x192448`

`do_timer_create` at `0xffffffc0081923a0`; `alloc_posix_timer()` is inlined and
there is one `kmem_cache_alloc` for `posix_timers_cache` in the function:

```
ffffffc008192438  adrp x20, 0xffffffc00a22c000
ffffffc00819243c  mov  w1, #0xdc0            // GFP_KERNEL|__GFP_ZERO
ffffffc008192440  ldr  x0, [x20,#3232]
ffffffc008192444  bl   kmem_cache_alloc
ffffffc008192448  cbz  x0, ...               // return address recorded
```

### TASK — `TASK_SITE_LOW21 = 0xab868`

`dup_task_struct` at `0xffffffc0080ab814`; `alloc_task_struct_node()` is inlined:

```
ffffffc0080ab858  mov  w1, #0xcc0
ffffffc0080ab85c  mov  w2, w21
ffffffc0080ab860  ldr  x0, [x25,#1560]       // task_struct_cachep
ffffffc0080ab864  bl   kmem_cache_alloc_node
ffffffc0080ab868  mov  x19, x0               // return address recorded
```

### CRED — `CRED_SITE_STATIC = 0xffffffc0080e462c`, LOW21 `0xe462c`

`prepare_creds` at `0xffffffc0080e4608`:

```
ffffffc0080e4620  mov  w1, #0xcc0
ffffffc0080e4624  ldr  x0, [x8,#1072]        // cred_jar
ffffffc0080e4628  bl   kmem_cache_alloc
ffffffc0080e462c  mov  x19, x0               // site (informational; cred.c
ffffffc0080e4640  mov  w2, #0xb0              //  filters on sizes only)
```

## 6. KCFI hashes (read at function entry - 4 in the Image)

| macro | value | location |
|---|---|---|
| `KCFI_INJECT_EVENT` | `0xf756b983` | `input_inject_event-4` |
| `KCFI_HANDLER_EVENT` | `0xc9803d90` | `evdev_events-4` |
| `KCFI_HANDLE_EVENTS` | `0xe968c5ef` | `input_handle_event-4` |

`KCFI_INJECT_EVENT` matches the `handler->event` type, which is what the fake
`input_handler` in `uaf.c` needs.

## 7. Writable bounds

Link-time from recovered kallsyms:

```
__per_cpu_start  0xffffffc009fdc000   __per_cpu_end  0xffffffc009ff0d28
_sdata           0xffffffc00a000000
_edata           0xffffffc00a1faa00
__bss_start      0xffffffc00a1fb000
__bss_stop       0xffffffc00a299938
_end             0xffffffc00a2a0000
```

`TARGET_BOUNDS_LO = _sdata = 0xffffffc00a000000`,
`TARGET_BOUNDS_HI = __bss_stop = 0xffffffc00a299938`. All store targets
(`sysctl_bootid`, `selinux_state - 7`, `__tracepoint_sys_exit`, `panic_on_warn`)
fall inside this window.

## 8. Differences from the old `g74d1702` profile

| item | old `g74d1702` | new `g0f62335d` |
|---|---|---|
| `TARGET_PROFILE` | `...g74d1702dab4d-ab14669069` | `...g0f62335d867d-ab16017550` |
| address space in header | reference-boot runtime (`0xffffffef...`) | link-time (`0xffffffc0...`) |
| `_text` / `_sdata` link | `0xffffffc008000000` / `0xffffffc009ff0000` | `0xffffffc008000000` / `0xffffffc00a000000` |
| `TIMER_SITE_STATIC` | link `0xffffffc008192b1c` | `0xffffffc008192448` |
| `TASK_SITE_LOW21` | `0xac044` | `0xab868` |
| `CRED_SITE_STATIC` | link `0xffffffc0080e4e10` | `0xffffffc0080e462c` |
| `SYM_INJECT_EVENT` | link `0xffffffc008a7852c` | `0xffffffc008a78038` |
| `SYM_SELINUX_STATE` | link `0xffffffc00a249400` | `0xffffffc00a259400` |
| `SYM_SYSCTL_BOOTID` | link `0xffffffc00a26a498` | `0xffffffc00a27a498` |
| `TARGET_BOUNDS_LO/HI` | link `0xffffffc009ff0000` / `0xffffffc00a289938` | `0xffffffc00a000000` / `0xffffffc00a299938` |
| uname check | `strstr` full build tag | `strcmp` exact full release (`TARGET_EXACT_RELEASE`) |

All struct offsets, object sizes, slab keys, KCFI hashes, SELinux window
constants and `SPRAY_LEN` are identical between the two builds.

## 9. Verification status and caveats

* Verified from the Image: symbols, BTF offsets, allocation call-sites,
  KCFI hashes, data-object contents and writable bounds.
* Verified in QEMU with the new OTA `Image` and SELinux policy:
  - `probe` reports `READY (environment)`;
  - `leak --cpu 0` calibrates a 2 MiB-aligned slide from timer call-site
    `0xffffff...b92448` (`TIMER_SITE_STATIC + slide`);
  - `write` reclaims the freed `input_dev` and changes `boot_id` at
    `SYM_SYSCTL_BOOTID + slide`;
  - `run` reaches `uid=0`, full capabilities, the SELinux permissive window,
    materializes `ksud` from the manager app and reports `child exit=0` with
    the lab dummy kernel module live. `KSUD_MODE=daemon-dummy` succeeds;
    `KSUD_MODE=plain` is the negative path (`module not live`, `child exit=4`)
    as expected. The old phone `kernelsu-phone.ko` does not load on this build
    (KernelSU ABI symbols differ), so a real manager module is still needed for
    a device run.
* Negative gate: on the old `g74d1702` kernel, the new binary refuses `leak`
  with `kernel ...g74d1702... does not match profile ...g0f62335d...` and exit
  code 2 (the launcher also refuses unsupported kernels before extraction).
* Not yet verified on a live boot of this new kernel (the update has not been
  installed on the device). QEMU tests exercise the exploit logic against the
  new Image, but they cannot replace a real-device smoke test.
* The profile must not be used on any other release string; `main.c` uses exact
  `strcmp(u.release, TARGET_PROFILE)` when `TARGET_EXACT_RELEASE` is defined.
