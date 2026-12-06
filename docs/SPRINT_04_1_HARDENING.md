# MathFlow Sprint 04.1 — CAS hardening & build verification

**Дата:** 2026-12-05  
**Статус:** POC технически проверен на API 26/37; включение CAS в продукт и публикация остаются на HOLD по лицензиям.

## Итог

- Устранен сбой транспорта Binder: сервис больше не читает переиспользуемое Android `Message` после возврата из обработчика, request ID копируется до постановки задачи в очередь.
- Исправлено направление одностороннего предела для API Symja 3.2.0; тест `1/x` подтверждает корректный выбор направления.
- Усилен minified release POC: R8 сохраняет Kotlin/MathFlow ABI, который использует отдельный instrumentation APK; правила для test runner вынесены в test ProGuard file. Symja по-прежнему проходит R8.
- Добавлены проверки очереди/отмены/восстановления, typed math/offline, а также repeat latency и ограниченного memory sampling.
- Восстановлены отсутствовавшие ресурсы launcher icon основного приложения, на которые ссылался manifest.
- Сформированы инвентарь 58 runtime артефактов с SHA-256, SPDX JSON и отчет о license-like ресурсах внутри JAR.
- CAS остался в `poc/symja-android`; в `:app` он не подключен.

## Инструменты и пути

| Инструмент | Фактическое состояние |
|---|---|
| JDK | Eclipse Temurin 17.0.21.1+2, `C:\Users\Ni\.jdks\temurin-17.0.21.1+2` |
| `java -version` | успешно: OpenJDK 17.0.21.1 |
| `javac -version` | успешно: 17.0.21.1 |
| Gradle в PATH | не установлен/не найден командой `gradle --version`; используется Wrapper проекта |
| Gradle Wrapper | Gradle 8.13; daemon запускается на JDK 17.0.21.1+2 |
| Android SDK | `C:\Users\Ni\AppData\Local\Android\Sdk`; `ANDROID_HOME`/`ANDROID_SDK_ROOT` не заданы постоянно, выставлялись явно для команд |
| SDK Platforms | `android-36` и `android-37.0` доступны в основном SDK |
| Android Build Tools | 35.0.0, 36.0.0, 36.0.0-2; проект использовал AGP 8.13.2 и build-tools 36.0.0 |
| adb | `C:\Users\Ni\AppData\Local\Android\Sdk\platform-tools\adb.exe`; API 26 emulator доступен как `emulator-5556` |
| API 26 emulator image | отдельный SDK `D:\MathFlow-SDK26`, AVD `MathFlowApi26D` |
| `ANDROID_HOME` и `JAVA_HOME` в исходной сессии | не заданы; JDK и SDK на диске существуют и успешно использованы с явным `JAVA_HOME`, `ANDROID_HOME`, `PATH` |

Проверенный проектный набор: AGP 8.13.2, Gradle 8.13, Kotlin 2.2.21, compileSdk 36, targetSdk 36, minSdk 26. Обновления основных версий не выполнялись. SDK XML предупреждал о несовпадении версии schema у установленных Android command-line tools; это предупреждение не остановило сборку.

PowerShell для повторной локальной сборки (значения действуют только в текущем окне):

```powershell
$env:JAVA_HOME = 'C:\Users\Ni\.jdks\temurin-17.0.21.1+2'
$env:ANDROID_HOME = 'C:\Users\Ni\AppData\Local\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"
./gradlew.bat --version
./gradlew.bat projects
./gradlew.bat :app:compileDebugKotlin
./gradlew.bat :app:testDebugUnitTest
./gradlew.bat :app:assembleDebug
```

## Последовательность сборки основного проекта

Команды выполнялись из корня проекта в Windows PowerShell; для Gradle задан `JAVA_HOME` выше и ограничены workers, чтобы снизить потребление памяти.

