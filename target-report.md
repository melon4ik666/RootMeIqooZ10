# Target profile report — `6.1.145-android14-11-g74d1702dab4d-ab14669069`

Deliverable: `target-6.1.145-g74d1702.h`

Everything below was derived, not guessed, and each value is tagged with the
evidence used. Where a value could not be proven it is marked **UNVERIFIED**.

---

## 0. Target identification

| item | value | source |
|---|---|---|
| uts release | `6.1.145-android14-11-g74d1702dab4d-ab14669069` | `/proc/1/root/proc/sys/kernel/osrelease` |
| arch / pages | arm64, 4 KiB | config, slab sizes |
| KASAN | **off at runtime** (`kasan=off` on cmdline) | `/proc/1/root/proc/cmdline` |
| SELinux | enforcing (`/sys/fs/selinux/enforce` = 1) | live read |
| boot_id | `e3f1a562-…` (so `main.c` picks the `switch` shape, not `zero`) | live read |
| kallsyms `_text` | `0xffffffef43e00000` (2 MiB aligned) | `phone.kallsyms` head |
| link-time base | `0xffffffc008000000` | Image contents (see §1) |
| observed slide | `0x2f3be00000` | `_text − link base` |

---

## 1. Address space, and why the Image could be disassembled

`phone.kallsyms` was taken from a boot whose `_text` is `0xffffffef43e00000`.
The raw `phone-Image` is the same build **not** relocated: every pointer stored
in its data is `0xffffffc0xxxxxxxx`, i.e. link-time, base `0xffffffc008000000`.
So `slide_observed = 0xffffffef43e00000 - 0xffffffc008000000 = 0x2f3be00000`
and **`file_offset == symbol_offset_from_that_base`**, for text *and* data:

* `do_timer_create` @ `0xffffffef43f92a74` → offset `0x192a74`, and the code at
  that file offset really is `paciasp; sub sp,sp,#0xa0; …` of `do_timer_create`.
* `init_task+0x830/0x838` hold `0xffffffc00a021a68` = link `init_cred`
  (phone `init_cred` = `0xffffffef45e21a68`), `init_task+0x848` = `"swapper"`.
* `__tracepoint_sys_exit` @ `0xffffffef45fa1020` parses as a valid
  `struct tracepoint`: `name → "sys_exit"`, `iterator → __traceiter_sys_exit`,
  `regfunc/unregfunc → syscall_regfunc/syscall_unregfunc`, `funcs = NULL`.
* `input_dev_list` @ `0xffffffef45f4c790` holds a self-pointer (empty list).
* The link address of `sysctl_bootid` occurs exactly once in the Image, as the
  `->data` of a `ctl_table` whose `procname` is `"boot_id"`.

The header therefore keeps **`/proc/kallsyms` absolute values** (as allowed by
the task) and every `LINK_*` comment is the same symbol under
`0xffffffc008000000`; `TIMER_SITE_STATIC` uses the same base, so
`slide = runtime_site − TIMER_SITE_STATIC` and `SYM_X + slide` are consistent.

> Note: the Image is a PE/EFI-style container (MZ + `ARM\x64` header, 2 sections).
> Reading it with `objdump -b binary` needs no offset fix-up beyond
> `offset = addr − 0xffffffef43e00000`; the PE `.text` VA is `0x10000` but the
> first `0x10000` bytes are the header, so the mapping stays identity.

---

## 2. Exported symbols (all `runtime = link + 0x2f3be00000`)

