# RootMeIqooZ10

Local privilege escalation (LPE) for the **iQOO Z10 5G** (vivo I2407) and
**iQOO Z10 Turbo Pro** (vivo V2453A / PD2453), and a phone-only launcher that
runs it through **Shizuku**, without a PC.

**This is a port.** The technique and the exploit sources come from
[`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
(the `wacom-native` branch, written for vivo iQOO Z9 Turbo). This repository
retargets it to the iQOO Z10 5G kernel, adds the per-device profile header, the
`ksud` late-load glue and the APK launcher. If you are looking for the original
work, start there.

Profiles are provided for the three kernels covered by this repo:

```
6.1.145-android14-11-g74d1702dab4d-ab14669069              (iQOO Z10 5G launch firmware)
6.1.145-android14-11-g0f62335d867d-ab16017550              (iQOO Z10 5G OTA PD2456CF_EX_A_16.1.18.0.W30)
6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k      (iQOO Z10 Turbo Pro PD2453_A_16.1.22.0.W10)
arm64 · 4 KiB pages · SELinux enforcing · entered as u:r:shell:s0 (uid 2000)
```

> **Warning.** This is a kernel exploit. It writes into kernel memory and then
> late-loads a KernelSU module. A wrong profile address, a different kernel
> build or a mistimed run can panic the device or corrupt data. Only run it on
> your own phone, only with one of the exact kernel builds above, and keep a way
> to recover. No warranty of any kind.

## What is here

| path | purpose |
|---|---|
| `src/` | exploit sources (`main.c` modes, `trace.c` ring/KASLR oracle, `uaf.c` UHID + skb spray, `cred.c`, `selinux.c`, `ksu.c`, `vr.c`, `util.c`) |
| `build.sh` | builds a static aarch64 `lpe` from `src/` + a target profile |
| `target-6.1.145-g74d1702.h` | exact addresses/offsets for `g74d1702dab4d-ab14669069` |
| `target-6.1.145-g0f62335d.h` | exact addresses/offsets for `g0f62335d867d-ab16017550` (iQOO Z10 5G OTA kernel) |
| `target-6.6.127-g74f250df.h` | exact addresses/offsets for `g74f250df7ca1-abogki587457014-4k` (iQOO Z10 Turbo Pro 6.6.127) |
| `target-report.md` | how every address, offset and size of the old profile was derived |
| `target-report-6.1.145-g0f62335d.md` | derivation/evidence for the iQOO Z10 5G OTA kernel profile |
| `target-report-6.6.127-g74f250df.md` | derivation/evidence for the iQOO Z10 Turbo Pro 6.6 kernel profile |
| `device-test/` | scripts used on the phone (`01-check`, `02-run`, `03-run-from-host`, `04-cleanup`) |
| `app/` | RootMeIqooZ10 APK: sources, `build.sh`, bilingual resources (English default + Russian), all three embedded `lpe` profiles, latest-release update notification, screenshots |
| `app/REVIEW.md` | code review notes for the launcher |
| `app/ref/ghostlock-notes.md` | UI reference notes (GhostLock / Miuix metrics) |

The lab harness (QEMU with the real phone `Image` and policy) and the host-side
test scaffolding are **not** part of this repository.

## How it works

1. **Profile.** Each `target-*.h` holds one build's addresses, offsets and
   allocation call-sites. `TIMER_SITE_STATIC` anchors the KASLR slide at runtime,
   so the exploit is slide-independent for *that exact* kernel release. Each
   profile has its own binary: every binary checks `uname -r` against its full
   build tag (exact `strcmp` for the two newer profiles and in the launcher).
   Addresses from any other build are invalid.
2. **Spray.** A UHID touch/pad pair is opened and the sibling `touch_input`
   object (`kmalloc-2k`; `sizeof(input_dev)` is 1608 on 6.1 and 1632 on 6.6) is
   freed; `1664`-byte skb payloads (aligned `skb_shared_info` → 2048) reclaim
   the slot, giving an oracle that confirms exactly which record was reclaimed.
3. **Write.** The reclaimed record is used as an 8-byte write primitive; it is
   used to patch `cred` (uid/gid) and to open a permissive SELinux window at
   `selinux_state - 7` (6.1) or `selinux_state - 1` with `initialized = 1` via
   the EV_PWR chain (6.6).
4. **Root.** A child re-executes itself, reports `uid=0 euid=0` and
   `CapBnd=CapEff=000001ffffffffff`, then `ksud` is resolved from the installed
   KernelSU-family manager app (selected in the launcher, written to
   `/data/local/tmp/su_manager_pkg`) and `ksud late-load` brings the module live.
5. **Launcher.** The APK embeds all three `lpe` binaries
   (`assets/lpe-g74d1702`, `assets/lpe-g0f62335d` and `assets/lpe-g74f250df`),
   selects one by an exact match on `uname -r`, extracts it to
   `/data/local/tmp/lpe/lpe`, and executes it through Shizuku in **ADB mode**
   (uid 2000 / `u:r:shell:s0`, the context the exploit expects). An unknown
   kernel is refused with an explicit error.

## Build

Exploit (aarch64 toolchain):

```bash
./build.sh                                               # old g74d1702 → ./lpe
./build.sh lpe-g0f62335d target-6.1.145-g0f62335d.h      # iQOO Z10 5G OTA kernel → ./lpe-g0f62335d
./build.sh lpe-g74f250df target-6.6.127-g74f250df.h      # iQOO Z10 Turbo Pro 6.6 → ./lpe-g74f250df
```

App (no Gradle, no AndroidX; needs `android.jar`, `aapt2`, `d8`, `apksigner`,
`zipalign` — see the header of `app/build.sh`):

```bash
cd app && ./build.sh    # → app/RootMeIqooZ10.apk
```

`app/build.sh` refuses to build if any embedded binary does not match its
expected size and sha256:

```
644120 B  sha256 ba4a79e5a1c5f804d3dfe5aca7650c7f93b49393e2b2fc6ba3b85485c75e6f02  assets/lpe-g74d1702
644120 B  sha256 8ff77fac8916a00890595cf4269a14274c1491e4e3b1af10884644ee0e1c3290  assets/lpe-g0f62335d
644120 B  sha256 7f692379331138c0f2fdf921fdd46e42532d97f5ad9aaf356baa0ae45d39eb85  assets/lpe-g74f250df
```

## Usage

### With the APK (no PC)

1. Start Shizuku in ADB mode (wired adb or Shizuku's wireless-debugging
   pairing), so its server runs as uid 2000. Shizuku started as root is *not*
   what the exploit expects.
2. Install [`app/RootMeIqooZ10.apk`](app/RootMeIqooZ10.apk) (also attached to the
   [latest release](https://github.com/melon4ik666/RootMeIqooZ10/releases/latest)),
   open it, grant the Shizuku permission.
3. Wait for the green `Ready` card — it shows the Shizuku uid, `boot_id`,
   whether `kernelsu` is already loaded, which profile matches the exact
   `uname -r`, and the sha256 of the installed `lpe`. A kernel without a matching
   embedded profile shows an "Unsupported kernel" card and refuses to install or
   run.
4. In `Root manager` pick the manager whose APK provides `ksud`: `Auto` selects
   the first installed of KernelSU, KernelSU Next, FinaSU, SukiSU Ultra
   (including legacy package), ReSukiSU, KowSU / SuperManager and KernelSU debug;
   `Custom package…` accepts any package name. The choice is stored in app
   preferences and written to `/data/local/tmp/su_manager_pkg`. Picking a listed
   manager that is not installed asks whether to install it: `Install`
   downloads the latest official APK from GitHub (checking the package name)
   and opens the system installer, or opens the project page for managers
   without a GitHub APK release; `Select without installing` keeps the choice.
5. `Probe` runs `lpe probe` (read-only). `Run` performs the exploit; the binary
   is extracted from the APK automatically if needed.
6. `Safe mode` switch (off by default) runs `lpe run safemode`, following
   GhostLock: before `ksud late-load` the rooted child creates a `disable`
   marker in every `/data/adb/modules/*/` directory except
   `ksu_antimagica_fix` (KernelSU Anti-Magica Fix) when present, then loads
   the KernelSU module. `Probe` is not affected.
7. The launcher refuses to run twice on the same boot (marker
   `/data/local/tmp/lpe/.last-run-boot`) and refuses when `kernelsu` is already
   live (`late-load` would be a no-op). Both gates can be overridden in the
   settings card. `Stop` kills the run by pid, and a 180 s timeout does the same.

The interface follows [GhostLock](https://github.com/alfzki/ghostlock-app)
(Miuix style): hero status card, device/info card, preference card, log in a
bottom sheet. The UI is bilingual: English by default, Russian on Russian
locales (`res/values` / `res/values-ru`), selectable per app in Android
settings.

### From a host

```bash
device-test/00-push.sh          # push lpe + scripts (old g74d1702 profile)
device-test/01-check.sh         # environment / profile sanity
device-test/02-run.sh run       # probe | leak | write | run, with gates
device-test/04-cleanup.sh
```

The `device-test/` scripts and their packed `lpe` are the old `g74d1702`
profile; for the newer kernels build `lpe-g0f62335d` (`./build.sh
lpe-g0f62335d target-6.1.145-g0f62335d.h`) or `lpe-g74f250df` (`./build.sh
lpe-g74f250df target-6.6.127-g74f250df.h`) and push it as
`/data/local/tmp/lpe/lpe`, or use the multi-profile APK.

Expected tail of a successful `run`:

```
[+] child report uid=0 euid=0
[+] CapBnd=000001ffffffffff CapEff=000001ffffffffff
[ksu] late-load rc=0
[ksu] module live
[ksu] enforce=Enforcing
[+] child exit=0
```

## Verified

- QEMU with the old phone `Image` and SELinux policy: `probe`, `leak`, `write`,
  `run` (including the negative `KSUD_MODE=plain` path) all behave.
- QEMU with the new iQOO Z10 5G OTA `Image` (`g0f62335d867d-ab16017550`):
  `probe`, `leak` (slide calibration), `write` (UAF + oracle-confirmed
  `boot_id` store) and the full `run` chain (cred/caps/SELinux, child `uid=0`,
  `ksud late-load` with the lab dummy module live, `child exit=0`) all pass.
- QEMU with the iQOO Z10 Turbo Pro PD2453 `Image`
  (`6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k`) and its ODM SELinux
  policy: `probe`, `leak --cpu 0`, `write` (oracle-confirmed `boot_id` store)
  and the full `run` chain pass — cred/caps/SELinux window, child
  `uid=0 euid=0`, `CapEff=000001ffffffffff`, permissive `u:r:shell:s0`,
  `ksud late-load` accepted. In `KSUD_MODE=plain` the module-live step aborts
  as expected; with the lab-only 6.6.127 dummy module stub
  (`KSUD_MODE=daemon-dummy`) `kernelsu` loads live, `ksud debug version`
  reports `Kernel Version: 1`, `enforce=Enforcing`, `child exit=0`.
- QEMU safe mode check (all three profiles use the same `vr.c` built with the
  `ksu_antimagica_fix` exception): with test module directories
  `ksu_antimagica_fix` and `zygisk_vector` present, `run safemode` logged
  `[safemode] keeping ksu_antimagica_fix`, `[safemode] disabled 1 module(s)`,
  created `disable` only in `zygisk_vector`, then completed `ksud late-load`
  (`late-load rc=0`, `[ksu] module live`, `child exit=0`).
- On the device (iQOO Z10 5G, `g74d1702` kernel, APK v1.8-test.2): the
  `Binary` action re-installed `lpe` over a root-owned leftover
  (`бинарник установлен, sha256 OK`, `644120` B,
  `ba4a79e5…`), and `Safe mode` worked end to end on the phone.
- On the device (old `g74d1702` kernel): three late-load runs succeeded (module
  live, `ksud 3.3.2`, `exit=0`, no leftover stage files, clean dmesg), plus a
  run with Vector/NeoZygisk/mountify modules enabled.
- On the device (new `g0f62335d` kernel, OTA `PD2456CF_EX_A_16.1.18.0.W30`):
  root live-confirmed on a vivo iQOO I2407 (iQOO Z10 5G) — KernelSU manager
  `v3.3.2 (32767-7)`, `Working [Jailbreak mode]`, kernel
  `6.1.145-android14-11-g0f62335d867d-ab16017550`, LKM, SELinux Enforcing,
  Seccomp Filter.
- On the device (iQOO Z10 Turbo Pro PD2453, firmware
  `PD2453_A_16.1.22.0.W10`, kernel
  `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k`, APK v1.6):
  root live-confirmed end to end — exact profile match `g74f250df`,
  `lpe-g74f250df` installed with sha256 OK, child `uid=0 euid=0`,
  `CapEff=000001ffffffffff`, `ksud=/data/adb/ksud`
  (`ksud 4.2.0-rc2-12-g487b32da`, uapi 4), `late-load rc=0`,
  `[ksu] module live`, `debug_version=Kernel Version: 35156`,
  `modules_final=1`, `enforce=Enforcing`, `exit=0` in 6.2 s, post-run
  `ksu=1`. The manager APK was not installed, so the standard
  `/data/adb/ksud` path was used.
- Launcher: builds with `app/build.sh`, installs with `pm install -r`, runs the
  exploit end to end through Shizuku; checked in both English and Russian
  locales. v1.4 embeds both profiles and selects by exact `uname -r`;
  manager selection now replaces a stale `/data/local/tmp/su_manager_pkg`
  instead of silently failing when it is root-owned (verified on device with
  FinaSU `me.yuki.fina`, `ksud 2.0.6`). v1.5 adds a GitHub latest-release
  check on start: an amber banner recommends updating and a dialog offers
  `Open release` / `Later` (once per tag); `Check for updates` re-checks on
  demand. v1.6 adds the iQOO Z10 Turbo Pro profile (`lpe-g74f250df`, exact
  full `uname -r` match including `-4k`); the APK builds with all three assets
  verified, the PD2453 binary passed the full QEMU suite including a live
  late-load of a lab 6.6.127 dummy module, and it is now live-confirmed on an
  iQOO Z10 Turbo Pro (PD2453). v1.7 asks whether to install a selected root
  manager that is not installed, downloads its official GitHub APK (API with
  HTML releases fallback, package-name check) and opens the system installer
  via a read-only `ApkFileProvider`; managers without a GitHub APK release
  open their page instead. v1.8 (`versionCode 12`) adds the `Safe mode`
  switch (`lpe run safemode`), which creates a `disable` marker in every
  `/data/adb/modules/*/` directory except `ksu_antimagica_fix` before
  `ksud late-load`, and fixes binary installation when the existing
  `/data/local/tmp/lpe/lpe` is owned by root (the APK now writes
  `lpe.tmp` and atomically replaces `lpe` with `mv -f`, avoiding the
  `EPIPE` broken-pipe error).

## Notes and limits

- A compatible `ksud` must be available: either already at `/data/adb/ksud`
  (used directly), or inside an installed KernelSU-family manager APK (the real
  `libksud.so` is extracted from the selected manager's `base.apk`, filtering
  out the antimagica stub). The manager package is still written to
  `/data/local/tmp/su_manager_pkg` (default KernelSU); the live PD2453 run
  worked with `/data/adb/ksud` even though the manager APK was not installed.
  The exploit only performs the late-load.
- `cgroup.memory=nokmem,nosocket` matters for the QEMU harness and the 6.6
  spray bucket (`kmalloc-2k` vs `kmalloc-cg-2k`); on the iQOO Z10 5G the stock
  configuration already behaves. On PD2453 the vendor DTB variants differ —
  all set `kasan=off`, Kera/Tuna add `cgroup.memory=nokmem,nosocket`, and
  Sun/SunP add `slub_debug=-` — so check `/proc/cmdline` on the live device
  before running.
- Each exploit binary targets one exact kernel build; the launcher picks the
  matching binary by full `uname -r`. Do not reuse a profile on another build.
  The iQOO Z10 5G OTA kernel profile has been validated from the Image, in
  QEMU, and confirmed on a live device running the new firmware (LKM jailbreak
  mode). The iQOO Z10 Turbo Pro 6.6 profile has been validated from the Image,
  in QEMU (including a full `late-load` of the lab 6.6.127 dummy module), and
  confirmed on a live iQOO Z10 Turbo Pro (PD2453). Keep a recovery path.

## Credits

- [`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
  — the original exploit and technique; **this repository is a port of it** to
  the iQOO Z10 5G and iQOO Z10 Turbo Pro kernels.
- [`alfzki/ghostlock-app`](https://github.com/alfzki/ghostlock-app) — the UI
  this launcher is modelled after.
- KernelSU — `ksud` late-load.

---

## По-русски

Эксплойт для **iQOO Z10 5G** (vivo I2407) и **iQOO Z10 Turbo Pro** (vivo V2453A /
PD2453) под три ядра и APK-лаунчер, который запускает его через Shizuku без ПК.
Это **порт**
[`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
(ветка `wacom-native`, iQOO Z9 Turbo): техника и исходники эксплойта оттуда,
здесь — профили под ядра Z10, обвязка `ksud late-load` и лаунчер.

Поддерживаемые ядра:

```
6.1.145-android14-11-g74d1702dab4d-ab14669069              (iQOO Z10 5G, заводская прошивка)
6.1.145-android14-11-g0f62335d867d-ab16017550              (iQOO Z10 5G, OTA PD2456CF_EX_A_16.1.18.0.W30)
6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k      (iQOO Z10 Turbo Pro, PD2453_A_16.1.22.0.W10)
```

- `./build.sh` — собрать старый `lpe`; `./build.sh lpe-g0f62335d
  target-6.1.145-g0f62335d.h` — собрать бинарник под OTA-ядро Z10 5G;
  `./build.sh lpe-g74f250df target-6.6.127-g74f250df.h` — под ядро 6.6.127
  iQOO Z10 Turbo Pro; `cd app && ./build.sh` — собрать APK со всеми тремя
  профилями.
- `app/RootMeIqooZ10.apk` — готовый лаунчер (интерфейс на английском по
  умолчанию, русский — на русской локали). Он сам выбирает бинарник по точному
  совпадению полной строки `uname -r`; для неизвестного ядра показывает
  «Неподдерживаемое ядро» и отказывается устанавливать/запускать lpe.
- Использование: поднимаешь Shizuku в режиме ADB (uid 2000), выдаёшь
  разрешение, ждёшь зелёную карточку «Готов», при необходимости выбираешь
  «Менеджер рута» (по умолчанию «Авто» — первый установленный форк KernelSU,
  можно указать свой пакет), затем «Проверить» и на холодной загрузке
  «Запустить». Если выбранный из списка менеджер не установлен, приложение
  спрашивает, установить ли его: «Установить» скачивает последний официальный
  APK с GitHub (с проверкой имени пакета) и открывает системный установщик,
  «Выбрать без установки» оставляет выбор; для менеджеров без GitHub-релизов
  (SukiSU Ultra legacy, KowSU / SuperManager, KernelSU debug) открывается
  страница загрузки. Версия APK 1.8 (`versionCode 12`).
- В v1.8 исправлена установка бинарника, если старый
  `/data/local/tmp/lpe/lpe` принадлежит root: APK пишет `lpe.tmp` и
  атомарно заменяет `lpe` через `mv -f` (ошибка `EPIPE (Broken pipe)` из
  тестовой сборки устранена), а при ошибке показывает stderr от `cat`.
- «Безопасный режим» (`Safe mode`, по умолчанию выключен) запускает
  `lpe run safemode` как в GhostLock: root-процесс создаёт маркер `disable`
  во всех каталогах `/data/adb/modules/*/`, кроме `ksu_antimagica_fix`
  (KernelSU Anti-Magica Fix, если он есть), и затем загружает модуль
  KernelSU через `ksud late-load`. На `probe` не влияет.
- Гейты: отказ при уже загруженном `kernelsu` и при повторном запуске на той же
  загрузке (маркер `.last-run-boot`); таймаут 180 с; «Остановить» убивает
  процесс по pid.
- Адреса в `target-6.1.145-g74d1702.h`, `target-6.1.145-g0f62335d.h` и
  `target-6.6.127-g74f250df.h` верны **только** для соответствующих сборок
  ядра. Профиль iQOO Z10 5G OTA проверен по `Image` и в QEMU
  (probe/leak/write/run) и подтверждён на живом vivo iQOO I2407 с новой
  прошивкой: KernelSU `v3.3.2 (32767-7)`, `Working [Jailbreak mode]`, ядро
  `6.1.145-android14-11-g0f62335d867d-ab16017550`, LKM, SELinux Enforcing,
  Seccomp Filter. Профиль iQOO Z10 Turbo Pro (6.6.127) проверен по `Image` и
  в QEMU (probe/leak/write/run, `uid=0`, SELinux permissive, `ksud late-load`
  принят; с лабораторной заглушкой модуля под 6.6.127 модуль `kernelsu`
  полностью загружается: `[ksu] module live`, `Kernel Version: 1`,
  `enforce=Enforcing`, `child exit=0`). Профиль подтверждён на живом iQOO
  Z10 Turbo Pro (PD2453, прошивка PD2453_A_16.1.22.0.W10) через APK v1.6:
  точное совпадение `g74f250df`, `lpe-g74f250df` установлен (sha256 OK),
  `uid=0 euid=0`, полные caps, `ksud=/data/adb/ksud`
  (`ksud 4.2.0-rc2-12-g487b32da`), `late-load rc=0`, `[ksu] module live`,
  `Kernel Version: 35156`, `modules_final=1`, `enforce=Enforcing`, `exit=0`
  за 6.2 с, после выхода `ksu=1`. APK-менеджера на телефоне не было —
  сработал стандартный путь `/data/adb/ksud`.

Предупреждение: это эксплуатация ядра, возможны паника и потеря данных.
Только своё устройство и только подходящая версия ядра.
