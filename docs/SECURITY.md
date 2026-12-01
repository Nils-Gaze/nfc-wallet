# Security design

## Short version

- The vault is one encrypted file. Every item, including its label, is inside it.
- Opening the vault needs a private key. That key is sealed by an AES-256 key in the phone's secure hardware (StrongBox or TEE). The hardware key can be used only for 15 seconds after you pass a fingerprint, face or screen-lock check.
- The vault file is encrypted with **AES-256-GCM**. Each save gets a fresh key, agreed through a **hybrid X25519 + ML-KEM-768** key encapsulation.
- The app has no internet permission. It blocks screenshots and locks itself when you leave it.

## "Quantum encryption" vs post-quantum cryptography

Lattice does **not** use quantum encryption. True quantum encryption (quantum key distribution) needs special optical hardware. What it uses is **post-quantum cryptography**: ordinary algorithms that run on normal phones and are designed to resist attacks from future quantum computers.

- **ML-KEM-768** (formerly Kyber) is the key-encapsulation standard NIST published in 2024 as FIPS 203. It is lattice-based, which is where the app's name comes from.
- It is used in **hybrid** mode together with X25519, the same idea as X-Wing and the hybrid key exchanges in TLS. The data stays safe as long as either algorithm is unbroken.
- AES-256 is already considered quantum-resistant. Grover's algorithm only halves its effective strength, which leaves about 128 bits.

For the on-device vault, the hybrid KEM is defence in depth. It matters most once vault data leaves the device, for example in future sync or sharing, where "harvest now, decrypt later" attacks are a real concern.

## Layers

```
 Fingerprint / face / screen lock
            │ (unlocks for 15 s)
            ▼
 Android Keystore AES-256-GCM key   ← never leaves StrongBox/TEE
            │ seals
            ▼
 Hybrid private key (X25519 + ML-KEM-768)    keys.json
            │ decapsulates
            ▼
 Per-save AES-256-GCM key  ──encrypts──▶  vault.bin
```

`vault.bin` format (`core/.../crypto/Envelope.kt`):

```
"LTV1" | X25519 ephemeral pub (32) | ML-KEM-768 ciphertext (1088) | nonce (12) | AES-GCM ciphertext+tag
```

The key is `HKDF-SHA256(ss_mlkem || ss_x25519, info = label || eph_pub || recipient_pub)`. The whole header is bound as AES-GCM associated data.

Saving only needs the **public** key, so editing items never prompts you. Reading needs the private key, which means going through the hardware key, which means authenticating.

## Autofill

- Filling a form in another app needs the same fingerprint/PIN check as opening the wallet, unless the wallet is already open. Autofill reads the cards without unlocking the app itself.
- Saving a card from a form needs only the public key. The card goes into its own sealed `inbox-*.bin` envelope and is merged (deduplicated by card number) at the next unlock. Nothing about it is readable in the meantime.
- Lattice ignores forms inside its own app and never fills or stores security codes.
- Android allows one autofill service at a time. Choosing Lattice replaces a password manager's autofill.

## Choices and trade-offs

- **No CVV/CVC field.** The security code proves you hold the physical card, so it shouldn't be stored.
- **Biometric enrollment doesn't wipe the key** (`setInvalidatedByBiometricEnrollment(false)`). A wallet that silently loses everything when you add a fingerprint is worse in practice. Your screen lock still gates the key. If you remove the screen lock, Android destroys the key and the vault can't be decrypted. Keep an exported backup.
- **No cloud backup.** `allowBackup=false` is set and data-extraction rules exclude everything. The hardware key can't move to another phone anyway. Use the passphrase-protected export instead.
- **Backups** use Argon2id (64 MiB, 3 passes) and AES-256-GCM. The passphrase is the weakest link, so the app requires at least 10 characters.
- **Memory.** Decrypted items stay in memory while the app is unlocked and are dropped when it locks. Buffers holding keys are zeroed after use. The JVM can't guarantee every copy is gone.
- **Crypto library.** Bouncy Castle 1.80 lightweight API (ML-KEM, X25519, HKDF, Argon2, AES-GCM), so behaviour doesn't depend on the device's JCA providers.

## Threats this does **not** cover

- A phone that is rooted or running malware while the vault is unlocked.
- Someone who knows your screen-lock PIN and has your unlocked phone.
- Shoulder-surfing while a card number is revealed.

## Reporting a vulnerability

Please open a private security advisory on the GitHub repository rather than a public issue.