| macro | value | link | evidence |
|---|---|---|---|
| `SYM_UHID_WORKER` | `0xffffffef449d4220` | `…c008bd4220` | kallsyms `uhid_device_add_worker`; entry is `paciasp; stp x29,x30,[sp,#-24]!` in Image |
| `SYM_INJECT_EVENT` | `0xffffffef4487852c` | `…c008a7852c` | `input_inject_event`; KCFI hash at `−4` is `0xf756b983` = the `handler->event` type (proves both the entry and the CFI compatibility) |
| `SYM_SELINUX_STATE` | `0xffffffef46049400` | `…c00a249400` | kallsyms `B selinux_state`; independent proof: `adrp x0,0x…49000; add x0,x0,#0x400` at `0xffffffef443fedac` |
| `SYM_INIT_CRED` | `0xffffffef45e21a68` | `…c00a021a68` | kallsyms; also the pointer stored in `init_task.real_cred` |
| `SYM_PER_CPU_OFFSET` | `0xffffffef45dfb650` | `…c009ffb650` | kallsyms `__per_cpu_offset` |
| `SYM_RUNQUEUES` | `0xffffffef45ddf600` | `…c009fdf600` | kallsyms `runqueues`; matches `PH_RUNQUEUES 0x1fdf600` in `lpe/phone_evdev.c` |
| `SYM_INPUT_DEV_LIST` | `0xffffffef45f4c790` | `…c00a14c790` | kallsyms + self-pointer check |
| `SYM_INIT_TASK` | `0xffffffef45e0f600` | `…c00a00f600` | kallsyms + `comm == "swapper"` |
| `SYM_ROOT_USER` | `0xffffffef45e20740` | `…c00a020740` | kallsyms |
| `SYM_INIT_USER_NS` | `0xffffffef45e204b0` | `…c00a0204b0` | kallsyms |
| `SYM_INIT_UCOUNTS` | `0xffffffef45e21fc8` | `…c00a021fc8` | kallsyms |
| `SYM_TP_SYS_EXIT` | `0xffffffef45fa1020` | `…c00a1a1020` | kallsyms `__tracepoint_sys_exit` + struct parse above |
| `SYM_PANIC_ON_WARN` | `0xffffffef45dfae08` | `…c009ffae08` | kallsyms `D panic_on_warn` (Image: 0) |
| `SYM_SYSCTL_BOOTID` | `0xffffffef4606a498` | `…c00a26a498` | kallsyms `b`; also the `boot_id` ctl_table `->data` |

Only four of these are actually referenced by the sources:
`SYM_SYSCTL_BOOTID` (main.c), `SYM_SELINUX_STATE` (selinux.c),
`SYM_INJECT_EVENT` (uaf.c), `SYM_TP_SYS_EXIT` (vr.c). The rest are parity
definitions and are harmless.

---

## 3. Struct offsets — `pahole -C <s> /root/device.btf`

### `struct input_dev` — **sizeof 1608 (0x648)**, not 1616
The size is independently confirmed by the immediate in
`input_allocate_device()`: `mov w2, #0x648` before `bl kmalloc_trace`.

| macro | phone | ref 6.1.145 | note |
|---|---|---|---|
| `IDEV_EVBIT` | 0x028 | 0x028 | |
| `IDEV_SWBIT` | 0x0c8 | 0x0c8 | |
| `IDEV_SW` | 0x1d0 | 0x1d0 | |
| `IDEV_EVENT` | 0x1f0 | 0x1f0 | |
| `IDEV_GRAB` | 0x1f8 | 0x1f8 | |
| `IDEV_EVENT_LOCK` | 0x200 | 0x200 | |
| `IDEV_HLIST` | **0x5d0** | 0x5d8 | `h_list` |
| `IDEV_NUM_VALS` | **0x5f0** | 0x5f8 | |
| `IDEV_MAX_VALS` | **0x5f4** | 0x5fc | |
| `IDEV_VALS` | **0x5f8** | 0x600 | |
| `IDEV_ABSBIT` | 0x098 | 0x098 | |
| `IDEV_ABSINFO` | 0x158 | 0x158 | |
| `IDEV_INHIBITED` | **0x620** | 0x628 | |

All match `phone_evdev.c`’s `DEV_*` block exactly (`DEV_INHIBITED 0x620`,
`DEV_NUM_VALS 0x5f0`, `DEV_VALS 0x5f8`, `DEV_TIMESTAMP 0x608` = BTF
`timestamp[3]@1544`) — an independent confirmation from the older exploit.

`input_handle`: `IH_OPEN 0x8`, `IH_DEV 0x18`, `IH_HANDLER 0x20` (sizeof 80).
`input_handler`: `IHANDLER_EVENT 0x8`, `IHANDLER_EVENTS 0x10` (sizeof 128).
Both identical to the reference and to `phone_evdev.c` (`HANDLE_DEV 0x18`,
`HANDLE_HANDLER 0x20`, `HANDLER_EVENTS 0x10`).

