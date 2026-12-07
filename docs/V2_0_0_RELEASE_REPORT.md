# Отчёт о релизе MathFlow v2.0.0

## Общие параметры сборки
- **Версия приложения:** `2.0.0` (`versionCode = 20000`)
- **Совместимость Android SDK:** `minSdk = 26` (Android 8.0), `targetSdk = 36`, `compileSdk = 36`
- **Релизный APK:** `app/build/outputs/apk/release/app-release.apk` (`2 076 156` байт)
- **Разрешения APK (`aapt2 dump permissions`):** только внутреннее `com.mathflow.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`0` разрешений `android.permission.*`, включая `INTERNET`; полностью офлайн-архитектура)
- **Unit-тесты (`:app:testDebugUnitTest`):** `202` теста в `44` тестовых классах (`0` ошибок, `0` пропущенных)
- **Статический анализ (`:app:lintDebug`):** `0 errors`, `12 warnings` (`NewApi` чист для API 26)
- **Symja (`poc/symja-android`):** не затрагивался, вся математика реализована на чистом Kotlin

---

## Ключевые нововведения v2.0.0

### 1. Глобальная система плавных «жидких» слайдеров (Liquid Slider System)
- Компоненты `LiquidSegmentedSlider` и `LiquidTogglePill` (`app/src/main/java/com/mathflow/app/ui/components/LiquidSegmentedSlider.kt`) с поддержкой свайпа пальцем, пружинной физики индикатора, учета системного Reduce Motion (`isReduceMotionEnabled`) и `LocalHapticsEnabled`.
- Развёрнуто единым стандартом на:
  - верхней переключалке углов `DEG | RAD` (`CalculatorScreen.kt`),
  - капсуле режимов клавиатуры `Основные | Алгебра | Триг. | Анализ` (`CalculatorKeypad.kt`),
  - вкладках и под-вкладках расширенной панели `Ещё`: `Анализ | Триг. | Матрицы | Символы` (`Триг. / Обр. | Гиперб.`, `abc / αβγ | Конст.`),
  - нижней навигации `Калькулятор | Инструменты | История` (`MathFlowApp.kt`),
  - фильтре истории (`HistoryScreen.kt`), переключателях тем/акцентов/настроек (`SettingsScreen.kt`), режимах `Графиков` (`Панорама | Точка | Таблица` и шаг `0,5 | 1 | 2` в `GraphScreen.kt`), режимах `Финансов` (`FinanceScreen.kt`) и выборе известных параметров `3D-геометрии` (`Geometry3DScreen.kt`).

### 2. Понятные ошибки, быстрая замена с `i`, полная тригонометрия/гиперболика и CAS-ноды анализа
- Дружелюбные сообщения об ошибках и кнопка-чип быстрого пересчёта комплексного корня `Посчитать с i → ...` (`CalculatorViewModel.buildErrorAlternativeChips` / `applyComplexRealRoot`, `ExpressionValidator.kt`, `ExactTrigMath.kt`).
- Все 24 тригонометрические и гиперболические функции (`sin..acsc`, `sinh..arcsch`) across `FunctionRegistry.kt`, `ExactTrigMath.kt`, `NumericExpressionEngine.kt`, `CalculusEngine.kt`, `GraphEngine.kt`.
- Расширенный визуальный 2D-редактор (`MathFieldDocument.kt`): производная `n`-го порядка (`MathDerivative`), односторонние пределы `lim`, `lim⁺`, `lim⁻` (`MathLimit`, `LimitDirection`), определённый интеграл (`MathIntegral`), конечные ряды и произведения `∑` / `∏` (`MathSum`, `MathProduct`, `MAX_SERIES_TERMS = 10_000`) с перекрытием глобальных констант/переменных связанной переменной и поддержкой старых/новых кодеков.
- Переработанная панель `Ещё` с четырьмя вкладками и контекстным открытием.

### 3. Live Number Scrubbing и шторка быстрой истории
- Зажатие и горизонтальный сдвиг числа в формуле (`scrubNumericToken`, `replaceNumberSpanForScrub`, `MathFieldView.kt`, `CalculatorViewModel.kt`) с всплывающим индикатором `◀ val ▶`, вертикальным шагом `×10`/`÷10` (`36dp`), единым шагом `Undo` по окончании жеста и временной блокировкой скролла карточки и `HorizontalPager`.
- Шторка недавних расчётов (`PullDownHistoryDrawer` в `CalculatorScreen.kt` + верхний маркер в `CalculatorDisplayCard.kt`): раскрытие потягиванием вниз за карточку вывода или нажатием на полоску, быстрая вставка результата тапом или восстановление формулы долгим нажатием.

### 4. Полярная форма `∠`, инженерная запись `ENG`, трассировка 2D-графика и таблица значений
- Бинарный оператор комплексного фазора `∠` (`TokenKind.ANGLE` в `ExpressionLanguage.kt`, вычисление через `polar` в `ComplexMath.kt`).
- Инженерный SI-формат (`MathDisplayFormatter.formatEngineeringSi`) и переключаемый чип `ENG` на экране калькулятора.
- Режимы `Панорама | Точка | Таблица` в `GraphScreen.kt` и `GraphEngine.kt`: магнитное прилипание к корням и экстремумам, таблица значений `(x, f(x))` с шагами `0,5 | 1 | 2`.

### 5. Развёртка 3D-фигур и интерактивный 4-шаговый онбординг
- Анимируемая и перетаскиваемая вручную развёртка фигур (`supportsNetUnfold`, `buildNetUnfoldSnapshot` в `Geometry3DViewer.kt`, `0%..100%`).
- 4-шаговый интерактивный онбординг (`OnboardingOverlay.kt`, `SettingsRepository.kt`, кнопка `Повторить обучение` в `SettingsScreen.kt`) с демо-выражением `2*15+sin(60)`, не засоряющим историю расчётов.
- Прогрев математических движков `LocalMathEngine.ensureWarmedUp()` до 500-мс бюджета на первом холодном запуске, чтобы исключить ложный таймаут при первичной инициализации ART на API 26.

---

## Проверка качества и тестирование

| Проверка | Результат |
| :--- | :--- |
| `./gradlew :app:testDebugUnitTest` | **202 / 202** пройдено (`0` failed, `0` skipped) |
| `./gradlew :app:lintDebug` | **0 errors**, `12 warnings` |
| `./gradlew :app:assembleRelease` | **Успешно**, `app-release.apk` = `2 076 156` байт |
| `aapt2 dump permissions` | Только `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`0` `android.permission.*`) |
| Эмулятор `MathFlowApi26D` (Android 8.0, `360x640`, `160 dpi`) | Холодный старт, горизонтальный свайп режима, `sqrt(-9) → 3i`, история, `Ещё`, график `x²−4` + таблица, 3D-развёртка, настройки пройдены; `FATAL EXCEPTION = 0` |

