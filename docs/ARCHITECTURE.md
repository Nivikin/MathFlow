# Архитектура MathFlow

## 1. Общая схема

MathFlow строится как offline-first Android-приложение с однонаправленным потоком данных (UDF), разделением UI, домена и данных. Экран не должен напрямую обращаться к Room или к библиотеке CAS.

```text
┌─────────────────────────────────────────────┐
│                 UI / Compose                │
│ Calculator · History · Tools · Settings     │
└──────────────────────┬──────────────────────┘
                       │ UI State / Actions
┌──────────────────────▼──────────────────────┐
│             Presentation / ViewModels       │
│ StateFlow · validation · loading · errors   │
└──────────────────────┬──────────────────────┘
                       │ Use cases
┌──────────────────────▼──────────────────────┐
│                  Domain                     │
│ ParseExpression · Evaluate · Solve · Graph  │
│ Simplify · Differentiate · Integrate        │
└───────────────┬──────────────────┬───────────┘
                │                  │
┌───────────────▼────────┐ ┌───────▼────────────────┐
│      Math Engine       │ │       Repositories      │
│ Fast numeric evaluator │ │ History / Preferences   │
│ Symbolic CAS adapter   │ │                         │
│ Graph / Numeric solvers│ │                         │
└────────────────────────┘ └──────────┬──────────────┘
                                     │
                         ┌───────────▼───────────┐
                         │ Local storage         │
                         │ Room · DataStore      │
                         └───────────────────────┘
```

## 2. Предлагаемая структура модулей

Стартовый исходный проект пока собран в одном Android-модуле и разделён пакетами. По мере роста его следует разнести на следующие Gradle-модули:

```text
:app
:core:designsystem
:core:model
:core:parser
:core:engine-api
:core:engine-basic
:core:engine-cas
:core:testing
:data:local
:data:settings
:domain:calculator
:domain:algebra
:domain:calculus
:domain:graph
:feature:calculator
:feature:history
:feature:tools
:feature:settings
```

Не нужно создавать десятки пустых модулей в первом коммите. Сначала сохраняем чёткие границы пакетов и тестируем движок. Модули выделяются тогда, когда это снижает связанность и ускоряет сборку/разработку.

## 3. Слои

### UI

- Jetpack Compose и Material 3;
- дизайн-токены, темы, компоненты клавиатуры и карточки результата;
- экраны не содержат математические алгоритмы;
- вся доступная пользователю информация берётся из immutable UI state;
- интерфейс использует lifecycle-aware сбор Flow.

### Presentation

- screen-level ViewModels;
- StateFlow для состояния экрана;
- события от UI передаются методам ViewModel;
- корутины для вычислений и хранения;
- состояние разделяет ввод, preview-результат, подтверждённый результат, ошибку и дополнительные сведения.

### Domain

Основные контракты:

```kotlin
interface MathEngine {
    suspend fun evaluate(request: EvaluationRequest): MathResult
    suspend fun simplify(request: SymbolicRequest): MathResult
    suspend fun solve(request: SolveRequest): MathResult
    suspend fun differentiate(request: CalculusRequest): MathResult
    suspend fun integrate(request: CalculusRequest): MathResult
    suspend fun limit(request: LimitRequest): MathResult
}
```

Контракт не привязан к конкретной библиотеке. Реализация может быть заменена без переписывания экранов и истории.

### Data

- `CalculationRepository` — единая точка доступа к истории;
- `SettingsRepository` — темы, углы, точность и локальные предпочтения;
- Room — структурированные записи вычислений;
- Preferences DataStore — небольшие настройки;
- repositories возвращают Flow для наблюдаемых данных и suspend для команд записи.

## 4. Математический конвейер

```text
Пользовательский ввод
       ↓
Нормализация символов и локали
       ↓
Лексический анализ (tokens)
       ↓
Парсер → AST
       ↓
Проверка синтаксиса и типов выражения
       ↓
Классификатор задачи
       ↓
┌───────────────────┬─────────────────────┐
│ Fast numeric path │ Symbolic / CAS path │
│ простое выражение │ уравнения, алгебра   │
└─────────┬─────────┴──────────┬──────────┘
          └────────────┬───────┘
                       ↓
             MathResult (типизированный)
                       ↓
             Форматтер и UI presentation
                       ↓
                 Room history
```

### 4.1 Parser / AST

Нельзя строить вычислительную систему на цепочке `replace()` и регулярных выражениях. Парсер должен поддерживать:

- числовые литералы и десятичную локаль;
- константы;
- унарные и бинарные операции;
- явное и неявное умножение;
- функции и аргументы;
- скобки;
- равенства, неравенства и системы (следующий слой);
- ошибки с координатой/позициями во входной строке.

AST должен представлять структуру задачи независимо от способа отображения и backend-синтаксиса.

### 4.2 Точность

Быстрый numeric path в текущем starter использует `Double`; его нельзя использовать как единственный тип чисел для всего приложения.

Целевая математическая модель:

