# RootMeIqooZ10 — lpe launcher APK via Shizuku (v1.8)

Runs `lpe` on the phone without a PC: commands are executed by Shizuku
(uid 2000, `u:r:shell:s0` — the same context as `adb shell`). Three
kernel-profile binaries are embedded in the APK and the launcher selects the
matching one by an exact full-string comparison with `uname -r`, extracting it
automatically.

The UI is bilingual: **English is the default**, Russian is used on Russian
locales (Android resources, `res/values` / `res/values-ru`).

## What is inside

- `AndroidManifest.xml` — `ShizukuProvider` (authority `org.rootme.iqooz10.shizuku`),
  permissions `moe.shizuku.manager.permission.API_V23`, `INTERNET` (latest-release
  check and manager downloads) and `REQUEST_INSTALL_PACKAGES` (manager install on
  request), `queries` for Shizuku and the known root managers, read-only
  `ApkFileProvider` (authority `org.rootme.iqooz10.apkfiles`, not exported,
  `grantUriPermissions`), `minSdk 30`, `targetSdk 36`.
- `src/org/rootme/iqooz10/MainActivity.java` — all logic: status, gates, launch,
  log streaming, Stop, binary installation, manager selection and manager
  install flow.
- `src/org/rootme/iqooz10/ApkFileProvider.java` — read-only `content://` provider
  for downloaded manager APKs in `cacheDir/manager-apk/`, so the system package
  installer gets a granted URI (`DISPLAY_NAME`/`SIZE` query, read-only
  `openFile`, rejects path traversal).
- `res/values/strings.xml` — English strings (175 keys);
  `res/values-ru/strings.xml` — Russian translation (same 175 keys).
- `res/mipmap-*` — launcher icon: legacy PNGs per density plus an adaptive icon
  (`mipmap-anydpi-v26/ic_launcher.xml`, white background, chip glyph foreground
  and a monochrome layer for themed icons); `icon.png` is a 512px preview.
- `assets/lpe-g74d1702` — exploit for kernel release
  `6.1.145-android14-11-g74d1702dab4d-ab14669069` (profile tag `g74d1702`),
  `644120` B, sha256
  `ba4a79e5a1c5f804d3dfe5aca7650c7f93b49393e2b2fc6ba3b85485c75e6f02`.
- `assets/lpe-g0f62335d` — exploit for kernel release
  `6.1.145-android14-11-g0f62335d867d-ab16017550` (profile tag `g0f62335d`),
  `644120` B, sha256
  `8ff77fac8916a00890595cf4269a14274c1491e4e3b1af10884644ee0e1c3290`.
- `assets/lpe-g74f250df` — exploit for kernel release
  `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k` (iQOO Z10 Turbo Pro
  PD2453; profile tag `g74f250df`), `644120` B, sha256
  `7f692379331138c0f2fdf921fdd46e42532d97f5ad9aaf356baa0ae45d39eb85`.
- No generic `assets/lpe` is shipped; the three profile assets are the only
  binaries in the APK.
- `libs/*.jar` — Shizuku API **13.1.0** (`api`, `provider`, `aidl`, `shared`):
  in 13.1.1+ `Shizuku.newProcess` became `private`, and 13.1.0 is the last
  version with the public method, so that is what is used (details in
  `libs/REPORT.md`).
- `build.sh` — Gradle-free build: aapt2 compile/link → javac (JDK 17) → d8 →
  zip → zipalign → apksigner.

## Build

```bash
cd app
./build.sh          # → app/RootMeIqooZ10.apk
```

The script verifies that `assets/lpe-g74d1702`, `assets/lpe-g0f62335d` and
`assets/lpe-g74f250df` exist and match their expected sizes and sha256; it
fails if any binary is missing or replaced. If an asset is absent it may be
copied from `../lpe` (old profile), `../lpe-g0f62335d` (iQOO Z10 5G OTA;
`../lpe-new` is also accepted) or `../lpe-g74f250df` (iQOO Z10 Turbo Pro 6.6;
`../lpe-pd2453` is also accepted) and is then verified. The script also
compiles `res/` with `aapt2 compile`/`link --java` so `R.string.*` is generated
for `javac`. The APK is version 1.8 (`versionCode 12`).

## Install

```bash
adb install -r app/RootMeIqooZ10.apk
```

or open the APK with a file manager. The signature is a debug one
(`app/debug.keystore`, generated on first build), so updates install over the
existing app.

