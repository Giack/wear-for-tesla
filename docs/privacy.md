# Privacy

Wear for Tesla has no server, no account, no analytics and no advertising. Nothing reaches the project or its maintainer.

## What stays on the watch

- The **BLE key** is created in the watch's Android Keystore and never leaves it.
- The **VIN**, the car profile, the car's Bluetooth address (for the background check) and the last known state of the car are stored in the app's private storage.
- A command armed with **When nearby** and its deadline are stored on the watch. It is sent only over Bluetooth, and Wear OS stops watching for the car once it is sent, cancelled or expired. No new server is involved; the car's Bluetooth address is the one already kept for the background check.
- In Fleet mode, the **Cloud key**, the Developer app credentials and your Tesla sign-in tokens are also stored in the app's private storage. **Turn off Fleet mode** deletes them; **Remove car** deletes everything.
- The car's last known coordinates, when Fleet mode has read them, are part of that stored state. The watch's own position is not.

## Who the app talks to

- **Your car**, directly over Bluetooth.
- In Fleet mode only, **Tesla's** sign-in and Fleet API servers, using your own Developer app, to read the car's state and send the commands you confirm. Tesla's own privacy policy applies to that.
- Wear OS forwards the Tesla sign-in to your phone, where you complete it.

The helper script for Fleet mode runs on your computer and talks only to GitHub (to publish your public key), Tesla (to register your domain) and your watch (over `adb`). The private key and credentials it creates stay in `secrets/` on your computer.

## Find my car

Find my car runs only while that screen is open.

- The watch asks for location permission then (`ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`). There is no background location permission, and the app does not track you after you leave the screen.
- GPS and the compass are used on the watch to compute distance and direction to the car. Those readings are not written down, not added to the stored car state, and not sent to Tesla, to this project, or to any other server.
- The car's coordinates come from a Fleet mode state read the app already makes (`drive_state`). Opening Find my car does not call Tesla and does not wake the car. **Refresh** on that screen is the same **Refresh** as on the home screen.
- Leaving the screen stops the GPS and compass listeners.

Bluetooth pairing still asks for fine location, because Android requires it to scan for the car. That request is unchanged.

## Voice commands

Speech recognition is the watch's system screen. The app does not record audio and does not add the `RECORD_AUDIO` permission. The recognized text stays on the watch, is matched on the watch, and is not sent to this project. Opening the voice screen does not wake the car.

## The source

The app is open source, so you can check all of this in the [repository](https://github.com/Giack/wear-for-tesla), or build it yourself.