- целые числа произвольной точности;
- рациональные числа как числитель/знаменатель;
- десятичная арифметика с заданной точностью;
- комплексные числа;
- символьные выражения;
- численные приближения с явной оценкой/маркером приближённости.

Форматтер не должен превращать точную дробь в округлённый Double, если точная форма доступна.

## 5. Стратегия Math Engine

### Быстрый движок

Собственный локальный парсер/вычислитель обеспечивает мгновенное вычисление типовых выражений и не ждёт инициализации CAS.

### Символьный движок

Предпочтительный кандидат для технического proof-of-concept — Symja. Интерфейс движка скрывает библиотечный синтаксис. Подключать только необходимые LGPL-модули; запрещено случайно подтягивать GPL-агрегаторы. Перед релизом проверяются совместимость Android, размер, лицензии и runtime-поведение.

### Возможный альтернативный backend

GNU Maxima даёт широкий CAS-функционал, однако Android-интеграция может включать нативную сборку и отдельный процесс. Это дополнительная сложность для ABI, упаковки, IPC, памяти и лицензирования. Рассматривать только после сравнения с Symja на одном наборе тестов.

### Результаты

Каждый результат — типизированный объект, например:

- `ExactScalar`;
- `ApproximateScalar`;
- `SolutionSet`;
- `ExpressionResult`;
- `MatrixResult`;
- `GraphResult`;
- `UndefinedResult`;
- `EngineError`.

UI не должен разбирать строки движка, чтобы понять, что ему рисовать.

## 6. Хранение

### Room — история

Поля стартовой сущности:

- `id`;
- `expression`;
- `result`;
- `createdAt`;
- `angleMode`;
- `isFavorite`.

В будущей схеме добавить: `normalizedExpression`, `resultJson`, `operationKind`, `precision`, `engineId`, `engineVersion`, `isExact`, `tags`.

Миграции БД должны быть версионированы. Не сохранять сериализованные Java-объекты CAS напрямую — использовать версионируемую собственную схему JSON/CBOR.

### DataStore — настройки

- выбранная тема;
- режим углов;
- точность результата;
- локаль десятичного разделителя;
- звуки/haptics;
- автопересчёт;
- масштаб математического текста.

## 7. Offline-first и сеть

В стартовом приложении сетевой слой не создаётся. Математический движок, история и настройки доступны без подключения. В AndroidManifest не объявлено разрешение `INTERNET`.

Если в будущем появится добровольная функция синхронизации/обновления пакета констант, она должна быть изолирована в отдельном data-модуле и не становиться зависимостью базового калькулятора.

## 8. Потоки, производительность и безопасность

- простой numeric calculation может выполняться быстро, но долгие вычисления — только вне main thread;
- CAS-вызовы должны иметь timeout и cancellation;
- отдельный лимит глубины AST и числа токенов;
- ограничение времени/памяти для полиномиальных и интегральных задач;
- CAS не исполняет произвольный код из пользовательского ввода;
- двигатель и форматтер покрываются независимыми unit-тестами;
- R8/ProGuard проверяется на реальном release APK.

## 9. Тестовая архитектура

- parser tests: синтаксис, приоритет, неявное умножение, ошибки;
- numerical tests: эталонные значения, точность, особые точки;
- CAS contract tests: единая таблица выражений для любого backend;
- repository tests: Room, миграции, избранное, очистка;
- UI tests: клавиатура, навигация, смена темы, открытие подробностей;
- instrumentation: производительность и стабильность на устройствах.

## 10. Текущая реализация starter

Реализованы:

- Compose оболочка с 3 пунктами нижней навигации;
- экраны калькулятора, истории, инструментов и настроек;
- базовый numeric parser;
- Room для истории;
- DataStore для темы и углов;
- тесты базовой математики.

Не реализованы:

- ViewModel/use-case separation (пока часть состояния находится на уровне Compose);
- CAS engine;
- полноценный AST, exact rational arithmetic;
- символьные задачи и графики;
- редактор с курсором и двумерный math input;
- все критерии production-доступности и производительности.

Это сознательно ограниченный первый рабочий каркас, из которого можно развивать реальное приложение.

## 11. Источники технических решений

- Android app architecture: https://developer.android.com/topic/architecture
- Android architecture recommendations: https://developer.android.com/topic/architecture/recommendations
- Android offline-first data layer: https://developer.android.com/topic/architecture/data-layer/offline-first
- Compose dependency setup and current BOM guidance: https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- Room release notes: https://developer.android.com/jetpack/androidx/releases/room
- Preferences DataStore release notes: https://developer.android.com/jetpack/androidx/releases/datastore
- Samsung One UI 9 official rollout announcement: https://news.samsung.com/global/samsung-begins-official-rollout-one-ui-9-latest-galaxy-experiences-to-more-devices
- Symja source and module licensing: https://github.com/axkr/symja_android_library
- Symja core artifact: https://central.sonatype.com/artifact/org.matheclipse/matheclipse-core
- MaxMath Android/Maxima reference implementation: https://github.com/ParuhParhat/MaxMath
