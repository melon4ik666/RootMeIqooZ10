/*
 * wacom-native target profile
 *   6.1.145-android14-11-g74d1702dab4d-ab14669069
 *
 * Device   : vivo / iQOO phone, arm64, 4K pages, KASAN=off (cmdline), SELinux
 *            enforcing, entered as u:r:shell:s0 (uid 2000).
 * Sources  : /proc/kallsyms of this exact boot (phone.kallsyms),
 *            /sys/kernel/btf/vmlinux of this exact build (device.btf),
 *            /proc/1/root/sys/kernel/slab/ (live object_size / slab_size),
 *            and the raw phone Image for the three alloc call-sites.
 *
 * ADDRESS SPACE
 *   Every SYM_* and *_SITE_STATIC value below is a runtime /proc/kallsyms
 *   address of the boot whose KASLR base is  _text = 0xffffffef43e00000
 *   (2 MiB aligned, so (addr & 0x1fffff) is slide invariant).
 *   The link-time base is 0xffffffc008000000 and
 *       slide_this_boot = 0xffffffef43e00000 - 0xffffffc008000000
 *                       = 0x2f3be00000
 *   Every value is link + slide, so `SYM_X + slide` works with the slide
 *   computed as `runtime_site - TIMER_SITE_STATIC`.  The LINK_* comment on
 *   each line is the same symbol under the link-time base.
 *
 * VERIFIED against the Image: do_timer_create was disassembled at its
 * kallsyms offset inside lpe/phone-Image and the kmem_cache_alloc call site,
 * the init_task real_cred/comm, the __tracepoint_sys_exit struct, the
 * input_dev_list head and the sysctl_bootid ctl_table entry all match.
 */
#ifndef TARGET_6_1_145_G74D1702_H
#define TARGET_6_1_145_G74D1702_H

/* main.c:34 strstr(u.release, TARGET_PROFILE) - full tag on purpose, a bare
 * "6.1.145" would also accept the other 6.1.145 phones this tree supports. */
#define TARGET_PROFILE "6.1.145-android14-11-g74d1702dab4d-ab14669069"
#define TARGET_BUILD_TAG "wacom-native-1.0-g74d1702"
#define TIMER_BURST 512

/* ---------------------------------------------------------------- symbols */
/* uhid_device_add_worker: the kworker that runs hid_add_device -> wacom_probe,
 * i.e. the context the input_dev allocation is attributed to. */
#define SYM_UHID_WORKER        0xffffffef449d4220ULL /* LINK 0xffffffc008bd4220 */
/* input_inject_event: installed as fake input_handler.event (see uaf.c).  Its
 * KCFI type hash sits at -4 and matches KCFI_INJECT_EVENT, so the CFI check in
 * input_event() accepts it. */
#define SYM_INJECT_EVENT       0xffffffef4487852cULL /* LINK 0xffffffc008a7852c */
/* selinux_state (B, .bss).  Confirmed by `adrp x0,0x...49000; add x0,x0,#0x400`
 * at 0xffffffef443fedac (link 0xffffffc0085fedac). */
#define SYM_SELINUX_STATE      0xffffffef46049400ULL /* LINK 0xffffffc00a249400 */
/* init_cred (D).  Confirmed: init_task+0x830/0x838 hold this address. */
#define SYM_INIT_CRED          0xffffffef45e21a68ULL /* LINK 0xffffffc00a021a68 */
/* __per_cpu_offset (D, array). */
#define SYM_PER_CPU_OFFSET     0xffffffef45dfb650ULL /* LINK 0xffffffc009ffb650 */
/* runqueues (per-cpu, resolves inside .data..percpu which links *before*
 * _sdata; informational only, no source uses it). */
#define SYM_RUNQUEUES          0xffffffef45ddf600ULL /* LINK 0xffffffc009fdf600 */
/* input_dev_list (d).  Confirmed: list_head at the symbol points to itself. */
#define SYM_INPUT_DEV_LIST     0xffffffef45f4c790ULL /* LINK 0xffffffc00a14c790 */
/* init_task (D).  Confirmed: comm @+0x848 == "swapper". */
#define SYM_INIT_TASK          0xffffffef45e0f600ULL /* LINK 0xffffffc00a00f600 */
#define SYM_ROOT_USER          0xffffffef45e20740ULL /* LINK 0xffffffc00a020740 */
#define SYM_INIT_USER_NS       0xffffffef45e204b0ULL /* LINK 0xffffffc00a0204b0 */
#define SYM_INIT_UCOUNTS       0xffffffef45e21fc8ULL /* LINK 0xffffffc00a021fc8 */
/* __tracepoint_sys_exit (D).  Confirmed: name -> "sys_exit", iterator ->
 * __traceiter_sys_exit, regfunc/unregfunc -> syscall_regfunc/unregfunc. */
#define SYM_TP_SYS_EXIT        0xffffffef45fa1020ULL /* LINK 0xffffffc00a1a1020 */
#define SYM_PANIC_ON_WARN      0xffffffef45dfae08ULL /* LINK 0xffffffc009ffae08 */
/* sysctl_bootid (b, 16-byte uuid_t).  Confirmed: its link address appears once
 * in the Image, as the ->data of the ctl_table entry named "boot_id". */
