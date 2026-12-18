/*
 * wacom-native target profile
 *   6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k
 *
 * Device   : vivo / iQOO Z10 Turbo Pro (PD2453, V2453A), arm64, 4K pages,
 *            SELinux enforcing, entered as u:r:shell:s0 (uid 2000).
 *            Vendor DTB bootargs: kasan=off on every SoC variant; the
 *            Kera/Tuna variants add cgroup.memory=nokmem,nosocket and the
 *            Sun/SunP variants add slub_debug=-.  Confirm the exact variant's
 *            /proc/cmdline on the live device; QEMU validation used all three
 *            flags (kasan=off, slub_debug=-, cgroup.memory=nokmem,nosocket).
 * Sources  : boot.img -> raw kernel Image from full OTA
 *            PD2453_A_16.1.22.0.W10 (boot header v4, kernel_size 0x2348a00 =
 *            36,997,632 B), recovered kallsyms/vmlinux + raw BTF from that
 *            Image, embedded kernel.config, vendor_boot/vendor.dtb
 *            bootargs, and disassembly of the allocation call-sites.
 *
 * ADDRESS SPACE
 *   Every SYM_* and *_SITE_STATIC value below is a LINK-TIME address of this
 *   build: _text = 0xffffffc080000000, and the raw Image file offset is
 *   addr - 0xffffffc080000000.  At runtime trace.c computes
 *       slide = runtime_site - TIMER_SITE_STATIC
 *   and every target is formed as SYM_X + slide.  TARGET_BOUNDS_LO/HI are
 *   link-time too; is_writable() subtracts the slide before comparing.
 *
 * VERIFIED against the Image: input_inject_event-4 KCFI hash matches the
 * handler->event type (0xf756b983), init_task's real_cred/cred point at
 * init_cred and its comm is "swapper", input_dev_list is a self-linked empty
 * list, __tracepoint_sys_exit parses as a valid 6.6 tracepoint (name
 * "sys_exit", iterator/probestub/regfunc/unregfunc, funcs = NULL), and
 * sysctl_bootid's link address occurs once in the Image as the ->data of the
 * "boot_id" ctl_table.
 *
 * VERIFIED in QEMU with the PD2453 Image: probe, leak, write and run all pass
 * (uid=0, SELinux permissive, ksud late-load accepted in plain mode).
 */
#ifndef TARGET_6_6_127_G74F250DF_H
#define TARGET_6_6_127_G74F250DF_H

/* main.c exact strcmp of uname -r against TARGET_PROFILE.  Keep the full
 * release (including -4k): this is the exact init_uts_ns.release string. */
#define TARGET_PROFILE "6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k"
#define TARGET_EXACT_RELEASE 1
#define TARGET_BUILD_TAG "wacom-native-1.0-pd2453-g74f250df"
#define TIMER_BURST 512

/* ---------------------------------------------------------------- symbols */
#define SYM_UHID_WORKER        0xffffffc080c3730cULL
#define SYM_INJECT_EVENT       0xffffffc080adf808ULL
#define SYM_SELINUX_STATE      0xffffffc08239a170ULL
#define SYM_INIT_CRED          0xffffffc082170670ULL
#define SYM_PER_CPU_OFFSET     0xffffffc08214b468ULL
#define SYM_RUNQUEUES          0xffffffc08212a540ULL
#define SYM_INPUT_DEV_LIST     0xffffffc08229dbe0ULL
#define SYM_INIT_TASK          0xffffffc08215e080ULL
#define SYM_ROOT_USER          0xffffffc08216f108ULL
#define SYM_INIT_USER_NS       0xffffffc08216ee78ULL
#define SYM_INIT_UCOUNTS       0xffffffc082170bd8ULL
#define SYM_TP_SYS_EXIT        0xffffffc0822f3760ULL
#define SYM_PANIC_ON_WARN      0xffffffc08214ac0cULL
#define SYM_SYSCTL_BOOTID      0xffffffc0823bb178ULL

/* ------------------------------------------------------- struct input_dev */
/* sizeof(struct input_dev) = 1632 = 0x660 (BTF; input_allocate_device()
 * passes w2=0x660 to kmalloc_trace). */
#define IDEV_EVBIT              0x028U
#define IDEV_SWBIT              0x0c8U
#define IDEV_SW                 0x1d0U
#define IDEV_EVENT              0x1f0U
#define IDEV_GRAB               0x1f8U
#define IDEV_EVENT_LOCK         0x200U
#define IDEV_HLIST              0x5e8U
#define IDEV_NUM_VALS           0x608U
#define IDEV_MAX_VALS           0x60cU
#define IDEV_VALS               0x610U
#define IDEV_ABSBIT             0x098U
#define IDEV_ABSINFO            0x158U
#define IDEV_INHIBITED          0x638U

/* ---------------------------------------------------- struct input_handle */
#define IH_OPEN                 0x008U
#define IH_DEV                  0x018U
#define IH_HANDLER              0x020U

/* --------------------------------------------------- struct input_handler */
#define IHANDLER_EVENT              0x008U
#define IHANDLER_EVENTS             0x010U

/* ----------------------------------------------------- struct uhid_device */
/* sizeof(struct uhid_device) = 9264 = 0x2430 (BTF; mov w0,#0x2430 before
 * kmalloc_large in uhid_char_open). */
