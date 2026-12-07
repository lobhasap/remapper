# Research: what already exists

_Checked December 2026._

The two halves of the request — Essential Key remapping and Moto-style motion gestures — exist separately. Nothing found fuses them.

## Essential Key remapping

| Project / app | Root? | What it does | Gap |
| --- | --- | --- | --- |
| [Button Mapper](https://play.google.com/store/apps/details?id=flar2.homebutton) (flar2) | No | Detects the key, maps single/double/long press to 100+ actions | No motion gestures; Pro paywall; accessibility service can trip banking apps |
| [Key Mapper](https://keymapper.app) ([source](https://github.com/keymapperorg/KeyMapper)) | No | Open source, macros, sequences, gamepads, fingerprint gestures | No motion gestures; heavier setup |
| [Essential Key Tools](https://github.com/KoukeNeko/EssentialKeyTools) | No (Shizuku) | Purpose-built for this button; single/double/triple/long; frees single press on-device | Button only |
| [The Everything Key](https://play.google.com/store/apps/details?id=com.everythingkey) | No | Double/triple press shortcuts | Cannot take single press |
| [Essential-Remapper](https://github.com/yogshm/Essential-Remapper) | No | Reference implementation: accessibility service + scanCode 250 + gesture state machine | Button only |
| [Automate flow](https://llamalab.com/automate/community/flows/53305) | No | Redirects the key without disabling Essential Space | Fragile, button only |

Documented ADB route (no root):

```bash
adb shell pm disable-user --user 0 com.nothing.ntessentialspace
adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder
```

Nothing OS 4.x also ships **Settings → Intelligence toolkit → Essential Key Settings → "Activate with single tap before use"**, which frees the single press without ADB.

## Moto-style motion gestures

| Project / app | Gesture | Notes |
| --- | --- | --- |
| [Latarka](https://f-droid.org/packages/com.kuniec.latarka/) ([source](https://github.com/SebastianKuniec/Latarka)) | Shake | Explicitly "mimics the classic Motorola chop-chop"; GPL, F-Droid, no trackers |
| Shake Light (kalantos) | Shake | Play Store, free |
| [ShakeFlashLight](https://github.com/abhikashbabu/ShakeFlashLight) | Double shake | MIT, Java |
| [choplight](https://github.com/Preston2012/choplight) | Double chop | Flutter, freemium |
| MacroDroid / Tasker | Shake | Shake trigger to *any* action, but paid and heavyweight |
| Motorola Moto Actions | Chop / twist / flip | Moto devices only |

## Conclusion

- Key remapping on the Nothing Phone (3): **solved** by several apps, all button-only.
- Motion gestures: **solved** by shake-to-torch apps, all single-purpose.
- Key + gestures in one app with one config: **nothing exists**. That is the gap this project fills.

## Hardware notes

- Essential Key: `scanCode 250`, `KEYCODE_UNKNOWN`, `deviceId 2`, clean `ACTION_DOWN`/`ACTION_UP` (~77 ms hold), no auto-repeat.
- Events reach an accessibility service even while the keyguard is showing.
- Nothing OS consumes the key before app-layer handlers unless Essential Space/Recorder are disabled or the "single tap before use" option is enabled.
