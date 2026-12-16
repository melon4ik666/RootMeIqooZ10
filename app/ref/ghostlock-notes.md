# Как устроен GhostLock (по исходникам) и что из этого взято

Источник: <https://github.com/alfzki/ghostlock-app>, APK на телефоне —
`com.ghostlock.app` 1.2.
Разбор APK (палитра со скриншотов, `strings`, ресурсы) остался ниже как
перекрёстная проверка.

## Стек

- Kotlin + Jetpack Compose, Gradle, MVVM (`GhostlockViewModel` 1.5k строк,
  `GhostlockUiState` + `GhostlockActions`).
- UI-библиотека — **Miuix** (`top.yukonga.miuix.kmp`), то есть вид MIUI/HyperOS:
  `MiuixTheme(darkColorScheme())`, `TopAppBar`, `Card`, `SwitchPreference`,
  `ArrowPreference`, `OverlayBottomSheet`, `OverlayDialog`, `TextButton`.
- Экраны — `NavDisplay` (навигация свайпом назад), главный экран один,
  остальное (`Advanced`, `About`, `Parameters`, `LoadConfig`, `Builtin`,
  профили, overrides) — отдельные экраны.
- Shizuku — через `ShizukuUserService` + AIDL (`app/src/main/aidl/...`),
  а не через `newProcess`, как у нас.

## Главный экран (`GhostlockUI.kt`)

`LazyColumn` с `contentPadding` = по 12dp по бокам (на широких экранах —
центрирование до 800dp), `Arrangement.spacedBy(12.dp)`, элементы:

1. `TopAppBar(title = "GhostLock")` — крупный заголовок, скроллится.
2. `ActivationStatusCard` — `Card`, `heightIn(min = 110.dp)`, кликабельная
   (`PressFeedbackType.Tilt`). Внутри `Box`: текст с padding
   `start 16 / top 14 / end 120 / bottom 14` и **иконка 110dp** в
   `Alignment.BottomEnd` с `offset(x = 27.dp, y = 31.dp)` — её срезает угол
   карточки. Заголовок 22sp SemiBold, подпись 15sp.
   Цвета (не dynamic): фон `#1A3825` «Supported», `#3E2F1B` «нет доступа»,
   `errorContainer` «не поддерживается»; иконки `#36D167` / `#F5A623` /
   `#F72727`.
3. `DeviceInfoCard` — `insideMargin = 16.dp`, между парами 20dp, в паре:
   подпись **18sp Medium** сверху, значение **14sp с alpha 0.68** снизу.
   Поля: Device / SoC / Kernel.
4. `Card` с предпочтениями: `OverlaySpinnerPreference` («CPU cores»),
   `SwitchPreference` («Safe mode», «Run via Shizuku»).
5. `Card` с `ArrowPreference` «Advanced options» / «Profiles, debug logs, and
   test settings» и шевроном `›`.
6. `RunButton` — `TextButton` на всю ширину, `textButtonColorsPrimary()`;
   пока профиль невалиден — неактивна, а поверх лежит прозрачный `Box`,
   который показывает диалог с объяснением.

## Оверлеи

- `GhostlockExecutionSheet` — `OverlayBottomSheet(show, title="Log",
  startAction = copy icon, endAction = close icon)`, внутри `LogPanel`:
  `#0B1220`, радиус 8dp, padding 12dp, моноширинный 12sp / line-height 16sp,
  цвета строк `#FF6B6B` / `#5FD68A` / `#FFC94D` / `#60A5FA` / `#D1D5DB`,
  автоскролл к последней строке.
- `GhostlockDialog` — `OverlayDialog`: карточка почти на всю ширину (по бокам
  ~12dp), радиус 28dp, заголовок по центру, тело 15sp, одна синяя кнопка.
  Пример на скриншоте: «Previous run interrupted» + «Dismiss».

## Палитра (совпадает с разбором APK)

| Элемент | Значение |
|---|---|
| фон страницы | `#000000` |
| карточки | `#242424`, радиус 16dp |
| диалоги/шиты | `#242424`, радиус 28dp |
| primary (кнопки, свитчи) | `#277AF7` |
| текст | `#E6E8EB` / `#F2F2F2` |
| вторичный текст | ~68% белого (`#A2A6AB`) |
| трек выключенного свитча | `#4A4A4A`, ползунок белый |

Ресурсы приложения (`res/values/colors.xml`) содержат ещё светлую тему:
`accent #2563EB`, `bg #F7F8FA`, `text_primary #111827` — у нас тема только
тёмная.

## Что перенесено в RootMeIqooZ10

- 12dp боковые отступы, 12dp между карточками, карточки `#242424`/16dp;
- hero-карточка `minHeight 110dp` с гигантским глифом (110dp, offset
  −27/−31dp, `setClipToOutline(true)`), заголовок 22sp, подпись 15sp,
  цвета `#1A3825` / `#3E2F1B` / `#4A1D1D`, глифы ✓ / ! / ✕;
- пары «подпись 18sp Medium + значение 14sp alpha 68%», шаг 20dp;
- строки свитчей и строки со шевроном по 56dp, подписи 16sp, описания 14sp;
- кнопка «Запустить» 52dp/14dp, синяя `#277AF7`;
- лист лога: заголовок «Лог» + иконки копирования/закрытия, панель
  `#0B1220`/8dp, моно 12sp/line-height 16sp, текст `#D1D5DB`;
- диалог подтверждения — карточка 28dp, заголовок 22sp по центру, тело 15sp,
  синяя кнопка 48dp.

Чего сознательно нет: навигации свайпом, спиннера выбора ядра, профилей,
парсера OTA — у нас другая задача (запуск `lpe`), поэтому вместо этого
строки «Проверить» / «Бинарник» и три свитча-гейта.
