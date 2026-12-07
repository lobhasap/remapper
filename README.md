# Remapper

A small, no-root Android app for the **Nothing Phone (3)** that does two things in one place:

1. **Takes over the Essential Key** — single, double, triple and long press, each mapped to any action.
2. **Adds Moto-style motion gestures** — chop-chop, twist, flip face-down — using the phone's own sensors.

Nothing OS gives you neither. This app gives you both without Magisk.

```
Essential Key (scanCode 250) ─┐
                              ├─► trigger ─► action
Chop / twist / flip ──────────┘
```

## Why scanCode 250

The Essential Key is not a normal button. On Nothing OS it arrives as:

| Field      | Value                                  |
| ---------- | -------------------------------------- |
| `keyCode`  | `0` (`KEYCODE_UNKNOWN`)                |
| `scanCode` | `250`                                  |
| `source`   | `0x101` (`SOURCE_KEYBOARD`)            |
| `flags`    | `0x8` (`FLAG_FROM_SYSTEM`)             |

Because the keycode is unknown, remappers that match on `keyCode` cannot see it. This app matches on **scanCode 250**, and optionally on the input device id, which is stable per phone. If a Nothing OS update changes the scan code, use **Learn this key** in the app.

## Camera shutter

The stock Nothing camera ignores the Essential Key when another app owns it. With **Camera shutter** on, Remapper recognises a camera app in front, finds its shutter button through the accessibility tree, and taps it for you. That makes the key a physical shutter in photo and video modes.

It is on by default and can be switched off in the Essential Key card. The same shutter tap is available as a normal action (**Camera shutter**) for any trigger.

## Actions

Flashlight · camera · **camera shutter** · screenshot · play/pause · next/previous track · vibrate/normal · **cycle ring/vibrate/silent** · **lock screen** · home · back · recents · open any app · do nothing.

The screenshot action uses the system screenshot flow, the same one as volume down + power, so you get the preview with share, edit and delete. If the system refuses, the app falls back to capturing and saving the image itself into `Pictures/Screenshots` with the same `Screenshot_yyyyMMdd-HHmmss.png` naming as the stock tool.

## Defaults

| Trigger              | Default                     |
| -------------------- | --------------------------- |
| Single press         | Do nothing                  |
| Double press         | Toggle flashlight           |
| Triple press         | Do nothing                  |
| Long press           | Take screenshot             |
| Chop chop            | Toggle flashlight           |
| Twist                | Open camera                 |
| Flip face down       | Cycle ring / vibrate / silent |

Everything is configurable in the app.

## Build

Requirements: JDK 17+, Android SDK platform 34.

```bash
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Setup on the phone

1. Open **Remapper**.
2. Tap **Accessibility service** and enable **Remapper Essential Key**.
3. Optional — make single press truly yours:
   - Settings → **Intelligence toolkit** → **Essential Key Settings** → turn on **Activate with single tap before use**.
   - Or free the key once over ADB:

     ```bash
     adb shell pm disable-user --user 0 com.nothing.ntessentialspace
     adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
     ```

     Restore with `pm enable` and the same package names.
4. If double press still opens Essential Space, stop Nothing OS acting on the key:

   ```bash
   adb shell settings put secure nt_essential_voice_action_double_click 0
   adb shell settings put secure nt_essential_voice_action_hold 0
   ```

   The app shows the same commands under **Free the single press**.
5. Turn on **Gesture listener** for chop / twist / flip.
6. Map anything you like. If chop and twist get confused, use the sensitivity sliders in **Motion gestures**.

## Notes and limits

- The accessibility service reads the active camera window only to locate its shutter button (`canRetrieveWindowContent=true`). It does not read or store screen text.
- The stock camera does not handle the Essential Key itself, so forcing the shutter requires the accessibility tap. If a camera app exposes a clickable shutter, Remapper clicks it directly; otherwise it injects a tap at the button's centre.
- If **Capture the press** is off, Nothing OS also receives the key — useful if you want to keep Essential Space on single press and only steal double/long.
- Gesture detection runs in a foreground service. Expect a small, permanent battery cost; sensor rate is `SENSOR_DELAY_GAME` (~50 Hz). It restarts after a reboot and after an app update.
- Chop is gated on the twist axis: recent rotation around the phone's long axis cancels a chop, and high linear acceleration cancels a twist. One motion episode fires one shortcut.
- Actions that launch apps rely on the accessibility service being enabled; Android blocks background activity starts otherwise.
- Nothing OS 4 is not a documented target for third-party key filtering. If Nothing changes the key handling, **Learn this key** is the first thing to try.

## Existing alternatives

See [docs/RESEARCH.md](docs/RESEARCH.md) — Button Mapper, Key Mapper, Essential Key Tools, The Everything Key, Automate flows. None of them combine the Essential Key with motion gestures.
