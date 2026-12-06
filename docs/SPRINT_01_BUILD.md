# Sprint 01 — воспроизводимая Debug-сборка

**Дата:** 03.12.2026  
**Итог:** Debug APK собран, unit-тесты пройдены, запуск проверен на AVD Android 17 / API 37.

## Найденные блокеры

1. В проекте отсутствовали `gradlew`, `gradlew.bat` и `gradle-wrapper.jar`.
2. На машине изначально не было JDK и установленного системного Gradle. Android SDK каталог существовал, но не содержал Platform 36, Build Tools и Platform Tools.
3. Compose BOM 2026.09.00 подтягивал Compose 1.12.1. Gradle AAR metadata сообщила, что эти библиотеки требуют `compileSdk 37` и AGP 9.1+, тогда как целевой стек проекта зафиксирован на SDK 36 и AGP 8.13.2.
4. Изначальная AVD требовала более 7 GiB свободного места для userdata при наличии около 3 GiB на системном диске.

## Исправления

- Сгенерирован официальный Wrapper задачей `wrapper` из официального Gradle 8.13 distribution. Его SHA-256 сверена с [официальной таблицей Gradle](https://gradle.org/release-checksums/): `81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`.
- В `gradle-wrapper.properties` добавлена проверка официального distribution SHA-256: `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78`.
- Compose BOM закреплён на 2026.06.00. BOM metadata из Google Maven даёт Compose UI 1.11.3; Compose 1.12 требует SDK 37/AGP 9 по [документации Compose](https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler). Версии AGP, Kotlin, SDK и остальных основных зависимостей не менялись.
- Во временном каталоге проверена Temurin JDK 17.0.21.1; затем она перемещена в `C:\Users\Ni\.jdks\temurin-17.0.21.1+2`.
- Официальный Android Command-line Tools архив проверен по опубликованной SHA-256 и использован для установки SDK Platform 36, Build Tools 36.0.0 и Platform Tools. Повторное принятие лицензий не требовалось: существующий SDK license-файл уже был в каталоге; `--licenses` не запускался.
- Добавлен локальный, исключённый из Git файл `local.properties` с путём SDK.
- Для проверки запуска создана временная AVD на диске D: (системный диск не имел места под исходную конфигурацию). APK установлен и стартовал; затем эмулятор остановлен, временная AVD удалена.
- Загрузочные архивы/распаковка доверенных build tools остались в `%TEMP%\MathFlow-Sprint01-tools`; автоматическая очистка этого каталога была отклонена политикой файлового инструмента.

## Результаты последовательных команд

| Команда | Результат |
|---|---|
| `gradlew.bat --version` | Успех: Gradle 8.13, Temurin JDK 17.0.21.1, Windows x64 |
| `gradlew.bat projects` | Успех: проект `MathFlow`, модуль `:app` |
| `gradlew.bat :app:compileDebugKotlin` | Первый вызов выявил отсутствующий SDK; после установки SDK и совместимой версии Compose BOM — **успех** |
| `gradlew.bat :app:testDebugUnitTest` | **Успех: 8 tests, 0 failures, 0 errors, 0 skipped** |
| `gradlew.bat :app:assembleDebug` | **Успех**, `BUILD SUCCESSFUL` |

Первый запуск `assembleDebug` был прерван опечаткой в заданном вручную временном пути `JAVA_HOME`; повторный запуск с корректным путём прошёл успешно.

Сборка показывает только предупреждения: SDK metadata schema 4 новее поддерживаемой AGP, устаревшие API clipboard/system bar, устаревший DSL `kotlinOptions.jvmTarget`, а также две нативные библиотеки, которые не удалось strip-нуть. Они не мешают Debug APK.

## APK и запуск

- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Размер: 19,689,100 bytes (около 18.8 MiB)
- Application ID: `com.mathflow.app`
- `compileSdk`: 36; `minSdk`: 26; `targetSdk`: 36
- ADB: `Android Debug Bridge 1.0.41`, Platform Tools 37.0.3
- Физического устройства не было. На временной AVD `emulator-5554` с Android 17 / API 37 установка прошла (`Success`), Activity `com.mathflow.app/.MainActivity` запущена, процесс приложения оставался активным (PID 1930), `FATAL EXCEPTION` не найден. Это проверка на эмуляторе, а не на реальном устройстве.

## Изменённые и созданные файлы

- Созданы официальные `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`.
- Обновлён `gradle/wrapper/gradle-wrapper.properties`.
- Обновлён `gradle/libs.versions.toml` (Compose BOM 2026.06.00).
- Создан `docs/SPRINT_01_BUILD.md`.
- Создан `local.properties` для этой машины; файл перечислен в `.gitignore` и не должен попадать в коммит.

## Условия повторения сборки

На этой машине SDK указан в `local.properties`. Для командной строки выберите JDK:

```powershell
$env:JAVA_HOME = 'C:\Users\Ni\.jdks\temurin-17.0.21.1+2'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat :app:assembleDebug
```

Android Studio следует настроить на Gradle JDK по тому же пути. Системные `JAVA_HOME` и `ANDROID_HOME` в пользовательском окружении не менялись.
