# ADR-0004: Optional phone companion app for setup and configuration

**Verdict: smaller step.** Keep the watch app standalone. Leave Fleet credential import on the current `adb` path. Improve the fiddly on-watch settings. Generating the Cloud key in the watch Keystore is a later security improvement that also unblocks a computer-free Fleet setup. If that setup is wanted, compare a watch-hosted LAN page with a Web Bluetooth setup page before considering a companion. An Android companion that speaks the Wear Data Layer stays unscheduled, and only after a separate security review.

The maintainer approved this page on 31/12/2026 as a study only. Nothing here implements a companion, a setup page, a Web Bluetooth session, or a change to token handling. Any later work that touches auth, the Developer app client secret, OAuth tokens or the Cloud key needs a new, explicit go from the maintainer.

This page is the study for [issue 98](https://github.com/Giack/wear-for-tesla/issues/98). It is a decision record, not a user guide.

Short decision records live in [`design/adr/`](https://github.com/Giack/wear-for-tesla/tree/main/design/adr) and are not published on this site ([ADR-0001](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0001-bluetooth-mode-default-own-developer-app.md), [ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md)). The previous study, [ADR-0003](../adr-0003-nfc-keycard.md), is a published page. Issue 98 asked for `docs/adr/0004-companion-app.md`, so this study is published here and listed in the site nav.

## Review

An internal architecture review on 2026-12-31 read the study merged in [PR 99](https://github.com/Giack/wear-for-tesla/pull/99). This revision keeps the verdict and folds that review in: option (c) alone leaves the computer in the Fleet path; the Cloud key belongs in the Keystore for its own sake; the LAN page needs a stricter threat model; Web Bluetooth is option (e); and a later Google Play listing is checked against each option. Implementation is still a separate decision.

## What the watch does today

The watch app is standalone. The manifest sets `com.google.android.wearable.standalone` to `true`. ([AndroidManifest.xml](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/AndroidManifest.xml), [Standalone versus non-standalone](https://developer.android.com/training/wearables/apps/standalone-apps))

Bluetooth mode is the default. The watch creates its own BLE key in the Android Keystore (`ble_key`, `secp256r1`, `PURPOSE_AGREE_KEY`). The private key never leaves that Keystore. The owner approves the key on the car with the Keycard, in the driver role. ([KeystoreEcdhKey](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/KeystoreEcdhKey.kt), [Bluetooth mode](../bluetooth-mode.md), [Android Keystore](https://developer.android.com/privacy-and-security/keystore))

Fleet mode is optional. Each owner registers their own Developer app. The project runs no shared Fleet app and no project server. ([ADR-0001](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0001-bluetooth-mode-default-own-developer-app.md), [Fleet mode](../fleet-mode.md)) Tesla-owned images stay in the gitignored Personal flavor. ([ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md))

Fleet setup today needs a computer. `setup/setup.sh` creates the Cloud key, publishes the public key on the owner's GitHub Pages site, prints the values for [developer.tesla.com](https://developer.tesla.com), registers the domain with a partner token, and streams the Cloud key plus the Developer app credentials to the watch. The stream is `adb shell content write` into `SecretsImportProvider`. That provider is exported and guarded by `android.permission.DUMP`, which adb's shell holds and an installed app cannot. The Public release APK is not debuggable, so `run-as` cannot read the secrets. ([setup.sh](https://github.com/Giack/wear-for-tesla/blob/main/setup/setup.sh), [SecretsImportProvider](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/setup/SecretsImportProvider.kt), [Fleet mode](../fleet-mode.md))

On the watch, those Fleet fields (`key`, `pub`, `vin`, `client_id`, `client_secret`, optional `domain`) are stored in `secrets.bin`, encrypted with an AES-GCM key from the Android Keystore. The Cloud key private scalar is decrypted in process memory for ECDH, because the Keystore cannot import a bare EC scalar without a certificate chain. OAuth access and refresh tokens live in `tokens.bin`, encrypted the same way. ([SecretsStore](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/SecretsStore.kt), [KeystoreCipher](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/KeystoreCipher.kt), [Stores.kt](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/Stores.kt))

Tesla sign-in already uses the phone, without a project phone app. The watch starts `RemoteAuthClient` with PKCE S256. Wear OS opens Tesla's authorize page in the phone browser. The redirect is `https://wear.googleapis.com/3p_auth/<applicationId>`. The companion app that ships with Wear OS relays the response to the watch. The watch then exchanges the code at Tesla's token endpoint, sending `client_secret`, `code_verifier`, `redirect_uri` and `audience`. ([LoginFlow](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/setup/LoginFlow.kt), [OAuthClient](https://github.com/Giack/wear-for-tesla/blob/main/android/core/src/main/kotlin/dev/giack/teslawear/core/fleet/OAuthClient.kt), [Authentication on Wear OS](https://developer.android.com/training/wearables/apps/auth-wear), [Third-party tokens](https://developer.tesla.com/docs/fleet-api/authentication/third-party-tokens))

The two pain points in issue 98 are real, and they are different sizes. Fleet setup needs a computer, `adb`, GitHub Pages, and Tesla's developer portal. Tile order, the active car, and command options are fiddly on a round screen. Bluetooth pairing itself already happens on the watch.

## Cloud key in the Keystore

Today the Cloud key is born on the computer. `setup.sh keys` writes a PEM, and `push-watch` copies the private scalar onto the watch. The watch stores that scalar in `secrets.bin` and decrypts it into process memory whenever Fleet mode needs ECDH. `SecretsStore` records the reason: the Android Keystore cannot import a bare EC scalar without a certificate chain. ([SecretsStore](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/SecretsStore.kt))

The BLE key already avoids that weakness. `KeystoreEcdhKey` generates `secp256r1` with `PURPOSE_AGREE_KEY`. The private key never enters the application process. ECDH runs inside the Keystore, and the process receives only the shared secret. ([KeystoreEcdhKey](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/data/KeystoreEcdhKey.kt), [Android Keystore](https://developer.android.com/privacy-and-security/keystore), [ADR-0003](../adr-0003-nfc-keycard.md))

Generating the Cloud key the same way, under its own alias, makes it non-exportable and closes the weakness this ADR already describes. A compromised watch process could still ask the Keystore to agree a key. It could not copy the private scalar off the device. That is the same split the BLE key already has.

This change stands on its own. It is worth doing even if Fleet import stays on `adb`, and even if no setup page is ever built. Existing watches that already imported a computer-generated Cloud key keep that imported scalar until the owner turns Fleet mode off and sets the key up again. New setups generate the key on the watch and publish only the public half. A computer-free Fleet path treats this generation as a prerequisite, because the private scalar then never has to travel from a computer to the watch.

**Effort:** about **3 days** for generation, ECDH through the Keystore, storage of the public half, and JVM tests around the new path. Migrating an already imported key is a later, separate choice.

## Options compared

Effort figures below are engineering effort for one person who already knows this repository, in the same unit [ADR-0003](../adr-0003-nfc-keycard.md) used. They are not a calendar promise.

### (a) Status quo

Keep the watch standalone. Fleet credentials keep arriving through `setup.sh push-watch`. Settings stay on the watch. The adb ContentProvider stays the only write path for secrets.

This keeps the current threat model: secrets cross from the owner's computer to the watch over adb, never through another installed app, and never through a project server. The cost is the one issue 98 names: a non-developer needs a computer, and a round screen is a poor place to reorder a Tile.

**Effort:** none.

### (b) Optional Android phone companion, Wear Data Layer

Ship a second APK for the phone. The watch stays usable without it (hybrid, still marked standalone). The phone app would collect Fleet setup fields and the fiddly settings, then send them to the watch.

The Wearable Data Layer API is part of Google Play services. It talks between a Wear OS watch and a paired Android phone. Google documents three clients: ([Data Layer overview](https://developer.android.com/training/wearables/data/overview), [Choose a client type](https://developer.android.com/training/wearables/data/client-types), [Sync data](https://developer.android.com/training/wearables/data/data-layer))

- `MessageClient`: one-shot messages, no persistence, no retry, payload not larger than 100 KB, nodes must be connected.
- `DataClient`: `DataItem`s synchronized across the user's Wear OS network, persisted until deleted. Google's own Wear authentication guide shows token sharing as a `DataItem`. ([Authentication on Wear OS, Data layer token sharing](https://developer.android.com/training/wearables/apps/auth-wear)) Persistence is the wrong default for a client secret or a refresh token.
- `ChannelClient`: a bidirectional byte stream, no persistence, for payloads that do not fit in a message.

Google Play services delivers Data Layer traffic only between packages that share the same package name and the same signing certificate. ([Data Layer overview, security of communications](https://developer.android.com/training/wearables/data/overview)) The Public watch application id is `io.github.giack.wearfortesla`. The Personal id is `dev.giack.teslawear`. A companion would need matching flavors and the same release key the watch APK already uses. ([wear/build.gradle.kts](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/build.gradle.kts), [ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md))

Google's overview is explicit about the path: Bluetooth when the devices are connected, otherwise a network node on Google's servers, and "assume that data transmitted using Data Layer may at some point use Google-owned servers." Cloud transfer is described as end-to-end encrypted. `DataClient` also backs items up to the cloud. That is a new hop for Fleet secrets, even when the bytes stay unreadable to other apps. ([Data Layer overview](https://developer.android.com/training/wearables/data/overview), [Choose a client type](https://developer.android.com/training/wearables/data/client-types))

The Data Layer works only with Android phones. If the watch is paired with an iPhone, it does not work. ([Sync data items](https://developer.android.com/training/wearables/data/data-items), [Handle Data Layer events](https://developer.android.com/training/wearables/data/events))

A companion would still leave Tesla's developer portal, the payment method, GitHub Pages, and partner registration with the owner. Those steps are why Fleet mode is "about half an hour, once." Removing `adb` shortens the last hop. It does not turn Fleet mode into a consumer login.

**Effort:** about **18 days** to a first Public companion that can edit Tile order and car names and can import Fleet secrets, plus CI, signing, English/Italian/Spanish strings, and device checks on a Galaxy Watch and a Pixel Watch. About **4 days** more if the phone also ran partner registration and GitHub Pages publish. Ongoing cost: a second APK on every release.

### (c) Local-only web setup page, QR on the watch

The watch serves a short-lived page on the local network. The watch screen shows a QR code. The phone browser opens that page. The owner pastes the Developer app credentials. The page posts them to the watch. The watch stores them with the same Keystore-backed encryption used today. `adb` remains as a fallback.

No second APK. No Data Layer. No project server. The phone needs a browser and a path to the watch.

Most Wear OS watches have no camera, so the watch shows the QR and the phone scans it. That matches Google's note that a standalone Wear app can offer a QR code as the alternative to a phone companion. ([Standalone versus non-standalone](https://developer.android.com/training/wearables/apps/standalone-apps))

**(c) alone does not remove the computer.** The page replaces the `adb` hop. Public key publication and partner registration still go through `setup.sh`. A truly computer-free Fleet setup needs three further pieces:

1. The Cloud key is generated on the watch. That generation is a **prerequisite** of (c), not an optional extra. The private scalar then never has to be pasted into the page.
2. Partner registration is done from the watch. The watch already holds `client_secret`. Registration is one Tesla API call per region: a partner token from `client_credentials`, then `POST /api/1/partner_accounts`. ([Partner endpoints](https://developer.tesla.com/docs/fleet-api/endpoints/partner-endpoints), [Partner tokens](https://developer.tesla.com/docs/fleet-api/authentication/partner-tokens), [setup.sh](https://github.com/Giack/wear-for-tesla/blob/main/setup/setup.sh))
3. The watch exposes the public key, on a page or as a QR code. An uncompressed P-256 public key is 65 bytes, so a QR can carry it. The owner uploads that key to their own GitHub Pages from the browser. Tesla requires the PEM at `https://<domain>/.well-known/appspecific/com.tesla.3p.public-key.pem`. ([Partner endpoints](https://developer.tesla.com/docs/fleet-api/endpoints/partner-endpoints), [Fleet mode](../fleet-mode.md))

The hard parts are the ones a security review would have to close before any code ships. They are listed under [Threat model of (c)](#threat-model-of-c). Cleartext HTTP on a café Wi-Fi is not acceptable for a client secret.

**Effort:** about **10 days** covers a locked-down watch setup session that replaces `adb`: QR, PIN, import into the existing `SecretsStore`, JVM tests for the session rules, and docs. Those 10 days do not buy a computer-free Fleet setup. Cloud key generation on the watch, partner registration from the watch, and public-key publication from the phone browser are extra work, and they sit on the prerequisite in the previous section. Device time on a real watch and phone is extra. A failed authenticated-channel or Wi-Fi story can add several days, or can stop (c).

### (d) Improve on-watch setup only

Keep every secret path as it is. Spend the work on the round screen: Tile order, active car, command options, maybe larger tap targets and a clearer Fleet checklist that still ends in `adb`.

This helps the daily settings pain. It does not move a client secret or a Cloud private key onto the watch without a computer. Typing a Tesla client secret on the watch keyboard is a poor substitute for `adb`.

**Effort:** about **4 days** for Tile, car list and command-option screens, plus screenshot tests.

### (e) Web Bluetooth setup page

During setup only, the watch acts as a BLE GATT peripheral. A static page with no backend connects over BLE from Chrome on Android. The page can live on the owner's GitHub Pages site that `setup.sh` already uses. It receives no secrets. The project still runs no server.

Because that page is HTTPS, it is a secure context, so `crypto.subtle` is available. ([Secure contexts](https://developer.mozilla.org/en-US/docs/Web/Security/Secure_Contexts), [SubtleCrypto](https://developer.mozilla.org/en-US/docs/Web/API/SubtleCrypto)) The session can run ephemeral ECDH and show a numeric confirmation code on the watch. The owner confirms that the code on the watch matches the code in the browser before any secret is sent.

No LAN listener. No TLS certificate on the watch. No Data Layer. No second APK. Web Bluetooth is limited to secure contexts and needs a user gesture to call `requestDevice()`. ([Web Bluetooth API](https://developer.mozilla.org/en-US/docs/Web/API/Web_Bluetooth_API), [Communicating with Bluetooth devices](https://developer.chrome.com/docs/capabilities/bluetooth)) Chrome on Android supports it. ([Can I use, Web Bluetooth](https://caniuse.com/web-bluetooth))

The same computer-free prerequisites as (c) still apply if the goal is to drop `setup.sh` entirely: Cloud key on the watch, partner registration from the watch, and the public key shown for the owner to upload.

Cons:

- iOS Safari has no Web Bluetooth. WebKit lists it among features it has not implemented. ([Tracking Prevention in WebKit](https://webkit.org/tracking-prevention/), [Can I use, Web Bluetooth](https://caniuse.com/web-bluetooth)) Wear OS watches this project documents pair with Android phones, so that gap matches the supported install path. ([Install](../install.md))
- BLE peripheral and advertising support must be verified on a Galaxy Watch and a Pixel Watch. Android exposes `BluetoothLeAdvertiser` and a GATT server; a given watch still has to advertise and accept a Chrome connection. ([BluetoothLeAdvertiser](https://developer.android.com/reference/android/bluetooth/le/BluetoothLeAdvertiser))
- The page JavaScript becomes trusted code. It must be versioned and served with Subresource Integrity, so the browser refuses a script whose hash does not match. ([Subresource Integrity](https://developer.mozilla.org/en-US/docs/Web/Security/Subresource_Integrity))

**Effort:** about **12 days** for a setup-only GATT peripheral, a versioned static page with SRI, ephemeral ECDH, the numeric confirmation, import into `SecretsStore`, JVM tests, and docs. A first spike that only proves advertising and a Chrome connection on both watch families is about **3 days**, and a failed peripheral check stops (e). Device time is extra. Computer-free Fleet setup still needs the Cloud key, partner registration, and public-key publication named under (c).

### Comparison

| | (a) Status quo | (b) Phone companion | (c) Local web / QR | (d) On-watch only | (e) Web Bluetooth |
|---|---|---|---|---|---|
| Removes `adb` for Fleet import | No | Yes, on Android phones | Yes, with a phone browser | No | Yes, Chrome on Android |
| Removes the computer from Fleet setup | No | No, unless Pages and partner registration also move | No. `adb` only. Pages and partner registration stay on `setup.sh` | No | No. Same remaining hops as (c) |
| Easier Tile / car / command settings | No | Yes | Possible, secondary | Yes | Possible, secondary |
| Second APK, matching id and signature | No | Yes | No | No | No |
| Data Layer / Play services on the phone | No | Yes | No | No | No |
| Secrets may transit Google's Data Layer cloud | No | Yes, unless proven otherwise | No | No | No |
| Project server | None | None | None | None | None |
| BLE key stays on the watch | Yes | Yes, if the design forbids moving it | Yes | Yes | Yes |
| Works with the current `adb` fallback | Yes | Yes, if kept | Yes, if kept | Yes | Yes, if kept |
| Needs a LAN path to the watch | No | No | Yes | No | No |
| Effort | 0 | ~18 days | ~10 days for the `adb` hop | ~4 days | ~12 days, after a ~3 day spike |

## Security of credentials

No project server stays a hard rule. ([ADR-0001](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0001-bluetooth-mode-default-own-developer-app.md), [Privacy](../privacy.md), [CONTRIBUTING.md](https://github.com/Giack/wear-for-tesla/blob/main/CONTRIBUTING.md)) Nothing in options (b), (c), (d) or (e) needs one. A hosted callback, a shared Developer app, or a project-operated token broker would reopen ADR-0001 and is out of scope.

### What each secret is

| Material | Where it lives today | Moves today | Must stay |
|---|---|---|---|
| BLE private key | Watch Android Keystore, alias `ble_key` | Never | On the watch Keystore |
| Cloud key pair | Created by `setup.sh` on the computer; private scalar stored encrypted on the watch | Computer → watch over `adb` | On the owner's devices; public half on the owner's GitHub Pages |
| Developer app `client_id` | Computer `secrets/config.env`, then watch | Computer → watch over `adb` | On the owner's devices |
| Developer app `client_secret` | Same | Same | On the owner's devices |
| OAuth access and refresh tokens | Watch `tokens.bin` after sign-in | Created on the watch after the phone browser returns a code | On the watch |
| VIN, Tile order, car choice | Watch private storage | Typed or chosen on the watch | On the watch |

Tesla's third-party token exchange requires `client_secret`. The refresh token is single-use and expires after three months; a refresh returns a new refresh token that must be saved. ([Third-party tokens](https://developer.tesla.com/docs/fleet-api/authentication/third-party-tokens)) Partner registration uses a partner token from `client_credentials` with the same client secret. ([Partner tokens](https://developer.tesla.com/docs/fleet-api/authentication/partner-tokens), [Authentication overview](https://developer.tesla.com/docs/fleet-api/authentication/overview)) Tesla's OpenID metadata lists `S256` as the supported PKCE method. ([openid-configuration](https://fleet-auth.prd.vn.cloud.tesla.com/oauth2/v3/thirdparty/.well-known/openid-configuration), [RFC 7636](https://www.rfc-editor.org/rfc/rfc7636.html)) PKCE protects the authorization code. It does not replace the client secret Tesla still asks for.

After the Cloud key is generated in the Keystore, that row changes: the private key is born on the watch and never moves. Only the public half is published.

### How credentials would move

**(a) and (d).** Unchanged. Secrets move computer → watch over `adb`. Tokens are minted on the watch. Nothing is sent to this project.

**(b) Companion.** Two designs, with different risk:

1. **Phone collects, watch remains the token holder (preferred if a companion is ever built).** The phone gathers `client_id`, `client_secret`, VIN, domain, and either the Cloud key pair or only the public half if the watch generated the Cloud key. It sends that bundle once. The watch writes `SecretsStore` and `EncryptedTokenStore` as today. Sign-in stays `RemoteAuthClient` on the watch: the phone browser is already in that loop, and the token exchange stays on the watch, next to `client_secret`. Refresh stays on the watch. The phone does not keep a long-lived copy of the refresh token.
2. **Phone runs OAuth and ships tokens to the watch.** The phone would hold `client_secret`, complete the browser redirect, call Tesla's token endpoint, and send access and refresh tokens across. That copies the most powerful Fleet credentials onto a second device and then across the Data Layer. Google's Wear guide allows token sharing over the Data Layer, and also says a Wear app must offer another sign-in path because the Data Layer works only with an Android-paired watch that has the phone app. ([Authentication on Wear OS](https://developer.android.com/training/wearables/apps/auth-wear)) This project already has that other path. Copying tokens to the phone adds exposure and does not remove a step the watch cannot do.

If a companion ever moved secrets, `MessageClient` or `ChannelClient` would be the transport, with an application-level encrypt-then-MAC on top, a one-time session confirmed on the watch screen, and no `DataClient` item. `DataClient` persists until deleted and is backed up to the cloud. After a successful import the phone would delete its copy of the secret, the same way **Turn off Fleet mode** deletes the watch copy. ([Choose a client type](https://developer.android.com/training/wearables/data/client-types), [Fleet mode](../fleet-mode.md))

The BLE key would not move. It is generated in the watch Keystore and is non-exportable. A companion that offered to "copy the key to the phone" would break the property [Privacy](../privacy.md) already states.

**(c) Local page.** The phone browser posts the same Fleet bundle to the watch. Tokens still mint on the watch. The BLE key still never leaves. If the Cloud key was generated on the watch, the page never sees the private scalar. The new exposure is the LAN session. The controls are in [Threat model of (c)](#threat-model-of-c). The page is not published on GitHub Pages and is not reachable off the local link.

**(e) Web Bluetooth.** The static page talks to the watch over BLE. Secrets stay in the browser tab and on the watch. The owner's GitHub Pages host serves the page; it does not receive the POST. The project host is not involved. The page JavaScript is trusted for the length of setup, which is why it is versioned and pinned with SRI.

### Whether anything leaves the user's devices

Today, Fleet setup talks to GitHub (public key only), Tesla (partner registration and later API calls), and the watch over `adb`. Sign-in talks to Tesla. The project receives nothing. ([Privacy](../privacy.md))

- (a) and (d) keep that set.
- (c) adds a local hop from the phone browser to the watch. GitHub and Tesla stay as they are if `setup.sh` still publishes and registers. No project host is involved.
- (e) adds a BLE hop from Chrome on the phone to the watch. The page is fetched from the owner's GitHub Pages (or from another HTTPS host the owner chooses). That fetch is public static files. Secrets do not go to that host.
- (b) adds Google Play services as a carrier between phone and watch. Google says to assume Data Layer payloads may use Google-owned servers, with end-to-end encryption. That is still a third party on the path, which today's `adb` hop does not have. Tesla remains the only party that receives the client secret in an API call, and only from the device that performs partner registration or token exchange.

OAuth tokens, once minted, should stay on the watch in every option. The watch is the process that calls the Fleet API.

### OAuth redirect without a project server

Tesla requires a registered `redirect_uri` and documents the authorization-code flow. ([Third-party tokens](https://developer.tesla.com/docs/fleet-api/authentication/third-party-tokens)) This app already registers `https://wear.googleapis.com/3p_auth/io.github.giack.wearfortesla` (Personal: `…/dev.giack.teslawear`). Wear OS documents that redirect and the relay back to the watch. ([Authentication on Wear OS, PKCE](https://developer.android.com/training/wearables/apps/auth-wear), [Fleet mode](../fleet-mode.md)) That path needs no project server.

Other redirects a phone app might want:

- **Custom URI scheme** (`wearfortesla://…`). Another app on the phone can register the same scheme and intercept the code. PKCE reduces the value of a stolen code, because the thief still needs the verifier, but a custom scheme is a weaker redirect than the Wear OS HTTPS relay already in use. ([RFC 7636](https://www.rfc-editor.org/rfc/rfc7636.html))
- **Android App Links** on an HTTPS domain the app owns. Verified App Links need a domain and a Digital Asset Links file. ([About deep links](https://developer.android.com/training/app-links)) A project domain would be project infrastructure. The owner's GitHub Pages domain could host the association file, at the cost of more setup on a path that already works with `3p_auth`.
- **Device Authorization Grant.** Wear OS documents it as the other OAuth variant. The owner opens a verification URI on another device. ([Authentication on Wear OS](https://developer.android.com/training/wearables/apps/auth-wear)) Tesla's third-party token page documents authorization code, not device grant. This study does not assume Tesla supports DAG for Fleet.

The recommendation keeps the current Wear OS redirect and the watch-side token exchange.

### Storage

On the watch, keep the current split: BLE key in the Keystore as a non-exportable EC key; Fleet secrets and tokens in files encrypted with Keystore AES keys; `allowBackup="false"`. ([Android Keystore](https://developer.android.com/privacy-and-security/keystore), [AndroidManifest.xml](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/AndroidManifest.xml)) After the Cloud key is generated in the Keystore, that private key joins the BLE key in the non-exportable set. `client_secret` and the tokens stay in the encrypted files: they are bearer secrets Tesla issued, not keys the watch can mint.

A phone companion, if built later, would store any temporary Fleet secret with the same pattern: Android Keystore AES key, private app storage, backup off, and deletion after the watch confirms import. It would not put secrets in `DataClient`, logs, screenshots, or crash reports. The project already forbids analytics and third-party crash reporters. ([CONTRIBUTING.md](https://github.com/Giack/wear-for-tesla/blob/main/CONTRIBUTING.md))

A local setup page would keep secrets in memory on the watch for the length of the POST, then write `SecretsStore`. The browser field is a password-style input. The watch does not write the plaintext payload to disk.

A Web Bluetooth page would keep secrets in the tab for the length of the GATT write, then drop them. The watch writes `SecretsStore` after the owner confirms the numeric code.

### Threat model

Assets: BLE key, Cloud private key, client secret, refresh token, VIN, car location once Fleet has read it.

Adversaries this study considers:

- Another app on the watch. Today it cannot write `SecretsImportProvider` without `DUMP`. A Data Layer listener, a local HTTP server, or a GATT server is a new exported surface and must authenticate the peer (signature match for Data Layer; the controls below for the local page; ephemeral ECDH plus the numeric code for Web Bluetooth).
- Another app on the phone. It must not read the companion's storage or hijack the OAuth redirect.
- Someone on the same Wi-Fi during a local setup session.
- A site open in the phone browser during a local setup session.
- A lost unlocked watch or phone. Same as today: revoke the BLE key and the Cloud key on the car, revoke Tesla consent, rotate the client secret. ([Troubleshooting](../troubleshooting.md))
- Google's Data Layer cloud hop, if option (b) is used. End-to-end encryption is Google's claim; this project would still treat that hop as extra exposure compared with `adb`.
- This project and its maintainer. They receive nothing, in every option.

Out of scope, as in [SECURITY.md](https://github.com/Giack/wear-for-tesla/blob/main/SECURITY.md): Tesla's vehicles and Fleet API, Wear OS itself, and a full write-up of attack procedures.

### Threat model of (c)

The LAN page is the option whose transport is easiest to get wrong. The following controls are part of (c). A design that skips one of them is not this option.

**Transport.** A watch on a LAN cannot obtain a certificate from a public CA for `192.168.x.x`. A self-signed certificate produces a browser warning. Users skip those warnings, and a skipped warning voids authentication: the browser is no longer proving it is talking to this watch. `crypto.subtle` exists only in secure contexts (HTTPS, or localhost). ([Secure contexts](https://developer.mozilla.org/en-US/docs/Web/Security/Secure_Contexts), [SubtleCrypto](https://developer.mozilla.org/en-US/docs/Web/API/SubtleCrypto)) On `http://192.168.x.x` there is no WebCrypto, and JavaScript served over HTTP can be replaced by an active attacker on the LAN.

The assumption is explicit: **trusted network only** (home Wi-Fi, or the phone's hotspot), or do not use (c). A café, hotel, or guest network is outside that assumption.

**CSRF and DNS rebinding.** Any site open in the phone browser can POST to the watch IP. The listener requires Host and Origin checks, a session token in the request body (the PIN alone is not enough), and rejection of unexpected Host values.

**PIN.** The session is single-use. Attempts are limited, then the listener locks out. The listener closes after the first successful import. Before the watch writes `SecretsStore`, it shows a summary of what arrived, and the owner confirms that summary on the watch screen.

**QR token and history.** Chrome can sync browsing history to the Google account. ([Chrome sync](https://support.google.com/chrome/answer/165139?hl=en)) A token in the query string would land in that history. The token goes in the URL fragment (`#`), lives for minutes, and is single-use. Fragments are not sent to the server on navigation; the page script reads them and puts the token in the POST body.

**Network reality.** Many Wear OS watches use the phone's Bluetooth proxy with Wi-Fi off, so the watch has no LAN address the phone browser can open. Guest and hotel networks often isolate clients, the same class of failure [Install](../install.md) already documents for wireless debugging. The phone-hotspot case is planned and tested: the phone shares a network, the watch joins it, and the browser opens the watch.

**No-go for (c).** If an authenticated channel cannot be achieved without the user skipping a certificate warning, (c) is limited to hotspot and home network, or dropped in favour of (e).

### If `client_secret` leaks

A leaked client secret is rotated, not patched in place.

1. On [developer.tesla.com](https://developer.tesla.com), regenerate the client secret for the owner's Developer app.
2. On the watch, turn off Fleet mode. That deletes the watch copy of the Cloud key, the Developer app credentials, and the tokens. ([Fleet mode](../fleet-mode.md), [Troubleshooting](../troubleshooting.md))
3. Re-import the new secret, today with `setup.sh push-watch`, or later with whichever import path is approved.

The old secret stops working at Tesla once it is regenerated. Tokens minted with the old secret are discarded with Fleet mode. The owner signs in again after the new import.

## What moves to the phone, what stays on the watch

Stays on the watch, in every option:

- BLE key generation, Keycard approval, Bluetooth scans, and every car command, including hold to confirm.
- When nearby, the Tile, complications, and voice dispatch.
- Fleet API calls, token refresh, wake policy, and the monthly budget.
- The decision to wake a car.
- Cloud key generation, once that improvement ships. The private key is born in the watch Keystore.

Can move to a phone UI, if a later change is approved:

- Fleet credential entry (client id, client secret, VIN, domain), as a replacement for typing them into `setup.sh` on a computer.
- Showing the Cloud public key so the owner can publish it. The watch generates the key; the phone browser uploads the public half.
- Partner registration, run on the watch with the `client_secret` it already holds.
- Tile command order, active car, local car labels if the product adds them, command options that are awkward on a round screen.
- Opening `https://tesla.com/_ak/<domain>` and Tesla's authorize page. The watch can already open a URL on the phone with `RemoteActivityHelper`. ([LoginFlow](https://github.com/Giack/wear-for-tesla/blob/main/android/wear/src/main/kotlin/dev/giack/teslawear/setup/LoginFlow.kt), [Authentication on Wear OS](https://developer.android.com/training/wearables/apps/auth-wear))

Does not move:

- The BLE key.
- Command sending, including from a phone UI. A companion that became a second remote would duplicate hold-to-confirm and the wake rules. Issue 98 asks for setup and configuration.
- Tesla's developer portal. The owner still creates the Developer app there.

## Costs and constraints

**Second APK.** CI today builds `:wear:assemblePublicRelease` and attaches one file, `wear-for-tesla-<version>.apk`. ([ci.yml](https://github.com/Giack/wear-for-tesla/blob/main/.github/workflows/ci.yml), [release.yml](https://github.com/Giack/wear-for-tesla/blob/main/.github/workflows/release.yml), [Install](../install.md)) A companion doubles the signed artifacts, the install docs, Obtainium notes, and the "same key so upgrades keep pairing" rule. Wear OS and phone packages are separate APKs even on the Play Store. ([Package and distribute Wear OS apps](https://developer.android.com/training/wearables/apps/packaging)) This app is sideloaded, so the owner would install two files.

**Same application id and signing key.** Data Layer delivery requires both. ([Data Layer overview](https://developer.android.com/training/wearables/data/overview)) Public and Personal already use different ids so they can sit side by side. ([ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md)) A companion needs a Public phone APK signed with the existing release key, and a Personal phone APK that CI never builds. A debug-signed phone build will not talk to a release-signed watch.

**Google Play services.** The Data Layer is a Play services API. The watch already depends on Wear libraries that sit on a GMS watch (`wear-phone-interactions` for `RemoteAuthClient`). A companion makes the phone's Play services part of Fleet setup. Samsung documents that Wear OS Galaxy Watches need Google Mobile Services on the phone. ([Galaxy Watch Wear OS setup](https://www.samsung.com/us/support/answer/ANS10003455/))

**Samsung and other Wear OS watches.** Data Layer is a Google API on Wear OS, not a Samsung-only API. Pairing still goes through Galaxy Wearable on Samsung and through the Pixel Watch / Wear OS flow on Pixel. This study did not run a Data Layer transfer on a Galaxy Watch. Any companion would need that check, plus a Pixel Watch, before it shipped. Option (c) needs Wi-Fi reachability between phone and watch on both families; guest networks that isolate clients would fail, the same class of failure [Install](../install.md) already documents for wireless debugging. Option (e) needs BLE advertising and a GATT server on both families, which this study has not verified.

**iPhone.** This app requires Wear OS 4 or later. ([Install](../install.md)) Google's Wear OS help says watches that run Wear OS 3 are not compatible with the Wear OS iPhone app. ([Set up your watch on iPhone](https://support.google.com/wearos/answer/6056630?co=GENIE.Platform%3DiOS&hl=en)) Samsung says Galaxy Watch4 and later Wear OS models are not compatible with iOS. ([Galaxy Watch compatibility](https://www.samsung.com/us/support/answer/ANS10004668/)) The Data Layer does not work with an iPhone pairing. A local web page could still be opened from an iPhone browser if such a pairing existed; that is not a supported install path for this app. Web Bluetooth is absent from iOS Safari. Issue 98's "iPhone users unsupported" matches the watches this project documents.

**IP hygiene.** [ADR-0002](https://github.com/Giack/wear-for-tesla/blob/main/design/adr/0002-tesla-material-only-in-personal-build.md) applies to a phone app as well. The Public companion or setup page would use the project's own car illustrations, no Tesla logo, no configurator URLs, no extracted assets. Names of Tesla and Wear OS stay descriptive, as in the [disclaimer](../disclaimer.md).

**Maintenance.** A companion is a second UI, a second set of translations, a second install story, and a second place tokens can leak. The repository is a spare-time project. Option (c) adds a temporary server on the watch, which is still new attack surface, and less ongoing surface than a second APK. Option (e) adds a setup-only GATT server and a static page the owner hosts. Option (d) stays inside the existing watch UI.

**Standalone flag.** The watch can stay `standalone=true` if Fleet import and settings remain possible on the watch (and, for (c) or (e), through a QR code or a browser page the owner can complete without a project phone app). A companion that became required for Fleet would push the watch toward non-standalone. ([Standalone versus non-standalone](https://developer.android.com/training/wearables/apps/standalone-apps))

## Distribution outlook: Google Play

The maintainer has said the app may be published on Google Play in the long run. That is not a decision for now. The current install path stays sideloading. ([Install](../install.md)) The product spec already treated a later Play listing as possible, and asked that nearer work not prevent it.

Checked against that later listing:

| Path | Play compatibility |
|---|---|
| (d) On-watch settings | Compatible. One Wear OS APK, no server. |
| Cloud key in the Keystore | Compatible. Same APK. The private key never leaves the watch. |
| (c) Local web / QR | Compatible, if it ships. Same APK, no project server. The owner still hosts the public key. |
| (e) Web Bluetooth | Compatible, if the spike passes. Same APK, no project server. The static page stays on the owner's GitHub Pages. |
| (b) Phone companion | A second listing, or a bundle that also ships a phone APK, with the same `applicationId` and the same signing key. Wear OS and phone packages stay separate artifacts. ([Package and distribute Wear OS apps](https://developer.android.com/training/wearables/apps/packaging), [Data Layer overview](https://developer.android.com/training/wearables/data/overview)) |

Bluetooth mode is the zero-setup path that suits a store audience: Keycard pairing on the car, no server, and no Tesla API cost. ([Bluetooth mode](../bluetooth-mode.md), [Fleet API budget](../budget.md)) Fleet mode with a user-owned Developer app stays a power-user path. The owner still registers at developer.tesla.com, publishes a public key, and pays Tesla for usage beyond the monthly credit.

The shared-Developer-app no-go is the one decision a store launch would force to revisit. Tesla bills the owner of the Developer app per request beyond a $10 monthly credit. ([Billing and Limits](https://developer.tesla.com/docs/fleet-api/billing-and-limits), [Fleet API](https://developer.tesla.com/)) A shared client secret cannot live safely on the device: every install would hold a secret that unlocks the project's Fleet quota. This page does not change that no-go. It records the trade-off for a future decision: a store audience wants Bluetooth mode to work with no computer, and Fleet mode can stay the path for owners who register their own app.

## Contributors and adoption

Fleet mode is the advanced path. The install guide already asks for `adb` or a phone that can speak wireless debugging. People who finish Bluetooth mode never need Fleet. People who want remote commands hit the computer wall issue 98 describes.

Lowering that wall should help Fleet adoption. It is unlikely, by itself, to move stars: the repository is small, the app is sideloaded, and Tesla's developer registration remains. A companion also adds a second install, which can lose people who already struggle to put one APK on a watch.

Contributors would take on phone UI, Data Layer tests, and a stricter review for anything that touches `SecretsStore`. The project already asks for an issue before large work, and it refuses changes that send data to the project or weaken command safety. ([CONTRIBUTING.md](https://github.com/Giack/wear-for-tesla/blob/main/CONTRIBUTING.md)) A setup shortcut that skipped hold-to-confirm, or that uploaded secrets "to make setup easier," would be rejected.

On-watch settings work helps every owner, including Bluetooth-only owners, and needs no new credential path.

## Recommendation

**Smaller step.**

1. Keep option (a) as the supported Fleet import: `setup.sh push-watch` and the `DUMP`-guarded provider.
2. Prefer option (d) next: make Tile order, the car list, and command options easier on the watch. That work does not move secrets.
3. If the maintainer later wants a stronger Cloud key, generate it in the watch Keystore. That improvement stands even if Fleet import stays on `adb`.
4. If the maintainer later wants Fleet import without a computer, treat Cloud key generation on the watch as a prerequisite, then run a comparison spike of (c) against (e). Keep `adb` as fallback. No project server. The watch still does the token exchange.
5. Leave option (b) unscheduled. Revisit a companion only if both (c) and (e) fail, or if ongoing phone-side configuration becomes a documented need. A companion would still keep the watch standalone, keep the BLE key on the watch, and keep tokens on the watch.

No-go for a required companion, for a shared Developer app, and for any design that sends the client secret, tokens or private keys to a project server.

No-go for (c): if an authenticated channel cannot be achieved without the user skipping a certificate warning, (c) is limited to hotspot and home network, or dropped in favour of (e).

### If a later change is approved

Implementation is a separate decision. This study is not that approval. Auth and Tesla tokens stay frozen until the maintainer says otherwise.

A possible order, each step its own issue:

1. **On-watch settings, option (d).** Tile, cars, command options. No new secret path.
2. **Cloud key in the Keystore, and partner registration from the watch.** The private key is born on the watch with `PURPOSE_AGREE_KEY`. The owner publishes only the public key. The watch can call Tesla's partner registration with the `client_secret` it already holds. `adb` can still import `client_id`, `client_secret`, VIN and domain.
3. **Comparison spike, (c) versus (e).** Explicit go / no-go criteria, below. No production import until one path passes.
4. **Companion, only if both spikes fail or are declined.** Settings first, with no secrets on the Data Layer. Secret import only after a second review, using `MessageClient` or `ChannelClient`, never a persisted `DataItem`, phone copy deleted after the watch confirms.

Steps 2–4 touch credentials. Each needs its own maintainer go.

#### Go / no-go for the spike

**(c) goes** only if all of these hold on a Galaxy Watch and a Pixel Watch:

- The phone-hotspot case works, and a home network works.
- The session uses a trusted network, as declared above.
- Host and Origin are checked, unexpected Host values are rejected, and the session token travels in the POST body.
- The PIN is single-use, attempts lock out, the listener closes after the first successful import, and the watch shows a summary the owner confirms.
- The QR token is in the URL fragment, lives for minutes, and is single-use.
- An authenticated channel exists **without** the owner skipping a certificate warning. If that last point fails, (c) is limited to hotspot and home network, or dropped in favour of (e).

**(e) goes** only if all of these hold on a Galaxy Watch and a Pixel Watch:

- The watch can advertise as a BLE peripheral and accept a GATT connection from Chrome on Android.
- The page is HTTPS, WebCrypto runs, ephemeral ECDH completes, and the numeric code on the watch matches the browser.
- The page JavaScript is versioned and loaded with SRI.

**(c) and (e) both fail** if neither path can import Fleet credentials on those watches under the controls above. Only then is option (b) reconsidered.

## Considered options

- **Smaller step, as above.** The verdict.
- **Ship the companion now.** Rejected for this decision: second APK, Data Layer cloud hop, Play services, matching signatures, and a maintenance load that the current `adb` path and a later setup page can avoid.
- **Treat option (c) as removing the computer.** Rejected: (c) replaces `adb`. Public key publication and partner registration still need `setup.sh` until the Cloud key, partner registration, and public-key display move as named above.
- **Replace `adb` with a project website that receives the client secret and pushes it to the watch.** Rejected: project server, contradicts ADR-0001 and the privacy rule.
- **Type the client secret on the watch.** Rejected as the Fleet import path: error-prone, and the Cloud private key still has to arrive somehow unless it is generated on the watch.
- **Move the BLE key to the phone so the phone can command the car.** Rejected: the BLE key is a watch Keystore key; commands stay on the watch.
- **Ship a shared Developer app so a Play listing needs no Tesla registration.** Recorded under Distribution outlook. The existing no-go stays. A store launch would reopen the billing and client-secret trade-off; this page does not decide it.

## Consequences

- The watch stays standalone. Bluetooth mode is unchanged.
- Fleet setup stays on `setup.sh` until a later, separately approved change.
- No phone module, no Data Layer dependency, and no second release artifact follow from this page.
- ADR-0001 and ADR-0002 stay in force: own Developer app, no project server, Tesla material only in the Personal build.
- A later Google Play listing can keep a single Wear OS APK if Fleet setup stays on (d), the Keystore Cloud key, (c), or (e). A companion would add a phone artifact.
- Issue 98 stays closed on this study. Follow-up work needs a new issue and, where tokens or secrets move, a new approval.
