# Remapper

A small, no-root Android app for the **Nothing Phone (3)** that takes over the **Essential Key** and adds **Moto-style motion gestures** (chop-chop, twist, flip face-down) on top. Both feed one mapping table: any trigger can run any action.

```
Essential Key (scanCode 250) ─┐
                              ├─► trigger ─► action
Chop / twist / flip ──────────┘
```

<!-- Badges are static because this repo is private (shields.io GitHub endpoints need a public repo). Bump the version badge on each release. -->
[![Release v2.6](https://img.shields.io/badge/release-v2.6-blue)](https://github.com/lobhasap/remapper/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)
![Android 11+](https://img.shields.io/badge/Android-11%2B-brightgreen)

Built with Kotlin and Jetpack Compose. About 2 MB installed, no internet permission, no analytics. No root, no Magisk, no Shizuku.

> **New to the app?** Install takes a minute: [Quick start](#quick-start). The rest of this page is the reference — feature details, optional ADB grants, how it works under the hood, and measured battery numbers.

**First time here?** Follow Screenshots → Quick start → Setup on the phone. Everything from Features onwards is reference.

> **v2.6 — rupee-only support messaging.** Support copy in the app and README now says even ₹1 only (dollar amounts removed). See [Version history](#version-history).

> **Support Remapper** — free forever, built by one indie developer in spare hours (no ads, no tracking, no account). If it helps you, a tip via [Razorpay](https://razorpay.me/@lobhasamitpaithankar) — even ₹1 — genuinely helps keep it growing. Thank you! Details in [Support](#support).

## Contents

- [Screenshots](#screenshots)
- [Rear Glyph Matrix animations](#rear-glyph-matrix-animations)
- [Why this exists](#why-this-exists)
- [Supported devices](#supported-devices)
- [Quick start](#quick-start)
- [Download & install](#download--install)
  - [Version history](#version-history)
- [Setup on the phone](#setup-on-the-phone)
- [Troubleshooting](#troubleshooting)
- [Features](#features)
- [How it works](#how-it-works)
- [Battery & performance](#battery--performance)
- [Nothing OS settings the app cares about](#nothing-os-settings-the-app-cares-about)
- [What is disabled, and why](#what-is-disabled-and-why)
- [Permissions & privacy](#permissions--privacy)
- [Project layout](#project-layout)
- [Support](#support)
- [Development](#development)
- [Existing alternatives](#existing-alternatives)
- [Notes and limits](#notes-and-limits)
- [License](#license)

## Screenshots

In the order you would meet them: start at home, free and map the key, add sequences and gestures, then set your guards. Dark mode unless noted.

### Start here

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/screenshots/01-home.png" width="280"/><br/><sub><b>1. Home</b> — start here: Essential Key <b>CONNECTED</b>, gestures <b>LISTENING</b> when both halves are live</sub></td>
    <td align="center" width="50%"><img src="docs/screenshots/02-light-mode.png" width="280"/><br/><sub><b>2. Light mode</b> — the same screen following your system light/dark setting</sub></td>
  </tr>
</table>

### Make it yours

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/screenshots/03-single-press.png" width="280"/><br/><sub><b>3. Free the single press</b> — take the key back from Essential Space first (key test panel above shows live presses)</sub></td>
    <td align="center" width="50%"><img src="docs/screenshots/04-action-picker.png" width="280"/><br/><sub><b>4. Action picker</b> — tap any trigger row and pick its output here</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/05-app-picker.png" width="280"/><br/><sub><b>5. App picker</b> — for <i>Open an app</i> outputs, choose the app from this searchable list</sub></td>
    <td align="center"><img src="docs/screenshots/06-custom-sequences.png" width="280"/><br/><sub><b>6. Custom sequences</b> — chain inputs (here Chop → Twist) to an output, with optional rear-panel text</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/07-motion.png" width="280"/><br/><sub><b>7. Motion gestures</b> — chop / twist / flip triggers with sensitivity sliders</sub></td>
    <td align="center"><img src="docs/screenshots/08-practice.png" width="280"/><br/><sub><b>8. Practice gestures</b> — make a gesture and see what it would trigger, with strength meters and counters; nothing fires</sub></td>
  </tr>
</table>

### Feel and guards

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/screenshots/09-feel-when-locked.png" width="280"/><br/><sub><b>9. Feel</b> — rear matrix toggles + schedule + preview, haptic tick, silent-mode access</sub></td>
    <td align="center" width="50%"><img src="docs/screenshots/10-when-locked.png" width="280"/><br/><sub><b>10. When locked</b> — switch the key, gestures and camera-launch guards on independently</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/11-battery-guard.png" width="280"/><br/><sub><b>11. Battery guard</b> — pause below a limit and/or in Battery Saver; the rear panel follows the same pause</sub></td>
    <td align="center"><img src="docs/screenshots/12-payments.png" width="280"/><br/><sub><b>12. Payments</b> — auto-pause while a UPI/banking app is open; auto-add finds installed payment apps</sub></td>
  </tr>
</table>

### Paused state

<table>
  <tr>
    <td align="center" colspan="2"><img src="docs/screenshots/13-battery-paused.png" width="280"/><br/><sub><b>13. Paused</b> — low battery stops the sensors and returns the key to the system</sub></td>
  </tr>
</table>

### Support

<table>
  <tr>
    <td align="center" colspan="2"><img src="docs/screenshots/14-support.png" width="280"/><br/><sub><b>14. Support Remapper</b> — optional tips via Razorpay; the app stays free either way</sub></td>
  </tr>
</table>

## Rear Glyph Matrix animations

On Nothing Phone (3), every Essential Key press and motion gesture can also flash its animation on the rear Glyph Matrix panel. Off by default — turn on **Rear matrix** in **Feel** (and tap **Preview rear matrix** there to test the panel). Only key presses and gestures are shown; camera shutter events are not. Each animation plays for about two seconds and clears. With **Rear schedule** on in **Feel**, flashes are limited to your daily window, like a scheduled always-on display. Custom sequences can show your own text there too (see [Custom sequences](#custom-sequences)). Works on Glyph Matrix displays (Phone (3), verified) and downsamples to the light segments on (3a)/(4a)-series devices (best-effort); on devices without Glyph lights it quietly does nothing.

<table>
  <tr>
    <td align="center" width="50%"><img src="docs/glyph-animations/single.gif" width="180"/><br/><sub><b>Single press</b> — centered count + ghost</sub></td>
    <td align="center" width="50%"><img src="docs/glyph-animations/double.gif" width="180"/><br/><sub><b>Double press</b> — count echoes</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/glyph-animations/triple.gif" width="180"/><br/><sub><b>Triple press</b> — count echoes</sub></td>
    <td align="center"><img src="docs/glyph-animations/long.gif" width="180"/><br/><sub><b>Long press</b> — slow count + hold pulse</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/glyph-animations/chop.gif" width="180"/><br/><sub><b>Chop chop</b> — bolt echo flicker</sub></td>
    <td align="center"><img src="docs/glyph-animations/twist.gif" width="180"/><br/><sub><b>Twist</b> — infinity draw-on</sub></td>
  </tr>
  <tr>
    <td align="center" colspan="2"><img src="docs/glyph-animations/flip.gif" width="180"/><br/><sub><b>Flip face down</b> — smooth inverted meter + ghost below</sub></td>
  </tr>
</table>

## Why this exists

Nothing OS gives the Essential Key exactly one job (Essential Space) and gives you no motion gestures at all. This app gives you both:

- **The key** becomes a fully remappable button: single, double, triple and long press.
- **The phone** becomes a Moto: chop to toggle the torch, twist to open the camera, flip to cycle the ringer.
- **In the camera** the key becomes a physical shutter, even though Nothing's camera ignores the hardware key.
- **Screenshots** go through the system flow, so you get the preview with share, edit and delete.
- **Payments keep working:** UPI apps refuse to transact while an accessibility service is on, so the key service politely steps aside while a payment app is open ([Payments](#payments)).

## Supported devices

| | |
| --- | --- |
| Tested on | Nothing Phone (3) (`A024`), Android 17, Nothing OS 4.x |
| Expected to work | Nothing Phone (3a)/(3a) Pro and other Nothing phones with the Essential Key; motion gestures work on any Android phone with standard accelerometer/gyroscope sensors (twist needs a gyroscope) |
| Min SDK | 30 (Android 11) |
| Target SDK | 34 |
| Rear Glyph | Matrix on Phone (3) (verified); light segments on Phone (1)/(2)/(2a), (3a) and (4a) series (best-effort — needs device verification); off by default |

The app matches the key by **scan code**, not key code, so it keeps working even if Nothing OS changes the key code it reports (see [Why scanCode 250](#why-scancode-250)). **Learn this key** captures the first press that isn't a system key, so it works whatever code a device reports.

## Quick start

The short version — everything after this is optional polish:

1. **Download the APK** from the [latest release](https://github.com/lobhasap/remapper/releases/latest) and open it on the phone. Allow installs from that source if Android asks.
2. **Enable the key service:** open Remapper, tap **Accessibility service**, and turn on **Remapper Essential Key**. If the toggle is greyed out, allow restricted settings for the app first ([Setup step 1](#1-enable-the-essential-key-service-required)).
3. **(Optional) gestures:** turn on **Gesture listener** and allow notifications. Chop, twist and flip start working with the screen off.
4. **Map your triggers:** tap any trigger row — single/double/triple/long press, chop, twist, flip — and pick an action.
5. **Press the Essential Key.** The home card shows **CONNECTED** (key) and **LISTENING** (gestures) when both halves are live.
6. **(Optional) rear panel:** in **Feel** turn on **Rear matrix** if you want actions to flash on the back panel (Phone (3)); **Rear schedule** can limit flashes to a daily window.

That's the whole install — no root, no computer needed for the basics. The extras below (freeing the single press from Essential Space, surviving app updates, the payment guard) live in [Setup on the phone](#setup-on-the-phone), and anything odd has a fix in [Troubleshooting](#troubleshooting).

## Download & install

Grab the latest APK (**v2.6**) from the [Releases page](https://github.com/lobhasap/remapper/releases/latest) and open it on the phone. It is a **signed release build**, so Android may ask you to allow installs from that source. The release page also lists the APK's SHA-256 checksum if you want to verify the download.

> **Upgrading from v1.2 or older?** Those builds were debug-signed. Android will not install the signed v1.3+ APK over them. Uninstall the old app first; that clears its settings and the accessibility binding, so re-enable the service after installing. Upgrading v1.3/v1.4/v1.5/v1.6/v1.7/v1.8/v1.9/v2.0/v2.1/v2.2/v2.3/v2.4/v2.5 → v2.6 installs in place and keeps your settings.

### Install from a release

1. Download the APK on the phone and open it.
2. Allow installs from this source if Android asks.
3. Because it did not come from the Play Store, Android marks it *restricted*: when you enable the accessibility service, use **Allow restricted settings** if the toggle is greyed out (see step 1 of the setup).

### Version history

| Version | What changed |
| --- | --- |
| **v2.6** | **Rupee-only support messaging.** Support copy in the app and README now says even ₹1 only — dollar amounts removed everywhere. 203 JVM tests. |
| **v2.5** | **Practice suppression fix.** Practicing a gesture no longer fires its real action: the sensor service stands down while the practice view is open (a practice flag in the unified runtime state, cleared on exit), and returning from practice preserves your scroll position. 203 JVM tests. |
| **v2.4** | **Support & gesture practice.** New final **Support Remapper** card with optional one-time Razorpay tips (even ₹1), mirrored in the README and the GitHub Sponsor button. Motion gestures gains a **Practice gestures** view: make a gesture and see its diagram, the action it would run, attempt counters and live strength meters — nothing fires. The Nothing Glyph SDK AAR is no longer redistributed: builds include rear flashes only when the AAR is placed in `app/libs/` locally (stubbed otherwise). Open-source readiness: SECURITY policy, issue templates, noreply commit identity. 202 JVM tests. |
| **v2.3** | **Architecture deepening, second pass.** Internal reorganisation with no intended behavior changes: trigger firing is assembled in one runtime module for both inputs (per-fire snapshot, publish composite, haptics, action run), live state (recent triggers, last key, paused, running) is unified in one runtime-state module behind the Events facade, rear playback is a tested player module owning gating, disconnected queuing, the frame loop and timed clears behind a panel seam, Config defaults and clamps have a single schema owner (`Settings.normalized()`) with one-batch atomic snapshot saves, the accessibility lifecycle is collapsed into one guardian module (snapshot assembly, decision, execution, notification, tile refresh and watchdog pairing, with `restore()` clearing pause state itself), and payment/preview effects sit behind the UI state holder. 197 JVM tests, up from 172. |
| **v2.2** | **Custom sequences.** A visual builder (new Custom sequences card) chains 2–5 Essential Key presses and motion gestures in any order, each within 2 seconds of the previous; steps still fire their own actions and completing the chain additionally runs the chosen output (any action, including Open an app). Each sequence can show custom rear-panel text (typed in the builder, up to 16 characters) in Static, Scroll, Blink or Reveal style on the Phone (3) back panel, gated by the rear toggle, battery guard and daily schedule like trigger flashes. |
| **v2.1** | **Rear schedule and hero cleanup.** Rear Glyph Matrix flashes can be limited to a daily window (Feel > Rear schedule with start/end pickers, default 09:00–21:00 and off; end before start means overnight, equal means always), like a scheduled always-on display — the preview button still works any time but respects the battery guard. The hero matrix display is removed (row, toggle, setting and tests deleted) for a cleaner hero. |
| **v2.0** | **Matrix displays.** Hero matrix display shows the last Essential Key press or motion gesture as a dot pattern (toggle in Feel, on by default; camera shutter events are not shown). On Phone (3), locked rear animations flash on the back Glyph Matrix panel when an action fires: single centered count+ghost, double/triple count echoes, long slow count+hold pulse, chop bolt echo flicker, twist infinity draw-on, flip smooth inverted meter with ghosts — off by default, with a preview button, respecting the battery guard (including mid-animation clears). Notifications now carry the app logo. Rear panel uses Nothing's Glyph Matrix SDK (EULA, non-commercial). |
| **v1.9** | **UI deepening and hero polish.** Screen sections now take only the values and setters they use (no shared environment object), the three ADB command blocks share one module, capability refresh sits behind the state holder, payments decisions move into their owners, and theme colors are semantic tokens — no intended behavior changes. The interface is portrait-only, the hero wordmark is an uppercase dot-matrix REMAPPER in the same 5-row format as the scan digits, the T2 brand mark (white bar + red presses) becomes the launcher and Quick Settings tile icons too, the blueprint grid now shows in dark mode, and the last-action readout is cleaned up. |
| **v1.8** | **Architecture deepening.** Internal reorganisation, no UI or behavior changes intended beyond the fixes noted: one TriggerDispatcher owns guard ordering for both inputs (battery now read live on the gesture path too, fixing a stale-threshold window), the accessibility lifecycle is one tested state machine, the payment watchdog is its own module (auto-resume works with gestures off, and a pause is no longer stranded if the guard is toggled off mid-pause), settings bounds have single owners with a shared `Settings.defaults()`, triggers publish structured identity instead of label strings, gesture running-state truth sits behind the control seam, and ActionRunner's system edges sit behind adapters with the full action table JVM-tested. Screen split into section/hero/widget/picker/capability files. |
| **v1.7** | **Signature hero and mechanical controls.** A dot-matrix REMAPPER wordmark and scan-code digits rendered in Canvas, a live dot display in the hero corner that shows the last trigger's pattern and pulses on every trigger (and once on launch), dot-digit readouts on the sliders, a faint blueprint grid behind the light-mode hero, numbered module headers (01–09) with live mono metadata, trigger badges drawn as motion diagrams with a physical keycap press settle, discrete tick marks under the sliders, a segmented haptic selector, a recent-events ticker in the hero, and command-palette pickers (`> Search…`, numbered categories, animated rows). Visual only — no behavior or permission changes. All screenshots recaptured. |
| **v1.6** | **Light mode.** The interface follows the system dark/light setting via `isSystemInDarkTheme()`: a paper-and-ink light palette (white surfaces, hairline borders, deeper red and green tuned for contrast on white, white-thumb switches) matched against the existing dark theme, with theme-aware hero, cards, pickers, sliders and terminal panels. Dark mode is unchanged. No behavior or permission changes. |
| **v1.5** | **Premium UI pass.** Visual refinement only, no behavior or permission changes: hairline-bordered cards at a tighter radius, two-line section headers (subtitles no longer truncate), a hero with dot matrix and faint red aura, mono status/value pills, bordered trigger badges, pill haptic chips, one shared outline-button style, animated expand/collapse for the battery/payment sub-settings, and a polished picker sheet (custom drag handle, filled search field, selected action highlighted). All screenshots recaptured. |
| **v1.4** | **Payment guard.** UPI and banking apps block payments while any unrecognized accessibility service is enabled. The new *Payments* card can take the key service off the accessibility list while a chosen app (Google Pay, PhonePe and Paytm by default) is open and put it back when you leave, plus a manual pause/resume button and a Quick Settings tile, and one-tap auto-detection of every installed UPI app. Needs the same one-time ADB grant as keep-enabled; without it everything falls back to opening Accessibility Settings. |
| **v1.3** | **Signed release and privacy hardening.** Same battery guard and lock-screen guards, now a non-debuggable, minified APK signed with a private release key. Android cloud backup is disabled. Because the signing key changed, uninstall a debug-signed v1.2 or older first. |
| **v1.2** | **Battery guard.** Pause the key and gestures below a configurable battery percentage (1–50%, default 15%) and/or whenever Android Battery Saver is on. The home pill shows **PAUSED**, the sensors stop, and the key is returned to the system instead of firing an action. |
| **v1.1** | **Lock-screen guards only.** A new *When locked* card with three independent switches: *Ignore key* (blocks all key actions and the camera shutter), *Ignore gestures* (blocks chop/twist/flip), and *Ignore camera launch* (blocks only opening the camera). Nothing from v1.2 is included. |
| **v0.1.0** | First public build: Essential Key remapping, motion gestures, camera shutter, lock-screen key guard and the setup flow. |

Every version from v1.1 onward is published as a GitHub release with the matching APK. The `releases/latest` link always resolves to the newest one.

### Build from source

Requirements: JDK 17+, Android SDK platform 34.

Optional — rear Glyph Matrix (Glyph Matrix devices): the Nothing Glyph SDK AAR is **not redistributed** with this repo. To build with rear-panel flashes, download `glyph-matrix-sdk-2.0.aar` from Nothing's GDK and place it in `app/libs/`. Without it the app builds and runs with rear flashes disabled (the panel adapter is stubbed out at build time).

```bash
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows: `.\gradlew.bat :app:assembleDebug`.

#### Signed release build

The release variant is minified and signed from a keystore kept **outside** the repository. Create a properties file outside the repo:

```properties
storeFile=/absolute/path/to/remapper-release.jks
storePassword=...
keyAlias=remapper
keyPassword=...
```

Then point Gradle at it:

```bash
REMAPPER_KEYSTORE_PROPERTIES=/absolute/path/to/keystore.properties ./gradlew :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

On Windows, set `$env:REMAPPER_KEYSTORE_PROPERTIES` first. Without the variable, `assembleRelease` still builds but leaves the APK unsigned. Never commit the keystore or the properties file.

## Setup on the phone

The Quick start gets you running. These steps add the optional extras, in the order most people want them.

### 1. Enable the Essential Key service (required)

1. Open **Remapper** and tap **Accessibility service**; it opens the right Settings page.
2. Pick **Remapper Essential Key** and turn it on, accepting the warning.
3. If the toggle is greyed out: app info (ⓘ next to Remapper in Settings) → ⋮ → **Allow restricted settings**, then try again.
4. Check it worked: the home card shows **Essential Key · CONNECTED**, and pressing the key updates the **Key test** panel.

### 2. Let the gestures run (optional, for chop / twist / flip)

Turn on the **Gesture listener** and allow notifications. A quiet foreground notification appears; that is how Android keeps the sensor listener alive. If chop and twist get confused, adjust the two sensitivity sliders (see [Tuning gestures](#tuning-gestures)).

### 3. Map your triggers

Tap any trigger row and pick an action from the sheet. *Open an app* asks you to choose the app from a searchable list.

### 4. Optional: free the single press

Nothing OS keeps the single press for Essential Space.

- Preferred: Settings → **Intelligence toolkit** → **Essential Key Settings** → **Activate with single tap before use**.
- Or disable the two handlers once over ADB:

  ```bash
  adb shell pm disable-user --user 0 com.nothing.ntessentialspace
  adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
  ```

  Restore with `pm enable` and the same package names.

If double press still opens Essential Space:

```bash
adb shell settings put secure nt_essential_voice_action_double_click 0
adb shell settings put secure nt_essential_voice_action_hold 0
```

### 5. Optional: keep it enabled after updates

Android can drop the accessibility service when the app updates. Grant this once over ADB, then turn on **Keep enabled after updates** in the app:

```bash
adb shell pm grant dev.lobha.remapper android.permission.WRITE_SECURE_SETTINGS
```

This same grant powers the [payment guard](#payments), so if you did it here you are already set there too.

### 6. Optional: silent mode in the ring cycle

Grant notification policy access from the **Feel** section (the app links you to the page). Without it, the ring cycle is ring ↔ vibrate.

### All one-time ADB commands in one place

| Command | Unlocks | Needed for |
| --- | --- | --- |
| `pm disable-user --user 0 com.nothing.ntessentialspace` | Single press | Essential Space off the key |
| `pm disable-user --user 0 com.nothing.ntessentialrecorder` | Single press | Same, for the recorder |
| `settings put secure nt_essential_voice_action_double_click 0` | Double press | Stops Nothing's own double-click |
| `settings put secure nt_essential_voice_action_hold 0` | Long press | Stops Nothing's own hold action |
| `pm grant dev.lobha.remapper android.permission.WRITE_SECURE_SETTINGS` | Own-service listing | Keeping the key enabled after updates, and the payment guard's auto-pause/tile |
| `appops set dev.lobha.remapper GET_USAGE_STATS allow` | Auto-resume | Payment guard putting the key back when you leave a payment app (or grant Usage access in Settings) |

All are optional: without them the app still works, but Nothing OS keeps parts of the key to itself.

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| Key does nothing | Enable the accessibility service; press the key in **Key test** to see it arrive |
| Key test shows a different scan code | Tap **Learn this key**, then press the key |
| Double press opens Essential Space | Set `nt_essential_voice_action_double_click 0` (see Setup step 4) |
| Single press opens Essential Space | "Activate with single tap before use", or disable the two packages |
| Gestures stop after an update | Open the app once; the listener restarts on resume |
| Key stops after an update | Turn on *Keep enabled after updates* (needs the ADB grant) or re-enable the service in Settings |
| Gestures fire in your pocket | Turn on *Ignore gestures* in **When locked** |
| The camera opens from the lock screen | Turn on *Ignore camera launch* in **When locked** |
| Key and gestures do nothing on low battery | Turn off *Pause on low battery*, raise *Pause below*, or turn off *Pause in Battery Saver* |
| UPI/banking app says to turn off Remapper | Turn on *Auto-pause for payment apps* in **Payments** (needs the ADB grant), add the app to the watch list, or pause with the Quick Settings tile before opening it |
| Hero ticker does not react | It populates on the first real Essential Key press or gesture — press or chop once and watch the hero |
| Rear panel does not light up | Turn on **Rear matrix** in **Feel** and tap **Preview rear matrix**; only Glyph Matrix devices (like Phone (3)) have the panel, and camera shutter events are never shown there; if **Rear schedule** is on, flashes only happen inside its window |
| Key stays off after a payment | Tap **Resume key** (notification, Quick Settings tile, or the Payments card). Auto-resume needs the gesture listener running plus Usage access |
| Auto-add payment apps found nothing | No installed app handles `upi://pay` intents yet; add apps manually with **Add an app** |
| Camera shutter does nothing | Make sure a camera app is in front and its shutter is on screen |
| Ring cycle never goes silent | Grant notification policy access from the Feel section |
| Torch doesn't turn on | Some devices disable the flash while the camera is active |
| Install blocked ("Blocked by Play Protect" / "may be harmful") | Sideloaded accessibility apps always trigger this — see [Install warnings](#install-warnings-play-protect--oem-blockers) below |
| Service or gestures die in the background (Samsung/OnePlus/Xiaomi) | Set Remapper battery usage to **Unrestricted** and allow autostart where offered (see Install warnings below) |

Still stuck? The **Key test** card shows the last raw hardware event — if your press shows up there but no action fires, the problem is mapping or a guard (locked/battery/payment pause); if it never shows up, the service is not enabled.

### Install warnings (Play Protect & OEM blockers)

Remapper is distributed as a signed APK from GitHub Releases, not the Play Store. Because it is an accessibility service that filters key events — and optionally holds the ADB-granted `WRITE_SECURE_SETTINGS` permission — Google Play Protect and several OEM installers warn about it or block installation outright. There is no code switch that removes these warnings for a sideloaded build; they are expected for this kind of app. To install and keep it running:

- **Google Play Protect (all brands):** if Android blocks the install with "Blocked by Play Protect", tap **Install anyway** when offered. If installation is fully blocked: Play Store → profile icon → **Play Protect** → ⚙️ → turn off **Scan apps with Play Protect**, install Remapper, then turn scanning back on.
- **Samsung:** Auto Blocker (Settings → Security and privacy → Auto Blocker) blocks sideloaded and USB-debugging installs — allow the install (or temporarily turn Auto Blocker off). Afterwards set Remapper's battery usage to **Unrestricted**, or Samsung kills the listener in the background.
- **OnePlus / OxygenOS:** allow installs for whichever app you open the APK with ("Install via unknown apps"), dismiss any "Verify apps" prompt via the Play Protect steps above, and in App info set battery to **Don't optimize** and allow **Autostart** — OxygenOS otherwise kills the service.
- **Xiaomi / MIUI:** proceed past the installer's own risk warning with **Install anyway**; turn **Autostart** on and set Battery saver to **No restrictions** for Remapper, or MIUI kills the accessibility service and gesture listener.
- **Android 13+ "restricted settings":** sideloaded apps start restricted, which greys out accessibility toggles. Fix: App info (ⓘ) → ⋮ → **Allow restricted settings** (see Setup step 1).

## Features

Everything the app can do, in one place. Defaults are chosen so a fresh install does nothing surprising.

### Essential Key

| Trigger | Default |
| --- | --- |
| Single press | Do nothing |
| Double press | Toggle flashlight |
| Triple press | Do nothing |
| Long press | Take screenshot |

**How it works.** The accessibility service receives every key event before it reaches the system, matches it by scan code, and feeds a press state machine:

- A release starts a **320 ms window**. Another press inside it counts as a double, a third as a triple.
- Holding for **450 ms** fires the long press immediately, even before release.
- After firing, the count resets, so the next gesture starts clean.
- The window and the long-press delay are stored in preferences (`multi_press_ms`, `long_press_ms`).

The defaults are just a starting point: single and triple are left as **Do nothing** because single is reserved by Nothing OS until you free it, and triple rarely has a natural job. Nothing fires unless you map it.

- **Capture the press** (on): the service swallows the key, so Nothing OS never sees it. Turn it off to let Nothing OS keep handling the key (useful if you want Essential Space on single press and only want to steal double/long).
- **Camera shutter** (on): while a camera app is in front, any key press taps the on-screen shutter instead of running shortcuts. Works in photo and video modes, in Nothing's camera and other camera apps. Off means the key keeps its normal mapping inside the camera.
- **Keep enabled after updates** (off): Android can drop enabled accessibility services when an app is updated, which silently kills the key. With this on, the app re-enables its own service after an update or reboot. It needs a one-time `WRITE_SECURE_SETTINGS` grant over ADB; the app shows the exact command when the toggle is on.
- **Rear matrix** (off): on Nothing Phone (3), its locked animation flashes on the back Glyph Matrix panel for about two seconds whenever a key press or gesture fires. It follows the battery guard too: no flashes while paused (see [Battery guard](#battery-guard)). **Preview rear matrix** in **Feel** plays the double-press animation on demand. Glyph Matrix displays only (verified on Phone (3)). With **Rear schedule** on in **Feel**, flashes only happen inside your daily window (start/end times; end before start = overnight), like a scheduled always-on display; the preview button still works any time.
- **When locked**: three independent guards for the lock screen — *Ignore key*, *Ignore gestures* and *Ignore camera launch*. See [When locked](#when-locked).

### Motion gestures

| Gesture | Detection | Default |
| --- | --- | --- |
| Chop chop | Two sharp acceleration peaks in quick succession | Toggle flashlight |
| Twist | Three rapid alternating swings around the phone's long axis | Open camera |
| Flip face down | Screen down and held in hand for about a second | Cycle ring / vibrate / silent |

**How it works.** The gesture listener is a foreground service reading the accelerometer and gyroscope at `SENSOR_DELAY_GAME` (~50 Hz):

- **Chop** removes gravity with a low-pass filter, then counts two acceleration peaks inside a short window. Two strokes of the same direction are one long movement, not a chop.
- **Twist** counts three rapid peaks of alternating sign around the phone's long axis (gyroscope Y), and only accepts rotation clearly dominated by that axis. A flip-over-and-back is only two swings, so it cannot complete a twist.
- **Flip** watches the gravity vector: it fires once the screen has genuinely faced down for about a second *in hand* (slight hand movement must be recent and sustained), and re-arms when the phone turns back over. A phone resting still face-down on a surface does not fire — not even when tapped.
- **Arbitration**: recent rotation around the twist axis cancels a chop, strong linear acceleration cancels a twist, and one motion episode fires at most one shortcut. That is why a chop no longer opens the camera.
- **Sensitivity sliders** scale each detector's threshold. Lower a slider if the two gestures get confused; raise it if a gesture needs too much force.

By default, gestures work with the screen off, and gesture detection does not depend on the accessibility service (actions that need it — navigation, screenshots, and gesture-launched activities like Open camera/Open app — still do; when the key service is paused for a payment, Android may block gesture-launched activities).

### Tuning gestures

- Chop misfires as twist (or the reverse): lower the chop slider first, then the twist slider. Chop is gated by rotation around the twist axis, twist by strong linear acceleration.
- The detector windows are tuned for a phone held in the hand. Very light shakes may not register; very aggressive wrist motion may.
- Flip needs the screen genuinely facing down for about a second while held in hand — a quick flip-over won't trigger it, and neither will leaving the phone resting face-down on a table.
- Not sure a gesture is registering? Tap **Practice gestures** at the bottom of the Motion gestures card: it previews each gesture's rear-panel animation on screen (and flashes the real panel), shows the action it would run, attempt counters and live strength meters — nothing fires while you practice.

### When locked

The **When locked** card holds three independent guards so a pocket press or an accidental gesture cannot do the wrong thing. "Locked" means the keyguard is up; on a phone with a secure lock that includes the screen being off.

| Guard | Default | Effect |
| --- | --- | --- |
| Ignore key | off | The Essential Key runs no action while locked, including the automatic camera shutter. The key is still intercepted, so Nothing OS does not receive it either. |
| Ignore gestures | off | Chop, twist and flip run no action while locked, even with the screen off. Turn this on to stop them firing in a pocket or bag; they then only work while the phone is unlocked. |
| Ignore camera launch | off | The **Open camera** action does nothing while locked. Every other action, and the in-app **Camera shutter**, is unaffected. |

The guards are independent, so you can, for example, leave chop-to-torch working with the screen off while blocking the key and camera launch on the lock screen. *Ignore camera launch* only covers opening the camera: the **Camera shutter** taps a shutter that is already on screen and never launches an app by itself (unless *Ignore key* is on, which silences the key entirely).

### Battery guard

The **Battery** card can park the remapper when the phone is low, so neither the key handling nor the sensor listener keeps costing power.

| Setting | Default | Effect |
| --- | --- | --- |
| Pause on low battery | off | At or below the chosen percentage, every key and gesture action stops. |
| Pause below | 15% | The limit, adjustable from 1% to 50%. |
| Pause in Battery Saver | on | Also pauses whenever Android Battery Saver is on, even if the percentage is still high. |

**How it works.** The battery check is a plain function of the settings, the battery percentage and `PowerManager.isPowerSaveMode()`, so it is unit-tested like the lock guards. While the gesture service is alive it listens for `ACTION_BATTERY_CHANGED` and `ACTION_POWER_SAVE_MODE_CHANGED`, so the change takes effect immediately rather than on the next app launch. When paused:

- The gesture sensors are unregistered, so chop, twist and flip cannot fire.
- The key service still receives the key (Android gives no way to unregister selectively), but it runs no action and returns the press to the system, exactly as if the remapper were off.
- The automatic camera shutter is paused too.
- The rear Glyph Matrix panel stays dark: no new flashes, a flash already playing is cleared at once, and the in-app preview respects the same pause.
- The home pill reads **PAUSED** and the foreground notification says *Motion gestures paused*.

Battery Saver is linked by default because it is Android itself asking you to save power; turn that row off if you still want gestures while the system is in saver mode. The percentage limit has no bearing on anything until *Pause on low battery* is on.

A few edge cases are handled deliberately. An unreadable battery level (`-1`) never pauses on its own, though the Battery Saver signal still can. The limit is clamped to **1–50%**, so a corrupted preference cannot pause the app above half charge. The guard is evaluated on every key event and on each battery/saver broadcast, so there is no polling loop and no extra wakelock; it still applies while charging, because the percentage is what you chose to care about. The policy is a pure function over the settings snapshot, the level and the saver flag, which is why the tests can cover every combination without an emulator.

Two interactions are worth knowing. If a lock guard and the battery guard are both on, the battery pause is the broader one: the key is returned to the system rather than swallowed, so Nothing OS's own handlers can act again, exactly as when the remapper is off. The **Key test** panel still shows raw presses while paused, because the guard only gates actions, not observation; **Learn this key** also keeps working.

### Payments

UPI and banking apps (Google Pay, PhonePe, Paytm, BHIM, bank apps) refuse to transact while any *unrecognized* accessibility service is enabled, because one could in theory read the PIN pad and tap buttons on your behalf. Android lets every app read the list of enabled accessibility services, and there is no exemption a third-party app can apply for — built-in services like TalkBack are exempt only because they are system components. So Remapper cannot hide while it is on. What it can do is take itself off the list before you pay and put itself back afterwards.

| Setting | Default | Effect |
| --- | --- | --- |
| Auto-pause for payment apps | off | While a chosen app is in front, the key service removes itself from the enabled-accessibility list. Needs the one-time `WRITE_SECURE_SETTINGS` ADB grant (same as *Keep enabled after updates*). |
| Apps that pause the key | Google Pay, PhonePe, Paytm | Add or remove any installed app (for example BHIM or your bank's app). **Auto-add payment apps** finds every installed app that handles a `upi://pay` intent — exactly the apps a merchant like Zomato or Swiggy can trigger — and adds them all at once. |
| Auto-resume when you leave | off | A payment watchdog watches usage stats and puts the key service back once a different app is in front. Needs the Usage-access grant from Settings. |
| Pause key for payments | — | Manual one-tap toggle in the app, and as a Quick Settings tile ("Remapper key"). Works even with auto-pause off. |

**How it works.** The key service already receives window-change events to detect cameras. When a watched package comes to the front, it removes *only its own entry* from `enabled_accessibility_services` — other services such as TalkBack are untouched — and posts a low-priority "Essential Key paused for payments" notification with a **Resume key** action. The service comes back when any of these happens: the payment watchdog (its own module, independent of the gesture listener) sees a non-watched app in front, you tap **Resume key** on the notification, you tap the Quick Settings tile, or you use the in-app button. Turning the service back on in Android Settings also clears the paused state.

The trigger is simply *which app is in front*, so it works however that app was opened — from the launcher, or from a merchant app firing a UPI intent (Zomato → chooser → GPay). The merchant app itself is never paused; Remapper only steps off while the payment app is in front, and steps back on when the merchant app (or anything else) returns.

Two honest limits:

- **Auto-pause has a small race.** The removal happens when the payment app's window appears. An app that checks the accessibility list in its very first instant of launching may still catch Remapper before the window event lands. Apps that check at payment/PIN time (where the "turn off accessibility" block actually appears) are covered. For zero race, pause first with the tile, *then* open the UPI app.
- **Without the ADB grant, nothing pretends to work.** Auto-pause and the tile fall back to opening Accessibility Settings so you can toggle manually, and the app screen shows the grant command.

Safety: pausing only ever removes Remapper's own entry, and resume refuses to re-enable the service if *you* turned it off in Settings and Remapper had not paused it — a tile tap cannot undo a deliberate Settings toggle. Motion gestures are a separate foreground service and keep working while the key is paused; actions that need the accessibility service (camera shutter, navigation globals) need it back on first.

### Actions

Every action works the same from a key press and from a gesture.

| Action | What it does | How |
| --- | --- | --- |
| Do nothing | Ignores the trigger | — |
| Toggle flashlight | Torch on/off | `CameraManager.setTorchMode` |
| Open camera | Opens the default camera app | `STILL_IMAGE_CAMERA` intent; blocked while locked if *Ignore camera launch* is on |
| Camera shutter | Takes a photo, or starts/stops video | Finds the shutter in the accessibility tree and taps it |
| Take screenshot | Opens the system screenshot UI | `GLOBAL_ACTION_TAKE_SCREENSHOT` |
| Play / pause, next, previous | Media transport | `AudioManager.dispatchMediaKeyEvent` |
| Toggle vibrate | Normal ↔ vibrate | `AudioManager.ringerMode` |
| Cycle ring / vibrate / silent | Ringer cycle | `AudioManager`; silent only with policy access |
| Lock screen | Locks the phone | Accessibility `GLOBAL_ACTION_LOCK_SCREEN` |
| Go home, back, recents | Navigation | Accessibility global actions |
| Open an app | Launches the chosen app | Launcher intent for its package |

Details worth knowing:

- **Torch** works with the screen off, but a phone may refuse to turn the flash on while a camera is active. That is the system's limitation, not the app's.
- **Open camera** asks the system for the default camera app rather than hardcoding Nothing's.
- **Camera shutter** is also the automatic behavior while a camera is open (see above). It needs the accessibility service; without it, you get a toast.
- **Screenshot** uses the system screenshot flow (the same one as volume down + power), so you get the preview with share, edit and delete. If the system refuses, the app falls back to capturing and saving the image itself into `Pictures/Screenshots` with the stock `Screenshot_yyyyMMdd-HHmmss.png` naming.
- **Ring cycle** can only reach *silent* if you grant notification policy access (the app links you straight to the right Settings page). Without it, the cycle is ring ↔ vibrate.
- **Navigation and lock** need the accessibility service; they are performed by the service, not injected.
- **Open an app** remembers the app's label, so the row still shows what you picked even if the package is later uninstalled (the action then says so).

### Key test

A live panel that shows the last raw hardware event (`scanCode`, `keyCode`, `deviceId`, DOWN/UP) without firing anything, plus the last action that fired. Use **Learn this key** to re-learn the key after a system update.

### Custom sequences

Chain two to five inputs — key presses and gestures in any order — and pick an output action for the completed chain (**Custom sequences** card at the bottom of the screen):

- Steps fire in order, each within **2 seconds** of the previous one. A wrong input restarts the chain from that input.
- **Steps still fire their own actions** — completing the chain runs its output *in addition*, it does not replace them.
- The output picker is the same action list as the triggers, including **Open an app**.

Each sequence can also carry **rear panel text** (up to 16 characters, typed in the builder) shown on the Phone (3) back panel when the chain completes, in one of four styles: **Static**, **Scroll**, **Blink** or **Reveal**. Leave the text empty for the default double-press animation. Rear flashes follow the **Rear matrix** toggle, the battery guard and the rear schedule like trigger flashes.

## How it works

For the curious — the app is two independent halves feeding one action runner:

```
┌─────────────────────────────┐        ┌──────────────────────────────┐
│ KeyAccessibilityService     │        │ GestureService               │
│  filters the Essential Key  │        │  foreground sensor listener  │
│  PressResolver:             │        │  GestureRecognizer:          │
│   single/double/triple/long │        │   chop / twist / flip        │
│  CameraKey shutter branch   │        │   cross-gating · arbitration │
└──────────────┬──────────────┘        └──────────────┬───────────────┘
               │                                       │
               ▼                                       ▼
        ┌──────────────────────────────────────────────────┐
        │ ActionRunner: torch, camera, shutter, screenshot,│
        │ media keys, ringer, lock screen, global actions,  │
        │ launch app                                       │
        └──────────────────────────────────────────────────┘
```

- **KeyAccessibilityService** is an accessibility service with `flagRequestFilterKeyEvents`. It sees the key, matches the scan code, and feeds a plain `PressResolver` state machine (no Android types, fully unit-tested). A `CameraKey` module decides whether a camera is in front and taps its shutter, with an injected tap as fallback for apps whose shutter is not clickable.
- **GestureService** is a `specialUse` foreground service reading the accelerometer and gyroscope. It forwards samples to a `GestureRecognizer` and restarts after a reboot; the screen reconciles it whenever the app opens.
- **ActionRunner** executes one action through a narrow `KeyActions` interface for the accessibility-bound capabilities, with every Android system edge (torch, camera, media keys, ringer, app launch, toast) behind a `SystemActionPort` adapter. It never keeps state except the torch flag, so a gesture and a key press behave identically.
- **TriggerDispatcher** owns guard ordering (none-action, battery, lock, camera-action) for both inputs; **TriggerRuntime** assembles the per-fire snapshot once (settings, action, live battery/lock signals) and runs the publish composite (Events → rear panel → custom sequences), haptics, the action and the camera-shutter special case. The two services are thin factories over that one assembly; battery is read live on both paths.
- **RearPanelPlayer** owns rear playback gating, the single pending animation while disconnected, the frame loop and the timed clear behind a panel/scheduler seam; **BackMatrixDisplay** is the Nothing GDK app-mode adapter at the same publish point, re-sampling the toggle/battery/schedule gates every frame (so draining into the limit clears the panel mid-flash).
- **BatteryPolicy** is a pure decision over the settings snapshot, battery percentage and Battery Saver state. Both services consult it before firing; the gesture service also watches the battery broadcasts and stops or restarts its sensors to match.
- **PaymentGuard** is the same kind of pure decision for payment apps: a watched package in front pauses the key service, any other app resumes it. `AccessibilityLifecycle` is the pure pause/resume/restore decision matrix; **AccessibilityGuardian** owns snapshot assembly, decision and execution as one sequence (list writes against Settings.Secure — only its own entry, only with the ADB grant — pause flags, resume notification, tile refresh, watchdog pairing) behind port seams, with `AccessibilityKeeper` as the production-wiring facade; the payment watchdog polls usage stats every five seconds while paused and resumes when the payment app has been left — independent of the gesture listener.
- **Config** persists everything in one SharedPreferences file; actions are stored as JSON keyed by trigger id and action name, so old preferences keep working after updates. `Settings.defaults()` is the single schema owner for defaults and bounds (`Settings.normalized()` clamps at the UI and persistence boundaries), and snapshot saves write in one atomic batch.
- **RemapperState** is the screen's single source of truth (settings snapshot, action map, live status), so the UI has no duplicated state to resync.
- **Events** is a read-only in-process bus between the services and the UI; the unified **RuntimeState** behind it owns the last four fired triggers (with timestamps) for the hero ticker plus last-trigger/last-key/paused/running truth.

### Why scanCode 250

The Essential Key is not a normal button. On Nothing OS it arrives as:

| Field      | Value                                  |
| ---------- | -------------------------------------- |
| `keyCode`  | `0` (`KEYCODE_UNKNOWN`)                |
| `scanCode` | `250`                                  |
| `source`   | `0x101` (`SOURCE_KEYBOARD`)            |
| `flags`    | `0x8` (`FLAG_FROM_SYSTEM`)             |

Because the keycode is unknown, remappers that match on `keyCode` cannot see it. Remapper matches on **scanCode 250** (optionally scoped to the input device id, which is stable per phone). If a Nothing OS update changes the scan code, use **Learn this key** in the Key test section: press the key once and the app stores whatever it reports.

## Battery & performance

_Measured on a Nothing Phone (3) (`A024`, Android 17) on 8 December 2026 with the signed v1.3 release: screen off, unplugged, no other interaction. The phone reports a 4823 mAh estimated battery capacity. (Later versions add only event-driven checks — the payment guard polls usage stats every five seconds only while paused, and the rear panel lights only for about two seconds per fired action — so these numbers stand.)_

![CPU and battery measurements](docs/stats-battery-performance.svg)

| Metric | Gestures on | Battery-paused | App stopped |
| --- | --- | --- | --- |
| CPU, screen off | 2.2% of one core | 0.02% | 0% |
| Battery, 10 min | 55 mAh | not measured | 54 mAh |

Android's per-UID accounting attributes **0.85 mAh to the app over 30 minutes** (0.50 mAh of it the foreground gesture service): about **1.7 mAh/h, or 0.04% of the battery per hour** on this phone. The 1 mAh difference between the two 10-minute phases is below the fuel gauge's 1 mAh step, so the app cannot be distinguished from idle noise. The phone itself drained 54 mAh in 10 minutes (≈6.7%/h) in this test, dominated by the always-on display, background apps and the wireless-ADB session; both phases shared those conditions.

| Other measured numbers | Value |
| --- | --- |
| Cold start | 282 ms |
| Memory (PSS) | ~165 MB foreground, ~35 MB background |
| Release APK | 2.28 MB (v2.6) |
| Sensors while listening | accelerometer, gyroscope, linear acceleration at 50 Hz |
| Processes | one app process, one foreground service |

How they were measured: CPU from `/proc/<pid>/stat` deltas over 60 s with the PID verified stable; battery from the `Charge counter` before and after each 10-minute phase; the app's share from `dumpsys batterystats`; memory from `dumpsys meminfo`; cold start from `am start -W`. These are one-device numbers, not a lab benchmark.

## Nothing OS settings the app cares about

| Setting | Meaning | Notes |
| --- | --- | --- |
| `nt_essential_voice_action_double_click` | Nothing's double-click action | `0` stops Essential Space on double press |
| `nt_essential_voice_action_hold` | Nothing's hold action | `0` stops it on hold |
| `nt_block_essential_key` | Whether Nothing blocks the key | Leave as is |
| `nt_essential_key_mistouch_prevention` | Pocket protection | Leave as is |

## What is disabled, and why

The app never disables anything else on your phone. The one exception: with the optional ADB grant below, it removes and restores *its own* entry in the enabled-accessibility-services list (after updates, or while a payment app is open). Everything else is either a default you can change in the app, or a one-time change you can make yourself.

### Defaults that are deliberately inactive

| Default | Why |
| --- | --- |
| Gesture listener **off** | It runs a foreground service and keeps sensors awake; it should be your choice, not a surprise battery cost |
| Single press **Do nothing** | Nothing OS owns the single press until you free it; mapping it blindly would collide with Essential Space |
| Triple press **Do nothing** | There is no natural third action; nothing fires unless you map it |
| Lock guards **off** | Key, gestures and camera launch work everywhere by default; turn on only the lock-screen guards you want |
| Battery guard **off** | Pausing the remapper is your choice; when you do enable it, the Battery Saver link starts on because the system has already asked you to save power |
| Payment guard **off** | Auto-pausing needs an ADB grant, so it is opt-in; the manual pause button and tile still need the grant to work without opening Settings |
| Rear Glyph Matrix **off** | The back panel is a new surface; light it up only if you turn **Rear matrix** on in Feel (Glyph Matrix displays) |
| Rear schedule **off** | Flashes run at any time until you choose a daily window (default 09:00–21:00); the preview button bypasses the window |
| Cloud backup **off** | Settings stay local instead of going into Android's cloud backup |
| No Google Assistant action | Android only lets the system launch the assistant surface; third-party apps cannot, so the app does not pretend |
| Haptics **Medium**, not Strong | A tick should confirm, not shout; you can pick Off, Light, Medium or Strong |

### Optional things you can disable

**Essential Space and Essential Recorder.** Nothing OS routes the key to these handlers, and Essential Space takes the single press. Two ways to free it:

1. Settings → Intelligence toolkit → Essential Key Settings → **Activate with single tap before use** (keeps the apps installed).
2. Disable the handlers over ADB (the app's *Free the single press* section shows these commands and copies them):

   ```bash
   adb shell pm disable-user --user 0 com.nothing.ntessentialspace
   adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
   ```

   Restore with `pm enable` and the same package names.

Why both packages? Recorder also listens to the key, so leaving it enabled keeps half of Nothing's key handling alive.

**Nothing's double-click and hold voice actions.** If double press still opens Essential Space even with the packages untouched, Nothing's own flags are handing it to it:

```bash
adb shell settings put secure nt_essential_voice_action_double_click 0
adb shell settings put secure nt_essential_voice_action_hold 0
```

The app cannot change these itself (they are secure settings), which is why it shows the commands instead.

### Things the app switches on when needed

- **Camera shutter mode** only affects presses while a camera is in front; everywhere else the key behaves normally.
- **Ring cycle** only offers silent when you have granted notification policy access. Without it, it cycles ring ↔ vibrate rather than failing silently.
- **Capture the press** is on so Nothing OS does not react to the same press. Turning it off re-enables Nothing's handling.

## Permissions & privacy

- **Accessibility**: needed to intercept the key. It reads only the active window's package name (to know a camera is in front, and whether a watched payment app is), and, in a camera, the shutter button. It never reads or stores screen text.
- **Foreground service (special use)**: keeps the sensor listener alive.
- **Notifications**: the unavoidable foreground notification, plus the optional "paused for payments" reminder with its Resume action.
- **Boot completed**: restarts the gesture listener after a reboot.
- **Battery**: reads the percentage and Battery Saver state locally (no permission, no network) so the optional battery guard can pause the remapper.
- **Notification policy access** (optional): lets ring cycling reach silent mode.
- **WRITE_SECURE_SETTINGS** (optional, ADB only): lets the app restore its own accessibility service after an update or reboot when you turn on *Keep enabled after updates*, and take it off the list while a payment app is open when you turn on the payment guard.
- **PACKAGE_USAGE_STATS / Usage access** (optional, granted in Settings): lets the gesture listener notice you left a payment app and bring the key service back by itself. Nothing else is read.
- **Rear Glyph Matrix** (Glyph Matrix devices): the app declares Nothing's `com.nothing.ketchum.permission.ENABLE` permission so it can talk to the Glyph service on the device. Local only, like everything else.
- **UPI app detection** (local only): *Auto-add payment apps* asks Android which installed apps handle `upi://pay` intents. The results stay in the app's own watch list on this phone.
- **Cloud backup is off**: settings stay on the device and are not included in Android backup.
- The app has **no internet permission**. Nothing leaves the phone.


## Project layout

```
app/src/main/java/dev/lobha/remapper/
  Config.kt                  settings snapshot, Trigger/ActionType/ActionSpec, JSON codec
  Events.kt                  read-only event bus between services and UI
  MainActivity.kt
  action/
    ActionRunner.kt          executes one action
    KeyActions.kt            accessibility capabilities actions need
    SystemActionPort.kt      torch/camera/media/ringer/launch/toast seam
    CameraShutter.kt         finds and taps a camera shutter
    CameraKey.kt             camera-in-front policy
    ScreenshotSaver.kt       saves captures like the stock tool
    Haptics.kt
  gesture/
    Detectors.kt             chop / twist / flip math
    GestureRecognizer.kt     samples in, one trigger out
  service/
    KeyAccessibilityService.kt  Essential Key interception
    PressResolver.kt         single/double/triple/long state machine
    GestureService.kt        sensor foreground service
    BatteryPolicy.kt         low battery / Battery Saver policy
    BatteryStatus.kt         reads the battery level and saver state
    LockGuard.kt             key / gesture / camera policy for the lock screen
    PaymentGuard.kt          pause/resume policy for payment apps
    PaymentAppDetector.kt    finds installed UPI apps (upi://pay handlers)
    PaymentTileService.kt    Quick Settings tile: pause/resume the key service
    PaymentResumeReceiver.kt  "Resume key" action of the paused notification
    PaymentWatchdog.kt       payment auto-resume poll (lifecycle-owned)
    ForegroundPackage.kt     usage-stats foreground app (auto-resume)
    GestureLifecycle.kt      the one start/stop rule
    AccessibilityKeeper.kt   production wiring facade for the guardian (list store, notifier, tile)
    AccessibilityGuardian.kt snapshot + decision + execution for pause/resume/restore (ports)
    AccessibilityLifecycle.kt  pause/resume/restore decision matrix (pure)
    TriggerDispatcher.kt     guard ordering + dispatch for both inputs
    TriggerRuntime.kt        per-fire snapshot assembly + publish/haptics/run (both services)
    RuntimeState.kt          unified live state: recent triggers, last key, paused, running
    RearPanelPlayer.kt       rear gating/queue/frame loop behind a panel seam (pure)
    BackMatrixDisplay.kt     rear Glyph Matrix playback via Nothing GDK (app-mode)
    RearAnimations.kt        locked 25x25 frame animations per trigger (pure)
    SequenceMatcher.kt       custom trigger chains: matching + output/rear dispatch
    BootReceiver.kt
  ui/
    RemapperScreen.kt        the screen
    RemapperState.kt         UI state holder (JVM-testable)
    AndroidRemapperState.kt  Config + service adapters
    Picker.kt                shared picker sheet
    Theme.kt
    HeroCard.kt              hero (dot-matrix wordmark, brand mark, ticker), dot-digit readout, status pills
    SectionWidgets.kt        SectionCard, rows, slider, trigger cards, glyphs
    RemapperSections.kt      the eleven numbered sections
    ScreenPickers.kt         action/app picker sheets
    AndroidCapabilities.kt   Context capability probe + snapshot
app/src/main/res/xml/          accessibility service config + no-backup data rules
app/src/test/java/...        JVM unit tests
docs/RESEARCH.md             what already existed on the market
docs/screenshots/            the images above
```

## Support

Remapper is free and stays free — the app's final card (**11 SUPPORT REMAPPER**) says it best:

> Hi, I'm an indie developer, and Remapper is a side project built in my free hours — no ads, no tracking, no account. If it makes your Nothing Phone a little better, a small tip helps me keep improving it. Even ₹1 genuinely helps. Thank you for using it.

- **Tip via Razorpay (UPI, cards, netbanking):** [razorpay.me/@lobhasamitpaithankar](https://razorpay.me/@lobhasamitpaithankar) — pay what you like (₹30 is a good starting point), one-time, no account or subscription needed.

## Development

Stack: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.09.03, compileSdk/targetSdk 34, minSdk 30.

```bash
./gradlew :app:testDebugUnitTest    # JVM tests
./gradlew :app:assembleDebug        # debug APK
./gradlew :app:assembleRelease      # signed release APK (needs REMAPPER_KEYSTORE_PROPERTIES)
```

229 unit tests run on the JVM without an emulator, because the logic sits behind plain interfaces with fake adapters. They cover the press state machine, the gesture recognizer (detection, cross-gating, arbitration), the settings store (defaults, JSON round trips, learning expiry), the UI state holder, the action codec and runner dispatch, the camera-key policy, the lock-screen guards, the battery guard, the payment guard, trigger dispatch, the accessibility lifecycle, the recent-trigger list, the picker filtering, the accessibility keeper and the gesture lifecycle, ringer ordering, system-action adapters, hero ticker rows, dot-text glyphs, the brand-mark geometry, rear panel animations, their battery linkage and daily schedule, custom sequence matching/codec, capability refresh and gesture-status mapping, trigger-firing assembly, unified runtime state, rear-panel player gating and queuing, config schema clamps and atomic snapshot saves, the guardian pause/resume story, UI effect ports, and gesture practice sessions.

There is no CI workflow in the repository; run the tests and the debug/release builds locally before tagging a release.

## Existing alternatives

See [docs/RESEARCH.md](docs/RESEARCH.md): Button Mapper, Key Mapper, Essential Key Tools, The Everything Key, Automate flows and shake-to-torch apps. None of them combine the Essential Key with motion gestures.

## Notes and limits

- Android does not let a third-party app launch the Google Assistant; the system corner swipe remains the way. The app therefore has no Assistant action.
- The stock camera does not handle the Essential Key itself, so forcing the shutter requires the accessibility tap.
- If **Capture the press** is off, Nothing OS also receives the key.
- Gesture detection costs a little battery; sensors run at `SENSOR_DELAY_GAME` (~50 Hz).
- The gesture listener holds no wakelock, by design (battery): with the screen off in deep sleep, some devices batch or delay motion samples, so chop/twist can respond a little late. Detection uses sensor timestamps, so delayed delivery does not distort the gesture windows.
- The interface is portrait-only by design (`screenOrientation` lock on the main activity); rotating the phone does not change service behavior.
- Nothing OS is not a documented target for third-party key filtering. If Nothing changes key handling, **Learn this key** is the first thing to try.
- The rear Glyph Matrix uses Nothing's Glyph Matrix SDK (proprietary EULA, non-commercial use; the `.aar` in `app/libs` is Nothing's binary, not redistributable on its own). On devices without the panel it silently does nothing. The manifest's `NothingKey` defaults to the SDK sample value (`test`, overridable at build time with `-PnothingKey=...`). Nothing removed the API-key requirement for Phone (3) and for apps targeting Android 16+, so release builds work without a key or debug mode there (device-verified); the pre-Phone-(3) segment models on older Android may still require a production key from Nothing's developer programme (issued per package name + release signing SHA-1).

## License

[MIT](LICENSE) © lobhas
