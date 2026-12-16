/*
 * wacom-native target profile
 *   6.1.145-android14-11-g0f62335d867d-ab16017550
 *
 * Device   : vivo / iQOO Z10 5G (PD2456), arm64, 4K pages, KASAN=off
 *            (vendor_boot cmdline), slub_debug=-, SELinux enforcing,
 *            entered as u:r:shell:s0 (uid 2000).
 * Sources  : boot.img -> raw kernel Image from full OTA
 *            PD2456CF_EX_A_16.1.18.0.W30 (boot header v4, kernel_size
 *            0x21faa00), recovered kallsyms/vmlinux + BTF from that Image,
 *            embedded kernel.config, vendor_boot cmdline, and the
 *            disassembly of the allocation call-sites.
 *
 * ADDRESS SPACE
 *   Every SYM_* and *_SITE_STATIC value below is a LINK-TIME address of this
 *   build: _text = 0xffffffc008000000, and the raw Image file offset is
 *   addr - 0xffffffc008000000.  No live boot of this kernel has been taken;
 *   at runtime trace.c computes
 *       slide = runtime_site - TIMER_SITE_STATIC
 *   and every target is formed as SYM_X + slide.  TARGET_BOUNDS_LO/HI are
 *   link-time too, and is_writable(target, slide) subtracts the slide before
 *   comparing, so the check stays consistent even when the PDA/KASLR slide
 *   differs from the reference boot used for the old g74d1702 profile.
 *
 * VERIFIED against the Image: input_inject_event-4 KCFI hash matches the
 * handler->event type, init_task's real_cred/cred point at init_cred and its
 * comm is "swapper", input_dev_list is a self-linked empty list,
 * __tracepoint_sys_exit parses as a valid tracepoint (name "sys_exit" with
 * __traceiter_sys_exit/syscall_regfunc/unregfunc), and sysctl_bootid's link
 * address occurs once in the Image as the ->data of the "boot_id" ctl_table.
 */
#ifndef TARGET_6_1_145_G0F62335D_H
#define TARGET_6_1_145_G0F62335D_H

/* main.c:33 exact strcmp of uname -r against TARGET_PROFILE.  The build tag
 * is kept in full on purpose: a bare "6.1.145" would also accept the other
 * 6.1.145 iQOO Z10 builds (e.g. g74d1702dab4d) whose layout differs. */
#define TARGET_PROFILE "6.1.145-android14-11-g0f62335d867d-ab16017550"
#define TARGET_EXACT_RELEASE 1
#define TARGET_BUILD_TAG "wacom-native-1.0-g0f62335d"
#define TIMER_BURST 512

/* ---------------------------------------------------------------- symbols */
/* uhid_device_add_worker: the kworker that runs hid_add_device -> wacom_probe,
 * i.e. the context the input_dev allocation is attributed to. */
#define SYM_UHID_WORKER        0xffffffc008bd3ebcULL
/* input_inject_event: installed as fake input_handler.event (see uaf.c).  Its
 * KCFI type hash sits at -4 and is 0xf756b983, matching KCFI_INJECT_EVENT, so
 * the CFI check in input_event() accepts it. */
#define SYM_INJECT_EVENT       0xffffffc008a78038ULL
/* selinux_state (B, .bss). */
#define SYM_SELINUX_STATE      0xffffffc00a259400ULL
/* init_cred (D).  Confirmed: init_task+0x830/0x838 hold this address. */
#define SYM_INIT_CRED          0xffffffc00a031a68ULL
/* __per_cpu_offset (D, array). */
#define SYM_PER_CPU_OFFSET     0xffffffc00a00b650ULL
/* runqueues (per-cpu, resolves inside .data..percpu which links *before*
 * _sdata; informational only, no source uses it). */
#define SYM_RUNQUEUES          0xffffffc009fef600ULL
/* input_dev_list (d).  Confirmed: list_head at the symbol points to itself. */
#define SYM_INPUT_DEV_LIST     0xffffffc00a15c790ULL
/* init_task (D).  Confirmed: comm @+0x848 == "swapper". */
#define SYM_INIT_TASK          0xffffffc00a01f600ULL
#define SYM_ROOT_USER          0xffffffc00a030740ULL
#define SYM_INIT_USER_NS       0xffffffc00a0304b0ULL
#define SYM_INIT_UCOUNTS       0xffffffc00a031fc8ULL
/* __tracepoint_sys_exit (D).  Confirmed: name -> "sys_exit", iterator ->
 * __traceiter_sys_exit, regfunc/unregfunc -> syscall_regfunc/unregfunc. */
#define SYM_TP_SYS_EXIT        0xffffffc00a1b10a0ULL
#define SYM_PANIC_ON_WARN      0xffffffc00a00ae08ULL
/* sysctl_bootid (b, 16-byte uuid_t).  Confirmed: its link address appears once
 * in the Image, as the ->data of the ctl_table entry named "boot_id". */
#define SYM_SYSCTL_BOOTID      0xffffffc00a27a498ULL