| Команда | Результат |
|---|---|
| `gradlew.bat --version` | Успех, Gradle 8.13, JVM 17.0.21.1+2 |
| `gradlew.bat projects` | Успех, обнаружен root `MathFlow` и модуль `:app` |
| `gradlew.bat :app:compileDebugKotlin` | Успех, `BUILD SUCCESSFUL` (17 actionable tasks, up-to-date) |
| `gradlew.bat :app:testDebugUnitTest` | Успех, XML reports: 46 tests, 0 failures, 0 errors, 0 skipped |
| `gradlew.bat :app:assembleDebug` | Успех; предупреждение: две native libraries упакованы без strip (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`) |

Системная команда `gradle --version` отдельно не запускается: standalone Gradle в PATH отсутствует. Это не блокирует сборку — официальный Gradle Wrapper 8.13 запускается и используется успешно. Вне проектной/CI сессии следует перед сборкой выставить `JAVA_HOME` и `ANDROID_HOME`.

## CAS POC hardening

Standalone проект `poc/symja-android` использует AGP 8.13.2, Gradle 8.13, Kotlin 2.2.21, JDK 17, compile/target 36, min 26, Symja 3.2.0.

- Debug instrumentation на API 37: 4 функциональных теста прошли.
- Debug instrumentation на API 26: 4 функциональных теста прошли.
- Minified release instrumentation на API 37: 2 release-применимых теста прошли; 3 теста принудительного убийства процесса помечены debug-only и пропущены.
- Minified release instrumentation на API 26: 2 прошли; те же 3 debug-only теста пропущены.
- Основные сценарии: typed calculations и отсутствие INTERNET permission, очередь с ограничением admission, timeout/cancel/recovery в debug, повторные запросы и измерения в release. Release suite пропускает тесты, требующие debug process-kill поведения; это явно обозначено в тестах, сами тесты не отключались.
- Текущий release APK установлен на API 26 emulator и запущен. UI dump показал `Symja POC: Success(expression=2*x, operation=SIMPLIFY, elapsedMillis=718, exact=true)`; resumed activity подтверждена, падения при старте нет.

Результат release instrumentation: на обоих API успешен. Образ API 26 и сами проверки находятся на эмуляторе, не на физическом телефоне.

## Основной APK и запуск

- APK: `app/build/outputs/apk/debug/app-debug.apk`, 19,804,352 bytes.
- Application ID: `com.mathflow.app`.
- minSdk 26, targetSdk 36, compileSdk 36.
- APK установлен на API 26 emulator; `MainActivity` выведена в resumed state, `ActivityManager` зарегистрировал отображение; в проверенном logcat отрезке `FATAL EXCEPTION` не найден.
- CAS POC release APK: `poc/symja-android/app/build/outputs/apk/release/app-release.apk`, 7,126,478 bytes; application ID `com.mathflow.cas.poc`, minSdk 26, targetSdk 36.
- Запуск CAS POC дает `2*x` для встроенного вычислительного примера. На обоих манифестах отсутствует INTERNET permission; вычисления происходят внутри локального процесса/worker. Это проверка manifest и автономных тестов, не packet capture.

Размер MathFlow APK и CAS POC APK нельзя сравнивать как CAS delta: CAS не интегрирован в основной продукт. Более того, release POC включает сохранение ABI для независимого instrumentation APK.

## Инвентарь и правовой статус

`docs/sbom/symja-3.2.0-runtime.tsv` содержит 58 выбранных runtime artifacts, версии, размеры и SHA-256. `docs/sbom/symja-3.2.0-runtime.spdx.json` успешно разбирается как JSON и содержит 58 packages; license declared/concluded оставлены `NOASSERTION`. Скан JAR нашел 24 артефакта с license/notice-like entry names и подтвердил наличие всех 58 JAR. Скан по названиям файлов не равен полной проверке исходников/лицензий.

Лицензии LGPLv3 у Symja, LGPL-2.1 / EPL-2.0 у JGraphT и LGPL-2.1 у Trove4j, плюс отсутствующая POM-лицензия для automaton сохраняют юридический HOLD. Не публиковать/не подключать CAS до решения специалиста по open-source compliance. Вердикт подробнее: [CAS_GO_NO_GO.md](CAS_GO_NO_GO.md).

Для юридического аудита использованы первичные тексты: [GNU LGPLv3, §4](https://www.gnu.org/licenses/lgpl-3.0.html) описывает условия для Combined Works; поля SBOM `NOASSERTION` применены в значении [спецификации SPDX 2.3.1](https://spdx.github.io/spdx-spec/v2.3.1/package-information/). Это ссылки для проверки исходных требований, а не правовое заключение о конкретной Android-сборке.

## Измененные и созданные файлы

- Основное приложение: `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`.
- POC hardening: `poc/symja-android/app/src/main/java/com/mathflow/cas/CasRemoteService.kt`, `SymjaCasBackend.kt`, `poc/symja-android/app/build.gradle.kts`, `poc/symja-android/app/proguard-rules.pro`, `poc/symja-android/app/android-test-proguard-rules.pro`, instrumentation tests в `poc/symja-android/app/src/androidTest/`.
- SBOM evidence: `docs/sbom/symja-3.2.0-runtime.tsv`, `symja-3.2.0-runtime.spdx.json`, `symja-3.2.0-jar-license-resources.csv`.
- Документация: `docs/SPRINT_04_1_HARDENING.md`, `docs/CAS_GO_NO_GO.md`, обновлены `docs/SPRINT_04_CAS_POC.md`, `docs/CAS_BENCHMARK.md`, `docs/CAS_LICENSE_AUDIT.md`.

## Остаточные проблемы

1. Лицензионное решение отсутствует — блокирует включение Symja в дистрибутив MathFlow.
2. Standalone `gradle` и глобальные env vars не установлены; локальная reproducible команда должна задавать пути или настроить их в CI/user environment.
3. API 26/37 проверены только на эмуляторах.
4. Не получены worker-only peak heap/RSS и controlled cold start statistics; приведенные замеры ориентировочные.
5. Не собран full MathFlow + CAS APK и не измерена корректная CAS delta размера, потому что интеграция не разрешена до правовой оценки.
6. Остались безвредные предупреждения SDK XML compatibility и невозможности strip двух native libraries.

## Следующий этап

Получить юридическое заключение по точной версии Symja/транзитивным зависимостям и механизму relink/замены при R8. Только если решение положительное — отдельной веткой интегрировать POC adapter и измерить итоговый full-app APK. Если решение отрицательное, выбрать движок с приемлемой лицензией или сохранить текущий локальный движок. Sprint 05 не начинать до разрешения этого блокера.
