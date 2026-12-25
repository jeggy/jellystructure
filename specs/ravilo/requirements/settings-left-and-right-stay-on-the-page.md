# Settings: Left and Right on a control with nothing beside it do nothing

Task: DEB-10670

> QA, on DEB-10662, 2026-12-25 (`lab-tv`, Google TV emulator, build `1.85-40-g1ca1b3357`): *"in Settings, with focus on
> Change password or Log out, Right moves focus to the Dansk button in the Language row at the top, and the page
> scrolls all the way back up."*

## Scope

Touches `:ravilo-ui` only: Settings' page column in `SettingsScreen.kt` and one focus modifier in `FocusModifiers.kt`.

- **In:** the TV layout's Settings page (Android TV, and Ravilo Web in a window that is not phone-sized), every control on it.
- **Out:** the phone layout, the computer's Settings panel, Ravilo Samsung.
- **Extends, does not amend.** No shipped spec promises a Left or Right move out of a Settings control onto another row.
  DEB-9885 (right-at-the-end-of-a-row-stays) does the same for rows and title pages and leaves Left untouched.
- No wire change. No new string. Nothing is drawn differently.

## Requirements

### FR-1 — Left and Right never leave the control they are pressed on for another row

On the TV layout's Settings page, a Left or Right press on a control with nothing beside it does nothing: focus stays,
and the page does not scroll. This holds for every control: Back, the theme and language pills at their ends, the
switches, Change password, Sign in a TV, Log out and the version button under *About*.

Unchanged: Left and Right between the pills of a row, Left and Right stepping the *Episodes before asking* count, and
Up and Down everywhere.

## Verification

Robolectric D-pad test `SettingsFocusTest` on the Android focus path: Right and Left on Back, the switches, Change
password and Log out leave focus where it was (fails on the old code: Right from Change password reaches a Language
pill).
