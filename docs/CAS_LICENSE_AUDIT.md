# CAS license audit — Symja Android POC

> Sprint 04.1 adds a checksum inventory, SPDX JSON, and a scan of license-like resources in the exact 58 selected runtime JARs under `docs/sbom/`. Those artifacts improve traceability but do not change the HOLD decision or substitute for legal review; see [CAS_GO_NO_GO.md](CAS_GO_NO_GO.md).

## Область и вывод

Проверен Android runtime graph `debugRuntimeClasspath` из изолированного `poc/symja-android`, разрешённый Gradle для `org.matheclipse:matheclipse-core:3.2.0`. Symja Release/README и POM-метаданные были сверены с Maven Central; runtime graph содержит 58 фактически выбранных JAR (примерно 43,187,947 bytes до D8/R8). Test-only AndroidX runner в таблицу runtime APK не включён.

**Решение по публикации: HOLD.** Это не юридическое заключение и не исчерпывающий license compliance approval. Три Symja-модуля помечены LGPLv3. В runtime также есть JGraphT и Trove4j с LGPL-2.1 terms; JGraphT POM дополнительно указывает EPL-2.0 как license option. Для 57 из 58 артефактов POM содержит или наследует license metadata; POM одного артефакта (`dk.brics.automaton:automaton:1.11-8`) недоступен. Ни наличие POM, ни унаследованная метка не подтверждает лицензию каждого файла внутри JAR. Полную проверку исходников, notices, происхождения vendored кода и соответствия дистрибуции Android APK должен завершить юрист/лицензионный специалист.

