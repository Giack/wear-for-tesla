# When nearby

Arm one command, and the watch sends it over Bluetooth the next time the car is in range. Use it to open the frunk or the trunk as you walk up, or to lock the car once you are back near it.

!!! warning "It fires on Bluetooth range, not when you reach the car"
    The command goes out as soon as the watch can reach the car over Bluetooth. That can be tens of metres away, or through a wall or a floor. An armed **Open frunk** or **Open trunk** can open while you are still walking up, or while you pass by without going to the car, and stays open until someone closes it.

    Arm frunk or trunk only when you are heading to the car, and cancel if your plans change. As with any key that unlocks on approach, someone with special radio equipment near you while a command is armed could relay it to the car; the window is ten minutes, and it can only ever open the frunk or trunk, or lock.

It is **off until you arm a command**. Nothing is watched, scanned or sent before that.

## Arm a command

- From the app: under the frunk, trunk and lock buttons, **When nearby** lists the commands you can arm. Tap one, then hold until the ring fills.
- From the Tile or a complication: the confirmation screen shows two holds. **Now**, the filled one, sends the command right away, as before. **Nearby**, the outlined one with a stopwatch badge, arms it.

<div class="screens" markdown>
<figure markdown="span">
![Confirmation with two holds: Now, filled, and Nearby, outlined with a stopwatch badge](assets/screens/nearby-confirm.png)
<figcaption>From the Tile</figcaption>
</figure>
<figure markdown="span">
![Arm mode: one hold marked Nearby](assets/screens/nearby-arm.png)
<figcaption>From the app</figcaption>
</figure>
<figure markdown="span">
![Check mark and "Armed for 10 min · Open frunk"](assets/screens/nearby-armed.png)
<figcaption>Armed</figcaption>
</figure>
</div>

The command is the one the confirmation screen names, such as **Open frunk**, **Close trunk** or **Lock**. The watch does not pick a different direction when the car appears.

**Arm the first time next to the car.** The first time, the watch asks for two things: permission to show notifications, and the system's consent to watch for your car. To ask for that consent, Wear OS has to find the car over Bluetooth, so it must be in range. The dialog names the car by its Bluetooth name (a code starting with `S`), not by its VIN. After that, it is not asked again, and you can arm from anywhere. Armed far from the car before that, the watch says **First time: arm next to the car**.

If the car is already in range when you arm, the command goes out at once. If the watch cannot tell — Android allows only five Bluetooth scans every 30 seconds, so a check is sometimes skipped — it says so. Step out of range and back in while the command stays armed, or wait: the watch tries once more when a scan is allowed, and it also tries one direct connection to the car it already knows. That connection does not wake the car.

## What happens next

- **One command.** Arming another one replaces the first.
- **Ten minutes.** The home screen shows the command and the minutes left. If the car does not show up in that time, the command is dropped and you get a short notification such as "Expired · Open frunk".
- **Once.** When the car is seen, the command is sent and the arm is held until the result is known, so a second sighting does not send it again. If the send certainly did not run, the watch tries again up to twice, and only while the ten minutes are still open. **Not sent** is shown after the last try. A result of **unknown** is not tried again, because the car may already have done it. Unlock is never one of these commands.
- **Cancel in one tap.** While armed, a notification shows the command; the home screen shows the minutes left. Tap **Cancel** on the notification, or on the app's home screen. Tapping the notification itself opens the app and does not cancel.

<div class="screens" markdown>
<figure markdown="span">
![Home: "Armed · Open frunk · 10 min", Cancel, and the When nearby buttons](assets/screens/nearby-home.png)
<figcaption>Home</figcaption>
</figure>
<figure markdown="span">
![Notification "Armed · Open frunk" with a Cancel button](assets/screens/nearby-notification.png)
<figcaption>Notification</figcaption>
</figure>
<figure markdown="span">
![Notification "Expired · Open frunk"](assets/screens/nearby-expired.png)
<figcaption>Expired</figcaption>
</figure>
</div>

## Which commands

Only commands the car handles over Bluetooth without waking up:

- **Open frunk**
- **Open trunk** and **Close trunk**
- **Lock**

As with the usual buttons, the choice follows the car's known state: **Lock** is offered only while the car is unlocked, and the trunk shows **Open trunk** or **Close trunk** depending on whether it is closed or open.

**Unlock is not on the list.** The car would unlock the moment your watch came into range, without you looking at it. Climate, lights, horn, windows, Sentry, charging, the charge port and the driver door are not on the list either.

## Bluetooth only

The command is sent only over Bluetooth, with the watch's BLE key, to the car the watch already knows. It never goes through Fleet mode or the Fleet API, it never wakes the car, and it never spends the [Fleet API budget](budget.md).

The watch does not scan while it waits. It asks Wear OS to watch for the car's Bluetooth address, and the app runs only when the car appears. Watching stops when the command is sent, cancelled or expired. Nothing of the app runs while it waits, so arming costs no battery of its own. The check at arming, and at most one follow-up when that check could not run, are the only scans. There is no continuous scan, and no new permission.

The app needs to have seen the car once over Bluetooth to know its address. If it has not, it says **Open the app next to the car once, then try again**.

## Watches that cannot do it

The feature needs the watch to support companion devices. If yours does not, **When nearby** is not shown.

## Troubleshooting

### The command never runs, and you were already next to the car

Wear OS reports the car arriving. It does not report that the car was already there. The app checks once when you arm. That check is one Bluetooth scan, and Android allows only five scans every 30 seconds, so the check is sometimes skipped. A skipped check is not the same as "the car is away".

![Armed · Open frunk. The watch could not see the car, and the command stays armed.](assets/screens/nearby-not-seen.png)

- If the watch says it could not see the car, the command is still armed. Step out of Bluetooth range and back in, or stay: the watch tries one more check when a scan is allowed, and one direct connection to the car it already knows. The connection does not wake the car.
- Arm again next to the car once a few seconds have passed, so the scan limit has cleared.

### "Not sent"

The car was in range, but the command did not go through. The watch tries again up to twice, and only while the ten minutes are still running. **Not sent** is shown after the last try, not after the first. If the watch says the result is unknown, it does not try again: the car may already have done it.

### Nothing happens, then the window expires

The command was armed, the car did not come into range, and the watch could not see it at the start. You get a short notification such as "Expired · Open frunk". Cancel and arm again next to the car, or walk away and back while it is still armed.

### It ran twice

It should not. One arm sends one command. Coming back into range after it has run does not send it again. Arming a second command replaces the first; only the new one can run.
