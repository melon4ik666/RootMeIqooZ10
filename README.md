# RootMeIqooZ10

Local privilege escalation (LPE) for the **iQOO Z10 5G** (vivo I2407) and a
phone-only launcher that runs it through **Shizuku**, without a PC.

**This is a port.** The technique and the exploit sources come from
[`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
(the `wacom-native` branch, written for vivo iQOO Z9 Turbo). This repository
retargets it to the iQOO Z10 5G kernel, adds the per-device profile header, the
`ksud` late-load glue and the APK launcher. If you are looking for the original
work, start there.

Kernel the profile was built for:

```
6.1.145-android14-11-g74d1702dab4d-ab14669069
arm64 · 4 KiB pages · SELinux enforcing · entered as u:r:shell:s0 (uid 2000)
```

> **Warning.** This is a kernel exploit. It writes into kernel memory and then
> late-loads a KernelSU module. A wrong profile address, a different kernel
> build or a mistimed run can panic the device or corrupt data. Only run it on
> your own phone, only with the exact kernel build above, and keep a way to
> recover. No warranty of any kind.

## What is here

| path | purpose |
|---|---|
| `src/` | exploit sources (`main.c` modes, `trace.c` ring/KASLR oracle, `uaf.c` UHID + skb spray, `cred.c`, `selinux.c`, `ksu.c`, `vr.c`, `util.c`) |
| `build.sh` | builds a static aarch64 `lpe` from `src/` + the target profile |
| `target-6.1.145-g74d1702.h` | exact addresses/offsets for this kernel build |
| `target-report.md` | how every address, offset and size was derived |
| `device-test/` | scripts used on the phone (`01-check`, `02-run`, `03-run-from-host`, `04-cleanup`) |
| `app/` | RootMeIqooZ10 APK: sources, `build.sh`, bilingual resources (English default + Russian), the embedded `lpe`, screenshots |
| `app/REVIEW.md` | code review notes for the launcher |
| `app/ref/ghostlock-notes.md` | UI reference notes (GhostLock / Miuix metrics) |

The lab harness (QEMU with the real phone `Image` and policy) and the host-side
test scaffolding are **not** part of this repository.

## How it works

1. **Profile.** `target.h` holds absolute `/proc/kallsyms` addresses of the
   reference boot (`_text = 0xffffffef43e00000`). At runtime the KASLR slide is
   calibrated from `TIMER_SITE_STATIC`, so the exploit is slide-independent for
   *this exact* kernel build. Addresses from any other build are invalid.
2. **Spray.** A UHID touch/pad pair is opened and the sibling `touch_input`
   object (`kmalloc-2k`, `sizeof(input_dev) = 1608`) is freed; `1664`-byte skb
   payloads (aligned `skb_shared_info` → 2048) reclaim the slot, giving an
   oracle that confirms exactly which record was reclaimed.
3. **Write.** The reclaimed record is used as an 8-byte write primitive; it is
   used to patch `cred` (uid/gid) and to open a permissive SELinux window at
   `selinux_state - 7`.
4. **Root.** A child re-executes itself, reports `uid=0 euid=0` and
   `CapBnd=CapEff=000001ffffffffff`, then `ksud` is resolved from the installed
   KernelSU-family manager app (selected in the launcher, written to
   `/data/local/tmp/su_manager_pkg`) and `ksud late-load` brings the module live.
5. **Launcher.** The APK embeds the `lpe` binary, extracts it to
   `/data/local/tmp/lpe/lpe`, and executes it through Shizuku in **ADB mode**
   (uid 2000 / `u:r:shell:s0`, the context the exploit expects).

## Build

Exploit (aarch64 toolchain):

```bash
./build.sh              # → ./lpe
```

App (no Gradle, no AndroidX; needs `android.jar`, `aapt2`, `d8`, `apksigner`,
`zipalign` — see the header of `app/build.sh`):

```bash
cd app && ./build.sh    # → app/RootMeIqooZ10.apk
```

`app/build.sh` refuses to build if `app/assets/lpe` does not match the expected
size and sha256:

```
659672 B  sha256 128042b1f405774f45977e3d36e3b378aeccbd6fc27ca57a6b39b66cbe0b442c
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
   whether `kernelsu` is already loaded, and the sha256 of the installed `lpe`.
4. In `Root manager` pick the manager whose APK provides `ksud`: `Auto` selects
   the first installed of KernelSU, KernelSU Next, FinaSU, SukiSU Ultra
   (including legacy package), ReSukiSU, KowSU / SuperManager and KernelSU debug;
   `Custom package…` accepts any package name. The choice is stored in app
   preferences and written to `/data/local/tmp/su_manager_pkg`.
5. `Probe` runs `lpe probe` (read-only). `Run` performs the exploit; the binary
   is extracted from the APK automatically if needed.
6. The launcher refuses to run twice on the same boot (marker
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
device-test/00-push.sh          # push lpe + scripts
device-test/01-check.sh         # environment / profile sanity
device-test/02-run.sh run       # probe | leak | write | run, with gates
device-test/04-cleanup.sh
```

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

- QEMU with the real phone `Image` and SELinux policy: `probe`, `leak`,
  `write`, `run` (including the negative `KSUD_MODE=plain` path) all behave.
- On the device: three late-load runs succeeded (module live, `ksud 3.3.2`,
  `exit=0`, no leftover stage files, clean dmesg), plus a run with
  Vector/NeoZygisk/mountify modules enabled.
- Launcher: builds with `app/build.sh`, installs with `pm install -r`, runs the
  exploit end to end through Shizuku; checked in both English and Russian
  locales.

## Notes and limits

- A KernelSU-family manager must already be installed (the manager app is what
  provides `ksud`); the exploit only performs the late-load. The antimagica stub
  shipped in some manager APKs is detected and skipped — the real `libksud.so`
  is extracted from the selected manager's `base.apk`.
- `cgroup.memory=nokmem,nosocket` matters for the QEMU harness (spray bucket);
  on the phone the stock configuration already behaves.
- The exploit targets one kernel build. Do not reuse the profile.

## Credits

- [`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
  — the original exploit and technique; **this repository is a port of it** to
  the iQOO Z10 5G kernel.
- [`alfzki/ghostlock-app`](https://github.com/alfzki/ghostlock-app) — the UI
  this launcher is modelled after.
- KernelSU — `ksud` late-load.

---

## По-русски

Эксплойт для **iQOO Z10 5G** (vivo I2407) на ядре
`6.1.145-android14-11-g74d1702dab4d-ab14669069` и APK-лаунчер, который запускает
его через Shizuku без ПК. Это **порт**
[`Yukaneko520/RootMyZ9Turbo`](https://github.com/Yukaneko520/RootMyZ9Turbo/tree/wacom-native)
(ветка `wacom-native`, iQOO Z9 Turbo): техника и исходники эксплойта оттуда,
здесь — профиль под ядро Z10, обвязка `ksud late-load` и лаунчер.

- `./build.sh` — собрать `lpe`; `cd app && ./build.sh` — собрать APK.
- `app/RootMeIqooZ10.apk` — готовый лаунчер (интерфейс на английском по
  умолчанию, русский — на русской локали): поднимаешь Shizuku в режиме ADB
  (uid 2000), выдаёшь разрешение, ждёшь зелёную карточку «Готов», при
  необходимости выбираешь «Менеджер рута» (по умолчанию «Авто» — первый
  установленный форк KernelSU, можно указать свой пакет), затем «Проверить» и на
  холодной загрузке «Запустить».
- Гейты: отказ при уже загруженном `kernelsu` и при повторном запуске на той же
  загрузке (маркер `.last-run-boot`); таймаут 180 с; «Остановить» убивает
  процесс по pid.
- Адреса в `target-6.1.145-g74d1702.h` верны **только** для этой сборки ядра.

Предупреждение: это эксплуатация ядра, возможны паника и потеря данных.
Только своё устройство и только эта версия ядра.
