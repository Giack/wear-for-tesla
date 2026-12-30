# Bluetooth mode

In Bluetooth mode the watch talks to the car directly, like the Tesla phone app does when you walk up to it. You need the watch, the car, its **Keycard** and its **VIN**: no Tesla account and no computer.

## Before you start

- Sit in the car with the doors closed and the Keycard in your hand.
- Find the **VIN**: it is on the car's screen under **Controls → Software**, and at the base of the windscreen. The car signs every Bluetooth message with it, so the app needs it.
- Turn on the watch's Bluetooth (and location, if the watch asks for it to scan).

## Pairing, step by step

<div class="screens" markdown>
<figure markdown="span">
![Welcome screen explaining Bluetooth mode](assets/screens/onboarding-welcome.png)
<figcaption>Welcome</figcaption>
</figure>
<figure markdown="span">
![Car step: model, paint and wheels](assets/screens/onboarding-car.png)
<figcaption>1 · Your car</figcaption>
</figure>
<figure markdown="span">
![VIN step with where to find it](assets/screens/onboarding-vin.png)
<figcaption>2 · The VIN</figcaption>
</figure>
</div>

1. **Welcome.** Tap **Start**.
2. **Your car.** Pick the model, paint and wheels. This only chooses the picture: the car does not report its configuration over Bluetooth. (Fleet mode replaces it later with the real one.)
3. **The VIN.** Tap **Enter the VIN** and type it with the watch keyboard, by voice, or from your phone. Case, spaces and dashes don't matter; the letters I, O and Q never appear in a VIN and are rejected.
4. **Find the car nearby.** Allow the Bluetooth permissions when asked. The watch looks for the car whose Bluetooth name matches your VIN, so with several Teslas around it still finds yours.
5. **Bluetooth key.** Tap **Pair**. The watch creates its **BLE key** (it never leaves the watch) and sends the request to the car.
6. When the watch says **"Place the keycard on the centre console NOW"**, put the Keycard on the console (behind the cup holders) and confirm on the car's screen. **No request appears in the Tesla phone app** for this pairing, so don't wait for one.
7. The watch shows **Bluetooth key paired ✓** and opens the home screen with the car's state.

You can check the new key on the car's screen under **Controls → Locks**.

## Everyday use

<div class="screens" markdown>
<figure markdown="span">
![Home screen with the car's state](assets/screens/home-model-y.png)
<figcaption>State</figcaption>
</figure>
<figure markdown="span">
![Command buttons: lock, frunk, trunk](assets/screens/actions.png)
<figcaption>Commands</figcaption>
</figure>
<figure markdown="span">
![Winter climate card with max defrost, heated wheel and front seat heat](assets/screens/climate.png)
<figcaption>Winter</figcaption>
</figure>
<figure markdown="span">
![Climate Keeper with Off, Keep, Dog and Camp](assets/screens/keeper.png)
<figcaption>Keeper</figcaption>
</figure>
<figure markdown="span">
![Tile with quick actions](assets/screens/tile.png)
<figcaption>Tile</figcaption>
</figure>
</div>

- The home screen shows lock state, doors, trunk, frunk, battery, charge limit and climate whenever the car is within Bluetooth range (a few metres to a few tens of metres). A compact line under the status says **Bluetooth**, **Asleep** or **Offline** from the last observation. It does not invent a reading.
- While the car is charging, **Limit** and **Current** appear under the battery to set the charge limit and the charging current. The limit moves from 50% to 100% in steps of 5. The current moves by 1 A, from 5 A up to the maximum the car reports, and never above 48 A. Tapping + or − only changes the number on the watch. Hold the check until the ring fills to send it. Looking at the numbers, or changing them, does not wake the car.
- The Climate card shows cabin temperature (plus outside temperature when reported) and the set point, followed by temperature-adaptive controls and **Climate Keeper** (Off, Keep, Dog, Camp). When it is cold (≤ 15 °C outside, or inside when outside is unknown) or any heating/defrost control is on, it shows **Max Defrost**, **heated steering wheel** and **front seat heaters** (tap to cycle off / 1 / 2 / 3, or auto when reported). When it is hot (≥ 22 °C outside or ≥ 28 °C inside) or a seat fan is on, it shows **vent/close windows**, **ventilated front seats** (only when reported by the car) and **Cabin Overheat Protection** (Off, Fan, A/C when supported). In mild weather (or before the first reading) it collapses to a compact **Heat / Cool** chip so either panel is one tap away. Hold to send. Opening the card, switching panels, or cycling a setting never wakes the car.
- Commands work the same way. Hold the button until the ring fills to confirm. That covers lock, climate, heating and cooling climate controls, sentry, frunk, trunk, charge port, start and stop charging, the charge limit, the charging current, windows, lights and horn.
- When the car is out of range the app says **"Car out of Bluetooth range"**.
- **When nearby** arms one command (open frunk, open or close trunk, lock, or unlock while the car is known locked) to be sent with the same BLE key the next time the car is in range. Unlock warns that it unlocks in Bluetooth range, and it disarms itself after it runs or the ten minutes run out. It needs no second pairing. See [When nearby](nearby.md).
- **Find my car** needs Fleet mode. Bluetooth does not report where the car is parked, so the screen says so and does not wake the car. See [Fleet mode](fleet-mode.md#find-my-car).
- **Unlatch driver door** is on the same screen and uses the same hold. The Bluetooth key is a driver key, and the car refuses that command for the role, so the button says it needs [Fleet mode](fleet-mode.md). With Fleet mode on, the command goes through the Fleet API.
- Add the **Tile** from the watch's tile list. It starts with lock, climate, frunk and the charge port. **Settings → Tile commands** picks up to four commands and their order. The [Tile](tile.md) page is the detail. From the watch face editor, add **Car battery**, **Connection**, **Car climate**, **Lock status**, **Lock**, **Climate** or **Sentry**. The [Complications](complications.md) page is the detail.

## Removing the car

**Settings → Remove car** (tap twice to confirm) deletes the BLE key, the car and anything imported for Fleet mode from the watch. It also clears an armed **When nearby** command and the system's consent to watch for the car. To remove the key from the car too, delete it on the car's screen under **Controls → Locks**.

If the watch is lost, replaced or was reset, it can no longer delete anything: see [Lost, new or reinstalled watch](troubleshooting.md#lost-new-or-reinstalled-watch).