#define UHID_INPUT_BUF          0x050U
#define UHID_INPUT_DATA         0x056U
#define UHID_WAITQ              0x1170U
#define UHID_OUTQ               0x1190U
#define UHID_WORKER             0x2400U
#define UHID_DEV_REQ            9264ULL
#define UHID_DEV_ALLOC          16384ULL

/* ------------------------------------------------------------- struct cred */
/* sizeof(struct cred) = 184 = 0xb8 (BTF; prepare_creds memcpy w2=0xb8). */
#define CRED_UID                0x008U
#define CRED_EUID               0x018U
#define CRED_FSUID              0x020U
#define CRED_CAP_PERMITTED      0x038U
#define CRED_CAP_EFFECTIVE      0x040U
#define CRED_CAP_BSET           0x048U
#define CRED_SECURITY           0x080U
#define CRED_SECUREBITS         0x028U
#define CRED_REQ_SIZE           0xb8ULL
#define CRED_ALLOC_SIZE         0xc0ULL

/* ------------------------------------------------------- struct task_struct */
/* BTF: sizeof 4800 = 0x12c0; real_cred/cred/comm at 0x818/0x820/0x830. */
#define TS_REAL_CRED            0x818U
#define TS_CRED                 0x820U
#define TS_COMM                 0x830U

/* ---------------------------------------------------------- struct tracepoint */
/* BTF 6.6: name 0, key 8, static_call_key 24, static_call_tramp 32,
 * iterator 40, probestub 48, regfunc 56, unregfunc 64, funcs 72. */
#define TP_FUNCS                0x048U

/* ------------------------------------------- thread_info (task_struct + 0) */
#define TI_FLAGS                0x000U
#define TI_CPU                  0x028U

/* ----------------------------------------------------------- slab keys ---
 * 4K pages; on the live phone verify /proc/cmdline has kasan=off and
 * cgroup.memory=nokmem,nosocket (and slub_debug=- on the Sun/SunP variants)
 * so the spray and the slab trace geometry below match. */
/* input_allocate_device(): kmalloc_trace(..., 1632) -> kmalloc-2k. */
#define DEV_ALLOC_REQ           1632ULL
#define DEV_ALLOC_SIZE          2048ULL
/* skb_shared_info is padded/aligned to 384 = 0x180; 1664 + 384 = 2048. */
#define SPRAY_LEN               1664UL

/* uhid_char_open(): kmalloc_large(9264) -> order-2 pages = 16384 B. */
/* UHID_DEV_REQ and UHID_DEV_ALLOC are defined above. */

/* posix_timers_cache: k_itimer size 264 = 0x108 (init_posix_timers). */
#define TIMER_ALLOC             0x108ULL

/* cred_jar: object_size 184 / slab_size 192 (SLAB_HWCACHE_ALIGN). */
/* CRED_REQ_SIZE and CRED_ALLOC_SIZE are defined above. */

/* task_struct cache: arch_task_struct_size 0x12c0; vendor extra up to
 * 0x1500 (6.6 target geometry). */
#define TASK_ALLOC_BYTES        0x12c0ULL
#define TASK_ALLOC_MAX          0x1500ULL

/* -------------------------------------------------- allocation call sites */
/* do_timer_create(): bl kmem_cache_alloc at 0xffffffc080197ffc, return
 * address 0xffffffc080198000. */
#define TIMER_SITE_STATIC       0xffffffc080198000ULL
#define TIMER_SITE_LOW21        0x198000ULL

/* prepare_creds(): bl kmem_cache_alloc at 0xffffffc0800e576c, return
 * address 0xffffffc0800e5770 (informational; size-filtered scan). */
#define CRED_SITE_STATIC        0xffffffc0800e5770ULL
#define CRED_SITE_LOW21         0xe5770ULL

/* copy_process(): bl kmem_cache_alloc_node at 0xffffffc0800ac78c, return
 * address 0xffffffc0800ac790; low 21 bits 0xac790. */
#define TASK_SITE_LOW21         0xac790ULL

/* ------------------------------------------------------------------- KCFI */
/* Type hashes checked at indirect calls in input_pass_values() (clang 18). */
#define KCFI_INJECT_EVENT       0xf756b983U /* input_handler.event */
#define KCFI_HANDLER_EVENT      0xc9803d90U /* input_handler.events */
#define KCFI_HANDLE_EVENTS      0xbc3223e1U /* input_handler.filter */
#define KCFI_DEV_EVENT          0xa094c33bU /* input_dev.event (informational) */

/* ------------------------------------------------------- SELinux window
 * 6.6 selinux_state (BTF): enforcing@0, initialized@1, policycap[8]@2.
 * security_sid_to_context_core() tests bit 0 of initialized, so the EV_PWR
 * chain writes 16 00 01 00 00 00 00 00 at state-1: enforcing=0,
 * initialized=1, policycap untouched. */
#define SELINUX_WINDOW_BACK      1
#define SELINUX_WINDOW_SYN_ZERO  0
#define SELINUX_WINDOW_VIA_CHAIN 1
#define SELINUX_WINDOW_CODE      0x0001U

/* ------------------------------------------------------ writable data range
 * Link-time bounds: _sdata 0xffffffc082140000 .. __bss_stop 0xffffffc0823db1d8. */
#define TARGET_BOUNDS
#define TARGET_BOUNDS_LO        0xffffffc082140000ULL
#define TARGET_BOUNDS_HI        0xffffffc0823db1d8ULL

#endif /* TARGET_6_6_127_G74F250DF_H */
