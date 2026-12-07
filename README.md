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

## Actions

Flashlight · camera · screenshot · play/pause · next/previous track · vibrate/normal · home · back · recents · open any app · do nothing.

## Defaults

| Trigger              | Default            |
| -------------------- | ------------------ |
| Single press         | Do nothing         |
| Double press         | Toggle flashlight  |
| Triple press         | Do nothing         |
| Long press           | Take screenshot    |
| Chop chop            | Toggle flashlight  |
| Twist                | Open camera        |
| Flip face down       | Toggle vibrate     |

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
   - Or, no menu on your build? Free the key once over ADB:

     ```bash
     adb shell pm disable-user --user 0 com.nothing.ntessentialspace
     adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
     ```

     Restore with `pm enable` and the same package names.
4. Turn on **Gesture listener** for chop / twist / flip.
5. Map anything you like.

## Notes and limits

- The accessibility service does **not** read screen content (`canRetrieveWindowContent=false`). It only filters key events.
- If **Capture the press** is off, Nothing OS also receives the key — useful if you want to keep Essential Space on single press and only steal double/long.
- Gesture detection runs in a foreground service. Expect a small, permanent battery cost; sensor rate is `SENSOR_DELAY_GAME` (~50 Hz).
- Chop and twist thresholds are tuned for a phone held in the hand. If they misfire, lower the sensitivity in code (`Config.chopSensitivity` / `twistSensitivity`) — the UI hook is next.
- Actions that launch apps rely on the accessibility service being enabled; Android blocks background activity starts otherwise.
- Nothing OS 4 is not a documented target for third-party key filtering. If Nothing changes the key handling, **Learn this key** is the first thing to try.

## Existing alternatives

See [docs/RESEARCH.md](docs/RESEARCH.md) — Button Mapper, Key Mapper, Essential Key Tools, The Everything Key, Automate flows. None of them do motion gestures.
