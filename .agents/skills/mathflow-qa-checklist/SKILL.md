---
name: mathflow-qa-checklist
description: Comprehensive Android & Jetpack Compose QA, UI consistency, predictive back, gesture, performance, and release-gate checklist for MathFlow. Use before any release or whenever auditing screens, navigation, presets, or UI components.
---

# MathFlow Android & Jetpack Compose QA Checklist

Run this 6-phase audit whenever fixing UI/navigation bugs, adding screens, or preparing a release.

## Phase 1: Predictive Back & Navigation Integrity
1. **Cancel-Mid-Swipe Recovery (CRITICAL):**
   - Every `PredictiveBackHandler` `catch (ce: CancellationException)` MUST NOT call suspending `animateTo(...)` directly on the cancelled coroutine scope.
   - Instead, launch the spring-back recovery on an active `rememberCoroutineScope()` (or `withContext(NonCancellable)`), and rethrow `ce` so Compose cancellation semantics stay intact.
   - Verify that starting a back gesture (30–80%) and sliding back to the edge smoothly restores `translationX = 0`, `scale = 1f`, `alpha = 1f`, `cornerRadius = 0.dp`, and leaves the screen interactive.
2. **Rapid Gesture & Overlay Transitions:**
   - Cancelling back and immediately swiping back again, or tapping the top-bar back button during a reset animation, must never leave stale progress (`predictiveProgressAnim` must snap/reset to `0f` when `activeOverlay` changes).
   - `android:enableOnBackInvokedCallback="true"` must be enabled in `AndroidManifest.xml`.
3. **Nested Gesture Safety:**
   - Edge back gestures must not fight horizontal drags (`detectHorizontalDragGestures`), `HorizontalPager`, sliders, or interactive 2D/3D canvases.

## Phase 2: Visual & Design System Consistency (Liquid UI)
1. **Unified Top App Bar (`MathFlowTopBar`):**
   - Consistent height (`52.dp`), horizontal padding (`10.dp`–`14.dp`), back button (`44.dp` touch target), title style (`titleLarge`, `FontWeight.SemiBold`, single line with ellipsis), optional concise subtitle (`labelSmall`, never awkwardly truncated on narrow 360dp phones).
   - Trailing actions use `LiquidHeaderActionPill` or `LiquidTogglePill` (never oversized `OutlinedButton` or inconsistent raw `Surface` shapes).
2. **Unified Switchers & Preset Ribbons:**
   - Scrollable selectors & preset bars (4+ options, e.g., 3D shapes, 3D surfaces, Live Sheet presets, trig standard angles, matrix presets) MUST use `LiquidScrollableTabRibbon` (unified rounded glass track with sliding capsule indicator + active state highlight).
   - Fixed 2–4 option selectors MUST use `LiquidSegmentedSlider` (`height = 36.dp`, `cornerRadius = 18.dp`).
   - Binary on/off mode toggles MUST use `LiquidTogglePill` (`height = 34.dp`).
3. **Unified Cards & Spacing (`LiquidPanelCard`):**
   - Uniform outer horizontal margin (`14.dp`), vertical spacing (`10.dp`–`12.dp`), card corner radius (`22.dp`), internal card padding (`14.dp`), glass fill (`liquidGlassSurfaceColor`), and glass hairline border (`liquidGlassBorderBrush`).
4. **Edge Clipping & Contrast Audit:**
   - Check slider thumbs and capsules at `0%` and `100%` — thumbs must be inset by their radius so they are NEVER clipped by `clip(RoundedCornerShape(...))`.
   - Check all 4 themes (Light, Dark, AMOLED, Dynamic Color) for readable contrast (`>= 4.5:1` for text).

## Phase 3: Presets, Math Integrity & Persistence
1. **Zero Broken Built-In Presets:**
   - Every built-in preset across all screens (`LiveSheetScreen`, `Surface3DScreen`, `InteractiveGeometry2DScreen`, `GraphScreen`, `Geometry3DScreen`, `TrigUnitCircleScreen`) MUST be covered by automated unit tests verifying **0 evaluation errors** and exact expected outputs.
   - Never use reserved identifiers (`i`, `e`, `pi`, `sum`, `sin`, etc.) as user variable names in presets; if a user types a reserved name on the LHS of `=`, show an explicit Russian error explaining that the name is reserved.
2. **State Survival:**
   - User-authored data (`LiveSheet`, calculator input, history, variables, theme) persists across screen close / process death (DataStore) and configuration changes (`rememberSaveable`).
   - All serialized numeric strings use `Locale.ROOT` (never locale-dependent commas inside parseable expressions).

## Phase 4: Touch Targets, Controls & Interactivity
1. Minimum interactive touch target `>= 44.dp` (`48.dp` preferred for primary/back/delete icons).
2. Zero dead buttons (`onClick = {}` or non-functional UI placeholders).
3. Keyboard/IME safety: `imePadding()` / `navigationBarsPadding()` applied so bottom buttons and text fields are never obscured by system navigation bars or soft keyboards.

## Phase 5: Performance & Canvas Hygiene
1. **Zero Per-Frame Allocations in `Canvas`:**
   - Never allocate `Path()`, `Stroke(...)`, `Paint()`, `TextStyle`, or `Brush` unnecessarily inside tight `for` loops or `Canvas` draw passes when they can be `remember`ed or hoisted.
2. **Compose Stability:**
   - UI state models and list item data classes annotated `@Immutable` / `@Stable`.
   - Avoid unnecessary recompositions from unremembered lambdas or reading animated `Float` state in composition when `graphicsLayer {}` / `drawBehind {}` can defer reads to draw phase.

## Phase 6: Security, Offline Invariant & Release Gate
1. **Unit Tests (Isolated):** Run `./gradlew :app:testDebugUnitTest --console=plain` FIRST and ensure 100% pass.
2. **Lint & API 26 Safety:** Run `./gradlew :app:lintDebug --console=plain` -> **0 errors** (`NewApi` treated as error).
3. **Release APK Verification:** Run `./gradlew :app:assembleRelease --console=plain` and inspect with `aapt2`:
   - `aapt2 dump permissions app-release.apk` -> **ZERO** `INTERNET` / `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` permissions.
   - APK size `< 18 MB`.
   - R8 keep rules preserve JNI/reflection classes (`ai.onnxruntime.**`, etc.).
4. **Clean Release Tagging:**
   - `versionName` and `versionCode` in `app/build.gradle.kts` match the annotated git tag `vX.Y.Z` so GitHub Actions publishes the GitHub Release cleanly.
   - Stop Gradle daemon (`./gradlew --stop`) after verification.
