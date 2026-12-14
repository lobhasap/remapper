# Contributing to Remapper

Thanks for considering a contribution — code, device testing, docs and ideas all help. Remapper is a no-root Kotlin/Jetpack Compose app for the Nothing Phone (3) that remaps the Essential Key (learnable on other brands) and Moto-style motion gestures (chop, twist, flip) to actions, with rear Glyph flashes where the hardware exists.

## Most-wanted help: real devices

The maintainer develops and verifies on a Nothing Phone (3). Reports and tests from other hardware are the single biggest help:

- **Nothing models with different Glyph hardware** — Phone (3a)/(4a) segment lights, Phone (4a) Pro 13×13 matrix.
- **Essential Key Learn on other brands** — Samsung, Pixel, OnePlus, Xiaomi: does Learn capture your extra key, and do Single/Double/Triple/Long map correctly afterwards?
- **Motion gestures on aggressive OEMs** — does chop/twist/flip survive OnePlus/Xiaomi battery management (see the in-app “Keep gestures alive” guidance), and does pocket-chop suppression behave (cover the proximity sensor)?
- **Payment apps outside India** — the preset watch list is Indian UPI apps; add yours manually and report whether auto-pause/auto-resume behaves.

Use the `device testing` label on issues (or the [device testing report form](https://github.com/lobhasap/remapper/issues/new?template=device-testing.yml)), include your exact model + Android/Nothing OS version, and tick off the checklist in the [tracking issue](https://github.com/lobhasap/remapper/issues/1) as you go.

## Build & test locally

Requirements: JDK 17+, Android SDK (compileSdk 36). No device is needed for the unit tests.

```bash
./gradlew :app:testDebugUnitTest   # 422 JVM unit tests (no emulator needed)
./gradlew :app:assembleDebug       # debug APK
```

- **Glyph SDK is optional:** builds with `app/libs/glyph-matrix-sdk-2.0.aar` present compile the real Glyph adapters (`src/glyph`); without it, `src/noglyph` stubs compile instead and rear flashes stay disabled. Don't commit the `.aar` — it's Nothing's binary under a non-commercial EULA.
- **Forced-test quirk:** Gradle may report tests as UP-TO-DATE without running them. Delete `app/build/test-results` and pass `--no-build-cache`, then count tests/failures in the `TEST-*.xml` files.
- **Lint:** `./gradlew :app:check` (0 errors expected).
- Domain language lives in [`GLOSSARY.md`](GLOSSARY.md) (trigger, press, guard, paused, rear animation…) — please use the same words in code, UI copy and PRs.

## Pull requests

- Small, single-purpose commits with a clear message (what changed and why).
- Add/extend JVM tests at the existing seams (pure modules with fake ports); independent expected literals, no tautologies.
- Verify any README/UI claim against the code before writing it; battery/performance numbers only from on-device measurement (state the device and method).
- UI changes: please capture screenshots at *stock* display settings (no density/font overrides) and test at large scaling too (density 640 + font 1.3 simulates Samsung zoom).
- Don't commit keystores, `keystore.properties`, tokens, or personal payment details. Never transact on someone else's behalf while testing the payment guard — launch-and-observe only.

## Reporting bugs

Use the bug template if you can. Most helpful details:

- Phone model, Android version, Nothing OS / OEM skin version.
- Remapper version (hero chip shows it).
- Exact steps, and whether the accessibility service shows enabled (Settings → Accessibility) and granted (`WRITE_SECURE_SETTINGS`).
- Logcat lines tagged `BackMatrix` (rear panel) or `Remapper` (trigger flow) around the failure, with anything personal removed.

Questions, feature ideas and “does it work on my phone?” belong in [Discussions](https://github.com/lobhasap/remapper/discussions) rather than issues, unless it's a reproducible bug — then an issue with the `device testing` label is perfect.

Thanks again — every test report from a new device makes Remapper better for the next person with that phone.