### Новые наборы unit-тестов v2.0.0
1. `LiquidSliderLogicTest` — 4 теста (`0` failed)
2. `FriendlyErrorsTest` — 3 теста (`0` failed)
3. `ExtendedTrigAndHypTest` — 5 тестов (`0` failed)
4. `AdvancedCalculusNodesTest` — 5 тестов (`0` failed)
5. `LiveNumberScrubTest` — 2 теста (`0` failed)
6. `PolarAndEngTest` — 2 теста (`0` failed)
7. `GraphTraceAndTableTest` — 2 теста (`0` failed)
8. `Geometry3DUnfoldTest` — 2 теста (`0` failed)
9. `OnboardingStateTest` — 2 теста (`0` failed)

---

## Скриншоты эмулятора API 26 (`docs/screenshots/`)
- `docs/screenshots/v2-0-onboarding.png` — первый холодный запуск, онбординг (шаг 1/4) с чистым вычислением `2×15+sin(60)` → `(60 + √3)/2` (`≈ 30,8660254`)
- `docs/screenshots/v2-0-history-drawer.png` — быстрая шторка истории поверх клавиатуры и комплексный ответ `√(−9) → 3i`
- `docs/screenshots/v2-0-expanded-tabs.png` — панель `Ещё` (4 вкладки анализа/триг./матриц/символов)
- `docs/screenshots/v2-0-graph-table.png` — график `y = x²−4` с таблицей значений (`0,5 | 1 | 2`)
- `docs/screenshots/v2-0-geometry3d-unfold.png` — развёртка 3D-фигуры (`Развёртка · 100%`)
- `docs/screenshots/v2-0-settings-sliders.png` — экран настроек на системе жидких слайдеров
