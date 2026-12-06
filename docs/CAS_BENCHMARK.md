# CAS benchmark — Symja 3.2.0 / Android API 37 emulator

> Sprint 04.1 update (2026-12-05): the instrumentation suite was rerun against the isolated CAS worker on API 26 and API 37, including the minified release build. Latest measurements are recorded in the section **Sprint 04.1 repeat/worker measurements** below; historical single-operation values in this document remain as earlier runs and should not be compared as if measured by one harness.

Контрольный набор запущен instrumentation test-ом на AVD `MathFlowSprint02` (x86_64, Android API 37). Каждый случай задаётся фиксированным тестовым выражением в тестовом коде, оценивается Symja `ExprEvaluator`, а результат сравнивается с ожидаемым результатом или алгебраической эквивалентностью через `Simplify`. Это проверка CAS runtime/математики, не пользовательского parser adapter для всех типов задач. В тесте суммарное время одного полного прохода составило 5.532 s; это включает JIT/инициализацию и проверки эквивалентности.

Времена — единичное wall-clock измерение на эмуляторе, не статистический benchmark: первый вызов включает прогрев/инициализацию. Разброс зависит от загрузки хоста и состояния JIT. Размеры матриц и выражений намеренно малы.

| Область | Вход | Результат CAS | Ожидание | ms | Тип |
|---|---|---|---|---:|---|
| Упрощение | `Simplify((x+x))` | `2*x` | `2*x` | 18 | точный |
| Факторизация | `Factor(x^2-1)` | `(-1+x)*(1+x)` | `(x-1)*(x+1)` | 105 | точный |
| Уравнение | `Solve(x^2-1==0,x)` | `{{x->-1},{x->1}}` | корни ±1 | 53 | точный |
| Система | `Solve({x+y==3,x-y==1},{x,y})` | `{{x->2,y->1}}` | (2,1) | 60 | точный |
| Производная | `D(x^2,x)` | `2*x` | `2x` | 2 | точный |
| Производная | `D(Sin(x),x)` | `Cos(x)` | `cos(x)` | 1 | точный |
| Производная | `D(x^2*Sin(x),x)` | `x^2*Cos(x)+2*x*Sin(x)` | правило произведения | 6 | точный |
| Производная | `D(Log(x),x)` | `1/x` | `1/x` | 1 | точный |
| Вторая производная | `D(x^3,{x,2})` | `6*x` | `6x` | 161 | точный |
| Интеграл | `Integrate(x^2,x)` | `x^3/3` | `x^3/3 + C` | 2002 | точный |
| Интеграл | `Integrate(Sin(x),x)` | `-Cos(x)` | `-cos(x)+C` | 293 | точный |
| Интеграл | `Integrate(2*x,x)` | `x^2` | `x²+C` | 5 | точный |
| Определённый интеграл | `Integrate(x^2,{x,0,1})` | `1/3` | `1/3` | 10 | точный |
| Предел | `Limit(Sin(x)/x,x->0)` | `1` | `1` | 34 | точный |
| Предел | `Limit(1/x,x->Infinity)` | `0` | `0` | 2 | точный |
| Предел | `Limit((1-Cos(x))/x^2,x->0)` | `1/2` | `1/2` | 1728 | точный |
| Комплексный | `Sqrt(-1)` | `I` | `i` | 7 | точный |
| Комплексное уравнение | `Solve(x^2+1==0,x)` | `{{x->-I},{x->I}}` | ±i | 24 | точный |
| Комплексная арифметика | `1+I*(2-I)` | `2+I*2` | `2+2i` | <1 | точный |
| Матрица: det | `Det({{1,2},{3,4}})` | `-2` | `-2` | 17 | точный |
| Матрица: inverse | `Inverse({{1,2},{3,4}})` | `{{-2,1},{3/2,-1/2}}` | обратная исходной | 5 | точный |
| Матрица: product | `{{1,2},{3,4}}.{{5,6},{7,8}}` | `{{19,22},{43,50}}` | ожидаемый product | 3 | точный |
| Матрица: transpose | `Transpose({{1,2},{3,4}})` | `{{1,3},{2,4}}` | транспонированная | 1 | точный |

