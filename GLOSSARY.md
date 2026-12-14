# Remapper

Remapper gives the **Essential Key** and motion gestures a user-chosen job: every recognized input can run a chosen **action**, and **guards** decide when inputs may act at all.

## Language

### Inputs

**Trigger**:
A recognized input that can be mapped to an **action**: one **Essential Key** press pattern or one **motion gesture**.
_Avoid_: event, shortcut

**Essential Key**:
The phone's dedicated side key that Remapper learns — Nothing's Essential Key on Nothing phones, normally owned there by **Essential Space**.
_Avoid_: side button, Essential button

**Essential Space**:
Nothing's default owner of the **Essential Key**, reached by the single press until the press is freed for Remapper.
_Avoid_: Nothing's button action

**Press**:
One push of the **Essential Key**, classified by timing as a **single press**, **double press**, **triple press** or **long press**.
_Avoid_: tap, click (for the key)

**Single press**:
A press released on its own, with no further press inside the multi-press window.
_Avoid_: tap

**Double press**:
Two presses in quick succession inside the multi-press window.
_Avoid_: double tap, double click

**Triple press**:
Three presses in quick succession inside the multi-press window.
_Avoid_: triple tap, triple click

**Long press**:
Holding the **Essential Key** down instead of releasing it quickly.
_Avoid_: hold (alone ambiguous with holding the phone)

**Motion gesture**:
An input recognized from phone movement, with no screen touch: **chop**, **twist** or **flip**.
_Avoid_: shake (alone)

**Chop**:
A **motion gesture** of two quick shakes of the phone, Moto style.
_Avoid_: shake

**Twist**:
A **motion gesture** made by one quick twist of the wrist around the phone's long axis.
_Avoid_: rotate, flick

**Flip**:
A **motion gesture** made by turning the phone face down and holding it there.
_Avoid_: face-down (alone)

**Custom sequence**:
A user-built chain of two to five **triggers** in order, each within a short window of the previous one, carrying its own **action**. The steps still fire normally; completing the chain additionally runs the sequence's action.
_Avoid_: combo, macro, chain (alone)

### Outputs

**Action**:
The output a **trigger** runs: torch toggle, camera, screenshot, media transport, ringer change, navigation, app launch, or **do nothing**. In this project's language the output is always an **action**.
_Avoid_: output, command, shortcut

**Do nothing**:
The empty **action**: a **trigger** deliberately mapped to no output, so that input does not act.
_Avoid_: none, disabled

### Guards

**Guard**:
A condition that decides whether inputs may act at all, independent of their **action** mappings.
_Avoid_: filter, blocker

**Lock guard**:
A **guard** active while the keyguard is up, switchable independently for the key, for gestures, and for camera launch.
_Avoid_: lock-screen block

**Battery guard**:
A **guard** that **pauses** every input at or below a chosen battery percentage and/or whenever Battery Saver is on.
_Avoid_: low-battery mode

**Payment guard**:
A **guard** that takes the key service off the accessibility list while a watched payment or banking app is in front, and puts it back when the user leaves.
_Avoid_: banking mode, UPI blocker

**Paused**:
The state where a **guard** has stopped inputs from acting, as opposed to off, which is the user switching a feature off themselves. Resuming distinguishes the two.
_Avoid_: disabled, stopped

### Displays

**Rear Glyph Matrix**:
The LED matrix panel on the back of Nothing phones that have one (25×25 on Phone (3); smaller matrices such as 13×13 on Phone (4a) Pro behave the same way). Phones with only the segment strip lights use those instead.
_Avoid_: back display

**Rear animation**:
A short pattern flashed on the back panel (matrix or segments) when an input fires, then cleared.
_Avoid_: glyph animation, back animation

**Rear text**:
The short user-written message a **custom sequence** can show on the back panel, rendered in Static, Scroll, Blink or Reveal style.
_Avoid_: custom glyph text

**Rear schedule**:
A daily time window during which **rear animations** may flash; outside the window the panel stays dark for automatic flashes. An end earlier than the start means an overnight window.
_Avoid_: quiet hours, AOD schedule