Официальное Symja README различает лицензии модулей: `parser`, `external`, `core` — LGPL; `gpl`, `api`, `io`, `astro` — GPL. Оно отдельно указывает, что GPL-модуль `matheclipse-gpl` является причиной GPL для полной Symja-сборки; POC не запрашивает этот модуль. README также раскрывает некоторые vendored компоненты и лицензии. Это снижает неопределённость, но не отменяет проверку разрешённого Gradle graph и содержимого JAR. См. [официальный README Symja](https://github.com/axkr/symja_android_library/blob/master/readme.md) и [официальные релизы](https://github.com/axkr/symja_android_library/releases).

LGPLv3 в Android APK требует отдельной оценки. В частности, LGPLv3 требует предоставлять Minimal Corresponding Source и Application Code в форме, допускающей recombine/relink с изменённой версией linked library (см. [текст LGPLv3, §4/§6](https://www.gnu.org/licenses/lgpl-3.0.html)). Нужно получить заключение, как эти требования применяются к DEX/R8, shrink/obfuscation, динамическому linking Android и закрытому application code, как предоставить notices/source и как дать пользователю возможность заменить библиотеку. Дополнительно следует проверить совместимость LGPL-2.1 transitives и их лицензий/исключений.

## Фактически разрешённые runtime зависимости

Источник таблицы: resolved artifacts Gradle POC + POM каждого артефакта на Maven Central. Для `POM license metadata missing` требуется открыть первичный LICENSE/NOTICE исходного проекта/tag и сверить с конкретным бинарным артефактом; пока этого нет, зависимость не считается юридически подтверждённой.

| Dependency | Version | License (POM metadata / статус проверки) | Source | Usage |
|---|---|---|---|---|
| `org.jetbrains.kotlin:kotlin-stdlib` | `2.2.21` | Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.2.21/kotlin-stdlib-2.2.21.pom) | Symja POC runtime |
| `org.matheclipse:matheclipse-core` | `3.2.0` | GNU Lesser General Public License, Version 3 | [Maven POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-core/3.2.0/matheclipse-core-3.2.0.pom) | Symja POC runtime |
| `org.organicdesign:Paguro` | `3.10.3` | Eclipse Public License - v 1.0; The Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/organicdesign/Paguro/3.10.3/Paguro-3.10.3.pom) | Symja POC runtime |
| `org.jetbrains:annotations` | `23.0.0` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/jetbrains/annotations/23.0.0/annotations-23.0.0.pom) | Symja POC runtime |
| `org.matheclipse:matheclipse-external` | `3.2.0` | GNU Lesser General Public License, Version 3 | [Maven POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-external/3.2.0/matheclipse-external-3.2.0.pom) | Symja POC runtime |
| `org.matheclipse:matheclipse-parser` | `3.2.0` | GNU Lesser General Public License, Version 3 | [Maven POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-parser/3.2.0/matheclipse-parser-3.2.0.pom) | Symja POC runtime |
| `org.jgrapht:jgrapht-io` | `1.5.3` | LGPL-2.1 or EPL-2.0 (license options declared in the POM; exact election needs review) | [POM](https://repo.maven.apache.org/maven2/org/jgrapht/jgrapht-io/1.5.3/jgrapht-io-1.5.3.pom) | graph I/O; XML resource collisions |
| `org.choco-solver:choco-solver` | `5.0.1` | Inherited: BSD-3-Clause | [Maven POM](https://repo.maven.apache.org/maven2/org/choco-solver/choco-solver/5.0.1/choco-solver-5.0.1.pom) | Symja POC runtime |
| `org.jgrapht:jgrapht-core` | `1.5.3` | LGPL-2.1 or EPL-2.0 (license options declared in the POM; exact election needs review) | [POM](https://repo.maven.apache.org/maven2/org/jgrapht/jgrapht-core/1.5.3/jgrapht-core-1.5.3.pom) | graph support |
| `org.apfloat:apfloat` | `1.16.0` | Inherited: MIT License | [Maven POM](https://repo.maven.apache.org/maven2/org/apfloat/apfloat/1.16.0/apfloat-1.16.0.pom) | Symja POC runtime |
| `jakarta.annotation:jakarta.annotation-api` | `3.0.0` | EPL 2.0; GPL2 w/ CPE | [Maven POM](https://repo.maven.apache.org/maven2/jakarta/annotation/jakarta.annotation-api/3.0.0/jakarta.annotation-api-3.0.0.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-clustering` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-clustering/4.0.3/hipparchus-clustering-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-fft` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-fft/4.0.3/hipparchus-fft-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-fitting` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-fitting/4.0.3/hipparchus-fitting-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-geometry` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-geometry/4.0.3/hipparchus-geometry-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-ode` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-ode/4.0.3/hipparchus-ode-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-optim` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-optim/4.0.3/hipparchus-optim-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-stat` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-stat/4.0.3/hipparchus-stat-4.0.3.pom) | Symja POC runtime |
| `org.hipparchus:hipparchus-core` | `4.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/hipparchus/hipparchus-core/4.0.3/hipparchus-core-4.0.3.pom) | Symja POC runtime |
| `com.google.guava:guava` | `33.6.0-jre` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/google/guava/guava/33.6.0-jre/guava-33.6.0-jre.pom) | Symja POC runtime |
| `org.apache.commons:commons-text` | `1.15.0` | Inherited: Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/apache/commons/commons-text/1.15.0/commons-text-1.15.0.pom) | Symja POC runtime |
| `org.apache.commons:commons-lang3` | `3.20.0` | Inherited: Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/apache/commons/commons-lang3/3.20.0/commons-lang3-3.20.0.pom) | Symja POC runtime |
| `org.apache.commons:commons-csv` | `1.14.1` | Inherited: Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/apache/commons/commons-csv/1.14.1/commons-csv-1.14.1.pom) | Symja POC runtime |
| `commons-codec:commons-codec` | `1.22.0` | Inherited: Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/commons-codec/commons-codec/1.22.0/commons-codec-1.22.0.pom) | Symja POC runtime |
| `commons-io:commons-io` | `2.22.0` | Inherited: Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/commons-io/commons-io/2.22.0/commons-io-2.22.0.pom) | Symja POC runtime |
| `org.logicng:logicng` | `2.6.0` | The Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/logicng/logicng/2.6.0/logicng-2.6.0.pom) | Symja POC runtime |
| `org.gavaghan:geodesy` | `1.1.3` | The Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/gavaghan/geodesy/1.1.3/geodesy-1.1.3.pom) | Symja POC runtime |
| `it.unimi.dsi:fastutil-core` | `8.5.18` | Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/it/unimi/dsi/fastutil-core/8.5.18/fastutil-core-8.5.18.pom) | Symja POC runtime |
| `org.codehaus.janino:janino` | `3.1.12` | Inherited: BSD-3-Clause | [Maven POM](https://repo.maven.apache.org/maven2/org/codehaus/janino/janino/3.1.12/janino-3.1.12.pom) | Symja POC runtime |
| `com.univocity:univocity-parsers` | `2.9.1` | Apache 2 | [Maven POM](https://repo.maven.apache.org/maven2/com/univocity/univocity-parsers/2.9.1/univocity-parsers-2.9.1.pom) | Symja POC runtime |
| `com.esotericsoftware:kryo` | `5.6.2` | Inherited: 3-Clause BSD License | [Maven POM](https://repo.maven.apache.org/maven2/com/esotericsoftware/kryo/5.6.2/kryo-5.6.2.pom) | Symja POC runtime |
| `com.github.freva:ascii-table` | `1.9.0` | MIT License | [Maven POM](https://repo.maven.apache.org/maven2/com/github/freva/ascii-table/1.9.0/ascii-table-1.9.0.pom) | Symja POC runtime |
| `de.labathome:AdaptiveQuadrature` | `1.0.2` | Inherited: The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/de/labathome/AdaptiveQuadrature/1.0.2/AdaptiveQuadrature-1.0.2.pom) | Symja POC runtime |
| `us.hebi.matlab.mat:mfl-core` | `0.5.15` | Inherited: The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/us/hebi/matlab/mat/mfl-core/0.5.15/mfl-core-0.5.15.pom) | Symja POC runtime |
| `org.apache.logging.log4j:log4j-api` | `2.25.4` | Apache-2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/apache/logging/log4j/log4j-api/2.25.4/log4j-api-2.25.4.pom) | Symja POC runtime |
| `com.j2html:j2html` | `1.6.0` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/j2html/j2html/1.6.0/j2html-1.6.0.pom) | Symja POC runtime |
| `com.squareup:javapoet` | `1.13.0` | Apache 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/squareup/javapoet/1.13.0/javapoet-1.13.0.pom) | Symja POC runtime |
| `com.fasterxml.jackson.core:jackson-core` | `2.21.3` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-core/2.21.3/jackson-core-2.21.3.pom) | Symja POC runtime |
| `com.fasterxml.jackson.core:jackson-databind` | `2.21.3` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-databind/2.21.3/jackson-databind-2.21.3.pom) | Symja POC runtime |
| `io.pebbletemplates:pebble` | `4.1.1` | Inherited: BSD 3-Clause License | [Maven POM](https://repo.maven.apache.org/maven2/io/pebbletemplates/pebble/4.1.1/pebble-4.1.1.pom) | Symja POC runtime |
| `org.antlr:antlr4-runtime` | `4.13.2` | Inherited: BSD-3-Clause | [Maven POM](https://repo.maven.apache.org/maven2/org/antlr/antlr4-runtime/4.13.2/antlr4-runtime-4.13.2.pom) | Symja POC runtime |
| `com.google.guava:failureaccess` | `1.0.3` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/google/guava/failureaccess/1.0.3/failureaccess-1.0.3.pom) | Symja POC runtime |
| `com.google.guava:listenablefuture` | `9999.0-empty-to-avoid-conflict-with-guava` | Inherited: The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/google/guava/listenablefuture/9999.0-empty-to-avoid-conflict-with-guava/listenablefuture-9999.0-empty-to-avoid-conflict-with-guava.pom) | Symja POC runtime |
| `org.jspecify:jspecify` | `1.0.0` | The Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/jspecify/jspecify/1.0.0/jspecify-1.0.0.pom) | Symja POC runtime |
| `com.google.errorprone:error_prone_annotations` | `2.47.0` | Apache 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/google/errorprone/error_prone_annotations/2.47.0/error_prone_annotations-2.47.0.pom) | Symja POC runtime |
| `com.google.j2objc:j2objc-annotations` | `3.1` | Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/google/j2objc/j2objc-annotations/3.1/j2objc-annotations-3.1.pom) | Symja POC runtime |
| `org.codehaus.janino:commons-compiler` | `3.1.12` | Inherited: BSD-3-Clause | [Maven POM](https://repo.maven.apache.org/maven2/org/codehaus/janino/commons-compiler/3.1.12/commons-compiler-3.1.12.pom) | Symja POC runtime |
| `dk.brics.automaton:automaton` | `1.11-8` | POM unavailable | [Maven POM](https://repo.maven.apache.org/maven2/dk/brics/automaton/automaton/1.11-8/automaton-1.11-8.pom) | Symja POC runtime |
| `org.ehcache:sizeof` | `0.4.3` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/ehcache/sizeof/0.4.3/sizeof-0.4.3.pom) | Symja POC runtime |
| `net.sf.trove4j:trove4j` | `3.0.3` | GNU Lesser General Public License 2.1 | [Maven POM](https://repo.maven.apache.org/maven2/net/sf/trove4j/trove4j/3.0.3/trove4j-3.0.3.pom) | Symja POC runtime |
| `args4j:args4j` | `2.33` | Inherited: MIT License | [Maven POM](https://repo.maven.apache.org/maven2/args4j/args4j/2.33/args4j-2.33.pom) | Symja POC runtime |
| `com.esotericsoftware:reflectasm` | `1.11.9` | 3-Clause BSD License | [Maven POM](https://repo.maven.apache.org/maven2/com/esotericsoftware/reflectasm/1.11.9/reflectasm-1.11.9.pom) | Symja POC runtime |
| `org.objenesis:objenesis` | `3.4` | Inherited: Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/objenesis/objenesis/3.4/objenesis-3.4.pom) | Symja POC runtime |
| `com.esotericsoftware:minlog` | `1.3.1` | 3-Clause BSD License | [Maven POM](https://repo.maven.apache.org/maven2/com/esotericsoftware/minlog/1.3.1/minlog-1.3.1.pom) | Symja POC runtime |
| `com.fasterxml.jackson.core:jackson-annotations` | `2.21` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/com/fasterxml/jackson/core/jackson-annotations/2.21/jackson-annotations-2.21.pom) | Symja POC runtime |
| `org.unbescape:unbescape` | `1.1.6.RELEASE` | The Apache Software License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/unbescape/unbescape/1.1.6.RELEASE/unbescape-1.1.6.RELEASE.pom) | Symja POC runtime |
| `org.slf4j:slf4j-api` | `2.0.17` | Inherited: MIT | [Maven POM](https://repo.maven.apache.org/maven2/org/slf4j/slf4j-api/2.0.17/slf4j-api-2.0.17.pom) | Symja POC runtime |
| `org.jheaps:jheaps` | `0.14` | Apache License, Version 2.0 | [Maven POM](https://repo.maven.apache.org/maven2/org/jheaps/jheaps/0.14/jheaps-0.14.pom) | Symja POC runtime |

## Особые компоненты

| Dependency | Version | License | Source | Usage |
|---|---|---|---|---|
| `org.matheclipse:matheclipse-core` | `3.2.0` | LGPL-3.0 (POM) | [POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-core/3.2.0/matheclipse-core-3.2.0.pom), [Symja README](https://github.com/axkr/symja_android_library/blob/master/readme.md) | CAS runtime |
| `org.matheclipse:matheclipse-parser` | `3.2.0` | LGPL-3.0 (POM) | [POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-parser/3.2.0/matheclipse-parser-3.2.0.pom) | parser transitively required by core |
| `org.matheclipse:matheclipse-external` | `3.2.0` | LGPL-3.0 (POM) | [POM](https://repo.maven.apache.org/maven2/org/matheclipse/matheclipse-external/3.2.0/matheclipse-external-3.2.0.pom), [Symja README](https://github.com/axkr/symja_android_library/blob/master/readme.md) | external/vendor classes and resources |
| `org.jgrapht:jgrapht-core` | `1.5.3` | LGPL-2.1 or EPL-2.0 (license options declared in the POM; exact election needs review) | [POM](https://repo.maven.apache.org/maven2/org/jgrapht/jgrapht-core/1.5.3/jgrapht-core-1.5.3.pom) | graph support |
| `org.jgrapht:jgrapht-io` | `1.5.3` | LGPL-2.1 or EPL-2.0 (license options declared in the POM; exact election needs review) | [POM](https://repo.maven.apache.org/maven2/org/jgrapht/jgrapht-io/1.5.3/jgrapht-io-1.5.3.pom) | graph I/O; XML resource collisions |
| `net.sf.trove4j:trove4j` | `3.0.3` | LGPL-2.1 (POM) | [POM](https://repo.maven.apache.org/maven2/net/sf/trove4j/trove4j/3.0.3/trove4j-3.0.3.pom) | transitive collections/solver dependency |

The `matheclipse-external` and `jgrapht-io` artifacts both carry XML schemas with colliding paths. The isolated APK excludes the four duplicate schema resources so Android packaging succeeds. Verify the effect on any graph/XML functionality before a distribution decision.

## Notices and questions for counsel

Before any shipping use, generate a versioned SBOM with checksums, obtain and bundle the required license texts and copyright notices, verify source/relinking obligations for LGPLv3 and LGPL-2.1 transitives, decide how users can replace/relink the CAS after R8, and review whether any modified or vendored classes are included. Also verify the actual contents of `matheclipse-external` against the Symja README's vendored-code inventory and every upstream license file. Do not treat Maven POM metadata or a module-level license declaration as proof for every embedded file.

The standalone official Android example repository is GPL-3.0 and uses a 3.0.0-SNAPSHOT from a snapshot Maven repository; it was not used as a dependency or as license evidence for this 3.2.0 POC: [Symja Android example](https://github.com/axkr/symja-example).

## Sprint 04.1 artifact-level evidence

- `docs/sbom/symja-3.2.0-runtime.tsv` records all 58 selected release runtime artifacts, artifact file names, byte lengths, and SHA-256 values.
- `docs/sbom/symja-3.2.0-runtime.spdx.json` is valid SPDX JSON with 58 packages. License fields intentionally remain `NOASSERTION`; the generated SBOM is not a license conclusion.
- `docs/sbom/symja-3.2.0-jar-license-resources.csv` confirms all 58 selected JAR files were located and scanned by archive entry name; 24 JARs contained license/notice-like entries under the scan pattern. This search does not identify which embedded source files map to which license, and “no entry found” does not mean “no license obligation.”
- The scan found vendor license files in `matheclipse-external-3.2.0.jar` for Baeldung, Cream, Tablesaw, and SnuggleTeX. It did not find matching embedded license files in the selected JGraphT, Trove4j, or automaton JARs. Resolve the automaton license and verify upstream/vendored source provenance against the exact released artifacts before shipping.

The material findings remain: LGPLv3 Symja modules, LGPL-2.1 / EPL-2.0 JGraphT alternatives, LGPL-2.1 Trove4j, and one artifact without POM license metadata. Counsel must decide distribution/relinking, R8, notice/source delivery, and replacement-library questions. No CAS dependency was added to the main app.