### `struct uhid_device` — **sizeof 9264 (0x2430)**
Confirmed by `uhid_char_open()`: `mov w0, #0x2430`.
`UHID_INPUT_BUF 0x050`, `UHID_WAITQ 0x1170`, `UHID_OUTQ 0x1190`,
`UHID_WORKER 0x2400` — identical to the reference.
`UHID_INPUT_DATA 0x056`: `uhid_event` is packed (`type@0`, `u@4`), and
`uhid_input2_req` is `{ __u16 size; __u8 data[4096]; }`, so
`input_buf + 4 + 2`. `uhid_char_write` for `UHID_INPUT2` feeds
`ev->u.input2.data` to `hid_input_report()` — same number as the reference.

### `struct cred` — **sizeof 176 (0xb0)**
Also proven from code: `prepare_creds()` does `mov w2, #0xb0` for the
`memcpy(new, old, 0xb0)` right after the allocation.
`CRED_UID 4, EUID 0x14, FSUID 0x1c, CAP_PERMITTED 0x30, CAP_EFFECTIVE 0x38,
CAP_BSET 0x40, SECURITY 0x78, SECUREBITS 0x24` — all as in the reference and
in `phone_evdev.c` (`CRED_CAP_INH 0x28`, `CRED_USER_NS 0x88` also match BTF).

### `struct task_struct` — `TS_REAL_CRED 0x830`, `TS_CRED 0x838`, `TS_COMM 0x848`
Identical to the reference **and** to `phone_evdev.c`; verified in the Image
through `init_task`.

### `struct tracepoint` — `TP_FUNCS 0x40`
Verified twice: BTF, and the Image’s `__tracepoint_sys_exit` (field at +0x40
is the `funcs` pointer, currently `NULL` because nothing has enabled the
`sys_exit` tracepoint).

### `struct thread_info` (`task_struct+0`) — `TI_FLAGS 0`, `TI_CPU 0x28`
BTF: `flags@0, ttbr0@8, preempt_count@16, scs_base@24, scs_sp@32, cpu@40`.

---

## 4. Sizes / allocation keys — read from the **live device**

`/proc/1/root/sys/kernel/slab/<cache>/{object_size,slab_size}` (kmem
tracepoints report exactly `s->object_size` / `s->size`):

| cache | object_size (bytes_req) | slab_size (bytes_alloc) | macro |
|---|---|---|---|
| `cred_jar` | 176 = **0xb0** | 192 = **0xc0** | `CRED_REQ_SIZE` / `CRED_ALLOC_SIZE` |
| `task_struct` | 4800 = **0x12c0** | 4800 = **0x12c0** | `TASK_ALLOC_BYTES` / `TASK_ALLOC_MAX` |
| `posix_timers_cache` | 264 = **0x108** | 264 = **0x108** | `TIMER_ALLOC` |
| `kmalloc-2k` | 2048 | 2048 | `DEV_ALLOC_SIZE` |

* `input_dev` = 1608 → `kmalloc_trace(…, 1608)` → kmalloc-2k:
  **`DEV_ALLOC_REQ 1608`, `DEV_ALLOC_SIZE 2048`**.
* `uhid_device` = 9264 > `KMALLOC_MAX_CACHE_SIZE`; the kernel only has caches
  up to `kmalloc-8k`, so it goes `__do_kmalloc_node → __kmalloc_large_node`
  and the record is `size=9264, bytes_alloc=PAGE_SIZE<<get_order(9264)=16384`:
  **`UHID_DEV_REQ 9264`, `UHID_DEV_ALLOC 16384`**.
* **`SPRAY_LEN 1664`** is *derived*, not copied: `__alloc_skb()` requests
  `SKB_DATA_ALIGN(1664) + SKB_DATA_ALIGN(sizeof(skb_shared_info))`.
  `sizeof(struct skb_shared_info)` on this build is **344** (BTF), and
  `SKB_DATA_ALIGN(344) = 384`, so `1664 + 384 = 2048` exactly — which is what
  `oracle_spray_hit()` compares (`req == alloc == DEV_ALLOC_SIZE`).
  1664 also covers every fake `input_dev` field (max `IDEV_INHIBITED+1 = 0x621`).
* **`TIMER_ALLOC 0x108`** (264) — `kmem_cache_create("posix_timers_cache",
  sizeof(struct k_itimer), 0, SLAB_PANIC|SLAB_ACCOUNT, NULL)`, no HWCACHE
  align, so `size == object_size`. Both the timer allocation and the
  `sigqueue` allocation happen in `do_timer_create`, but they are different
  sizes, so 264/264 is unambiguous.

---

## 5. Allocation call-sites (task item 2)

