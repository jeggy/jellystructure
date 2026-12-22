# TV sign-in forms: focus after an error, and an empty address

Task: DEB-9890

Found in the Android TV D-pad sweep (DEB-9829).

## Requirements

- **FR-1** After a sign-in error, focus is on the password field when the password was wrong, and on **Sign in** for every other error. It is never on *Wrong server?*, which Sign in's disabled state used to hand it to.
- **FR-2** **Connect** on an empty address shows one line, "Enter your server's address" (`setup.address_required`), in the not-found line's style. Editing the address clears it. Nothing is probed or saved.

Tests: `KeyboardFormTest` (FR-1, Sign in case), `ServerSetupProbeTest` (FR-2), Robolectric. On-device D-pad proof goes to the QA ticket.
