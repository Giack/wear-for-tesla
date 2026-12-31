# Voice commands and shortcuts

The watch can take a spoken command, or a documented deep link, without the Play Store and without a microphone permission. Speech recognition is the Wear OS system screen (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`). The app never asks for `RECORD_AUDIO`.

Opening the voice screen, or hearing a phrase it does not know, never wakes the car and never sends a command.

## On the watch

**Home** has a microphone button. One tap starts system speech recognition.

**Settings → Tile commands** can put **Voice** on the Tile, in one of the four slots. A tap opens the same speech screen. If the watch has no speech recognizer, the screen says so and sends nothing.

Spoken unlock, open frunk and open trunk still need **hold to confirm**. A misheard word cannot open the car, even if Frunk or Trunk is set to Single tap on the Tile. Lock, climate, max defrost, the charge port, flash and horn run after recognition, with a check and a short buzz.

Commands go to the **active car**, over Bluetooth when the car is near and over Fleet mode when it is not.

## Phrases

English and Italian. Case, accents, punctuation and polite words such as *please* or *per favore* are ignored.

| Action | English | Italiano |
|---|---|---|
| Lock | Lock, lock the car | Blocca, chiudi auto |
| Unlock | Unlock, unlock the car | Sblocca, apri auto |
| Open frunk | Open frunk, frunk | Apri frunk, cofano anteriore |
| Open trunk | Open trunk, trunk | Apri bagagliaio, baule |
| Climate on | Start climate, climate on | Accendi clima |
| Climate off | Stop climate, climate off | Spegni clima |
| Max defrost | Max defrost, defrost | Sbrina |
| Open charge port | Open charge port | Apri sportello ricarica, porta di ricarica |
| Close charge port | Close charge port | Chiudi sportello ricarica, chiudi porta di ricarica |
| Flash lights | Flash lights | Lampeggia |
| Honk | Honk horn, horn | Clacson, suona |

A bare *open* or *apri*, or two commands in one sentence, is rejected. The screen shows example phrases and sends nothing.

## Deep links and shortcuts

These URIs are stable. Automations on a Galaxy Watch or Wear OS (Bixby Routines, Tasker, system shortcuts) can open them. Unlock always asks for the hold. Frunk and trunk follow **Settings → Command confirmation**: Hold by default, or Single tap if you chose that.

| URI | What it does |
|---|---|
| `wearfortesla://voice` | Start speech recognition |
| `wearfortesla://command/lock` | Lock |
| `wearfortesla://command/unlock` | Unlock, after hold to confirm |
| `wearfortesla://command/frunk` | Open frunk, after hold to confirm unless Single tap is set |
| `wearfortesla://command/trunk` | Open trunk, after hold to confirm unless Single tap is set |
| `wearfortesla://command/climate-on` | Start climate |
| `wearfortesla://command/climate-off` | Stop climate |
| `wearfortesla://command/defrost` | Max defrost on |
| `wearfortesla://command/defrost-off` | Max defrost off |
| `wearfortesla://command/charge-port-open` | Open charge port |
| `wearfortesla://command/charge-port-close` | Close charge port |
| `wearfortesla://command/flash` | Flash lights |
| `wearfortesla://command/honk` | Honk |

Explicit intent actions, for tools that prefer actions over URIs:

- `dev.giack.teslawear.action.VOICE`
- `dev.giack.teslawear.action.COMMAND` with string extra `command` set to the path segment (`lock`, `unlock`, `frunk`, …)

The public package is `io.github.giack.wearfortesla`. Static shortcuts for Voice, Lock, Unlock, Frunk and Trunk are published with the app. Unlock always holds. Frunk and Trunk follow the confirmation setting.

Example with `adb`:

```sh
adb shell am start -a android.intent.action.VIEW -d 'wearfortesla://command/lock'
```