## Interface

Modelled after GhostLock — sources <https://github.com/alfzki/ghostlock-app>
(Kotlin/Compose + the **Miuix** library, MIUI/HyperOS style). Source and palette
notes are in `ref/ghostlock-notes.md`. This APK has no AndroidX, so the layout is
built programmatically, but repeats the original metrics:

| Item | GhostLock | Ours |
|---|---|---|
| background | `#000000` | `#000000` |
| cards | `#242424`, 16dp | same |
| padding | 12dp sides, 12dp between cards | same |
| hero | min 110dp, 110dp glyph clipped by the corner (`offset −27/−31dp`) | same |
| hero text | 22sp / 15sp | same |
| label/value pairs | 18sp Medium / 14sp 68% | same |
| switches, `›` rows | 56dp height, 16sp / 14sp | same |
| primary button | 52dp, `#277AF7` | same |
| log | `#0B1220`, 8dp, mono 12sp/16sp | same |
| dialog | 28dp card, 22sp title | same |

Screen layout: title `RootMeIqooZ10`, hero status card (`Ready`,
`KernelSU loaded`, `Shizuku is not running`, …; tap to re-check), the
`Device / Kernel / boot_id / KernelSU / Boot marker / lpe / Shell / Root manager`
card, the switches card (`Show output`, `Safe mode`, `KSU already loaded`,
`Repeat on this boot`), the action rows (`Root manager ›`, `More ›`, `Probe ›`, `Binary ›`,
`Check for updates`), and a pinned blue `Run` button at the bottom (red `Stop`
while running).

The log is a bottom sheet, like GhostLock's `OverlayBottomSheet`: title `Log`,
copy and close icons, a `#0B1220` panel with monospace text. Launch confirmation
is a custom dark dialog like "Previous run interrupted".

Screenshots: `app/screenshot-main.png` (Russian on a ru device),
`app/screenshot-en.png` (English), `app/screenshot-advanced.png`,
`app/screenshot-log.png`.

### Languages

`res/values/strings.xml` is English, `res/values-ru/strings.xml` is Russian.
The app follows the system locale; a per-app language can be set in Android
Settings → Apps → RootMeIqooZ10 → Language (or with
`cmd locale set-app-locales org.rootme.iqooz10 --locales en`). Technical
identifiers (`lpe`, `boot_id`, `kernelsu`, command names, log prefixes) are
intentionally not translated.

## Usage

1. Start Shizuku in **ADB** mode (wired or wireless adb). Shizuku must be
   restarted after a reboot — the app detects this and shows the red
   "Shizuku is not running" card (tap the card to re-check).
2. Open RootMeIqooZ10 → grant permission in the Shizuku dialog.
3. Status shows: Shizuku uid/API, `boot_id`, `kernelsu` (loaded or not), the
   `.last-run-boot` marker, size and sha256 of the installed `lpe` with the
   selected profile tag, and the selected root manager with its installed
   state. The kernel release is matched exactly against the three profiles
   above; an unsupported kernel shows a red "Unsupported kernel" card, marks
   the `lpe` row as unsupported, and refuses install/probe/run with a localized
   message.
4. `Root manager` — choose the manager whose APK provides `ksud` for
   `late-load`. `Auto` picks the first installed manager from the list:
   KernelSU (`me.weishu.kernelsu`), KernelSU Next (`com.rifsxd.ksunext`),
   FinaSU (`me.yuki.fina`), SukiSU Ultra (`com.sukisu.nova`, with
   `com.sukisu.ultra` as legacy), ReSukiSU (`com.resukisu.resukisu`),
   KowSU / SuperManager (`com.kowx712.supermanager`), KernelSU debug
   (`me.weishu.kernelsu.pr`). `Custom package…` accepts any package name.
   The choice is stored in app preferences, and the resolved package is written
   to `/data/local/tmp/su_manager_pkg` before probe/run; the launch
   confirmation shows it too.
   If a listed manager is **not installed**, tapping it opens a
   `Manager not installed` dialog with `Install`, `Select without installing`
   and `Cancel`. `Install` stores the selection, checks
   `canRequestPackageInstalls()` (if needed it opens the system
   “Install unknown apps” screen and continues on return), looks up the latest
   official release on GitHub (Releases API, with the public `releases` /
   `expanded_assets` HTML pages as a fallback when the unauthenticated API is
   rate-limited), downloads the arm64/generic APK to `cacheDir/manager-apk/`
   (`*.part` while downloading, progress percentage, cancel button), verifies
   the ZIP magic and that `getPackageArchiveInfo(...).packageName` matches the
   selected package, and hands it to the system installer via
   `Intent.ACTION_VIEW` + `content://` URI with a temporary read grant.
   Spoofed KernelSU Next builds and non-arm64 ABI splits are skipped. Managers
   without an official GitHub APK release (SukiSU Ultra legacy, KowSU /
   SuperManager, KernelSU debug) show `Open page` instead and open their
   download page in the browser.
