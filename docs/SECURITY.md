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
- Lattice ignores forms inside its own app. It fills a security code only if you stored one yourself, and never saves one from a form.
- Logins are matched by registrable domain only when the page comes from a known browser package. Inside any other app, the `webDomain` a WebView reports is ignored and matching uses the app's package (a saved `androidapp://` URL, or the first two parts of the package reversed, so `com.github.android` gets `github.com` but `com.evil.github` gets nothing).
- Autofill never reads from or writes to the decoy wallet.
- Unsaved add/edit forms are kept in memory only (never on disk) for up to 15 minutes, so an auto-lock mid-way doesn't lose your typing. They reopen only in the same wallet (real or decoy) after you unlock.
- The autofill unlock prompt uses biometrics or your screen lock; the optional app PIN is not asked there.
- Android allows one autofill service at a time. Choosing Lattice replaces a password manager's autofill.

## App PIN and panic PIN

- The PIN is hashed with Argon2id (19 MiB, 2 passes, random 16-byte salt). Five wrong tries trigger a 30-second wait.
- Both the real and the panic PIN are checked on every attempt, so timing doesn't reveal which one exists.
- The panic PIN opens a second vault (`decoy-*` files) with the same hardware key. The UI is identical. Someone who can inspect the app's private storage (root, forensic extraction) can see that two vaults exist, so this protects against casual coercion, not a forensic lab.

## Auto-backup

- When you turn it on, Argon2id (64 MiB, 3 passes) turns your backup passphrase plus a random salt into a deterministic X25519 + ML-KEM-768 key pair. Only the public key and salt are kept; the private half and the passphrase are discarded.
- Each backup (`LTA1`, `.latticeauto`) is a hybrid envelope sealed to that public key, so the app can back up while locked-out of the private key. Restoring needs the passphrase.
- Backups land in a folder you pick through the system file picker (for example one Syncthing syncs). The app still has no internet permission.

## Sharing

- Each vault has a hybrid public key. A share is the item (minus any photo) sealed to the recipient's key in a `lattice-share:1:` string, Deflate-compressed, shown as a QR code or sent as text.
- Both screens show a 12-character safety code derived from the recipient's key. Compare them out loud to rule out a swapped key.
- Opening a share needs a fresh fingerprint/PIN check because it uses the private key.

## Reminders, widget and tile

- Reminder alarms store only the item id, kind and time. Item names are left out of notifications unless you turn that on, and notifications are marked private on the lock screen.
- The widget and tile store only the quick pass's id and just open the app, which still asks you to unlock.

## Choices and trade-offs

- **Security code is optional.** The CVV/CVC proves you hold the physical card, so storing it is your choice. It's hidden until you tap Reveal, autofill only fills it if you stored one, and it's never captured from forms you type into.
- **Biometric enrollment doesn't wipe the key** (`setInvalidatedByBiometricEnrollment(false)`). A wallet that silently loses everything when you add a fingerprint is worse in practice. Your screen lock still gates the key. If you remove the screen lock, Android destroys the key and the vault can't be decrypted. Keep an exported backup.
- **No cloud backup.** `allowBackup=false` is set and data-extraction rules exclude everything. The hardware key can't move to another phone anyway. Use the passphrase-protected export instead.
- **Backups** use Argon2id (64 MiB, 3 passes) and AES-256-GCM. The passphrase is the weakest link, so the app requires at least 10 characters.
- **Memory.** Decrypted items stay in memory while the app is unlocked and are dropped when it locks. Buffers holding keys are zeroed after use. The JVM can't guarantee every copy is gone.
- **Crypto library.** Bouncy Castle 1.80 lightweight API (ML-KEM, X25519, HKDF, Argon2, AES-GCM), so behaviour doesn't depend on the device's JCA providers.

## Threats this does **not** cover

- A phone that is rooted or running malware while the vault is unlocked.
- Someone who knows your screen-lock PIN and has your unlocked phone.
- Shoulder-surfing while a card number or password is revealed.
- Copied passwords: the clipboard is cleared after 60 seconds and marked sensitive, but a keyboard or clipboard app could still read it during that time.

## Reporting a vulnerability

Please open a private security advisory on the GitHub repository rather than a public issue.
