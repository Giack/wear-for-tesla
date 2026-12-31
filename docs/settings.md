# Settings and command safety

**Settings** is the gear on Home. From there you pick the Tile commands, the confirmation for each command, the car profile, and, in Fleet mode, sign-in, cars and the API budget.

## Hold to confirm, or a single tap

Every command starts as **Hold to confirm**. That is also what an existing install keeps after an upgrade: nothing is stored until you change a command, and a missing choice is Hold.

**Settings → Command confirmation** lists the commands that may use **Single tap**:

- Frunk
- Trunk
- Lock
- Lights (flash)
- Horn
- Charge port
- Climate on/off
- Sentry

**Unlock** and **unlatch driver door** are not on that list. They always need a hold, including when the lock button would unlock because the car is already locked. A stored value that tries to turn those into a tap is ignored.

A command that is not on the list, including windows, charging, and any command added later, stays on Hold.

The choice applies to the Tile, Home, command complications, deep links and launcher shortcuts. A single-tap command still buzzes and shows a short result. Nearby arming still needs a hold.

Spoken **unlock**, **open frunk** and **open trunk** still need hold to confirm, even if that command is set to Single tap. A misheard word cannot open the car. See [Voice commands](voice.md).

## What does not change

Reads never wake the car. Commands still go over Bluetooth when the car is near, and over Fleet mode when it is not. Switching the active car still does not wake any car. No new permission is requested.

## Shortcuts

The app publishes launcher shortcuts for Voice, Lock, Unlock, Frunk and Trunk. Unlock always opens hold to confirm. Frunk and Trunk follow the same confirmation setting as the Tile.
