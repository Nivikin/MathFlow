# MathFlow

**MathFlow** is a 100% offline scientific & engineering calculator, symbolic solver, graphing studio, and local OCR formula scanner for Android (Jetpack Compose, Material 3, pure-Kotlin math engine).

- **100% Offline:** `0` network permissions (`INTERNET` is never declared), `android:allowBackup="false"`, zero trackers or telemetry — see [Privacy Policy](docs/PRIVACY_POLICY.md).
- **Bilingual (English + Russian):** Full UI and math-engine localization with instant in-app switching (**System / Русский / English**) on Android 8.0+.
- **Compact & 16 KB Aligned:** Single-ABI `arm64-v8a` release APK `< 18 MB` (including the bundled offline CoMER INT8 ONNX OCR model), `0` `Aligned16KB` warnings, reproducible builds (`dependenciesInfo` excluded).
- **License:** [Apache-2.0](LICENSE).

---

## Features (v3.5.0)

### Engineering Calculator
- Natural 2D math input (`MathFieldView`) with cursor editing, fractions, powers, roots, integrals, limits, matrices, systems, error-range highlights, and matching-bracket highlights.
- **110+ functions:** trig & inverse (`sin`/`cos`/`tan`/`cot`/`sec`/`csc`), hyperbolic, logarithms (`ln`, `log`, `log2`), combinatorics & number theory (`nCr`, `nPr`, `gcd`, `lcm`, `mod`, `gamma`, fractional `x!`), probability distributions (`normPdf`, `normCdf`, `invNorm`, `binomPdf`, `poissonPdf`), bitwise ops, `hypot`, `clamp`, `lerp`.
- Exact arithmetic (`Rational`, `RadicalMath`, `ExactTrigMath`) alongside configurable floating-point display: **`NORM / FIX / SCI / ENG`**, rounding precision **`2..15` digits**, digit grouping, **`DEG / RAD / GRAD`**, **`DMS ↔ DD`**, and configurable implicit multiplication precedence (`6÷2(1+2)`).
- Complex numbers (`a+bi`, polar `r∠θ`, exponential `r·e^(iθ)`), vectors (`dot`, `cross`, `angle`), matrices up to `6×6` (`det`, `inv`, `rref`, `rank`, `trace`), **45 CODATA physical constants**, quick memory (`M+ / M− / MR / MC`), `Ans`, and custom Variables notebook.
- Adaptive **Portrait / Landscape (`NavigationRail`) / Tablet** layouts + full physical keyboard shortcuts.

### Symbolic & Numerical Solver
- Linear, quadratic, cubic (Cardano), polynomial, and transcendental equations (Brent + Newton multistart solver).
- Systems of linear equations (`LinearSystemSolver`), inequalities with number-line visualization, and exact trigonometric equations.
- Symbolic derivatives (`diff`, `diffn`), partial derivatives (`pdiff`), gradients (`grad`), Taylor series, indefinite & definite integrals (`int`, `defint`), limits (`limit`), finite series (`sum`, `prod`), and first-order ODEs (RK4 & Euler).
- Step-by-step walkthrough with **1-tap LaTeX copy**, **PNG cards**, and **offline vector PDF export**.

### Interactive Studios
- **2D Graphs:** explicit, implicit (`x = y^2`), multi-curve (`;`), polar (`r = 1 + cos(θ)`), parametric (`x = cos(t); y = sin(t)`), roots/extrema/intersections, live tangent, draggable definite integral, Desmos-style parameter sliders, and value table (`Start / End / Step`).
- **3D Surfaces (`z = f(x, y)`):** interactive inertia rotation, wireframe/fill modes, and `z₀` contour slice (Marching Squares).
- **Live Sheet 2.0:** Room-backed multi-sheet reactive notebook, custom templates, drag-to-scrub numbers, contextual `I` vs `i`, inline mini-plots, and PDF/PNG/text export.
- **Offline Formula Scanner:** camera (Tap-to-Focus, Pinch-to-Zoom, manual crop), gallery, and finger handwriting powered by bundled CoMER INT8 ONNX (Apache-2.0).
- **More Studios:** 3D Geometry (10 solids + animated unfolded nets), 2D Geometry & 2×2 matrix morphing, Interactive Unit Circle, Statistics & Hypothesis Tests (t-test, Welch, paired, chi-square, CI), 64-bit Bitwise BASE-N with built-in hex keypad, 25-category Unit Converter (160+ units), and Offline Finance (loans, mortgage, deposits, discounts, VAT).

---

## Architecture

```text
app/src/main/java/com/mathflow/app/
├── engine/    — Pure-Kotlin math, CAS, calculus, ODE, 3D, OCR, & EngineLocale (zero Android deps)
├── input/     — 2D MathFieldDocument AST & keypad controller (pure Kotlin)
├── ui/        — Jetpack Compose Material 3 screens, adaptive layouts, Canvas studios, PDF/PNG export
└── data/      — Room (History & Live Sheets), Preferences DataStore (Settings & Variables)
```

---

## Building & Testing

Requirements: **JDK 17**, **Android SDK Platform 36**, **Gradle Wrapper 8.13**.

```bash
# Run JVM unit tests
./gradlew :app:testDebugUnitTest

# Run Android Lint (0 errors, 0 MissingTranslation, 0 Aligned16KB)
./gradlew :app:lintDebug

# Run Compose & Room instrumented tests on an emulator/device
./gradlew :app:connectedDebugAndroidTest

# Run the two release builds separately. ABI filters apply to the entire invocation.
# Direct APK for arm64-v8a, with a strict limit of 18,000,000 bytes
./gradlew :app:assembleRelease -PreleaseAbis=arm64-v8a -PversionName=v3.5.0

# Build multi-ABI release App Bundle (arm64-v8a + armeabi-v7a, language split disabled)
./gradlew :app:bundleRelease -PreleaseAbis=arm64-v8a,armeabi-v7a -PversionName=v3.5.0
```

See [CHANGELOG.md](CHANGELOG.md) for full release history and [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md) for offline privacy guarantees.