Record layout on this kernel (`include/trace/events/kmem.h`, Android
backport where the tracepoint takes `struct kmem_cache *s`):
`[i-4] pid, [i] call_site, [i+8] ptr, [i+16] bytes_req, [i+24] bytes_alloc`.

### `TIMER_SITE_STATIC` = **0xffffffef43f92b1c** (LOW21 `0x192b1c`)
`alloc_posix_timer()` does **not** exist as a symbol in `phone.kallsyms`
(checked: only `do_timer_create`, `common_timer_create`, `k_itimer_rcu_free`,
`posix_timer_fn`, …) — it is fully inlined into `do_timer_create`. Disassembly
of the Image inside `do_timer_create` (`0xffffffef43f92a74 … 0xffffffef43f9337c`,
size `0x908`):

```
43f92b0c  adrp x20, 0xffffffef4601c000
43f92b10  mov  w1, #0xdc0          // GFP_KERNEL|__GFP_ZERO
43f92b14  ldr  x0, [x20,#3232]     // posix_timers_cache = 0xffffffef4601cca0
43f92b18  bl   0xffffffef4414fd08  // kmem_cache_alloc
43f92b1c  cbz  x0, …               // <-- return address recorded by ftrace
```
It is the only `kmem_cache_alloc` in that function.  No fallback needed.

### `TASK_SITE_LOW21` = **0xac044**  (site `0xffffffef43eac044`)
`dup_task_struct` @ `0xffffffef43eabff0`, `alloc_task_struct_node()` inlined:
```
43eac034  mov  w1, #0xcc0
43eac038  mov  w2, w21
43eac03c  ldr  x0, [x25,#1560]      // task_struct_cachep
43eac040  bl   0xffffffef441506bc   // kmem_cache_alloc_node
43eac044  mov  x19, x0              // <-- site
```
On this kernel `kmem_cache_alloc_node()` itself calls
`trace_kmem_cache_alloc(_RET_IP_, …)`, so the recorded site is the caller’s
return address (in `dup_task_struct`), not an address inside `kmem_cache_alloc_node`.

### `CRED_SITE_*` = **0xffffffef43ee4e10** / LOW21 `0xe4e10`
`prepare_creds` @ `0xffffffef43ee4dec`:
```
43ee4e04  mov  w1, #0xcc0
43ee4e08  ldr  x0, [x8,#1072]       // cred_jar
43ee4e0c  bl   0xffffffef4414fd08   // kmem_cache_alloc
43ee4e10  mov  x19, x0              // <-- site
43ee4e24  mov  w2, #0xb0            // memcpy(new, old, sizeof(cred))
```
`cred.c` does not filter on the site (it matches only the `req/alloc` pair),
so these two macros are informational.

---

## 6. Writable range (`TARGET_BOUNDS`)

`phone.kallsyms`:

```
__per_cpu_start 0xffffffef45dcc000   __per_cpu_end 0xffffffef45de0d28
_data = _sdata  0xffffffef45df0000   (R; == __init_end)
_edata          0xffffffef45feaa00
__bss_start     0xffffffef45feb000
__bss_stop      0xffffffef46089938
_end            0xffffffef46090000
```

`TARGET_BOUNDS_LO = 0xffffffef45df0000` (`_sdata`, the `.data` start),
`TARGET_BOUNDS_HI = 0xffffffef46089938` (`__bss_stop`, end of `.bss`).

`runqueues`/`__per_cpu_start` sit *below* `_sdata` because `.data..percpu` is
linked before it; no store target lives there, so excluding it matches the
reference intent. All real targets are inside the window
(`sysctl_bootid 0x…606a498`, `selinux_state 0x…6049400`,
`__tracepoint_sys_exit 0x…5fa1020`, `panic_on_warn 0x…5dfae08`).

---

## 7. SELinux window

`struct selinux_state` (BTF): `enforcing@0`, `checkreqprot@1`,
`initialized@2`, `policycap[8]@3`. So the 6.1 shape is exactly the reference’s:
`SELINUX_WINDOW_BACK 7`, `SYN_ZERO 1`, `VIA_CHAIN 0`, `CODE 1` — a zero qword
at `state-7` clears `enforcing` and leaves `checkreqprot`/`initialized` (=1)
untouched. Live device confirms `enforcing = 1`.

---

## 8. KCFI ids (unused by the sources — informational)