#define SYM_SYSCTL_BOOTID      0xffffffef4606a498ULL /* LINK 0xffffffc00a26a498 */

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
 * Every size below was read from the live device, not guessed:
 *   /proc/1/root/sys/kernel/slab/<cache>/object_size   -> bytes_req
 *   /proc/1/root/sys/kernel/slab/<cache>/slab_size     -> bytes_alloc
 * (kmem tracepoints report exactly those two numbers.)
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
/* !! cred.c defines these unconditionally at lines 19-20 as 0xb8/0xc0 and the
 * !! build uses -Werror: delete or #ifndef-guard that block, 0xb8 does NOT
 * !! exist on this build and the cred scan would never match. */
#define CRED_REQ_SIZE   0xb0ULL
#define CRED_ALLOC_SIZE 0xc0ULL

/* task_struct cache: object_size 4800 / slab_size 4800
 * (kmem_cache_create_usercopy, align = L1_CACHE_BYTES = 64, 4800 % 64 == 0). */
#define TASK_ALLOC_BYTES 0x12c0ULL
#define TASK_ALLOC_MAX   0x12c0ULL

/* -------------------------------------------------- allocation call sites
 * ftrace `kmem*` record layout on this kernel (trace/events/kmem.h, Android
 * backport): [i-4] pid, [i] call_site, [i+8] ptr, [i+16] bytes_req,
 * [i+24] bytes_alloc.
 *
 * TIMER: do_timer_create() at 0xffffffef43f92a74.  alloc_posix_timer() is
 * fully inlined - there is no such symbol in kallsyms - and the only
 * kmem_cache_alloc(..., GFP_KERNEL|__GFP_ZERO) is at 0xffffffef43f92b18:
 *
 *   43f92b0c  adrp x20, 0xffffffef4601c000
 *   43f92b10  mov  w1, #0xdc0            // GFP_KERNEL|__GFP_ZERO
 *   43f92b14  ldr  x0, [x20,#3232]       // posix_timers_cache = 0xffffffef4601cca0
 *   43f92b18  bl   kmem_cache_alloc      // 0xffffffef4414fd08
 *   43f92b1c  cbz  x0, ...               // <-- return address we match
 *
 * The following sigqueue_alloc() call allocates a different size, so 0x108 is
 * unambiguous within a do_timer_create burst. */
#define TIMER_SITE_STATIC     0xffffffef43f92b1cULL /* LINK 0xffffffc008192b1c */
#define TIMER_SITE_LOW21      0x192b1cULL

/* CRED: prepare_creds() at 0xffffffef43ee4dec,
 *   mov w1,#0xcc0 ; ldr x0,[x8,#1072] ; bl kmem_cache_alloc -> return
 *   0xffffffef43ee4e10, immediately followed by memcpy(new, old, 0xb0).
 * cred.c does not filter on the site (CRED_REQ_SIZE/ALLOC pair only); these
 * two macros are informational, kept for parity with the reference header. */
#define CRED_SITE_STATIC      0xffffffef43ee4e10ULL /* LINK 0xffffffc0080e4e10 */
#define CRED_SITE_LOW21       0xe4e10ULL

/* TASK: dup_task_struct() at 0xffffffef43eabff0 -> alloc_task_struct_node()
 * inlined:
 *   43eac034  mov  w1,#0xcc0
 *   43eac038  mov  w2, w21               // node
 *   43eac03c  ldr  x0,[x25,#1560]        // task_struct_cachep
 *   43eac040  bl   kmem_cache_alloc_node // 0xffffffef441506bc
 *   43eac044  mov  x19, x0               // <-- site (trace_kmem_cache_alloc
 *                                        //     is called inside
 *                                        //     kmem_cache_alloc_node)
 * The record carries the *parent* pid, because copy_process() -> dup_task_struct()
 * runs in the forking process. */
#define TASK_SITE_LOW21       0xac044ULL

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
 * phone.kallsyms (this build):
 *   __per_cpu_start 0xffffffef45dcc000   __per_cpu_end 0xffffffef45de0d28
 *   _data = _sdata  0xffffffef45df0000   (R; __init_end is the same address)
 *   _edata          0xffffffef45feaa00
 *   __bss_start     0xffffffef45feb000
 *   __bss_stop      0xffffffef46089938
 *   _end            0xffffffef46090000
 * .data starts at _sdata and .bss ends at __bss_stop, so that is the window.
 * (The per-cpu variables such as runqueues resolve *below* _sdata because
 * .data..percpu is linked before it; no store target lives there.)
 * is_writable() subtracts the slide before comparing, so these must stay in
 * the same address space as the SYM_* values above. */
#define TARGET_BOUNDS
#define TARGET_BOUNDS_LO      0xffffffef45df0000ULL /* LINK 0xffffffc009ff0000 */
#define TARGET_BOUNDS_HI      0xffffffef46089938ULL /* LINK 0xffffffc00a289938 */

#endif /* TARGET_6_1_145_G74D1702_H */
