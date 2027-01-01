# Troubleshooting

## Pairing

### "No Tesla nearby: move closer to the car and try again"

The watch saw no Tesla over Bluetooth.

- Sit inside the car, or stand next to it.
- Make sure the watch's Bluetooth is on and the app has the Bluetooth permissions (**Settings → Bluetooth permissions**).
- If the watch asks for location, turn it on: some watches need it to scan.
- Wake the car by opening a door or touching its screen; a deeply asleep car advertises less often.

### "I see N Teslas but none with this VIN: check it"

The watch found Teslas, but none whose Bluetooth name matches the VIN you typed. The VIN is almost certainly mistyped: tap **Change VIN** and compare it with **Controls → Software** on the car's screen.

### "Key not paired yet: try again and place the keycard right away"

The car received the request but nobody confirmed it with the Keycard in time. Tap **Pair** again and put the Keycard on the centre console as soon as the watch asks, then confirm on the car's screen. Remember that no request appears in the Tesla phone app.

### "The car knows the key but gives it no permissions"

The car knows the key but does not let it send commands over Bluetooth (Tesla calls this *insufficient privileges*). This happens with a key added through the Tesla app link (`tesla.com/_ak`), such as the Fleet mode Cloud key: the car accepts it only for Fleet API commands. Pair a BLE key from the watch with **Settings → Pair Bluetooth key** and the Keycard.

### "The car isn't answering: try again"

The car stopped replying in the middle of pairing, usually because the Bluetooth link dropped. Stay close and try again.

## Everyday use

### "Car out of Bluetooth range"

The car is too far for Bluetooth. In Bluetooth mode, commands and fresh state need you to be near the car. With [Fleet mode](fleet-mode.md) the app uses the cloud instead.

### The state is old ("car asleep · data from …")

In Fleet mode a sleeping car is not woken just to read its state, so the app shows the last known state and its age. It wakes the car only to run a command you confirm, or when you tap **Refresh**.

After a command that ran, the watch stops showing the car as asleep and shows the state you asked for immediately. **Updated … ago** is the last time a read came back, not the moment you confirmed. If the command woke the car or went through the Fleet API, the watch checks again after about 3 seconds and about 8 seconds so the numbers catch up. Those checks do not wake the car. Opening the app in the next two minutes reads once more if the stored state is still from before the command.

### "The car did not wake in time"

The command needed the car awake, and it was still not online after about 45 seconds. Tesla says a wake can take up to 60 seconds, and a car with a poor mobile signal can answer HTTP 408 even after it looks online. The watch shows **Waking the car…** while it waits, then this message. It does not keep spinning, and it does not send the command again after that.

- Next to the car, the watch tries a Bluetooth wake first. Stay close and confirm the command again.
- Away from the car, it may be somewhere with no signal (an underground car park). Open a door or tap the screen so it wakes, then try again.

### "No connection"

The watch could not reach Tesla's Fleet API at all: the watch is offline, or the request failed before Tesla answered. Bluetooth commands still need you to be near the car.

### "Sign in again"

The Tesla sign-in has expired or was revoked. Open **Settings → Sign in to Tesla**.

### State reads stopped but Bluetooth works

The [monthly budget](budget.md) is used up. Raise it in **Settings → API budget** or wait for next month.

## When nearby

If an armed command does not run, or the watch says it could not see the car, see [When nearby — Troubleshooting](nearby.md#troubleshooting).

## Lost, new or reinstalled watch

The watch's BLE key is a **driver key**: whoever holds the watch near the car can lock, unlock and open it, like with a phone key. The private key lives only in that watch's Android Keystore, so it cannot be copied to a new watch, and nothing on the watch can revoke it once you no longer have the watch. The car is where you revoke it.

### The watch is lost or stolen

1. In the car, open **Controls → Locks**. The list shows every key the car accepts.
2. Find the watch's key, tap the bin next to it, and confirm with the **Keycard** on the centre console when the car asks.
3. If you used [Fleet mode](fleet-mode.md), the watch also held your Tesla sign-in. Remove the Cloud key from the same **Locks** list, and revoke the app's access to your Tesla account. To be sure the old tokens can no longer be used, also create a new client secret for your Developer app on [developer.tesla.com](https://developer.tesla.com).

Until the key is deleted, anyone with the watch within Bluetooth range of the car can use it. A screen lock on the watch helps, but do not count on it.

### You have a new watch

Pair the new watch as if it were the first one ([Bluetooth mode](bluetooth-mode.md)). It creates its own key, so the car then lists two. If you still have the old watch, use **Settings → Remove car** on it first. Either way, delete the old watch's key under **Controls → Locks**.

### You reinstalled the app or reset the watch

Uninstalling the app, clearing its data or resetting the watch deletes the key from the watch, but the car still lists it. Pair again from the watch, which adds a new key, and delete the old one under **Controls → Locks**. If you cannot tell which entry is the old one, delete every watch key you do not recognise and pair once more.

## Fleet mode

### Settings has no "Sign in to Tesla" after `push-watch` succeeded

On v0.20.0 or earlier, `setup.sh push-watch` could store the Fleet credentials (`status=ok`) while Settings still showed only Bluetooth options. Update to v0.20.1 and run `push-watch` again. Then open **Settings**: **Sign in to Tesla** and **Pair the cloud key** should appear.

## Installation

### `adb` can't find or keeps losing the watch

Watches turn Wi-Fi off to save battery. Keep the watch on its charger, reopen **Developer options → Wireless debugging** and connect again: the port changes each time.

### "INSTALL_FAILED_UPDATE_INCOMPATIBLE"

The installed copy was signed with a different key (for example, one you built yourself). Uninstall it first with `adb uninstall io.github.giack.wearfortesla`, then install and pair again.

## Diagnostics

**Settings → Diagnostics** has tools for reporting a problem: **BLE status** looks for the car and reads its lock state, **Flash lights (BLE)** sends a harmless command, and **BLE log** shows the last Bluetooth exchanges. If you [open an issue](https://github.com/Giack/wear-for-tesla/issues), describe what you saw and leave out your VIN.
