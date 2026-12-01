# Contactless payments: why not yet, and how a provider could plug in

## Why the app can't pay at a terminal

When you tap a card or phone, the terminal doesn't just read the card number. It asks the card to compute an **application cryptogram** with keys locked inside the card's chip. The bank checks that cryptogram. A phone can't produce one for your card, because it never has those keys, and the EMV reader in `core/emv` can't read them either.

Google Wallet, Samsung Wallet and Apple Pay solve this with **network tokenization**. The bank and the card network (Visa Token Service, Mastercard MDES) issue the phone its own token and keys. Access requires:

1. A commercial agreement with the card network or a token-service provider, plus certification.
2. Their SDKs, which are proprietary. F-Droid doesn't allow them in the main build.
3. Usually a backend server to manage token lifecycle, which this app deliberately doesn't have.

## The extension point

`core/src/main/kotlin/.../payments/ContactlessPaymentProvider.kt` defines the interface:

- `provision(card)` registers a stored card with a token service.
- `openSession(tokenId)` returns a `ContactlessSession` that answers terminal APDUs.

A future provider would:

1. Live in a separate Gradle module or a non-F-Droid build flavor if it needs proprietary code.
2. Add a `HostApduService` (Android Host Card Emulation) registered for the payment AIDs, which forwards `processCommandApdu` to the session.
3. Store token keys inside the same Keystore-sealed vault.

The app ships `NoPaymentProvider`, which reports that payments aren't available.

## What does work over NFC

**Reading** a physical card to import its number and expiry (`EmvCardReader`). This uses the same public records any terminal reads: SELECT PPSE → SELECT AID → GET PROCESSING OPTIONS → READ RECORD. Nothing is charged, and the app never sees the PIN, CVV or chip keys.
