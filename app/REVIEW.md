# Ревью лаунчера (замечания и что исправлено)

Проверялись `MainActivity.java`, `AndroidManifest.xml`, `build.sh`. Ниже —
только то, что реально влияло на работу.

## Блокеры (были — исправлено)

### 1. `Process.waitFor(timeout, TimeUnit)` не работает с Shizuku

`ShizukuRemoteProcess` (см. `javap` в `libs/REPORT.md`) наследует
`waitFor(long, TimeUnit)` от `java.lang.Process` — тот опрашивает `exitValue()`
и бросает `IllegalThreadStateException`, пока процесс жив. У Shizuku свой метод
`waitForTimeout(long, TimeUnit)`, который спрашивает сервер.

Раньше это ломало `exec()`, `installBinarySync()` и `dumpLog()` на любой
команде длиннее мгновения. Теперь есть хелперы:

```java
awaitExit(p, seconds)   // waitForTimeout для ShizukuRemoteProcess, waitFor для остальных
exitCode(p)             // -1, если процесс ещё жив
alive(p)                // remote.alive() / exitValue()
```

### 2. `runProcess()` без `finally`

Любое исключение оставляло заармлённый `timeoutKill` (через 180 с убил бы уже
следующий запуск), живой `proc` и не закрытые потоки чтения. Теперь тело в
`try/finally`: `removeCallbacks(timeoutKill)`, `proc = null`, `destroy()`, если
процесс ещё жив.

### 3. Маркер писался до запуска чтения вывода

`lpe` мог заполнить 64 КБ pipe-буфера и заблокироваться, пока мы писали
`.last-run-boot` отдельной командой. Теперь потоки чтения стартуют сразу после
`newProcess()`, и ошибка записи маркера пишется в лог явно.

## Остальное (исправлено)

- **Гонки по `logBuf`**: `indexOf("[ksu] module live")` и кнопка «Очистить»
  трогали буфер без лока — добавлен `clearLog()` и синхронизация при вердикте.
- **«Остановить»**: pid читается один раз и передаётся в `kill -9` явно,
  повторные нажатия игнорируются (`stopping`), `.run.pid` удаляется только если
  в нём тот же pid.
- **«Бинарник»**: установка больше не идёт параллельно с запуском (общий
  `busy`), запись в stdin ограничена 60 с, проверяется `exit` код.
- **`dumpLog()`**: `mkdir -p logs`, читается stderr, «лог сохранён» пишется
  только при `exit=0`; раньше сообщение об успехе появлялось всегда.
- **UI-поток**: `showLog` — `volatile`-снимок вместо чтения `Switch` из фонового
  потока; обновление `TextView` склеивается (`logDirty` + `flushLog`), а не
  перерисовывает 200 КБ на каждую строку; `confirmAndStart()` больше не делает
  binder-вызовов на main-потоке (берёт кэш `stShizuku`/`stPerm`).
- **`refreshStatus()`**: не запускается параллельно (`refreshing`), а после
  прогона вызывается с `updateHero=false`, чтобы вердикт «Root получен» не
  затирался статусом `kernelsu`.
- **ENV для дочерних процессов**: добавлены `ANDROID_ROOT=/system`,
  `ANDROID_DATA=/data` — `pm`/`unzip`/скрипты внутри `lpe` получают привычное
  окружение.

## Осознанно оставлено

- `android:debuggable="true"` — сборка и так подписана `app/debug.keystore`,
  а debug позволяет `run-as`/logcat при разборе проблем на устройстве.
- `libs/*.jar` — Shizuku API **13.1.0**: в 13.1.1+ `Shizuku.newProcess` стал
  `private`, сборка с 13.1.5 не компилируется. `build.sh` падает, если набор
  подменили.
- `RUN_TIMEOUT_MS = 180_000` и порядок гейтов — как в `device-test/02-run.sh`.
