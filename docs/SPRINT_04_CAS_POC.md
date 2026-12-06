# Sprint 04 — Symja Android POC

> Sprint 04.1 supersedes status details below where they conflict: API 26 and API 37 worker tests, release/R8 instrumentation, release install/start smoke, inventory/SBOM, and main-app regression are now completed. See [SPRINT_04_1_HARDENING.md](SPRINT_04_1_HARDENING.md) and [CAS_GO_NO_GO.md](CAS_GO_NO_GO.md). Historical notes below are retained as a record of the earlier POC state.

## Итог

Symja выбран для изолированного proof of concept: официальный Maven Central релиз `org.matheclipse:matheclipse-core:3.2.0` опубликован 30.04.2026; официальная документация релиза указывает Java 11 sources, а опубликованный parent POM задаёт `maven.compiler.release=11`. Он компилируется под JDK 17/AGP 8.13.2 и запускает контрольные вычисления на Android Emulator API 37. Версии основного приложения не менялись.

POC остаётся экспериментом и **не подключён к `:app`**. Полный критерий Sprint 04 пока не закрыт: нужен runtime API 26, полный юридический аудит всех runtime-зависимостей, тестирование release APK на устройстве и адаптеры для Solve/Limit/Matrix. Подробности — в отчёте ниже и в [CAS_LICENSE_AUDIT.md](CAS_LICENSE_AUDIT.md), [CAS_BENCHMARK.md](CAS_BENCHMARK.md).

## Аудит существующего движка

- `MathEngine` — подходящая точка декорирования: текущий `LocalMathEngine` реализует контракт, а CAS можно добавить отдельной реализацией/маршрутизатором без изменения `NumericExpressionEngine`.
- `ExpressionParser` выдаёт собственный sealed `ExpressionNode`; `%` и факториал представлены отдельными postfix-узлами. В POC percent явно снижается до деления на 100, функции проходят фиксированный allowlist из `FunctionRegistry`.
- `Rational` — точная дробь на `BigInteger` с ограничением размера. POC передаёт десятичный lexeme из AST как число, то есть пока не сохраняет точную рациональную пару AST-узла.
- `SymbolicAlgebra`, `Polynomial`, `Factorizer` и парсер уравнений уже дают локальные возможности и остаются независимыми. Текущий `ExpressionParser` не включает `=` в AST; уравнения разбирает `EquationParser` отдельно.
- `EquationSolver` реализован в `AlgebraSolver.kt`, отдельного `EquationSolver.kt` в дереве нет. Не следует смешивать это с Symja Solve.

## Архитектура POC

Отдельный проект Gradle: `poc/symja-android`, собственные `settings.gradle.kts` и `app/build.gradle.kts`. `settings.gradle.kts` корневого проекта не менялся, Symja не добавлен в основной catalog или `:app`.

`CasBackend` скрывает Symja, запрос/ответ типизированы (`CasRequest`, `CasOperation`, `CasResult`, `CasCapability`, `CasBackendStatus`). Рабочий поток однопоточный; длина выражения ограничена 512 символами, таймаут — максимум 10 секунд, по умолчанию 2 секунды. Исключения преобразуются в безопасные POC-ошибки.

Адаптер сначала разбирает выражение **парсером MathFlow** и рекурсивно сериализует только узлы allowlist в синтаксис Symja. Исходная строка пользователя не передаётся Symja. Это безопасная AST-проекция, однако Symja затем строит собственный AST своим парсером; прямое конструирование `IExpr` из каждого `ExpressionNode` ещё не реализовано. Percent имеет явное снижение `x% -> x/100`. `Ans` отклоняется. Набор функций намеренно ограничен явным отображением. Символьные имена, которые MathFlow AST хранит в `Constant`, преобразуются в переменные при отсутствии известной константы.

Адаптер реализует Simplify, Differentiate, Integrate, простые PolynomialOperation и ComplexOperation. Его capability status **не** рекламирует Solve, Limit или MatrixOperation: в текущей границе POC им нужны отдельные типизированные узлы/операнды. Контрольный набор ниже проверяет их непосредственно на заранее заданных математических выражениях Symja — это не доказательство готовой интеграции этих операций с MathFlow UI/API.

