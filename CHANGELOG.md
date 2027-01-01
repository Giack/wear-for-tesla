# Changelog

Notes written by hand for changes that need more than a pull request title: what to do when you upgrade, and what changed in behaviour. The release workflow puts the section for a version at the top of its GitHub Release, above the generated list of pull requests. Releases before v0.8.0 have only that generated list: see [Releases](https://github.com/Giack/wear-for-tesla/releases).

A section heading is exactly the tag (`## v0.8.0`), so the workflow can find it.

## v0.20.1

### Upgrading

- If `setup.sh push-watch` already succeeded on v0.20.0 or earlier and Settings still has no **Sign in to Tesla**, install this APK and run `push-watch` again.

### Fixed

- **Fleet mode turns on after `push-watch` when Bluetooth mode is already set up.** Importing the Fleet credentials now enables Fleet for that VIN, keeps the existing car and its Bluetooth pairing, and Settings shows **Sign in to Tesla** and **Pair the cloud key**. **Turn off Fleet mode** stays off until the next import.

## v0.16.0

### Added

- **Voice commands from the watch.** Home and an optional Tile slot start Wear OS system speech recognition. No `RECORD_AUDIO` permission. English and Italian phrases cover lock, unlock, frunk, trunk, climate, max defrost, charge port, flash and horn, on the active car. Unlock, frunk and trunk still need hold to confirm. Unrecognized speech shows examples and sends nothing. Deep links `wearfortesla://command/…` and Android shortcuts let Bixby Routines or Tasker trigger the same actions.

## v0.15.2

### Changed

- **Lower background Bluetooth battery use and faster concurrent syncs.** Background and Tile checks now skip Bluetooth when the car was already checked recently (including asleep answers), cap out-of-range direct Bluetooth connect attempts to 4 seconds instead of 8, stop redraw notifications from triggering a second Tile connection, and coalesce concurrent Bluetooth status reads into one session.

## v0.15.1

### Changed

- **Charge controls appear only while charging.** The charge limit and charging current controls under the battery are now hidden when the car is not charging, keeping Refresh and the main actions prominent on Home.

## v0.15.0

### Upgrading

- Nothing to do. Install the new APK over the old one. **Find my car** uses the car's position from the next Fleet reading. Until then the screen says the location is not on the watch yet. **Refresh** is what asks for it, and that is the only way this screen wakes the car.

### Added

- **Find my car.** In Fleet mode, a compass on the watch shows an arrow and the distance to the parked car (for example 120 m or 1.4 km). It uses the watch's GPS and compass only while that screen is open, and the car's coordinates from the last Fleet state read. Opening it does not wake the car and does not send your position anywhere. Bluetooth mode, a missing car location, a denied location permission, and a watch with no GPS or compass each get their own message. The new permission is coarse location, requested on that screen. There is no background location.

## v0.14.0

### Upgrading

- Nothing to do. Install the new APK over the old one. **Unlock** appears under **When nearby** only while the car is known to be locked, and only after you hold to arm it.

### Added

- **Unlock in When nearby.** The same one-shot arm as frunk, trunk and lock. It is off until you hold to arm it, and it disarms itself when it runs or when the ten minutes run out. The confirmation and the home row say **Unlocks in Bluetooth range**. When it runs, the confirmation screen gives the same check and short buzz as the other commands, and a notification says the doors are unlocked. It stays on Bluetooth and does not wake the car. No new permission.

## v0.13.0

### Upgrading

- Nothing to do. Install the new APK over the old one. The charge limit and the charging current show up after the next reading from the car. Until then the controls show a dash.

### Added

- **Charge limit and charging current.** On the home screen, under the battery, you can set the charge limit and the charging current. The limit runs from 50% to 100% in steps of 5. The current runs from 5 A up to the maximum the car reports, and never above 48 A. Tapping + or − only changes the number on the watch. Hold the check to send it. Looking at the battery, or changing the number, does not wake the car. A sleeping car is woken only after that hold, over Bluetooth when the car is near and through the Fleet API otherwise.

## v0.12.0

### Upgrading

- Nothing to do. Install the new APK over the old one. Arm **When nearby** from anywhere: you no longer have to be next to the car the first time.

### Fixed

- **When nearby works away from the car.** Wear OS refuses "companion device" associations to apps other than its own, so arming away from the car always answered **First time: arm next to the car**, even after arming next to it. The watch now hands Android a Bluetooth scan filtered on the car's address for the ten minutes of the arm, and the app is woken when the car is seen. It also catches a car that was already in range when you armed.
- The companion device permission is gone from the manifest.

## v0.11.0

### Upgrading

- Nothing to do. Install the new APK over the old one. The car you already use stays paired and stays the active car, and you stay signed in. Pick another car under **Settings → Cars**.

### Added

- **More than one car.** After you sign in, the watch lists every car on the account and you choose the active one. Commands, the Tile and the complications follow that car. Each car keeps its own Bluetooth pairing. Switching shows the last stored reading and does not wake any car. See [More than one car](docs/multiple-cars.md).

## v0.10.1

### Changed

- The battery complication's **ring** shows only the percentage. The range overflowed it on most watch faces. While the car is charging, the ring still adds a lightning mark. The range stays in the long text slot.

## v0.10.0

### Upgrading

- Nothing to do. Install the new APK over the old one. The charge limit appears after the next reading from the car.

### Added

- **Charge limit and time to finish.** Home shows the charge limit under the battery, with a mark on the battery bar where the limit is. While the car is charging it adds the time the car expects to reach it, for example Limit 80% · ready at 15:40. The battery complication's long slot shows the same while charging: 62% → 80% · 250 km · ready at 15:40.
- The time is the car's estimate at the last reading, stored as a time of day, so it does not drift as the reading ages. Once it has passed, the watch stops showing it rather than claim the charge finished. Showing it never wakes the car.

## v0.9.0

### Upgrading

- Nothing to do. Install the new APK over the old one. To use the new complications, add them from the watch face editor.

### Added

- Five complications: **Closures** (frunk, trunk and windows: closed, or open with the screen reader naming which), and shortcuts for **Frunk**, **Trunk**, **Charge port** and **Charging**. Like the other shortcuts, a tap opens hold to confirm and sends nothing on its own. Showing them does not wake the car. See [Complications](docs/complications.md).

## v0.8.0

### Upgrading

- **Bluetooth mode only:** nothing to do. Install the new APK over the old one, as usual. The paired key, the car and your settings stay.
- **Fleet mode, already set up:** nothing to do either. The credentials already on the watch stay, and so does the sign-in.
- **Fleet mode, sending the credentials again** (new watch, after **Remove car**, a new Cloud key): use `setup/setup.sh` from this release. The app and the script must be of the same release:
    - The old script against the new app stops with `run-as: package not debuggable`. Update the repository (`git pull`) or download `setup.sh` from this release.
    - The new script against an older app stops with `Could not find provider`. Install this release on the watch first.
- `setup.sh push-watch` now waits for the watch to confirm the import and prints **segreti importati**, or the reason it failed. Then it opens the app on the watch.

### Security

- The published APK is **no longer debuggable**. Before, anyone with adb access to the watch could use `run-as` to read the app's private files, including the Fleet credentials and the Tesla sign-in tokens.
- Fleet credentials now reach the app through an entry point that only adb can use. An installed app can neither send credentials to it nor read them back. Before, `ImportSecretsActivity` could be started by any app on the watch. The credentials travel on stdin, never on a command line, and are not written to the watch's disk in the clear.

### Changed

- The APK is about half the size (7 MB → 3.8 MB): a debuggable build kept R8 from optimising the code.
