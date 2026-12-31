# Complications

Watch-face complications show the car without opening the app. Add them from the watch face editor. They are separate from the [Tile](tile.md). When the account has a name for the active car, that name stays in the screen-reader description. On the face itself, single-car setups show icon and value with no title so compact watch-face slots never hide the value; multi-car setups show the active car's name on the battery complication. Changing the active car asks the complications to redraw. Showing them never wakes a car.

The battery complication can fill a ring, a short text slot or a long text slot. The others offer short text and an icon. Those are the slots the usual watch faces accept.

## What you can add

| Complication | What it shows | Tap |
|---|---|---|
| **Car battery** | The charge as a percentage only, with a ring on faces that offer one | Opens the app |
| **Connection** | Bluetooth, Online, Sleep or Offline, from the last reading already on the watch | Opens the app |
| **Car climate** | Cabin temperature when climate is on, otherwise off | Confirm climate (Hold by default) |
| **Lock status** | Locked or unlocked, with a lock icon | Opens the app |
| **Lock** | Locked or unlocked | Confirm lock; unlock always holds |
| **Climate** | On or off | Confirm climate (Hold by default) |
| **Sentry** | On or off | Confirm sentry (Hold by default) |
| **Closures** | Closed when the frunk, trunk and windows are all closed. Open when any of them is, and the screen reader names which | Opens the app |
| **Frunk** | Open or closed | Confirm open frunk (Hold by default) |
| **Trunk** | Open or closed | Confirm open or close trunk (Hold by default) |
| **Charge port** | Open or closed | Confirm open or close charge port (Hold by default) |
| **Charging** | On or off | Hold to confirm start or stop charging |

**Car climate** is the temperature. **Climate** is the on/off shortcut. Lock status and **Lock** show the same words. Lock status only opens the app. **Lock** asks for confirmation, and unlock always needs the hold. That screen names the exact action (lock or unlock) before anything is sent.

**Closures** leaves out the doors and the charge port. The watch has no door state, and the port is open whenever the car charges. It shows Closed only when all three are known to be closed. If one of them was never reported, it shows a dash.

The frunk only opens. Its shortcut asks for confirmation for Open frunk even when the face already says Open. Hold is the default.

![Utility watch face with Sentry, lock status and climate](assets/screens/complications.png)

## Car battery

A ring slot shows the percentage on a 0–100 arc, and nothing else, so it fits small faces.

A short text slot shows the percentage.

A long text slot shows the same percentage. Range, charging details and the age of the reading stay off this complication so the face stays uncluttered.

With one car, every battery slot shows the car icon and the percentage with no title. With multiple cars and a named active car, the ring and short slots swap the car icon for the car name so watch faces only receive two elements (name and percentage); the long slot shows icon, name and percentage. If the active car has no name, it falls back to the car icon.

The other complications (climate, lock, connection, closures and quick commands) always keep their icon and short state text without a title, even with multiple cars, so each control stays recognizable.

With no saved reading the slot shows a dash.

![Car battery on a watch face: 78%](assets/screens/complication-battery.png)

## Connection

A short text slot shows how the watch last observed the car:

- **BLE** when the last successful read was over Bluetooth
- **Online** when Fleet mode last read the car awake
- **Sleep** when the last check found the car asleep
- **Offline** when the watch could not reach the car

The labels stay short so they fit a small round face. Wi-Fi and cellular are not shown: neither the Fleet payload nor the Bluetooth status this app reads reports that reliably. Showing the complication reads the snapshot already stored. It does not wake the car and does not call the Fleet API.

![Connection complication showing BLE](assets/screens/complication-connection.png)

## No data, or the car is asleep

A dash means the watch is not claiming a state. That is what you see before the first reading, when a field was never reported, and when the car is asleep. Lock, climate, sentry, closures and charging from before the car fell asleep stay hidden: that reading can be wrong, and a complication will not show it as current. The icon is a dash as well, not a closed lock, a fan, a shield or a plug.

The battery complication keeps the last charge the watch recorded. That figure does not flip while the car sleeps the way the lock can. The connection complication can still say Sleep.

A command complication still asks for confirmation when the face shows a dash. If that command is on Hold, the confirmation screen says the state is unknown and nothing is sent until the ring fills. If it is on Single tap, the tap sends it. Unlock still needs the hold.

## What a tap does not do

A tap follows **Settings → Command confirmation**, the same choice as the app and the Tile. Hold to confirm is the default. Unlock always needs that hold.

Showing a complication does not wake the car and does not call the Fleet API. The watch face is redrawn from the snapshot already stored, when the app, the Tile or the background check saves a new one. Waking happens only for a command you have confirmed, or when you tap **Refresh** in the app.
