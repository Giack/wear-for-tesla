# Tile

The Tile shows battery, range, inside temperature and up to four commands without opening the app. Add it from the watch's tile list. When the account has a name for the active car, that name is the title. Otherwise the title is the model. Changing the active car asks the Tile to redraw. Showing it never wakes a car.

![Tile with battery, range and four quick actions](assets/screens/tile.png)

## What it shows

Until you change it, the four commands are **lock**, **climate**, **frunk** and the **charge port**, in that order. That is the Tile existing installs already have.

**Settings → Tile commands** picks any of the commands the app already offers, plus optional **Voice**, up to four, and sets their order from left to right. The choice is saved on the watch and is still there after a restart. The Tile redraws as soon as you change it. **Voice** opens speech recognition; it does not send a car command by itself. See [Voice commands](voice.md).

A command that needs Fleet mode is marked **Fleet** in the list and on the Tile. Today that is **unlatch driver door**: the watch's Bluetooth key is a driver key, and the car refuses that command for the role. The other commands go over Bluetooth when the car is near, and over Fleet mode when it is not.

## What a tap does

A tap on a car command follows **Settings → Command confirmation**. Hold to confirm is the default: the screen names the exact action and how old the known state is, and nothing is sent until the ring fills. If that command is set to **Single tap**, the tap sends it, with a buzz and a short result. Unlock still needs the hold, even when Lock is set to Single tap. A tap on **Voice** opens speech recognition and does not send a command. See [Settings and command safety](settings.md).

When the command still needs a hold, **Open frunk**, **Open** or **Close trunk**, **Lock** and **Unlock** (when the car is known locked) show two holds: **Now**, the filled one, sends the command at once, and **Nearby**, the outlined one with a stopwatch badge, arms it to be sent over Bluetooth the next time the car is in range, within ten minutes. **Unlock** says **Unlocks in Bluetooth range**. Nearby arming always needs that hold. See [When nearby](nearby.md).

Opening or showing the Tile does not wake the car. It reads the state already on the watch, and, when the screen is on and that state is old, it tries a direct Bluetooth read of the car it already knows. A sleeping car stays asleep. Waking happens only for a command you have confirmed, or when you tap **Refresh** in the app.

## Complications

Watch-face complications are separate. **Car battery**, **Connection**, **Car climate**, **Lock status**, **Lock**, **Climate** and **Sentry** are added from the watch face editor, not from this screen. The [Complications](complications.md) page is the detail.
