# Lattice Wallet

A free, open-source Android wallet for payment cards, loyalty cards, tickets, passes, IDs and crypto receive addresses. Everything sits in one encrypted vault on your phone. Built for [F-Droid](https://f-droid.org): no Google Play Services, no proprietary SDKs, no trackers, and no internet permission.

## Features

- **Encrypted vault.** The key lives in Android Keystore secure hardware and unlocks with your fingerprint, face or screen lock. On top of that sits hybrid post-quantum encryption (X25519 + ML-KEM-768). Details are in [docs/SECURITY.md](docs/SECURITY.md).
- **Wallet-style layout.** The home screen has a quick-access card carousel, a category grid and recent items.
- **Barcodes and QR codes.** Loyalty cards and tickets display at full screen brightness, and you can scan them in with the camera. Supported formats: QR, Code 128, Code 39, EAN-13/8, UPC-A, ITF, PDF417, Aztec and Data Matrix.
- **NFC card import.** Hold a contactless bank card to the phone and it fills in the number and expiry. The app reads only what any shop terminal can see.
- **Autofill.** Once you pick Lattice as your autofill service in Android settings, card fields in other apps and browsers offer your saved cards (after a fingerprint/PIN check if the wallet is locked). When you type a new card into a form, Android asks whether to save it to Lattice. That save works even while the wallet is locked: the card is encrypted with the vault's public key and merged in the next time you unlock. Security codes are never filled or saved.
- **Two looks.** *Clean* is minimal and comes in light and dark. *Neon* is a cyberpunk night mode with cut corners, glow and scanlines.
- **Encrypted backups.** Backups are passphrase-protected `.lattice` files (Argon2id + AES-256-GCM).
- **Crypto (early).** You can save watch-only receive addresses and show them as QR codes. The app never stores private keys.

### What it doesn't do (yet)

**Tap-to-pay at shop terminals.** Real contactless payments need per-transaction cryptograms from card-network tokenization services (Visa VTS, Mastercard MDES). Those require commercial agreements and proprietary SDKs. The code has an extension point for a payment provider (`ContactlessPaymentProvider`), but nothing implements it. See [docs/PAYMENTS.md](docs/PAYMENTS.md).

## Building

Requirements: JDK 17+ and the Android SDK (API 35). Android Studio works, or you can build from the command line:

```sh
./gradlew :core:test          # crypto, vault format and EMV parser tests (pure JVM)
./gradlew :app:assembleDebug  # app/build/outputs/apk/debug/app-debug.apk
```

GitHub Actions builds a debug APK on every push. You can download it from the run's artifacts.

## Project layout

| Path | What |
|---|---|
| `core/` | Pure Kotlin, no Android. Hybrid KEM, envelope format, autofill field classifier, passphrase backups, vault repository, item model, card-number utilities, EMV contactless reader, payment and crypto extension points. All unit-tested. |
| `app/` | Android app (Jetpack Compose). Keystore sealer, biometric prompt, NFC reader mode, UI and themes. |
| `fastlane/` | F-Droid store listing metadata. |

## Requirements

Android 11 (API 30) or newer, with a screen lock set. NFC and a camera are optional.

## License

GNU GPL v3 or later. See [LICENSE](LICENSE). All artwork is original.
