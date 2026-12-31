# Wear for Tesla

[![Release](https://img.shields.io/github/v/release/Giack/wear-for-tesla?label=release&color=black)](https://github.com/Giack/wear-for-tesla/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Wear%20OS%204%2B-111111)](https://giack.github.io/wear-for-tesla/install/)
[![Stack](https://img.shields.io/badge/Kotlin-Compose%20for%20Wear%20OS-7F52FF)](android/)
[![CI](https://github.com/Giack/wear-for-tesla/actions/workflows/ci.yml/badge.svg)](https://github.com/Giack/wear-for-tesla/actions/workflows/ci.yml)
[![Docs](https://img.shields.io/badge/docs-giack.github.io%2Fwear--for--tesla-black)](https://giack.github.io/wear-for-tesla/)

A free, open-source Wear OS app that shows your Tesla's state and sends it commands from your wrist. **Bluetooth mode** is the default: the watch talks to the car directly, with its own BLE key, and needs no Tesla account and no server. **Fleet mode** is optional remote control through a Developer app you register yourself.

<p align="center"><img src="docs/assets/tour.gif" width="240" alt="Tour of the watch app: home screen, Tile, hold to confirm, climate, a command armed for When nearby, battery complication"></p>

> **Not affiliated with Tesla, Inc. or Google LLC.** This is an independent project. Tesla, Model 3 and Model Y are trademarks of Tesla, Inc. Wear OS is a trademark of Google LLC. [Disclaimer](https://giack.github.io/wear-for-tesla/disclaimer/).

**[Download the latest APK](https://github.com/Giack/wear-for-tesla/releases/latest)** · [Install guide](https://giack.github.io/wear-for-tesla/install/) · [Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Giack/wear-for-tesla)

The download is the signed Wear OS package from the latest GitHub Release (`wear-for-tesla-<version>.apk`). Obtainium, on an Android phone, tracks that release so you hear about updates; it does not put the app on the watch. The [install guide](https://giack.github.io/wear-for-tesla/install/) is the three steps for a Galaxy Watch or a Pixel Watch.

## On the watch

<table>
  <tr>
    <td align="center" width="20%"><img src="docs/assets/screens/home-model-y.png" width="132" alt="Home screen: Model Y in red, locked, 78% battery"><br><sub>Home</sub></td>
    <td align="center" width="20%"><img src="docs/assets/screens/tile.png" width="132" alt="Tile with battery, range and four quick actions"><br><sub>Tile</sub></td>
    <td align="center" width="20%"><img src="docs/assets/screens/confirm.png" width="132" alt="Hold to confirm: Turn climate on, state from 1 min ago"><br><sub>Hold to confirm</sub></td>
    <td align="center" width="20%"><img src="docs/assets/screens/climate.png" width="132" alt="Winter climate card with max defrost, heated wheel and front seat heat"><br><sub>Winter</sub></td>
    <td align="center" width="20%"><img src="docs/assets/screens/actions.png" width="132" alt="Command buttons for lock, frunk and trunk"><br><sub>Commands</sub></td>
  </tr>
</table>

Lock, climate, sentry, frunk, trunk, charge port, start and stop charging, the charge limit, the charging current, windows, lights, horn, unlatch the driver door, and winter climate (max defrost, heated seats and wheel, Dog and Camp). A microphone button on Home, or **Voice** on the Tile, starts Wear OS speech recognition with no `RECORD_AUDIO` permission. English and Italian phrases such as **Lock**, **Blocca**, **Open frunk** and **Apri bagagliaio** go to the active car. Spoken unlock, frunk and trunk still need hold to confirm. Deep links such as `wearfortesla://command/lock` let Bixby Routines or Tasker send the same actions. See [Voice commands](https://giack.github.io/wear-for-tesla/voice/). The Climate card also has winter controls: Max Defrost, heated steering wheel, front seat heat (off / 1 / 2 / 3, or auto when the car reports it) and Climate Keeper (Off, Keep, Dog, Camp). Opening Climate never wakes the car. The charge limit runs from 50% to 100% in steps of 5, and the charging current from 5 A up to the car's maximum, never above 48 A. Tapping + or − only changes the number on the watch. Hold the check to send it. Looking at the battery, or changing the number, does not wake the car. Every command from the app or the Tile defaults to **hold to confirm** and shows how old the known state is. **Settings → Command confirmation** can set frunk, trunk, lock, lights, horn, charge port, climate on/off and sentry to **Single tap**. Unlock and the driver door always need the hold. After an upgrade every command stays on Hold until you change it. Spoken unlock, frunk and trunk still use that hold. See [Settings and command safety](https://giack.github.io/wear-for-tesla/settings/). The Tile shows up to four of those commands, in an order you set under **Settings → Tile commands**. Until you change it, the Tile keeps lock, climate, frunk and the charge port. The home screen shows how the watch last reached the car: Bluetooth, Online, Asleep or Offline. Watch-face complications show the car battery as a percentage only, the same connection status, climate and lock, plus shortcuts for lock, climate and Sentry. A shortcut asks for confirmation and does not send the command on its own, unless that command is set to Single tap. Unlock always holds. Sentry and charging go over Bluetooth when the car is near. Unlatching the driver door needs Fleet mode: the Bluetooth key is a driver key, and the car refuses that command for the role. The Tile marks that command. Showing the Tile or a complication never wakes the car. The app never wakes the car just to read it. In Fleet mode the watch lists every car on the account and you pick the active one under **Settings → Cars**; commands, the Tile and the complications follow that car, and switching does not wake any car. **When nearby** arms one command (open frunk, open or close trunk, lock, or unlock while the car is known locked) to be sent over Bluetooth only, once, the next time the car is in range within ten minutes. Unlock warns that it unlocks in Bluetooth range. It is off until you arm it, disarms itself when it runs or the ten minutes run out, and cancels in one tap. **Find my car**, in Fleet mode, shows an arrow and the distance to the parked car from the last known position. It uses the watch GPS and compass only while that screen is open, does not send your position anywhere, and does not wake the car unless you tap **Refresh**.

## Why the watch has its own BLE key

The car accepts a **Cloud key** (the key of a Developer app, approved through `tesla.com/_ak`) only for commands that arrive through the Fleet API. The same key over Bluetooth is rejected with `MESSAGEFAULT_ERROR_INSUFFICIENT_PRIVILEGES`. It was not added with the driver role.

Bluetooth commands go through VCSEC. The watch asks the car to add its **BLE key** with `ROLE_DRIVER`, and you confirm that request with the **Keycard** on the centre console. Nothing prompts in the Tesla phone app. The private key is created in the Android Keystore and never leaves the watch. Fleet mode does not change this: even with a Cloud key on the watch, Bluetooth still uses the BLE key ([ADR-0001](design/adr/0001-bluetooth-mode-default-own-developer-app.md)).

## Bluetooth mode and Fleet mode

| | Bluetooth mode | Fleet mode |
|---|---|---|
| What it is | The default. The watch and the car, nothing else | Optional remote access through your own Developer app |
| Near the car | State and commands over Bluetooth | Bluetooth first, Fleet API only when the car is out of range |
| From anywhere | | State and commands |
| Account | Not needed | Your Tesla account, and a Developer app you register |
| Server run by this project | None | None. Calls go to Tesla, with your credentials |
| Cost | Free | Tesla's Fleet API prices. The app's budget defaults to $10 a month, the same as Tesla's monthly developer credit |
| Key | BLE key in the Android Keystore | That BLE key, plus the Cloud key for the Fleet API |

The guide is at **[giack.github.io/wear-for-tesla](https://giack.github.io/wear-for-tesla/)**:

- [Install the app](https://giack.github.io/wear-for-tesla/install/) on a Wear OS watch
- [Free alternatives](https://giack.github.io/wear-for-tesla/alternatives/): Tessie, Teswear and Voltdeck, for a free Tesla app on Wear OS and Galaxy Watch
- [Bluetooth mode](https://giack.github.io/wear-for-tesla/bluetooth-mode/): pair the watch with the Keycard
- [Tile](https://giack.github.io/wear-for-tesla/tile/): choose up to four commands and their order
- [Settings and command safety](https://giack.github.io/wear-for-tesla/settings/): Hold to confirm, or Single tap for selected commands
- [Voice commands](https://giack.github.io/wear-for-tesla/voice/): speech on the watch, English and Italian phrases, deep links for shortcuts
- [Fleet mode](https://giack.github.io/wear-for-tesla/fleet-mode/): remote control with your own Developer app
- [More than one car](https://giack.github.io/wear-for-tesla/multiple-cars/): pick the active car; pairing and sign-in stay when you upgrade
- [Fleet API budget](https://giack.github.io/wear-for-tesla/budget/)
- [Troubleshooting](https://giack.github.io/wear-for-tesla/troubleshooting/)
- [Privacy](https://giack.github.io/wear-for-tesla/privacy/): keys, tokens and the VIN stay on the watch

## Public build and Personal build

The repository publishes the **Public build**, application id `io.github.giack.wearfortesla`. Its car images are project-owned Car renders from [`design/car-model`](design/car-model/README.md), tinted with the paint colour. There is no Tesla logo and no Official render.

The **Personal build** (`dev.giack.teslawear`) is the maintainer's own install. Tesla-owned material stays in git-ignored sources and is never built in CI. The two application ids can be installed side by side, each with its own BLE key. See [ADR-0002](design/adr/0002-tesla-material-only-in-personal-build.md).

## Building

```sh
cd android
./gradlew :wear:assemblePublicRelease   # APK in wear/build/outputs/apk/public/release/
./gradlew test                          # JVM tests
```

CI runs `./gradlew test :wear:lintPublicRelease :wear:assemblePublicRelease`.

The site is [MkDocs Material](https://squidfunk.github.io/mkdocs-material/), built from `docs/`. Guide pages use the Material theme. The homepage is a custom template (`overrides/partials/landing.html`) with a vanilla-JS watch demo (`docs/javascripts/watch.js`):

```sh
pip install -r requirements-site.txt
mkdocs build --strict
```

Design notes and decision records are in `design/`. Vocabulary for the project is in [GLOSSARY.md](GLOSSARY.md).

## Contributing

Pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first: it is the short path for a new language (`values-xx/strings.xml`) and for a new car model (the project's own pipeline only; Tesla assets are forbidden).

Looking for somewhere to start? Browse the [good first issues](https://github.com/Giack/wear-for-tesla/labels/good%20first%20issue), or add a language with the [How to translate](https://giack.github.io/wear-for-tesla/translating/) guide.

Changes reach `main` only through reviewed pull requests. Report security problems privately ([SECURITY.md](SECURITY.md)).

## Contributors

<!-- contributors:start -->
- [@SantiagoAgudelo369](https://github.com/SantiagoAgudelo369) · 1
- [@Giack](https://github.com/Giack) · 35
<!-- contributors:end -->

Live list, regenerated from the GitHub contributors API (bots left out): [Contributors](https://giack.github.io/wear-for-tesla/contributors/).

## Privacy and licence

Nothing is sent to the project: see [PRIVACY.md](PRIVACY.md). Licensed under the [Apache License 2.0](LICENSE).