## Среда и проверка

- Gradle Wrapper: 8.13; AGP: 8.13.2; Kotlin: 2.2.21; JDK: Temurin 17.0.21.1+2.
- `compileSdk=36`, `targetSdk=36`, `minSdk=26`.
- SDK C: `C:\Users\Ni\AppData\Local\Android\Sdk`; доступный emulator API 37: `MathFlowSprint02`.
- `:app:dependencies --configuration debugRuntimeClasspath` — успешно; разрешено 58 runtime artifacts, около 43.2 MB сырых JAR.
- `:app:compileDebugKotlin` — успешно.
- `:app:connectedDebugAndroidTest` — успешно на Android Emulator API 37: 1 instrumentation test, 23 математические задачи плюс проверка AST adapter и отсутствия INTERNET permission.
- `:app:assembleDebug` и `:app:assembleRelease` — успешно; R8/minification прошёл после точечных правил для отсутствующих desktop-only типов и keep для `org.apfloat.internal.**` (Apfloat загружает builder через `Class.forName`). Первая minified runtime попытка провалилась с `ClassNotFoundException: org.apfloat.internal.LongBuilderFactory`; после исправления release runtime на API 37 отображает `Success(value=2*x)`.
- Основное приложение: `:app:testDebugUnitTest --rerun-tasks` — успешно, 46 тестов / 0 failures; `:app:assembleDebug` — успешно. Единственные сообщения компилятора — предупреждения deprecation существующих Compose/system bar API; main dependencies/версии неизменны.
- API 26 image в C SDK отсутствовал. Попытка установки на C исчерпала почти всё свободное место; затем SDK Manager в `D:\MathFlow-SDK26` подготовил emulator package, но образ API 26 остался на стадии пустого staging archive и установка была остановлена. Поэтому API 26 runtime не проверен. Необходимо установить image на диске с достаточным свободным местом и повторить test.
- AVD — эмулятор, не физический телефон. Release установлен и запущен на API 37; стартовое вычисление прошло. Проверка повторена с отключённым Wi-Fi, результат `2*x`; INTERNET permission отсутствует. Физическое устройство не проверялось.

## APK и ограничения

- Debug POC: `app/build/outputs/apk/debug/app-debug.apk`, 19,628,431 bytes.
- Release POC (`minifyEnabled=true`, подписан debug key только для тестирования): `app/build/outputs/apk/release/app-release.apk`, 6,526,422 bytes.
- Для size delta собран отдельный baseline Android app с теми же compile/minSdk/target/JDK/AGP/R8 настройками, но без Symja: `baseline-release.apk` = 20,052 bytes. Разница с POC release — 6,506,370 bytes. Это сравнение минимального harness с минимальным harness, не прогноз полного MathFlow APK.
- Coarse Dalvik heap sampling есть; peak RSS/PSS, GC-паузы и долгоживущий idle engine не измерены. Тайм-аут вызывает `Future.cancel(true)`, но Symja может игнорировать interrupt; отмена best-effort, и один зависший CAS может занять единственный worker. Нужна проверенная interrupt-safe модель или жёсткая изоляция перед production.
- No INTERNET permission в POC manifest; вычисления в тестах выполнялись локально. Это подтверждает отсутствие сетевого разрешения у APK, но не является сетевым packet capture.

## Решение

Оставить Symja только в `poc/symja-android`. До интеграции закрыть API 26 runtime, legal compliance, проверки timeout/cancellation и peak memory, типизированные AST adapters для Solve/Limit/Matrix и размер на реальной конфигурации MathFlow. Sprint 05 не начинать.



Для завершения API 26 runtime проверки: установить Android Emulator image через Android Studio SDK Manager на диск с запасом места или выполнить `sdkmanager --sdk_root="D:\MathFlow-SDK26" --install "system-images;android-26;google_apis;x86_64"`; затем создать AVD API 26 и повторить `:app:connectedDebugAndroidTest` из standalone POC.
