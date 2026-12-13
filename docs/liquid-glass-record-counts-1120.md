# Liquid Glass: записи слоёв и что из них измеримо без устройства (#1120)

Исследование по Issue #1120. Здесь зафиксировано, **что именно** BeyGram пишет в `GraphicsLayer`, с какой частотой,
какие счётчики уже есть и чего в текущем pipeline не хватает. Чисел с устройства в этом документе нет и не
заявляется: они требуют физической трассы (см. §6). Гипотезы #1109 (jank чатов, PROF) и #1113 (intrinsic пузырей)
здесь не повторяются.

- База: `DEV = 132cf14f7f03c31ec5cd6f1ca1956bc6ba9e818e` (`Polish default chat message motion (#1787)`).
- SHA из текста Issue (`8d6a22c9…`) устарел: см. §2.
- Метод: чтение исходников на указанном SHA. Ни сборка, ни устройство, ни рендер в этой сессии не выполнялись.

## 1. Что пишется в `GraphicsLayer` (код на `132cf14f`)

| # | Что записывается | Где | Частота | Условие |
|---|---|---|---|---|
| R1 | Backdrop экрана: поддерево контента | `ui/design/GlassSurface.kt:93`–`117` — `Modifier.glassBackdropSource`: `layer.record(...)` (`:109`), затем `drawLayer(layer)` (`:115`) | **Одна запись на каждый draw pass источника**, без сравнения с прошлым кадром | `backdrop.layer != null`; в приложении модификатор ставится только при `design.recordsGlassBackdrop` |
| R2 | Frosted-копия 1/8 (Balanced) | `GlassSurface.kt:217`–`249`: `frostLayer.record(small)` (`:240`) внутри `drawBehind` каждой панели | **Одна запись на панель на draw pass** | `!samplesBackdrop && glass.samplesFrosted && backdrop != null` |
| R3 | Отрисовка записанного слоя в панели | `GlassSurface.kt:250`–`285`: `drawLayer(source)` в `sampleDraw` (`:269`) | 1 на панель на pass; **2** во время cross-fade линзы, когда `sampleDraw` подключён к двум `Box` (`:272`–`284`) | High на API 31+ (`samplesBackdrop`) |
| R4 | Слой линзы | `GlassSurface.kt:277`–`284` (`lensLayer`), шейдер в `LiquidGlassLens.kt` | отдельный слой панели; создаётся, когда `glassLensWanted` и API 33+ | `lensRefraction` |

Факты, важные для гипотез Issue:

- **R1 не дедуплицируется.** `drawWithContent` пишет слой безусловно: нет ни сравнения контента, ни версии источника,
  ни проверки «этот кадр уже записан». Любой draw pass окна, в который попадает источник (анимация дока, плеера,
  IME, чужой панели), заново записывает всё поддерево источника.
- **R2 — это тот путь, который Issue называет запасным для API 29–30.** Технически `samplesFrosted` =
  `quality == Balanced` (`DesignSystem.kt:296`–`300`), а явный High на устройстве без backdrop-blur превращается в
  Balanced в `effectiveGlassQuality` (`GlassCapabilities.kt:28`–`37`). На API 29–30 High-панель получает именно R2.
- **`frostLayer` создаётся всегда**, даже если панель никогда не морозит: `rememberGraphicsLayer()` в
  `GlassSurface.kt:166` не обёрнут в условие. Это аллокация на каждую панель, а не запись; к частоте кадров она
  отношения не имеет, но при оценке «одна панель = один лишний слой» её нужно учитывать.
- **Lite и другие стили не платят ничего:** `DesignSystem.recordsGlassBackdrop` (`GlassSurface.kt:451`–`455`) истинно
  только для Liquid Glass + (High с blur) или Balanced; в Lite источник не подключается вовсе.
- **`recordFallbackFrame()` считается на panel draw, а не на кадр:** он стоит в `sampleDraw` (`GlassSurface.kt:259`),
  который во время cross-fade выполняется дважды. Это единица измерения существующей метрики, и её нельзя читать как
  «кадры».

Где источник подключается в приложении (7 владельцев; всего в `app/src/main` 31 вызов `GlassPanel(` в 26 файлах):

| Владелец | Файл:строка | Что в записи |
|---|---|---|
| Список чатов | `ui/screens/chats/ChatsScreen.kt:1105` | список без шапки |
| Чат | `ui/screens/chat/ChatScreen.kt:1207` | лента, обои, плоскость composer |
| Плавающий док | `ui/components/MainTabs.kt:857` | viewport обеих страниц |
| Шапка вкладки (только с линзой) | `ui/components/MainTabTitle.kt:162`–`179` | контент под шапкой; внутри `LocalGlassBackdrop provides null` |
| Вторичный экран | `ui/components/SecondaryScreenChrome.kt:79` | контент под шапкой |
| Модальный хост | `ui/components/BeyGramModalHost.kt:204` | контент под модалкой |
| Камера | `ui/screens/chat/CameraCaptureScreen.kt:153` | превью |

