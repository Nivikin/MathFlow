# Changelog

All notable changes to **MathFlow** are documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com/) and [Semantic Versioning](https://semver.org/).

## [3.5.0] — 2026-12-18
### Changed
- Key presses highlight the point of contact. The key stays responsive during the short fade, including when motion is reduced.
- The calculator loads six recent rows on startup and looks up older scalar answers in batches. Confirming a current preview reuses its result.

### Fixed
- Room migration 5 → 6 preserves history and stores new scalar answers independently of display precision. Editing or clearing an expression invalidates stale results.
- Backspace supports accessibility clicks alongside touch and hold. Added Android tests for rapid input, predictive back cancellation and offline PNG/PDF exports.

### Added
- **Full Bilingual Localization (English + Russian):**
  - Default `values/strings.xml` (English) and `values-ru/strings.xml` (Russian) covering 530 UI strings with 100% key and placeholder parity.
  - Pure-Kotlin `EngineLocale` / `EngineStrings` localizing all 46 math-engine modules (errors, validation hints, step-by-step explanations, 45 CODATA constants, 25 unit-converter categories, geometry, finance, statistics, ODE, Live Sheet presets, OCR messages).
  - Instant in-app language switcher in Settings (**System / Русский / English**) working on Android 8.0+ (API 26+) with `LocaleManager` synchronization on Android 13+.
  - Automated `LocalizationCompletenessTest` verifying XML parity, placeholder safety, and zero Cyrillic leaks in English engine output.
- **15-Digit Rounding Precision:** Expanded Settings precision choices to `2 | 4 | 6 | 8 | 10 | 12 | 15` digits (with matching `NORM / FIX / SCI / ENG` formatter support).
- **Store & Reproducible Build Readiness:**
  - `dependenciesInfo { includeInApk = false; includeInBundle = false }` and deterministic archive timestamps/ordering for F-Droid & IzzyOnDroid reproducible builds.
  - Multi-ABI `bundleRelease` (`arm64-v8a`, `armeabi-v7a`) with `bundle.language.enableSplit = false` for Google Play / RuStore, while keeping direct `assembleRelease` single-ABI `arm64-v8a` under 18 MB.
  - `docs/PRIVACY_POLICY.md`, `CHANGELOG.md`, and `fastlane/metadata/android/{en-US,ru-RU}/` store listings & screenshots.

## [3.4.0] — 2026-12-12
### Changed
- **Modularization & Architecture:** Split 10 monolithic files (`MathFieldDocument`, `AlgebraSolver`, `CalculusEngine`, `MathFieldView`, `GraphScreen`, `CalculatorViewModel`, `CalculatorScreen`, `CalculatorKeypad`, `MathFlowApp`, `CameraScanScreen`) into clean focused sub-modules while preserving public facades.
- **Main Thread Offloading:** Moved `GraphEngine` key-point/table/implicit-curve calculations and `StatisticalInferencePanel` hypothesis tests to `Dispatchers.Default`.
- **Lint & Quality:** Reduced `:app:lintDebug` warnings from 54 down to 4 (0 errors, 0 `Aligned16KB`), removed legacy pre-CoMER OCR code, unified `LiquidGlassTokens` and `rememberCopyController`, and added Apache-2.0 `LICENSE`.
- **Testing & Startup:** Added 5 Jetpack Compose & Room `androidTest` suites (Room 4 → 5 migration, adaptive layout, predictive back, Live Sheet & 3D surface, scanner smoke) and updated `baseline-prof.txt`.

## [3.3.0] — 2026-12-10
### Added
- **Engineering Standard:** `NORM / FIX / SCI / ENG` number formats, `GRAD` angle mode, `DMS ↔ DD` conversion, persistent quick memory (`M+ / M− / MR / MC`), configurable implicit multiplication precedence (`6/2(1+2)`), Brent+Newton numerical equation solver, Cardano cubic solver, `gamma(x)` & fractional factorials, statistical distributions, 45 CODATA constants, 64-bit BASE-N with integrated hex keypad, and 6×6 RREF matrix solver.
- **Live Sheet 2.0 & Exports:** Room-backed multi-sheet notebook with custom templates, contextual `I` vs `i` resolution, inline mini-plots for parametric expressions, 1-tap LaTeX export, and offline vector PDF export via `PdfDocument`.
- **Adaptive UI & Operate UX:** Two-pane Landscape (`720×360dp`) and Tablet (`800dp+`) layouts with compact `NavigationRail`, physical keyboard shortcuts, digit grouping (`\u202F`), repeat `=`, WCAG AA contrast fixes, and 3D Surface smooth sphere boundary & jitter-free slice slider.

## [3.2.0] — 2026-12-08
### Added
- Offline CoMER INT8 ONNX neural OCR for camera, gallery, and finger handwriting with 16 KB page-size alignment (`onnxruntime-android 1.23.0`).
- Honest scientific notation for extreme/tiny scalars (`ExactScalar`, `RationalDisplay`, SI prefixes `10⁻²⁴..10²⁴`), degree symbol `°` operator, and error-range highlighting in `MathFieldView`.

## [3.0.0] — 2026-12-01
### Added
- Interactive Studios Hub: 2D Graphs (implicit, polar, parametric, tangent, integral, Desmos sliders), 3D Surfaces `z(x,y)`, 3D Geometry with animated nets, 2D Geometry & 2×2 matrix transforms, Trigonometry Unit Circle, Statistics & Inference, Advanced Calculus & ODE (RK4/Euler), Bitwise BASE-N, Finance, and 25-category Unit Converter.
