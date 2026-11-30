# When nearby

Arm one command, and the watch sends it over Bluetooth the next time the car is in range. Use it to open the frunk or the trunk as you walk up, or to lock the car once you are back near it.

It is **off until you arm a command**. Nothing is watched, scanned or sent before that.

## Arm a command

- From the app: under the frunk, trunk and lock buttons, **When nearby** lists the commands you can arm. Tap one, then hold until the ring fills.
- From the Tile or a complication: the confirmation screen shows a second, smaller hold, **When nearby**, next to the usual one. The usual hold still sends the command right away.

The command is the one the confirmation screen names, such as **Open frunk**, **Close trunk** or **Lock**. The watch does not pick a different direction when the car appears.

**Arm the first time next to the car.** The first time, the watch asks for two things: permission to show notifications, and the system's consent to watch for your car. To ask for that consent, Wear OS has to find the car over Bluetooth, so it must be in range. The dialog names the car by its Bluetooth name (a code starting with `S`), not by its VIN. After that, it is not asked again, and you can arm from anywhere. Armed far from the car before that, the watch says **Arm it next to the car the first time**.

If the car is already in range when you arm, the command goes out at once.

## What happens next

- **One command.** Arming another one replaces the first.
- **Ten minutes.** If the car does not show up in that time, the command is dropped and you get a short "Nearby command expired" notification.
- **Once.** When the car is seen, the command is sent once and the arm is cleared before it goes out. A command that failed or whose result is unknown is not retried.
- **Cancel in one tap.** While armed, a notification counts down the time left. Tap it, or **Cancel** on it or on the app's home screen.

## Which commands

Only commands the car's security controller runs on its own, without waking the rest of the car:

- **Open frunk**
- **Open trunk** and **Close trunk**
- **Lock**

**Unlock is not on the list.** The car would unlock the moment your watch came into range, without you looking at it. Climate, lights, horn, windows, Sentry, charging, the charge port and the driver door are not on the list either.

## Bluetooth only

The command is sent only over Bluetooth, with the watch's BLE key, to the car the watch already knows. It never goes through Fleet mode or the Fleet API, it never wakes the car, and it never spends the [Fleet API budget](budget.md).

The watch does not scan while it waits. It asks Wear OS to watch for the car's Bluetooth address, and the app runs only when the car appears. Watching stops when the command is sent, cancelled or expired.

The app needs to have seen the car once over Bluetooth to know its address. If it has not, it says **Open the app next to the car once, then arm again**.

## Watches that cannot do it

The feature needs the watch to support companion devices. If yours does not, **When nearby** is not shown.