`CONFIG_CFI_CLANG=y`; the type hash is the 4 bytes **before** a function
entry. `grep` over `ref/*.c` shows **no** `KCFI_*` is ever referenced, but the
values are cheap to read from the Image:

| macro | value | read at |
|---|---|---|
| `KCFI_INJECT_EVENT` | `0xf756b983` | `input_inject_event-4` (also `evdev_event-4`) — `void (*)(input_handle*, uint, uint, int)` |
| `KCFI_HANDLER_EVENT` | `0xc9803d90` | `evdev_events-4` — `void (*)(input_handle*, const input_value*, uint)` |
| `KCFI_HANDLE_EVENTS` | `0xe968c5ef` | `input_handle_event-4` — `void (*)(input_dev*, uint, uint, int)` |

Two of them (`0xf756b983`, `0xc9803d90`) are **identical to the reference
header’s** `KCFI_INJECT_EVENT` / `KCFI_HANDLER_EVENT`, which is a nice
cross-check of the extraction. The reference’s third value (`0xbc3223e1`)
corresponds to no function in this build; the name/meaning split between
`HANDLE_EVENTS` and `HANDLER_EVENT` in the reference is inconsistent, so treat
all three as comment-only. What matters functionally is that
`SYM_INJECT_EVENT`’s own hash equals the `handler->event` type, which is why
installing it as the fake `input_handler.event` passes CFI.

---

## 9. Differences vs `ref/target-6.1.145.h`

| item | reference | this device | consequence |
|---|---|---|---|
| `TARGET_PROFILE` | `"6.1.145"` | full uts tag | stricter `main.c` check |
| `sizeof(input_dev)` / `DEV_ALLOC_REQ` | 1616 | **1608** | oracle key |
| `IDEV_HLIST` | 0x5d8 | **0x5d0** | fake dev layout |
| `IDEV_NUM_VALS/MAX_VALS/VALS` | 0x5f8/0x5fc/0x600 | **0x5f0/0x5f4/0x5f8** | fake dev layout |
| `IDEV_INHIBITED` | 0x628 | **0x620** | fake dev layout |
| `sizeof(uhid_device)` | 9272 | **9264** | `scan_uhid_dev` |
| `sizeof(cred)` | 0xb8 | **0xb0** | `scan_cred` (**blocking**, see §10) |
| `TIMER_SITE_STATIC` | `0xffffffc0081a2c34` | `0xffffffef43f92b1c` (= `…c008192b1c`) | slide |
| `TASK_SITE_LOW21` | `0xae0b0` | `0xac044` | task scan |
| `TASK_ALLOC_BYTES/MAX` | 0x1500/0x1780 | **0x12c0/0x12c0** | task scan |
| `TARGET_BOUNDS_LO/HI` | `…c00a1c0000`/`…c00a5aaec0` | `0xffffffef45df0000`/`0xffffffef46089938` | `is_writable` |
| `SYM_*` | link-time `0xffffffc008…` | kallsyms `0xffffffef43…` | same base as sites, consistent |

Matching values: every other struct offset (`EVBIT/SWBIT/SW/EVENT/GRAB/
EVENT_LOCK/ABSBIT/ABSINFO`, all `IH_*`, `IHANDLER_*`, `UHID_INPUT_BUF/DATA/
WAITQ/OUTQ/WORKER`, all `CRED_*`, `TS_*`, `TP_FUNCS`, `TI_*`), `SPRAY_LEN
1664`, `DEV_ALLOC_SIZE 2048`, `UHID_DEV_ALLOC 16384`, `TIMER_ALLOC 0x108`,
the SELinux window constants, and `CRED_SECUREBITS 0x24`.

`phone_evdev.c` agreement: `DEV_*` (incl. `DEV_INHIBITED 0x620`,
`DEV_TIMESTAMP 0x608`), `HANDLE_*`, `HANDLER_EVENTS`, `CRED_*`,
`TASK_REAL_CRED/CRED/COMM`, `PH_EVDEV_EVENTS 0xa806dc`, `PH_RUNQUEUES
0x1fdf600`, `PH_PERCPU_START 0x1fcc000` all agree with this header. Its
`KDEV_SIZE 1600` is the only disagreement (BTF and the `mov w2,#0x648`
immediate both say 1608).

---

## 10. Required source change (blocking)

`ref/cred.c` lines 19–20 define the cred sizes **unconditionally** as
`0xb8/0xc0`, and `build.cmd` uses `-Werror`. On this build `sizeof(struct
cred)` is 176 (`0xb0`), so:

