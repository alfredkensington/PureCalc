# PureCalc

An Android calculator for exact and symbolic maths. You type expressions the way you would write them: real fractions, roots, powers, sums, products, integrals, derivatives and matrices. Results come in exact form (`2√2`, `1/3`, `π/4`) and as decimals, and you can switch between the two.

<p>
  <img src="docs/screenshots/calculator-light.png" width="24%" alt="Calculator, light">
  <img src="docs/screenshots/calculator-dark.png" width="24%" alt="Calculator, dark">
  <img src="docs/screenshots/keyboard-advanced.png" width="24%" alt="Advanced keyboard">
  <img src="docs/screenshots/settings.png" width="24%" alt="Settings">
</p>

## Features

- **Two-dimensional editor**: a cursor moves through fractions, exponents, limits and matrix cells. Tap to place it, or swipe across the keyboard.
- **Keyboard**: six sections: numbers, operators, trigonometry, advanced (Σ Π C ! ∫ d/dx mod i, matrices, ⁻¹ ᵀ det), variables and more.
  - Long-press an operator to apply it to the previous result (ANS).
  - Long-press ⌫ to clear the input; long-press the matrix key to choose its size.
- **Exact results** from Algebrite 1.4.0, which runs offline in an off-screen WebView. Decimals are shown to 12 significant figures, with scientific notation outside 10⁻⁶ to 10¹⁴.
- **Variables and constants**: user variables a-z (`a := 3/4`, `unset(a)`) and 29 constants (CODATA 2018 values). You choose which ones appear on the keyboard.
- **History**: tap an entry to paste it, swipe to delete (with undo), long-press for more options. Persisted between sessions.
- **Settings**:
  - number format (digit grouping, decimal comma);
  - modulo always positive;
  - exact-first results;
  - automatic ANS;
  - single, double or draggable keyboard, in three sizes;
  - light, dark or black (AMOLED) themes, with ten accent colours;
  - haptics.
- First-run setup (everyday use, natural sciences or pure maths) and a crash-recovery screen.
- **Framework-only UI** with no AndroidX. The only third-party code is Algebrite (MIT) and the Inter typeface (OFL).

## Layout

| Path | What |
|---|---|
| `core/` | Pure Kotlin, JVM-testable: maths tree, cursor editor, serialiser, parser, Algebrite translator, result parser, calculation pipeline |
| `app/` | Android app (min SDK 26, target 35) |
| `engine-tests/` | Builds the patched Algebrite asset and serves it to the JVM integration tests through Node |

## Building

`:core` builds and tests on any JDK 17+:

```bash
./gradlew :core:test
```

`EngineIntegrationTest` runs real calculations end to end against the shipped engine. It needs Node.js and the built asset, and is skipped without them:

```bash
cd engine-tests && npm ci && node build-algebrite-asset.js
```

The app needs an Android SDK with `platforms;android-35` and `build-tools;35.0.0`. Point `local.properties` (`sdk.dir=...`) or `ANDROID_HOME` at it; `settings.gradle.kts` only includes `:app` when an SDK is configured. Then:

```bash
./gradlew :app:assembleDebug
```

`./gradlew :app:testDebugUnitTest` renders the main screens with Robolectric's native graphics and writes PNGs to `app/build/screenshots/`; the images above come from it.

## Algebrite patches

`engine-tests/build-algebrite-asset.js` applies two small patches to the npm release and writes `app/src/main/assets/algebrite.js`:

1. `inner()` treats non-tensor operands as scalars, so `dot(a, b)` is ordinary multiplication for numbers. Every `×` is sent to Algebrite as `dot()`.
2. `product()` multiplies matrices with the matrix product, so Π over matrices works.

## Licences

- Algebrite: MIT (`app/src/main/assets/algebrite-LICENSE.txt`).
- Inter: SIL Open Font Licence 1.1 (`app/src/main/assets/inter-LICENSE.txt`).
