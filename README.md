# Lattice Wallet

A free, open-source Android wallet and password manager for payment cards, logins, 2FA codes, loyalty cards, tickets, passes, IDs, secure notes and crypto receive addresses. Everything sits in one encrypted vault on your phone. Built for [F-Droid](https://f-droid.org): no Google Play Services, no proprietary SDKs, no trackers, and no internet permission.

## Features

- **Encrypted vault.** The key lives in Android Keystore secure hardware and unlocks with your fingerprint, face or screen lock. On top of that sits hybrid post-quantum encryption (X25519 + ML-KEM-768). Details are in [docs/SECURITY.md](docs/SECURITY.md).
- **Wallet-style layout.** The home screen has a quick-access card carousel, a category grid and recent items.
- **Barcodes and QR codes.** Loyalty cards and tickets display at full screen brightness, and you can scan them in with the camera. Supported formats: QR, Code 128, Code 39, EAN-13/8, UPC-A, ITF, PDF417, Aztec and Data Matrix.
- **NFC card import.** Hold a contactless bank card to the phone and it fills in the number and expiry. The app reads only what any shop terminal can see.
- **Password manager.** Logins with a generator (random or memorable), strength meter and password history, plus secure notes.
- **2FA codes.** TOTP codes with a live countdown. Add them by scanning a QR code or importing from Aegis or Google Authenticator's export QR.
- **Import from other apps.** Bitwarden (JSON/CSV), KeePass (XML/CSV), 1Password (CSV), LastPass, Proton Pass, Chrome, Firefox, Aegis, Google Authenticator and generic CSV. You get a preview before anything is added, and duplicates are skipped.
- **Autofill.** Once you pick Lattice as your autofill service, login and card fields in other apps and browsers offer your saved items (after a fingerprint/PIN check if the wallet is locked). Logins match by website in known browsers and by app otherwise, so a WebView in a random app can't claim to be your bank. New logins and cards you type get a save prompt, which works even while the wallet is locked (they're encrypted to the vault's public key and merged at the next unlock). Name, address and birthday fields (checkout, sign-up and shipping forms) fill from your licence, ID card or passport. A card's security code is optional; it's filled only if you stored one and never captured from forms.
- **Public mode.** One tap on the eye button turns every name, number and code into random characters. Press and hold a card or line to read it; it scrambles again the moment you let go.
- **Scan your ID.** Fill in a US or Canadian driver's licence or state ID from the barcode on the back, or a Social Security card, passport or other ID from a photo (Tesseract OCR). Everything is read on the phone, offline.
- **App PIN and panic PIN.** An optional PIN before biometrics. A second "panic" PIN opens a separate decoy wallet that looks normal.
- **Auto-backup and recovery kit.** Encrypted backups are written to a folder you pick after every change (the newest 7 days are kept). They're sealed to a post-quantum key derived from your backup passphrase, so the app never stores the passphrase. A printable PDF recovery kit explains how to restore.
- **Secure sharing.** Send an item to another Lattice user by QR code or text, encrypted to their hybrid post-quantum key. Both sides see a safety code to compare.
- **Reminders.** A notification before cards and IDs expire, and on event days with a button that opens the ticket. Item names are hidden on the lock screen unless you turn them on.
- **Quick access.** A home-screen widget and Quick Settings tile open straight to your chosen pass after unlock.
- **Looks.** *Clean* (light/dark) or *Neon* (cyberpunk night mode with cut corners, glow, scanlines, an unlock glitch, card shimmer and accent colours). Cards can carry a photo, flip over, and fan out as a stack.
- **NFC stickers.** Write a pass code or link to an NFC tag.
- **Backups you control.** One-off `.lattice` files protected by a passphrase (Argon2id + AES-256-GCM).
- **Crypto (early).** You can save watch-only receive addresses and show them as QR codes. The app never stores private keys.

## Install

- **Obtainium** (automatic updates straight from GitHub): [add Lattice Wallet to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Nils-Gaze/nfc-wallet), or in Obtainium tap *Add app* and paste `https://github.com/Nils-Gaze/nfc-wallet`.
- **IzzyOnDroid**: requested; this line will link to it once it's listed.
- **Direct download**: the APK on the [latest release](https://github.com/Nils-Gaze/nfc-wallet/releases/latest). Each release lists the SHA-256 fingerprint of the signing certificate so you can check it (for example with AppVerifier).
- **F-Droid**: planned once the app has been maintained for a few months, as F-Droid asks of new apps.

### On your computer

Lattice also runs on Linux (Windows and macOS builds can be made from the same code). It uses the same vault format and encryption as the phone; because computers have no Android Keystore, the vault's private keys are wrapped with a master password (Argon2id, 128 MiB) instead.

Download from the [`desktop-latest`](https://github.com/Nils-Gaze/nfc-wallet/releases/tag/desktop-latest) pre-release (or a release's assets once published). Both downloads bundle their own Java runtime and need no root, so they suit immutable systems such as Bazzite, Silverblue and SteamOS:

- **AppImage**: download `lattice-wallet-*-x86_64.AppImage` and open it with Gear Lever (preinstalled on Bazzite), or `chmod +x` it and run it.
- **tar.gz**: unpack it and run `./install.sh`. It installs to `~/.local/opt/lattice-wallet` and adds a menu entry. `./install.sh --remove` uninstalls (the vault in `~/.local/share/lattice-wallet` is kept).

### Sync between phone and computer

Lattice has no network permission and runs no server. Instead, pick a folder that a sync app shares between your devices ([Syncthing](https://syncthing.net/) is a good fit: Syncthing-Fork on Android from F-Droid, on Bazzite, SyncThingy from Flathub, which runs Syncthing with a tray icon). Then turn on *Settings › Sync* on each device with the same folder and the same sync passphrase.

Each device writes a single file of its own into the folder (`lattice-sync-<device>.latticesync`) and reads the others', so the sync app never has to resolve a conflict. Items are merged one by one: the most recent edit wins, and deletions are carried across as markers. Every file is sealed with X25519 + ML-KEM-768 to a key derived from the sync passphrase with Argon2id, so the folder, the sync app and anyone who copies it only ever see ciphertext. Each device stores the derived key inside its own encrypted vault, so you type the passphrase once per device. A sync file is also a valid backup: *Restore or import* opens it with the passphrase.

### What it doesn't do (yet)

**Tap-to-pay at shop terminals.** Real contactless payments need per-transaction cryptograms from card-network tokenization services (Visa VTS, Mastercard MDES). Those require commercial agreements and proprietary SDKs. The code has an extension point for a payment provider (`ContactlessPaymentProvider`), but nothing implements it. See [docs/PAYMENTS.md](docs/PAYMENTS.md).

## Building

Requirements: JDK 17+ and the Android SDK (API 35). Android Studio works, or you can build from the command line:

```sh
./gradlew :core:test          # crypto, vault format and EMV parser tests (pure JVM)
./gradlew :app:assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

The computer app is a separate Gradle build in `desktop/`, so the Android/F-Droid build never downloads Compose Desktop:

```sh
./gradlew -p desktop run                          # try it
./gradlew -p desktop test                         # sync engine + every screen rendered off-screen
./gradlew -p desktop createReleaseDistributable   # desktop/build/compose/binaries/main-release/app/
```

GitHub Actions builds a debug APK on every push and publishes it as the `latest-debug` pre-release (package `io.github.temenossavant.lattice.debug`, so it installs next to the release build). Pushing main to the `release` branch (or pushing a `v*` tag) runs the release workflow, which tags `v<versionName>`, builds a minified APK signed with the key in the `LATTICE_KEYSTORE_B64` / `LATTICE_KEYSTORE_PASSWORD` repository secrets and attaches it to a GitHub release.

F-Droid submission files are in [`fdroid/`](fdroid/README.md).

## Project layout

| Path | What |
|---|---|
| `core/` | Pure Kotlin, no Android. Hybrid KEM, envelope format, autofill field classifier, passphrase backups, vault repository, item model, card-number utilities, EMV contactless reader, payment and crypto extension points. All unit-tested. |
| `app/` | Android app (Jetpack Compose). Keystore sealer, biometric prompt, NFC reader mode, UI and themes. |
| `desktop/` | Lattice for computers (Compose Desktop). Master-password vault, sync, Linux packaging. |
| `fastlane/` | F-Droid store listing metadata. |

## Requirements

Android 11 (API 30) or newer, with a screen lock set. NFC and a camera are optional.

## License

GNU GPL v3 or later. See [LICENSE](LICENSE). All artwork is original.
