---
description: Control your Tesla from a Wear OS watch. Try the interactive demo, then download the APK. Bluetooth by default, Fleet mode optional.
hide:
  - navigation
  - toc
---

<!-- The visible homepage is overrides/partials/landing.html, with the watch demo in
     docs/javascripts/watch.js. This page is what search indexes. -->

Wear for Tesla shows a car's state and sends commands from a Wear OS watch. Home shows whether the car was last reached over Bluetooth, online through Fleet, asleep, or offline. Bluetooth mode is the default: the watch talks to the car directly, with its own BLE key, and needs no Tesla account. The project runs no server in between. Fleet mode is optional remote control through a Developer app you register yourself. In Fleet mode, Find my car points to the parked car from the last known position and does not wake the car unless you tap Refresh.

The homepage demo is a simulated car. Hold a command until the ring fills: lock, frunk, trunk and the charge port. Drag the car sideways to switch between the two cars, set the climate, try winter controls (defrost, heated seats and wheel, Dog and Camp), and arm a command for when the car is nearby, including unlock while that car is locked.

While the car is charging, the watch shows controls under the battery to set the charge limit and the charging current. The limit runs from 50% to 100% in steps of 5. The current runs from 5 A up to the maximum the car reports, and never above 48 A. Tapping + or − only changes the number. Hold the check to send it. Looking at the battery, or changing the number, does not wake the car.

[Download the latest APK](https://github.com/Giack/wear-for-tesla/releases/latest) · [Source on GitHub](https://github.com/Giack/wear-for-tesla)

[Install the app](install.md) · [Bluetooth mode](bluetooth-mode.md) · [When nearby](nearby.md) · [Tile](tile.md) · [Settings and command safety](settings.md) · [Voice commands](voice.md) · [Complications](complications.md) · [Fleet mode](fleet-mode.md) · [More than one car](multiple-cars.md) · [Fleet API budget](budget.md) · [Troubleshooting](troubleshooting.md) · [Privacy](privacy.md) · [Contributors](contributors.md) · [How to translate](translating.md) · [Free alternatives](alternatives.md) · [NFC Keycard study](adr-0003-nfc-keycard.md) · [Companion app study](adr/0004-companion-app.md) · [Disclaimer](disclaimer.md)
