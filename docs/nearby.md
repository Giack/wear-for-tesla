# When nearby

Arm one command, and the watch sends it over Bluetooth the next time the car is in range. Use it to open the frunk or the trunk as you walk up, to lock the car once you are back near it, or to unlock the doors.

!!! warning "It fires on Bluetooth range, not when you reach the car"
    The command goes out as soon as the watch can reach the car over Bluetooth. That can be tens of metres away, or through a wall or a floor. An armed **Open frunk** or **Open trunk** can open while you are still walking up, or while you pass by without going to the car, and stays open until someone closes it. An armed **Unlock** unlocks the doors the same way, before you are standing at the car.

    Arm frunk, trunk or unlock only when you are heading to the car, and cancel if your plans change. Unlock is off until you hold to arm it, and it disarms itself when it runs or when the ten minutes run out. It is never left on in the background. As with any key that unlocks on approach, someone with special radio equipment near you while a command is armed could relay it to the car; the window is ten minutes, and it can only ever open the frunk or trunk, lock, or unlock.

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

The command is the one the confirmation screen names, such as **Open frunk**, **Close trunk**, **Lock** or **Unlock**. The watch does not pick a different direction when the car appears. For **Unlock** the screen says **Unlocks in Bluetooth range**, in place of the note the other commands use.

You can arm from anywhere, the first time too. The first time, the watch asks for permission to show notifications.

If the car is already in range when you arm, the command goes out at once. If the watch cannot tell, because Android allows only five Bluetooth scans every 30 seconds and a check is sometimes skipped, it says so. The command stays armed, and the system's scan sends it as soon as it sees the car, even if the car was there all along.

## What happens next

- **One command.** Arming another one replaces the first.
- **Ten minutes.** The home screen shows the command and the minutes left. If the car does not show up in that time, the command is dropped and you get a short notification such as "Expired · Open frunk".
- **Once.** When the car is seen, the command is sent and the arm is held until the result is known, so a second sighting does not send it again. If the send certainly did not run, the watch tries again up to twice, and only while the ten minutes are still open. **Not sent** is shown after the last try. A result of **unknown** is not tried again, because the car may already have done it. The arm is cleared either way, including for **Unlock**.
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
- **Unlock**

As with the usual buttons, the choice follows the car's known state: **Lock** is offered only while the car is unlocked, **Unlock** only while the car is known to be locked, and the trunk shows **Open trunk** or **Close trunk** depending on whether it is closed or open. When the lock state is unknown, the row offers **Lock**, not **Unlock**.

**Unlock** uses the same hold as the others. It is not armed by itself, and it drops out as soon as it runs or the ten minutes pass. When it runs, the confirmation screen shows the check and the same short buzz as the other commands if you are still on that screen. If you are not, the watch posts **Sent · Unlock** with **The doors are unlocked**, on a notification that pops up so it is harder to miss. That notification does not add a permission.

Climate, lights, horn, windows, Sentry, charging, the charge limit, the charging current, the charge port and the driver door are not on the list.

## Bluetooth only

The command is sent only over Bluetooth, with the watch's BLE key, to the car the watch already knows. It never goes through Fleet mode or the Fleet API, it never wakes the car, and it never spends the [Fleet API budget](budget.md).

The app does not scan while it waits. It hands Android a Bluetooth scan filtered on the car's address. The filter runs in the watch's Bluetooth chip, and the app is woken only when the car is seen. The system's scan stops when the command is sent, cancelled or expired, so it runs for ten minutes at most. Nothing of the app runs while it waits. Apart from that scan, the only checks are one when you arm and at most one follow-up when that one could not run. No new permission is needed.

The app needs to have seen the car once over Bluetooth to know its address. If it has not, it says **Open the app next to the car once, then try again**.

## Watches that cannot do it

The feature needs a watch with Bluetooth LE, which every Wear OS watch has. If yours does not, **When nearby** is not shown.

Until v0.11.0 the feature asked Wear OS to watch for the car as a "companion device". Wear OS refuses that to apps other than the system's own, so the watch always answered **First time: arm next to the car**. From v0.12.0 it uses a Bluetooth scan instead, and that message is gone.

## Troubleshooting

### The watch says it could not see the car

The app checks once when you arm. That check is one Bluetooth scan, and Android allows only five scans every 30 seconds, so the check is sometimes skipped. A skipped check is not the same as "the car is away".

![Armed · Open frunk. The watch could not see the car, and the command stays armed.](assets/screens/nearby-not-seen.png)

The command is still armed. The system's scan keeps looking for the car and sends the command when it sees it, also if the car was there from the start.

### "Not sent"

The car was in range, but the command did not go through. The watch tries again up to twice, and only while the ten minutes are still running. **Not sent** is shown after the last try, not after the first. If the watch says the result is unknown, it does not try again: the car may already have done it.

### Nothing happens, then the window expires

The command was armed and the system's scan did not see the car in ten minutes. You get a short notification such as "Expired · Open frunk". Check that Bluetooth is on and that the watch is not in power saving mode, which can hold scans back, then arm again.

### It ran twice

It should not. One arm sends one command. Coming back into range after it has run does not send it again. Arming a second command replaces the first; only the new one can run.