5. Updates — on start the app checks the latest GitHub release of this
   repository (HTTPS, `INTERNET`); when a newer version exists it shows an
   amber banner with a recommendation to update and a one-time dialog with
   `Open release` / `Later`. `Check for updates` repeats the check on demand
   and reports `You are on the latest version` or the error. The last
   seen tag is cached in app preferences.
6. `Safe mode` switch (off by default) — runs `lpe run safemode`. Following
   GhostLock's `safe_mode`, before `ksud late-load` the rooted child creates a
   `disable` marker in every `/data/adb/modules/*/` directory except
   `ksu_antimagica_fix` (KernelSU Anti-Magica Fix) when present, then loads
   the KernelSU module. `Probe` never disables modules.
7. `Probe` — `lpe probe`, read-only.
8. `Run` — `lpe run` (or `lpe run safemode`) with confirmation. The binary is
   extracted from assets automatically if needed; the separate `Binary` row
   forces reinstall.
9. `Stop` — `kill -9` via the pid file `/data/local/tmp/lpe/.run.pid`; a 180 s
   timeout does the same.

### Gates (same as `device-test/02-run.sh`)

| Condition | Behaviour |
|---|---|
| `kernelsu` already in `/proc/modules` | refuse until the "KSU already loaded" switch is on (late-load would be a no-op) |
| `.last-run-boot` == current `boot_id` | refuse until the "Repeat on this boot" switch is on |
| after start | `boot_id` is written to `.last-run-boot` |
| 180 s timeout | process is killed, `! timeout` is written to the log |

`Safe mode` only affects `run` (not `probe`). Like GhostLock, it leaves the
`disable` markers in the module directories — modules stay disabled until
they are re-enabled in the root manager.

Binary installation writes `lpe.tmp` and then atomically replaces `lpe`
with `mv -f`, so it also works when `/data/local/tmp/lpe/lpe` is a
root-owned leftover from `device-test/` (the Shizuku shell cannot
overwrite that inode in place; previously this failed with `EPIPE`).
On a `cat` failure the app reports `cat`'s stderr instead of a bare
broken-pipe error.

### Log

- "Show output" on — lines stream into the `Log` sheet in real time (the sheet
  opens by itself when a run starts);
- off — the process still runs, the UI is just not updated (faster on slow
  devices), and the log is still written on completion to
  `/data/local/tmp/lpe/logs/app-YYYYMMDD-HHMMSS.log`;
- `Copy` / `Share` in the log sheet hand over the whole accumulated log;
- in parallel everything goes to logcat under the `RootMeIqooZ10` tag.

## What the app does not do

- it does not contain `ksud` — the exploit uses `/data/adb/ksud` when present,
  otherwise resolves it from the selected manager app's `base.apk`
  (`/data/local/tmp/su_manager_pkg`, default KernelSU), filtering out the
  antimagica stub; on a live PD2453 run without a manager APK the standard
  `/data/adb/ksud` path worked;
- it does not install manager APKs silently: a requested manager APK is
  downloaded from the project's official GitHub release, checked against the
  expected package name and passed to the Android system installer, which asks
  for confirmation; managers without an official GitHub APK release are opened
  in the browser instead;
- it does not auto-start or reboot the phone;
- it does not work when Shizuku is running as root (uid 0): the LPE is
  pointless there, and the status card shows the server uid anyway.

---

## По-русски

Лаунчер `lpe` через Shizuku (режим ADB, uid 2000). Интерфейс на английском по
умолчанию и на русском для русской локали (`res/values` + `res/values-ru`),
язык можно переопределить для приложения в настройках Android.