/* ------------------------------------------------------- struct input_dev */
/* sizeof(struct input_dev) = 1608 = 0x648 (BTF; the immediate in
 * input_allocate_device() is mov w2,#0x648).  One qword/field smaller than the
 * reference 6.1.145 header (1616) - every offset from h_list on is -8. */
#define IDEV_EVBIT              0x028U
#define IDEV_SWBIT              0x0c8U
#define IDEV_SW                 0x1d0U
#define IDEV_EVENT              0x1f0U
#define IDEV_GRAB               0x1f8U
#define IDEV_EVENT_LOCK         0x200U
#define IDEV_HLIST              0x5d0U  /* struct list_head h_list (ref 0x5d8) */
#define IDEV_NUM_VALS           0x5f0U  /* ref 0x5f8 */
#define IDEV_MAX_VALS           0x5f4U  /* ref 0x5fc */
#define IDEV_VALS               0x5f8U  /* ref 0x600 */
#define IDEV_ABSBIT             0x098U
#define IDEV_ABSINFO            0x158U
#define IDEV_INHIBITED          0x620U  /* ref 0x628 */

/* ---------------------------------------------------- struct input_handle */
#define IH_OPEN                 0x008U
#define IH_DEV                  0x018U
#define IH_HANDLER              0x020U

/* --------------------------------------------------- struct input_handler */
#define IHANDLER_EVENT              0x008U
#define IHANDLER_EVENTS             0x010U

/* ----------------------------------------------------- struct uhid_device */
/* sizeof(struct uhid_device) = 9264 = 0x2430 (BTF; uhid_char_open() moves
 * 0x2430 into w0 before the allocation). */
#define UHID_INPUT_BUF          0x050U  /* struct uhid_event input_buf */
/* uhid_event is packed: type@+0, u@+4, uhid_input2_req.size@+4,
 * uhid_input2_req.data@+6 -> input_buf + 0x56.  This is the buffer
 * UHID_INPUT2 rewrites in place; the fake input_dev bytes start here. */
#define UHID_INPUT_DATA         0x056U
#define UHID_WAITQ              0x1170U
#define UHID_OUTQ               0x1190U
#define UHID_WORKER             0x2400U

/* ------------------------------------------------------------- struct cred */
/* sizeof(struct cred) = 176 = 0xb0 (BTF, and the immediate in prepare_creds()
 * is mov w2,#0xb0 for the memcpy).  See CRED_REQ_SIZE below. */
#define CRED_UID                0x004U
#define CRED_EUID               0x014U
#define CRED_FSUID              0x01cU
#define CRED_CAP_PERMITTED      0x030U
#define CRED_CAP_EFFECTIVE      0x038U
#define CRED_CAP_BSET           0x040U
#define CRED_SECURITY           0x078U
#define CRED_SECUREBITS         0x024U  /* wacom.h default is right for 6.1 */

/* ------------------------------------------------------- struct task_struct */
/* BTF.  Notably identical to the reference 6.1.145 values. */
#define TS_REAL_CRED          0x830U
#define TS_CRED               0x838U
#define TS_COMM               0x848U

/* ---------------------------------------------------------- struct tracepoint */
#define TP_FUNCS              0x040U

/* ------------------------------------------- thread_info (task_struct + 0) */
/* BTF thread_info: flags@0, ttbr0@8, preempt_count@16, scs_base@24, scs_sp@32,
 * cpu@40.  vr.c zeroes flags and cpu to disarm the late-load window. */
#define TI_FLAGS              0x000U
#define TI_CPU                0x028U

/* ----------------------------------------------------------- slab keys ---
 * Sizes are from BTF and confirmed by allocation immediates in the Image;
 * the live slab cache keys are exact because the OTA vendor_boot cmdline has
 * kasan=off and slub_debug=- (same 4 KiB arm64 SLUB / cred_jar /
 * posix_timers_cache geometry as the old boot).
 */
/* input_allocate_device(): kmalloc_trace(..., GFP_KERNEL|__GFP_ZERO, 1608)
 * -> kmalloc-2k.  object_size 1608, slab_size 2048. */
#define DEV_ALLOC_REQ   1608ULL
#define DEV_ALLOC_SIZE  2048ULL
/* unix_stream_sendmsg -> sock_alloc_send_pskb -> __alloc_skb:
 *   SKB_DATA_ALIGN(1664) + SKB_DATA_ALIGN(sizeof(skb_shared_info))
 *   = 1664 + 384 = 2048     (skb_shared_info = 344 B, BTF)
 * so the skb head allocation is EXACTLY a 2048/2048 kmalloc record, which is
 * what oracle_spray_hit() compares against DEV_ALLOC_SIZE.  1664 also covers
 * every fake input_dev field (max 0x620+1). */
#define SPRAY_LEN       1664UL

/* uhid_char_open(): kzalloc(9264) > KMALLOC_MAX_CACHE_SIZE (8192, this kernel
 * tops out at kmalloc-8k), so it goes down __do_kmalloc_node ->
 * __kmalloc_large_node and the trace record is size=9264,
 * bytes_alloc=PAGE_SIZE<<get_order(9264)=16384. */
#define UHID_DEV_REQ    9264ULL
#define UHID_DEV_ALLOC  16384ULL