Один экран = один источник (R1), панели — соседи записываемого поддерева, не его часть
(`ChatGlassChrome.kt:119`–`169`; `MainTabs.kt:847`–`855`). Поэтому модель счёта на один draw pass окна:
**1 запись R1 + (1 запись R2 на каждую Balanced-панель) + (1–2 отрисовки R3 на каждую High-панель)**.

## 2. Что изменилось после SHA из текста Issue

Issue ссылается на `8d6a22c9…` и строки `GlassSurface.kt:70-105`, `:150-152`, `:158-190`. На `132cf14f` это уже
`:93-117`, `:163-166`, `:217-249`. С тех пор в `ui/design` влито 14 коммитов (#1125 / #1173): AGSL-линза, её
cross-fade и settle, `GlassLensRules`, `LiquidGlassMetrics`, пресеты линзы и включение Clear по умолчанию.
Практические следствия для #1120:

1. Появился третий слой на панель (R4) и вторая отрисовка образца во время cross-fade (R3). Любая цифра «записей на
   кадр», снятая до #1173, к текущему коду не применима.
2. Линза включается только на High + API 33+, поэтому «до/после» нужно мерить на одном и том же устройстве и с
   одинаковым пресетом.
3. `LiquidGlassMetrics` уже пишет счётчики из draw-пути — прецедент для счётчиков записей есть, отдельный механизм не
   нужен.

## 3. Существующие метрики и их границы

| Инструмент | Что даёт | Ограничение |
|---|---|---|
| `ui/design/LiquidGlassMetrics.kt:9`–`53` | 4 счётчика: `shadersCreated`, `compileFailures`, `lensEffectsBuilt`, `fallbackFrames` | **`snapshot()` не вызывается ни из приложения, ни из тестов, ни из macrobenchmark.** Счётчики write-only: на устройстве их не прочитать ни в UI, ни в `logcat`; единственный вывод — `Log.w` при ошибке компиляции шейдера (`LiquidGlassLens.kt:163`) |
| `docs/liquid-glass.md` («Measuring on a device») | `dumpsys gfxinfo` / `meminfo` / `batterystats` | только устройство; jank в целом, без разбивки по слоям |
| `macrobenchmark` (#1119, модуль `macrobenchmark/`) | `FrameTimingMetric`, `StartupTimingMetric` на устройстве | устройство обязательно; стеклянные записи отдельно не считаются; в CI только компилируется (`android-release.yml:278`–`285`) |
| Скриншотная матрица (#634) | Robolectric NATIVE, Liquid Glass **Balanced** (`docs/screenshot-tests.md`) | проверяет вид, не считает записи; зато доказывает, что путь R2 исполняется в CI |
| `MainTabGlassLayoutTest` | Robolectric NATIVE + `glassBackdropSource` + High/Balanced | проверяет геометрию и владельца backdrop, не считает записи |

Вывод: «число записей слоя на кадр» из Acceptance Criteria #1120 сегодня **не измеряется нигде** — ни на устройстве
(счётчиков нет и читателя нет), ни в CI. Это и есть пропущенное звено.

## 4. Что измеримо без устройства, а что нет

Без устройства измеримо (и это не выдуманные FPS/GPU):

- **Инварианты счёта на один draw pass**: 1 запись R1 на pass источника; 1 запись R2 на Balanced-панель на pass;
  0 при Lite; 2 отрисовки R3 при активном cross-fade линзы.
- **Отсутствие дедупликации R1**: повторные draw pass при неизменном контенте дают повторные записи (сегодня — да,
  по коду).
- **Регрессия гейтов**: `recordsGlassBackdrop` / `samplesFrosted` / `effectiveGlassQuality` — матрица конфигураций.

Без устройства **не** измеримо:

- Время RenderThread, стоимость blur/линзы, частота кадров, пропущенные кадры: Robolectric не крутит vsync, draw pass
  вызывается вручную, GPU отсутствует.
- Реальное «записей на кадр» на устройстве: сколько draw pass окно делает за кадр — свойство платформы, а не JVM-теста.
- Поведение драйверов на API 29–30 (`frostLayer` через `RenderNode`) — только физическое устройство.

Техническое ограничение, которое определяет форму фикстура: публичного API счёта записей нет, а
`rememberGraphicsLayer()` / `rememberGlassBackdrop()` вызываются **внутри** production-композаблов, поэтому тест не
может подставить свой считающий экземпляр слоя. Считать записи можно только (а) счётчиком в production-коде рядом с
`layer.record` — 2 строки, прецедент `recordFallbackFrame`, — либо (б) shadow'ом `android.graphics.RenderNode`, что
хрупко и затрагивает все слои сразу. Вариант (а) выбран как единственный узкий.

## 5. Пропущенный фикстур (единственный actionable)

**`app/src/test/java/com/beykus/beygram/ui/design/GlassRecordCountingTest.kt`** + два счётчика
`backdropRecords` / `frostRecords` в `LiquidGlassMetrics` (в `snapshot()` и `toString()`).

Почему текущий pipeline его правда исполняет: это обычный JVM unit-тест `devDebug`, он входит в существующий шаг
`:app:testDevDebugUnitTest` (`app/build.gradle.kts:207`–`236`, `android-release.yml:211`–`218`); Robolectric NATIVE на
SDK 34 уже рисует и `glassBackdropSource`, и Balanced-путь (`MainTabGlassLayoutTest`, скриншотная матрица). Отдельный
pipeline, метка или устройство не нужны.

Дизайн проверки — **самоотносительный оракул**, чтобы не зависеть от того, сколько draw pass делает один вызов
отрисовки:

```kotlin
// proposal: не компилировался в этой сессии
val draws = object { var source = 0; var panel = 0 }
val before = LiquidGlassMetrics.snapshot()
drawRootOnce()                                  // прогрев: hasContent, первый кадр
val warm = LiquidGlassMetrics.snapshot()
repeat(3) { drawRootOnce() }
val after = LiquidGlassMetrics.snapshot()

val passes = draws.source - warmSourceDraws     // тестовый drawBehind внутри источника
assertEquals(passes, after.backdropRecords - warm.backdropRecords)
assertEquals(passes * panels, after.frostRecords - warm.frostRecords)
```

`drawRootOnce()` — детерминированная отрисовка реального дерева в `Bitmap` через
`createAndroidComposeRule<ComponentActivity>()` → `decorView.draw(Canvas(bitmap))`; Roborazzi для этого не годится,
потому что в режиме `verify` он требует эталон и падает на новом пути. Сценарии: Balanced + 2 панели (R1 + R2), High
с `liquidGlassV2 = false` (R1 + R3, без линзы), Lite (ничего). Ожидания выводятся из измеренного числа pass, а не из
магических констант.

Почему фикстур **не** добавлен в этой сессии: локальной сборки нет (пустой Gradle-кэш и отсутствие `app/build`;
полная сборка на 2 CPU запрещена условиями задачи), а поведение draw-trigger в Robolectric (`decorView.draw` vs
`captureToImage`, число pass на вызов) в репозитории нигде не зафиксировано — ни один существующий тест не считает
draw pass. Значит фикстуру нужен **один калибровочный прогон CI**, иначе это догадка, а не измерение. Готовый объём:
2 счётчика, 2 поля в `Snapshot`, один тест ≤100 строк.

Что фикстур **не** даёт: чисел Acceptance Criteria про RenderThread и «на кадр» на устройстве. Он даёт только
структурный baseline счёта («до любых правок») и защиту от регрессии, которую нельзя получить на устройстве
бесплатно и повторяемо.

## 6. Минимальный протокол физической трассы (предпосылка для Acceptance Criteria)

Пока он не выполнен, пункты AC про «число записей и работу RenderThread на кадр» остаются открытыми.

1. Одно устройство на все прогоны; в записи — модель, `ro.build.version.sdk`, `versionName`, SHA коммита APK
   (`132cf14f` или новее), пресет линзы и качество стекла. API 29/30 — отдельное устройство для пути R2.
2. Perfetto: `FrameTimeline`, `atrace` категории `gfx`, `view`, `sched`; сценарии — главный экран в покое, прокрутка
   списка с fling каждую секунду, открытие чата, прокрутка чата, переход по вкладкам. ≥5 прогонов на сценарий.
3. Из трассы брать: длительность UI-thread `View#draw()` на кадр, длительность RenderThread `DrawFrame`, тип
   jank-кадра из FrameTimeline. Perfetto по умолчанию **не** даёт счётчик записей `GraphicsLayer`; не выдавать
   «записи слоя» за срез трассы, пока это не подтверждено самой трассой.
4. Счётчики записей — только через `LiquidGlassMetrics`, а у него сегодня нет читателя. Поэтому перед трассой нужно
   решить, чем читать счётчики (например, тот же `snapshot()` по debug-действию или строка в `logcat`); без этого
   «число записей» на устройстве недоступно даже вручную.
5. Сравнение «до/после» любой правки — на одном APK-варианте, одном устройстве, одном пресете; Balanced и High не
   смешивать, API 29/30 и API 31+ не смешивать.

## 7. Границы этого документа

- Никаких чисел производительности, FPS, GPU или «на кадр» здесь нет: они не измерялись.
- Выводы §1 и §4 — чтение кода на `132cf14f`; они не заменяют трассу.
- `LiquidGlassMetrics` в этой сессии не изменялся; фикстур из §5 не добавлен.
- Внешний вид стекла, токены Design System v2 и защита от рекурсии (#623) не затрагивались.