- Сборка: `cd app && ./build.sh` → `app/RootMeIqooZ10.apk`.
- Установка: `adb install -r app/RootMeIqooZ10.apk`.
- Использование: поднять Shizuku в режиме ADB, открыть приложение, выдать
  разрешение, дождаться зелёной карточки «Готов», «Проверить» (`lpe probe`),
  затем на холодной загрузке «Запустить» (`lpe run`).
- «Безопасный режим» (`Safe mode`, по умолчанию выключен) запускает
  `lpe run safemode` как в GhostLock: перед `ksud late-load` root-процесс
  создаёт маркер `disable` во всех `/data/adb/modules/*/`, кроме
  `ksu_antimagica_fix` (KernelSU Anti-Magica Fix, если он есть), и затем
  загружает модуль KernelSU. `Probe` модули не трогает.
  Безопасный режим, как и в GhostLock, оставляет маркеры `disable` —
  модули остаются отключёнными, пока их не включат в менеджере рута.
- Установка бинарника пишет `lpe.tmp` и атомарно заменяет `lpe`
  через `mv -f`, поэтому работает и поверх root-овского файла,
  оставшегося от `device-test/` (раньше это давало `EPIPE`).
- Гейты: отказ при уже загруженном `kernelsu` и при повторном запуске на той же
  загрузке (маркер `.last-run-boot`); оба обходятся переключателями. Таймаут
  180 с, «Остановить» убивает процесс по pid.
- Профили ядра: в APK встроены три бинарника `lpe` —
  `assets/lpe-g74d1702` (ядро `6.1.145-android14-11-g74d1702dab4d-ab14669069`,
  sha256 `ba4a79e5a1c5f804d3dfe5aca7650c7f93b49393e2b2fc6ba3b85485c75e6f02`,
  644120 Б), `assets/lpe-g0f62335d` (ядро
  `6.1.145-android14-11-g0f62335d867d-ab16017550`, sha256
  `8ff77fac8916a00890595cf4269a14274c1491e4e3b1af10884644ee0e1c3290`,
  644120 Б) и `assets/lpe-g74f250df` (ядро
  `6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k` для iQOO Z10 Turbo
  Pro PD2453, sha256
  `7f692379331138c0f2fdf921fdd46e42532d97f5ad9aaf356baa0ae45d39eb85`,
  644120 Б). Профиль выбирается точным совпадением полной строки `uname -r`;
  для неподдерживаемого ядра показывается «Неподдерживаемое ядро», а
  установка/проверка/запуск отказывают с сообщением. Версия APK 1.8
  (`versionCode 12`).
- Проверка обновлений: при старте приложение запрашивает последний релиз
  GitHub; если доступна более новая версия, показывается жёлтый баннер с
  рекомендацией обновить и однократное окно «Открыть релиз» / «Позже».
  Пункт «Проверить обновления» повторяет проверку вручную.
- Менеджер рута: строка «Менеджер рута» в карточке и действий. «Авто» берёт
  первый установленный из списка (KernelSU, KernelSU Next, FinaSU, SukiSU Ultra,
  SukiSU Ultra legacy, ReSukiSU, KowSU / SuperManager, KernelSU debug); можно
  выбрать конкретный или ввести свой пакет. Выбор пишется в
  `/data/local/tmp/su_manager_pkg` перед `probe`/`run`, пакет показывается в
  подтверждении запуска.
- Если выбранный из списка менеджер не установлен, приложение спрашивает
  «Менеджер не установлен» с кнопками «Установить», «Выбрать без установки» и
  «Отмена». «Установить» запоминает выбор, при необходимости открывает
  системное разрешение «Установка неизвестных приложений» и по возвращении
  продолжает, находит последний официальный релиз на GitHub (Releases API, а
  при исчерпании лимита — публичные HTML-страницы релизов), скачивает
  arm64/универсальный APK в `cacheDir/manager-apk/` с прогрессом и отменой,
  проверяет, что это APK и что `packageName` совпадает с выбранным пакетом, и
  открывает системный установщик через `content://`-URI (`ApkFileProvider`).
  Spoofed-сборки KernelSU Next и не-arm64 сплиты пропускаются. Для менеджеров
  без официального APK в GitHub-релизах (SukiSU Ultra legacy, KowSU /
  SuperManager, KernelSU debug) кнопка меняется на «Открыть страницу» и
  открывает страницу загрузки в браузере.
- Лог — нижний лист, пишется в `/data/local/tmp/lpe/logs/app-*.log` и в logcat
  с тегом `RootMeIqooZ10`.