* with the new header the build fails loudly (`"CRED_REQ_SIZE" redefined`);
* if the header is dropped instead, `scan_cred()` silently looks for a
  0xb8/0xc0 record that never occurs and root is never obtained.

Fix: delete those two lines (or wrap them in `#ifndef`) and let the target
header provide `0xb0`/`0xc0`. With that single edit, **all eight reference
sources** (`main.c util.c uaf.c trace.c cred.c ksu.c vr.c selinux.c`) compile
clean against this header with `-Wall -Wextra -Werror` (checked with
`gcc -fsyntax-only`, see `buildtest/`), and so does the already-ported tree in
`lpe2/src/` when rebuilt the same way with `aarch64-linux-gnu-gcc -O2`
(see `buildtest-src/`).

---

## 11. Remaining uncertainties / risks

1. **`/root/kernel` is not the phone build.** It is the same source but
   *not* the same function layout: `do_timer_create` is `0xae4` bytes there vs
   `0x908` here, `uhid_device_add_worker`/`input_inject_event` offsets differ by
   hundreds of KB, and the banner advertises `+pgo, +bolt` (function
   reordering). Never take a *text address* from `/root/kernel`; every site in
   this header came from `phone-Image` + `phone.kallsyms`. Sizes and struct
   offsets from `/root/kernel`/BTF were only used where they matched the live
   slab values.
2. **Profile tag**: `TARGET_PROFILE` is the full uts release. If the app must
   also run on sibling builds (`…ab14669069` vs another tag) the string has to
   be shortened deliberately — a bare `"6.1.145"` matches any 6.1.145 phone
   and would then be wrong for the changed offsets.
3. **`KASAN`**: `kasan=off` on the live cmdline and the slab `object_size`
   equals `slab_size` for all four caches, so no redzone is in play. If someone
   boots this kernel with KASAN/SLUB debug enabled, every size key in §4 breaks
   — the oracle would then need runtime calibration instead of constants.
4. **`kmem` tracepoints** must stay reachable from `u:r:shell:s0`
   (`/sys/kernel/tracing/events/kmem/…`). That is a runtime/permissions
   assumption, unchanged from the reference; nothing in this header can verify
   it.
5. **`kmalloc-16k` does not exist** on this kernel (largest is `kmalloc-8k`),
   which is why `UHID_DEV_REQ/ALLOC = 9264/16384` is right — but it means the
   uhid record comes from the page allocator. If a future build enables larger
   kmalloc caches, `bytes_alloc` would become 16384 still (kmalloc-16k), so the
   key survives; only `bytes_req` semantics would change subtly.
6. **Aliasing risk on LOW21**: `site & 0x1fffff` is only slide-invariant, not
   globally unique. For `TIMER` the burst also filters `pid == getpid()` and
   `264/264`; for `TASK` it filters the parent pid and `0x12c0`. Neither is
   ambiguous in practice, but this is why `TIMER_SITE_LOW21` should not be
   relaxed further “for robustness”.
7. **`TASK_ALLOC_MAX == TASK_ALLOC_BYTES`** is intentional: the live
   `slab_size` is exactly 4800. It is a single point, so a future rebuild
   (extra config → bigger `task_struct`) would need the pair updated rather
   than a range widened.

---

## 12. Artefacts

* `target-6.1.145-g74d1702.h` — the profile.  It is a strict superset of the
  macro contract written down in `lpe2/src/PORT-NOTES.md` (“Macros required
  from `src/target.h`”), so it can be dropped in as `target.h` unchanged.
* `header_selftest.c` — `_Static_assert` harness for every claim that is
  checkable in-header (slide, LOW21 derivations, bounds containment, spray fit).
  Builds clean with `-Wall -Wextra -Werror`.
* `buildtest/` — copy of `ref/*.c` + this header as `target.h`, with the single
  `cred.c` edit of §10, used for the `-fsyntax-only` run.
* `buildtest-src/` — same, but with the ported `lpe2/src/*.c`; all eight
  translation units compile with `aarch64-linux-gnu-gcc -O2 -std=gnu11
  -fsyntax-only -Wall -Wextra -Werror` after the §10 edit.
* `timer.dis`, `creds.dis`, `task.dis` — the three disassembled call-site
  windows extracted from `phone-Image`.