/* posix_timers_cache: object_size 264, slab_size 264 (k_itimer, BTF). */
#define TIMER_ALLOC 0x108ULL

/* cred_jar: object_size 176 / slab_size 192 (SLAB_HWCACHE_ALIGN -> 64 B). */
#define CRED_REQ_SIZE   0xb0ULL
#define CRED_ALLOC_SIZE 0xc0ULL

/* task_struct cache: object_size 4800 / slab_size 4800
 * (fork_init: kmem_cache_create_usercopy(..., 0x12c0, 0x40, ...),
 * 4800 % 64 == 0). */
#define TASK_ALLOC_BYTES 0x12c0ULL
#define TASK_ALLOC_MAX   0x12c0ULL

/* -------------------------------------------------- allocation call sites
 * ftrace `kmem*` record layout on this kernel: [i-4] pid, [i] call_site,
 * [i+8] ptr, [i+16] bytes_req, [i+24] bytes_alloc.
 *
 * TIMER: do_timer_create() at 0xffffffc0081923a0, alloc_posix_timer() inlined:
 *
 *   8192438  adrp x20, 0xffffffc00a22c000
 *   819243c  mov  w1, #0xdc0            // GFP_KERNEL|__GFP_ZERO
 *   8192440  ldr  x0, [x20,#3232]       // posix_timers_cache
 *   8192444  bl   kmem_cache_alloc      // 0xffffffc00834f580
 *   8192448  cbz  x0, ...               // <-- return address we match
 *
 * The following sigqueue_alloc() call allocates a different size, so 0x108 is
 * unambiguous within a do_timer_create burst.
 */
#define TIMER_SITE_STATIC     0xffffffc008192448ULL
#define TIMER_SITE_LOW21      0x192448ULL

/* CRED: prepare_creds() at 0xffffffc0080e4608,
 *   mov w1,#0xcc0 ; ldr x0,[x8,#1072] ; bl kmem_cache_alloc -> return
 *   0xffffffc0080e462c, immediately followed by memcpy(new, old, 0xb0).
 * cred.c does not filter on the site (CRED_REQ_SIZE/ALLOC pair only); these
 * two macros are informational, kept for parity with the reference header. */
#define CRED_SITE_STATIC      0xffffffc0080e462cULL
#define CRED_SITE_LOW21       0xe462cULL

/* TASK: dup_task_struct() at 0xffffffc0080ab814 -> alloc_task_struct_node()
 * inlined:
 *   80ab858  mov  w1,#0xcc0
 *   80ab85c  mov  w2, w21               // node
 *   80ab860  ldr  x0,[x25,#1560]        // task_struct_cachep
 *   80ab864  bl   kmem_cache_alloc_node
 *   80ab868  mov  x19, x0               // <-- site (return address)
 * The record carries the *parent* pid, because copy_process() -> dup_task_struct()
 * runs in the forking process. */
#define TASK_SITE_LOW21       0xab868ULL

/* ------------------------------------------------------------------- KCFI
 * CONFIG_CFI_CLANG=y on this build.  A callee's type hash is the 4 bytes
 * immediately before its entry; read out of the Image.  None of the reference
 * sources use these macros - they are documentation, so that a future caller
 * that does an indirect call through a rebuilt handler knows the right ids.
 */
#define KCFI_INJECT_EVENT     0xf756b983U /* at input_inject_event-4; also
                                           * evdev_event-4:
                                           * void (*)(input_handle*, uint, uint, int) */
#define KCFI_HANDLER_EVENT    0xc9803d90U /* at evdev_events-4:
                                           * void (*)(input_handle*, const input_value*, uint) */
#define KCFI_HANDLE_EVENTS    0xe968c5efU /* at input_handle_event-4:
                                           * void (*)(input_dev*, uint, uint, int) */

/* ------------------------------------------------------- SELinux window
 * selinux_state (BTF): enforcing@0, checkreqprot@1, initialized@2.
 * A zero qword written at state-7 covers state-7..state, so it clears
 * enforcing and leaves checkreqprot and initialized (=1) alone. */
#define SELINUX_WINDOW_BACK      7
#define SELINUX_WINDOW_SYN_ZERO  1
#define SELINUX_WINDOW_VIA_CHAIN 0
#define SELINUX_WINDOW_CODE      0x0001U

/* ------------------------------------------------------ writable data range
 * This build (link-time):
 *   __per_cpu_start 0xffffffc009fdc000   __per_cpu_end 0xffffffc009ff0d28
 *   _sdata          0xffffffc00a000000
 *   _edata          0xffffffc00a1faa00
 *   __bss_start     0xffffffc00a1fb000
 *   __bss_stop      0xffffffc00a299938
 *   _end            0xffffffc00a2a0000
 * .data starts at _sdata and .bss ends at __bss_stop, so that is the window.
 * is_writable() subtracts the runtime slide before comparing, so these are in
 * the same link-time address space as the SYM_* values above. */
#define TARGET_BOUNDS
#define TARGET_BOUNDS_LO      0xffffffc00a000000ULL
#define TARGET_BOUNDS_HI      0xffffffc00a299938ULL

#endif /* TARGET_6_1_145_G0F62335D_H */
