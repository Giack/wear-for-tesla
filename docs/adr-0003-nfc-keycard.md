# ADR-0003: The watch as an NFC Keycard

**Verdict: feasible with limits.**

A Wear OS watch can act as a Keycard, tapping the driver's door pillar while the watch is unlocked, on watches that expose NFC host card emulation (HCE) to third-party apps. The watch would answer the car's reader with its own P-256 key, kept in the Android Keystore, and the car would enrol that key the way it enrols a Keycard. This sits beside the BLE key. It does not use the Fleet API, and the app does not do it yet. No prototype was built for this study. A later prototype stays on its own branch and is not merged. A test on a car needs the maintainer's vehicle and is a separate request.

This page is the study for [issue 69](https://github.com/Giack/wear-for-tesla/issues/69). It is a decision record, not a user guide.

## Which watches expose HCE

HCE is an Android platform API. Since Android 4.4, an app extends `HostApduService` and the NFC controller routes ISO-DEP (ISO/IEC 14443-4) traffic to the app, on top of NFC-A (ISO/IEC 14443-3 Type A). Type B is optional. The service receives ISO/IEC 7816-4 APDUs. The device must advertise `PackageManager.FEATURE_NFC_HOST_CARD_EMULATION` (`android.hardware.nfc.hce`). ([Host-based card emulation](https://developer.android.com/develop/connectivity/nfc/hce), [HostApduService](https://developer.android.com/reference/android/nfc/cardemulation/HostApduService))

That API is old enough to be on every Wear OS version these watches run. This app's `minSdk` is 33 and its `targetSdk` is 36. ([wear/build.gradle.kts](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/build.gradle.kts)) Pixel Watch 3 launched on Wear OS 5, which is Android 14, and Google's March 2025 update takes Pixel Watch 1, 2 and 3 to Wear OS 5.1. ([Wear OS 5](https://android-developers.googleblog.com/2024/08/create-exceptional-experiences-pixel-new-watches-and-foldables.html), [March 2025 update](https://support.google.com/googlepixelwatch/thread/328790190/google-pixel-watch-update-march-2025?hl=en), [Wear OS 5.1 is Android 15](https://9to5google.com/2025/03/04/pixel-watch-wear-os-5-1/)) Galaxy Watch 4 is listed as Wear OS 4 and upgradable to Wear OS 6; Galaxy Watch 7 as Wear OS 5 and up to Wear OS 6. ([GSMArena comparison](https://www.gsmarena.com/compare.php3?idPhone1=13128&idPhone2=11045)) The version is not the gate. The feature flag is.

Google's position is that a watch is not required to support both tag reading and HCE. Payments need HCE, which is a different feature from `android.hardware.nfc` (the reader). Manufacturers choose. In February 2023 a Google engineer closed the tag-reading request as intended behaviour and posted this `pm list features` dump from a Pixel Watch, adding that a Samsung Galaxy Watch is similar:

```
android.hardware.nfc.any
android.hardware.nfc.ese
android.hardware.nfc.hce
android.hardware.nfc.hcef
android.hardware.nfc.uicc
```

`android.hardware.nfc` was absent. ([Issue 213599626](https://issuetracker.google.com/issues/213599626)) A Pixel Watch 2 owner published a dump in March 2024 with `nfc.any`, `nfc.ese`, `nfc.hce` and `nfc.hcef`. ([Home Assistant thread](https://community.home-assistant.io/t/smart-watches-to-trigger-automations-using-nfc-tags/472454?page=2)) A third-party index of the Play Console feature manifest for the Galaxy Watch Ultra (device code `projectx2bl`, API 34) lists the same HCE set: `nfc.any`, `nfc.ese`, `nfc.hce`, `nfc.hcef`. ([Soft9](https://soft9.us/devices/samsung/projectx2bl))

`hce` is the ISO-DEP host path this feature needs. `hcef` is host card emulation for NFC-F, which the Keycard protocol does not use. ([FEATURE_NFC_HOST_CARD_EMULATION_NFCF](https://developer.android.com/reference/android/content/pm/PackageManager#FEATURE_NFC_HOST_CARD_EMULATION_NFCF)) `ese` and `uicc` are secure elements. Android routes those by AID and does not give an app an API to talk to the secure element or to install an applet on it. ([HCE overview, secure element and AID routing](https://developer.android.com/develop/connectivity/nfc/hce)) A Java Card applet such as [GaussKeyCard](https://github.com/darconeous/gauss-key-card) therefore cannot be loaded onto the watch's element. HCE on the host CPU is the path a third-party app can actually ship.

Samsung documents NFC payments on this whole range. Galaxy Watch 7 and the Watch 6 series support Samsung Wallet; Galaxy Watch 4 and Watch 5 support Samsung Pay. Samsung also describes the NFC antenna on the Watch 6, Watch 5 and Watch 4 series. ([Samsung Wallet FAQ](https://www.samsung.com/us/apps/samsung-wallet/faq/), [Samsung Pay on Watch](https://www.samsung.com/sg/samsung-pay/)) GSMArena lists NFC as present on Galaxy Watch 4 and Galaxy Watch 7. Payments are what Google says HCE is for, so these models are expected to expose `android.hardware.nfc.hce`. This study did not find an `adb` dump for Galaxy Watch 4, 5 or 7, or for Pixel Watch 3. The app has to check the feature at runtime on those watches.

One public Wear OS app, [TeslaWearKey](https://github.com/pccr10001/TeslaWearKey), says it emulates a Keycard and reports tests on a Pixel Watch 2 (Android 15, Wear OS 5.1), a Galaxy Watch 6 Classic (Android 14, Wear OS 5.0, build BXK1) and a Galaxy Watch 6 (Android 14, Wear OS 5.0, build BYD1). Its manifest registers a `HostApduService` for `android.hardware.nfc.hce`. That is the author's report. This project has not reproduced it on a watch or a car.

Any other Wear OS watch works only when the same feature flag is present. Watches with no NFC radio are out. Declaring `android.hardware.nfc` (the reader feature) as required would hide the app from the watches above, because they do not advertise it.

### Routing, lock screen, and AID registration

Android groups AIDs into categories. `CATEGORY_PAYMENT` has a single active handler, the default wallet (the Wallet role on Android 15 and higher). `CATEGORY_OTHER` can stay active without that role. ([HCE overview, AID groups](https://developer.android.com/develop/connectivity/nfc/hce)) The Keycard AID is not a payment AID. The service would register it as `other`. The user would not have to set this app as the wallet. An OEM can still fail to route a non-payment AID to the host; the watches where a third-party app reports a working tap are the ones where that routing has been claimed, not a guarantee for every model.

The car speaks NFC-A only, and it sends the authenticate command (86 bytes) in one frame. The published protocol notes say the card must accept that frame, which means an FSCI of at least 6 (96 bytes). Android requires an HCE controller's FSCI to be between 0 and 8, and notes that payment-oriented devices use 2 through 8. That range includes values below 6, so "it can pay" does not by itself prove the frame fits. ([Protocol notes](https://gist.github.com/darconeous/2cd2de11148e3a75685940158bddf933), [HCE protocol parameters](https://developer.android.com/develop/connectivity/nfc/hce)) This has to be confirmed per watch. The same notes say the car ignores the card's UID on the firmware they retested, and identifies the credential by the public key it reads from the card. Android HCE presents a fresh random UID on every tap, so that firmware behaviour is what makes a watch workable. ([HCE protocol parameters](https://developer.android.com/develop/connectivity/nfc/hce))

Screen and lock depend on the Android version, and this app targets API 36:

- Android 10 and higher: while Secure NFC is on, host and off-host card emulation are unavailable with the screen off. With Secure NFC on, HCE also does not run from the lock screen, whatever `requireDeviceUnlock` says.
- Apps that target Android 12 or higher can opt into screen-off payments with `requireDeviceScreenOn="false"`. Leaving it unset keeps the screen-on requirement.
- `requireDeviceUnlock="true"` makes Android ask for an unlock, then a second tap.
- Android 15 and higher: if the default wallet turns on Observe mode, that wallet decides whether a tap proceeds while the screen is off or the device is locked.

([HCE overview, screen off and lock-screen behavior](https://developer.android.com/develop/connectivity/nfc/hce))

The behaviour this study would ship is: the watch is unlocked and the screen is on. That matches the goal in the issue. [Tessie 15.10](https://www.tessie.com/announcements/whats-new-in-15-10) says the same thing in public: the watch must be unlocked. TeslaWearKey's manifest sets `requireDeviceUnlock="false"` and `requireDeviceScreenOn="false"`, and its README still says the app has to be in the foreground or standby stops NFC. The platform is willing to start an HCE service in the background when a reader selects its AID. Wear OS standby may still kill it. Whether a tap works with the app closed is a car-and-watch test, not something this study can close.

## How the Keycard protocol works

The useful public description is Robert Quattlebaum's protocol notes (last updated 3 February 2020), written up from pairing and authentication traces and from probing cards. The same notes are what [GaussKeyCard](https://github.com/darconeous/gauss-key-card) implements, as a Java Card applet for a programmable card. ([Protocol notes](https://gist.github.com/darconeous/2cd2de11148e3a75685940158bddf933))

The notes describe a NIST P-256 (`secp256r1`) challenge-response. The car and the card run Elliptic-curve Diffie–Hellman. The car asks the card for its public key when pairing, then runs a test authentication. On the firmware the notes call recent, the car also fetches that public key before the challenge and identifies the credential from it. An attestation certificate exists on the card and, on the vehicles observed in 2020, the car did not check it. The phone key of that period had no attestation certificate. The UID was ignored.

The car selects an application by AID. The notes give `7465736c614c6f676963` (`teslaLogic`) as the AID the car uses to pair and authenticate a Keycard, and `f465736c614c6f676963` as the AID it tries first (the phone-key AID, with the proprietary `F` nibble). The command set the notes mark as enough to pair and authenticate is: select that AID, read the P-256 public key, accept an authentication challenge carrying the vehicle public key and a 16-byte challenge, and report a form factor. The challenge response is AES, with a 128-bit key taken from SHA-1 of the shared secret's X coordinate. The car is NFC-A only.

A 2025 write-up of an NFC relay against a Model Y still shows the reader selecting an AID, sending a cryptographic challenge, and the card asking for more time (a waiting-time extension) while it computes the response. ([IOActive, NFC relay on a Model Y](https://www.ioactive.com/wp-content/uploads/2025/05/NFC-relay-TESLA_JRodriguez.pdf)) A 2023 paper recorded the same kind of exchange on a Model 3. ([NDSS 2023](https://www.ndss-symposium.org/wp-content/uploads/2023/02/ndss2023_f82_paper.pdf)) Those papers are cited here for the shape of the exchange and for the relay risk below. They are not a procedure.

### Can a phone or a watch HCE app implement it

Yes, with the limits above. `HostApduService` is how an app receives those APDUs, and Android HCE is NFC-A ISO-DEP, which is the technology the notes say the car accepts. P-256 ECDH is already what the BLE key does inside the Android Keystore: `KeystoreEcdhKey` generates a `secp256r1` key with `PURPOSE_AGREE_KEY` and returns the shared secret to the process. ([KeystoreEcdhKey](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/KeystoreEcdhKey.kt)) The Keycard response needs that shared secret so the app can derive the AES key. The private scalar stays in the keystore; the shared secret does not. That is the same split the BLE key already has.

Tesla's own 2017–2023 Model 3 owner's manual tells the owner that some NFC phones can lock and unlock like a Keycard: pair the Tesla app, enable NFC on the phone, hold the phone to the driver's door pillar. ([Owner's manual, Keys](https://www.tesla.com/ownersmanual/2017_2023_model3/en_us/GUID-E004FAB7-1C71-448F-9492-CACF301304D2.html)) The 2020 notes treat that phone key as the same protocol family and say its UID may be fixed `01020304` or a random UID starting with `08`, which is the random-UID pattern HCE uses. The manual does not say whether the current Tesla app uses HCE or a secure element. It does say a phone can perform the pillar tap.

Tessie's public notes for release 15.10, posted on their announcements page and listed there under 21 April 2026, say a Wear OS watch can act as a keycard: swipe the unlocked watch on the driver's door pillar, which requires their Watch Key and an NFC-capable watch, on Model 3, Model Y, Cybertruck and 2021 and later Model S and Model X. A separate bullet says Phone Key and Watch Key can now be paired wirelessly without a Keycard. ([What's new in 15.10](https://www.tessie.com/announcements/whats-new-in-15-10), [announcements index](https://www.tessie.com/announcements)) Tessie does not publish the AID, the crypto, or whether the watch speaks to the car itself. The public claim is that a commercial Wear OS app ships the pillar tap, on an unlocked watch, for those cars.

TeslaWearKey is the public source that shows the shape of a third-party watch app: `android.permission.NFC`, `android.hardware.nfc.hce` not required, a `HostApduService` guarded by `BIND_NFC_SERVICE`, and an AID group in category `other` listing both AIDs from the protocol notes. The service uses the Android Keystore. The project is GPL-3. This repository is Apache-2.0, so that code is not imported here. GaussKeyCard is Apache-2.0 and is a Java Card applet, so it does not run as an Android HCE service either.

Two timing limits remain. The real card asks the reader for more time because the cryptography is slow. Android's HCE frame-waiting time is capped (FWI at most 8, and at most 7 on the payment-oriented set). ([HCE protocol parameters](https://developer.android.com/develop/connectivity/nfc/hce)) A Keystore operation that overruns that window fails the tap. TeslaWearKey's report is evidence that a Keystore response can be fast enough on the watches they name, when the app is active. StrongBox is slower than the TEE (see below) and should not be assumed until a watch is timed. The protocol notes are from February 2020. The 2025 relay write-up shows the select-and-challenge shape still in use, and a car test is still required before calling a given firmware done.

## How the key would be enrolled

A Keycard is enrolled on the car, not in the Tesla phone app. Tesla's current support page: Controls, then Locks, then Keys, then Add Key; scan the new card on the reader; scan a Keycard or key fob that is already paired. On Model 3 and Model Y the reader is on the centre console behind the cup holders. On Model S, Model X and Cybertruck it is at the top of the left phone charger, against the centre divider. ([Tesla Vehicle Keys](https://www.tesla.com/support/tesla-vehicle-keys)) The Model 3 service manual adds that the car holds 19 keys, that the new card is removed once it is recognised, and that the new card should then be checked on the driver's B-pillar and on the console reader that authenticates driving. ([Key Card, remove and replace](https://service.tesla.com/docs/Model3/ServiceManual/2024/en-us/GUID-264ECF2D-F525-460B-BFED-990E4CE97A56.html))

That is the enrolment an HCE watch would use. The watch answers the console reader as the new card, the car reads the public key and runs the test authentication described in the protocol notes, and the owner confirms with the Keycard they already have. TeslaWearKey's usage line is the same: use an existing key card to load the watch into the vehicle.

The other public path is the BLE whitelist, which this app already speaks. `KeyEnrollment.requestAddKey` sends Tesla's `add-key-request`: role `ROLE_DRIVER`, form factor `KEY_FORM_FACTOR_ANDROID_DEVICE`, signature type `SIGNATURE_TYPE_PRESENT_KEY`. The car does not answer over Bluetooth. The owner taps the Keycard on the centre console and confirms on the car's screen. ([KeyEnrollment](https://github.com/Giack/wear-for-tesla/blob/main/android/protocol/src/main/kotlin/dev/giack/teslawear/protocol/KeyEnrollment.kt), [Bluetooth mode](bluetooth-mode.md)) Tesla's vehicle-command v0.4.1 documents the same request, and the form factors it accepts include `KEY_FORM_FACTOR_NFC_CARD` as well as the Android, iOS and cloud form factors. `SendAddKeyRequest` returns `ErrRequiresBLE` when the connection is the Fleet API. ([security.go in v0.4.1](https://github.com/teslamotors/vehicle-command/blob/v0.4.1/pkg/vehicle/security.go), [vcsec.proto](https://github.com/teslamotors/vehicle-command/blob/main/pkg/protocol/protobuf/vcsec.proto)) Their protocol notes say a pairing request leaves VCSEC in `OPERATIONSTATUS_WAIT` until the Keycard is tapped. ([vehicle-command protocol](https://github.com/teslamotors/vehicle-command/blob/main/pkg/protocol/protocol.md))

A BLE `add-key-request` for a second public key, with form factor `KEY_FORM_FACTOR_NFC_CARD`, would put that key on the whitelist and still needs the Keycard tap. It does not by itself prove the pillar will run the card protocol against the watch. The car's Add Key screen does, because the watch has to answer the reader during enrolment. That screen is the enrolment to build. The BLE request is a fallback that reuses the pairing this app already has, if a car test shows the pillar only checks the whitelist.

The owner's manual allows 19 keys in total, and at most three simultaneous connections among phone keys, key fobs and watch keys. Removing a key is the trash icon on that list, confirmed by scanning an authenticated key. The car keeps at least one Keycard or key fob; the last one cannot be deleted. ([Owner's manual, Managing Keys](https://www.tesla.com/ownersmanual/2017_2023_model3/en_us/GUID-E004FAB7-1C71-448F-9492-CACF301304D2.html))

### How this fits the BLE key

The BLE key stays. It is the key the watch uses for commands and for state when the car is near. The NFC key is a second key pair and a second slot in the car's list of 19. A Keycard does not walk-away lock or unlock; a phone key does. ([Owner's manual](https://www.tesla.com/ownersmanual/2017_2023_model3/en_us/GUID-E004FAB7-1C71-448F-9492-CACF301304D2.html)) The pillar tap is the Keycard behaviour. Climate, lock from the tile, and the rest of the command set stay on the BLE key.

The Cloud key is a third thing. It is enrolled through the owner's Developer app and the Fleet API, and this project already records that it cannot command the car over Bluetooth. ([ADR-0001](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0001-bluetooth-mode-default-own-developer-app.md)) vehicle-command will not send the Keycard-confirmed add-key request over a Fleet API connection. Fleet mode does not enrol the NFC key and does not answer the pillar.

The physical Keycard stays too. Enrolment and revocation both ask for an already-authenticated card, and the car will not delete the last one.

## Where the private key lives

The NFC private key would be a new Android Keystore entry, separate from the alias `ble_key`, generated on the watch as `secp256r1` with `PURPOSE_AGREE_KEY`. The BLE key is already created that way, and `KeystoreEcdhKey.delete` already shows the removal call (`deleteEntry`). The private key is not exported. Keystore operations run in a system process; if the hardware supports the algorithm, the material stays inside the TEE or a secure element. ([Android Keystore](https://developer.android.com/privacy-and-security/keystore))

StrongBox (a secure element of its own, distinct from the NFC element's applet slot) is optional. The app checks `FEATURE_STRONGBOX_KEYSTORE` and opts in with `setIsStrongBoxBacked(true)`. StrongBox supports ECDH P-256, and it also supports key attestation. Android's own guidance is that StrongBox is slower and tighter on concurrent operations. ([Android Keystore, StrongBox](https://developer.android.com/privacy-and-security/keystore)) This study did not find a feature dump of StrongBox for these watches. The implementation would try it only after a tap on that watch succeeds inside the reader's waiting time, and otherwise keep the key in the TEE.

`setUnlockedDeviceRequired(true)` restricts use of the private key to while the device is unlocked. Public-key export is still allowed when locked. On Android 12 through 14 that flag has documented bugs (generation fails when there is no secure lock screen; removing the lock screen deletes the keys; some biometrics do not re-authorise the key). Those bugs are fixed in Android 15. ([setUnlockedDeviceRequired](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder#setUnlockedDeviceRequired(boolean))) Pixel Watch 1–3 on the March 2025 Wear OS 5.1 update are in the fixed set. A Galaxy Watch that is still on Android 14 is not. The HCE attribute `requireDeviceUnlock="true"` is the control that applies on both. `setUserAuthenticationRequired(true)` would demand a fresh biometric or PIN for each use, which is the wrong constraint inside an NFC frame.

Attestation proves to a server we run that the key sits in hardware and that the certificate chains to Google's attestation root, with `attestationSecurityLevel` of TrustedEnvironment or StrongBox, and that the chain is not revoked. Verification belongs on a different machine than the watch. ([Key attestation](https://developer.android.com/privacy-and-security/security-key-attestation)) The car does not do that check, on the vehicles described in the 2020 notes. Attestation would be for our own diagnostics. It does not make the car trust the key.

### Revocation

Deleting the key on the watch, or uninstalling the app, stops the watch from answering. Uninstall clears that app's keystore namespace: `clearNamespace` "mainly gets called when an app gets removed". ([IKeystoreMaintenance](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/security/maintenance/IKeystoreMaintenance.java), [AppDataHelper.clearKeystoreData](https://android.googlesource.com/platform/frameworks/base/+/50ebacbcc8c612997537bea67a181ee29e16b64d/services/core/java/com/android/server/pm/AppDataHelper.java)) A factory reset of the keystore makes rollback-resistant keys permanently unusable. ([deleteAllKeys](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/security/maintenance/IKeystoreMaintenance.java)) None of that removes the public key from the car. The car keeps accepting the key until someone deletes it under Controls, then Locks, with the trash icon, confirmed by another authenticated key. A lost watch is revoked on the car, with the Keycard or another key that is still enrolled. [Bluetooth mode](bluetooth-mode.md) already says the same thing for the BLE key: Remove car deletes it on the watch, and the car's list is a separate step.

## Permissions and manifest

The user grants no new runtime permission. `android.permission.NFC` is protection level `normal`, granted at install. ([Manifest.permission.NFC](https://developer.android.com/reference/android/Manifest.permission#NFC))

The manifest additions would be:

- `uses-permission` for `android.permission.NFC`.
- `uses-feature` for `android.hardware.nfc.hce` with `android:required="false"`, so a watch without HCE still installs the app and the feature hides itself after a runtime check.
- No required `android.hardware.nfc`. These watches do not advertise the reader feature, and requiring it would filter the app out.
- A `service` with `android:exported="true"` and `android:permission="android.permission.BIND_NFC_SERVICE"`. That permission is protection level `signature`. The app does not request it. Requiring it on the service means only the system can bind. ([BIND_NFC_SERVICE](https://developer.android.com/reference/android/Manifest.permission#BIND_NFC_SERVICE))
- An intent filter for `android.nfc.cardemulation.action.HOST_APDU_SERVICE`.
- Service metadata `android.nfc.cardemulation.host_apdu_service` pointing at an XML resource.
- That XML sets `android:requireDeviceUnlock="true"`, leaves the screen-on requirement in place, and contains one `aid-group` with `android:category="other"` and AID filters for `7465736C614C6F676963` and `F465736C614C6F676963`.

`NFC_PREFERRED_PAYMENT_INFO` and the payment-wallet role are not used. Existing Bluetooth permissions stay as they are for the BLE key.

## Security risks

The keystore keeps the private key from being copied out. While the watch is unlocked, the HCE service can still ask the keystore to use the key. Anything that can run as this app during an unlocked session can produce a valid tap. A separate alias keeps that use on the NFC key. The HCE service would not be given the BLE key's alias.

A relay of the NFC conversation can unlock a Tesla. The IOActive and NDSS papers above demonstrate that class of attack against a Keycard. A watch that answers while it is unlocked has the same exposure as a phone NFC key or a Keycard that is in range of a relay. `requireDeviceUnlock` and `setUnlockedDeviceRequired` shrink the window to the time the watch is unlocked and the screen policy allows a tap. They do not remove the relay. This study does not describe how to build one.

A lost watch that is still unlocked is a key until the car's list is edited. A wiped watch is not a key anymore, and the car's list still needs that edit. The last Keycard or key fob on the car cannot be removed, so the owner is not left with only the watch.

Enrolling the NFC key consumes one of the 19 slots on top of the BLE key. Filling the list blocks another key until one is deleted.

Shipping `requireDeviceScreenOn="false"` or `requireDeviceUnlock="false"`, as TeslaWearKey's manifest does, would widen the window. This project would not do that.

The protocol notes are public reverse engineering from 2020. Firmware can change the AID, the challenge, or the UID rule. A watch that paired last year can fail after a car update. The feature needs a maintainer with a car before it is treated as done, and a way to disable it if a firmware change rejects the watch.

## Legal and IP

This is an engineering reading, not legal advice. A review is due before any release, because the feature unlocks a car.

[ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md) already keeps Tesla's logos, renders and extracted assets out of this repository and out of the Public build. This study adds no images and no Tesla code. An implementation would be written here, under the Apache License 2.0, from the published protocol notes. It would not copy the Tesla app, a Keycard applet, or TeslaWearKey. TeslaWearKey is GPL-3, which does not belong in this Apache-2.0 tree. GaussKeyCard is Apache-2.0, and it targets a Java Card the owner programs, not this app; nothing from it is imported here.

The Fleet API terms govern Fleet mode. This feature does not call the Fleet API. Tesla's manuals already describe a phone NFC tap and a Keycard tap for the owner's own car. The watch would be another token the owner enrols on a car they are allowed to use.

Names of cars and of Wear OS are used only to say what the study is about, as the [disclaimer](disclaimer.md) already does for the rest of the site.

## Effort

About **12 days** to a build that is ready for a car test, then about **2 days** on the maintainer's car and watch. The 2 days cannot start until that hardware is available. If the watch's frame size or the Keystore latency makes the car reject the tap, fixing it can add a few days, or the test can end the feature.

- **4 days.** HCE service, Keystore ECDH response, and tests against the published command set, with no car and no copied code.
- **2 days.** Second key alias, feature-flag check, unlock requirement.
- **3 days.** Enrolment UX for the car's Add Key screen, plus a BLE whitelist request with the NFC form factor if the car test needs it.
- **2 days.** Screen-on, standby, and "tap again after unlock" behaviour on a watch.
- **1 day.** Revocation on the watch, and the explanation that the car's list is a separate step.
- **2 days.** Car and watch session, once the maintainer asks for it.

## Considered options

- **Ship HCE with the limits in this ADR**, after a car test. This is the option the verdict recommends, and only once someone explicitly decides to build it. The issue says no app work starts without that decision.
- **Leave pillar taps on the physical Keycard.** The BLE key already covers nearby commands. Choosing this means the study stands and no code follows.
- **Load a Java Card applet onto the watch's secure element.** Android does not offer that API. Rejected.
- **Use the Cloud key as the NFC identity.** The Cloud key is a different form factor, the add-key request that a Keycard confirms is refused on the Fleet API, and the Cloud key cannot command the car over Bluetooth. Rejected.
- **Reuse the BLE key pair for NFC.** One service that can answer a tap would also be the key that authenticates commands. A second alias keeps those roles apart, and the car's Add Key flow is how a Keycard is classified. Rejected.
- **Register the AID as a payment category and ask the user to pick this app as the wallet.** The AID is not a payment AID, and `CATEGORY_OTHER` can stay active without that role. Rejected.

## Consequences

- The app grows an NFC feature that is absent unless `android.hardware.nfc.hce` is present. Install size and permissions for everyone else stay as they are, apart from a normal NFC permission if the manifest declares it.
- Owners who turn it on use a second key slot and still carry a Keycard. The watch does not become the last authenticator on the car.
- The BLE key, Fleet mode and the Cloud key are unchanged.
- The pillar tap requires an unlocked watch with the screen on. Walk-away lock stays a phone-key behaviour, not this one.
- Nothing in this change implements the feature. No prototype branch exists.
- A public release waits on a car test and on the legal review named above.