## Наблюдения

- Простые повторные операции после первых вызовов чаще занимали 1–24 ms; некоторые вычисления (вторая производная, интеграл `x²`, предел `1-cos`) заняли 161–2002 ms. Существующий лимит адаптера 2 s близок к измеренному пределу, поэтому production timeout должен быть адаптируемым.
- `ExprEvaluator` напрямую решил систему, интегрировал и вычислил матрицы на API 37. В проектном адаптере AST пока нет typed equation/system/matrix payload; эти строки не поступали из MathFlow AST.
- Отдельный benchmark cold initialization, median/p95 на физическом устройстве и retained/peak heap не снят. POC не проходит критерий performance/size полностью.
- В тесте исправлено ошибочное ожидаемое значение автора: `1 + i(2-i) = 2+2i`.

## Cold start, repeat и память

- Первый cold CAS вызов в release APK на API 37 (процесс принудительно завершался перед запуском): 674–774 ms до получения `2*x`; повторный вычислительный запрос на уже созданном evaluator: 2 ms в адаптере (отдельный instrumentation evaluator показал repeat около 18 ms).
- Отдельное создание `ExprEvaluator(false, 100)` в instrumentation test: 1814 ms. Это API37 AVD/JIT-конкретный single run, не latency distribution.
- Во время benchmark тест семплировал Dalvik used heap после каждой задачи: исходно 2.19 MB, максимальное наблюдаемое значение 25.28 MB, после набора 25.28 MB. Это coarse heap sampling внутри instrumentation process, **не** peak RSS/PSS приложения и не физическая память.
- `dumpsys meminfo` release process после старта на том же эмуляторе показывал порядка 19 MB Dalvik heap allocated и 8.6 MB native PSS; это отдельный снимок после старта, не peak.
- R8 APK size: baseline min app 20,052 bytes; Symja POC release 6,526,422 bytes; delta 6,506,370 bytes. Debug POC APK: 19,628,431 bytes. Runtime dependency JAR aggregate: 43,187,947 bytes before D8/R8.

## Sprint 04.1 repeat/worker measurements

The updated `repeatedLatencyAndMemorySnapshot()` instrumentation test ran 15 repeat requests through the isolated service. Both debug and minified release instrumentation completed on AVDs API 26 and API 37. The reported “coldFirstMs” is the first request observed in that test method after runner/setup; it is **not** a controlled cold process-start metric. API 37's 332 ms run is a separately observed first-use sample. PSS is a coarse ActivityManager sample of target/worker processes, while heap bytes and GC delta come from the instrumentation harness; they are not whole-app peak RSS, worker-only heap, or reliable global GC figures.

| Android API | Build | first request sample | repeats | median | P95 | sampled peak PSS | harness heap peak | GC delta |
|---:|---|---:|---:|---:|---:|---:|---:|---:|
| 37 | release | 332 ms (first-use run) | 15 | 1 ms | 6 ms | 72,321 KB | 6,313,168 B | 0 |
| 37 | release | 2 ms (later warm run) | 15 | 1 ms | 1 ms | 77,555 KB | 6,501,104 B | 0 |
| 26 | release | 3 ms after test setup | 15 | 1 ms | 2 ms | 58,024 KB | 1,875,608 B | 0 |

These are emulator measurements, not physical-device performance claims. There is still no trustworthy worker-only peak heap/RSS measurement, and the controlled cold process startup needs a dedicated harness before setting a performance release threshold. The current final minified POC release APK is 7,126,478 bytes; it contains the extra keep rules required for a separately compiled Android instrumentation APK to call the app ABI. This number is not comparable to the prior 6,526,422-byte APK without accounting for those rules. No full MathFlow-plus-CAS APK was built because the licensing decision remains HOLD.
