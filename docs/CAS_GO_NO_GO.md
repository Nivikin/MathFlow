# MathFlow CAS Go/No-Go — Sprint 04.1

**Дата:** 2026-12-05

## Решение

**Технический POC: GO для дальнейшей изолированной оценки.** Symja 3.2.0 проходит typed calculation и lifecycle/queue проверки на Android API 26 и 37, включая minified release instrumentation. Текущий release APK установлен и запущен на API 26 emulator.

**Интеграция в MathFlow и публикация: NO-GO / HOLD.** Это решение вызвано открытыми лицензионными вопросами, а не неуспешной сборкой: runtime graph содержит LGPL-компоненты, JGraphT указывает LGPL-2.1 или EPL-2.0, а `dk.brics.automaton:automaton:1.11-8` не имеет POM license metadata. Для Android DEX/R8 нужно определить способ исполнения source/relink/replacement требований и комплект notices. Этот документ не является юридическим заключением.

## Проверенные критерии

| Критерий | Статус | Основание |
|---|---|---|
| Изоляция CAS от основного `:app` | PASS | Symja находится только в standalone `poc/symja-android` |
| Typed request boundary и без передачи raw expression в Symja | PASS для существующего POC boundary | Текущая POC модель и тесты; это не утверждение о полном покрытии всех типов MathFlow AST |
| Timeout, cancel/recovery и ограниченная очередь | PASS в debug instrumentation | API 26 и 37: по 4 функциональных сценария прошли |
| Minified release/R8 | PASS | Release instrumentation прошла на API 26/37; ABI и reflectively loaded Apfloat учтены keep rules |
| Offline permission policy | PASS | INTERNET отсутствует в manifest обоих приложений; offline сценарий подтвержден instrumentation |
| Runtime 26 и 37 | PASS на эмуляторах | API 26 и API 37 emulator suites; физические устройства не проверены |
| Performance | PARTIAL | 15-repeat median/P95 и coarse PSS/harness memory snapshot есть; нет controlled cold start и worker-only peak memory |
| Полный лицензированный SBOM/notice/source compliance | HOLD | Технические inventory/SBOM и JAR resource scan готовы, правовая оценка и часть первичных лицензий не закрыты |
| Full MathFlow + CAS размер | NOT RUN | Интеграция заблокирована до legal review; сравнение размера делать нельзя |

## Требования для перехода к интеграции

1. Специалист по open-source compliance письменно подтверждает допустимость распространения конкретного набора зависимостей в Android APK с R8.
2. Закрыты LGPL source/notice/relink/replacement условия и найдена лицензия точного `automaton-1.11-8.jar`; provenance vendored кода сверено с конкретными JAR.
3. После этого в отдельной ветке подключить adapter без замены локального движка, прогнать регрессионный offline набор и release/R8 тесты.
4. Измерить полный MathFlow APK до/после на одной конфигурации сборки, cold start и worker memory на физических устройствах API 26+.

До закрытия пунктов выше Symja остается только изолированным POC. Новые математические функции и Sprint 05 этим решением не разрешены.
