# Security

Room receives authenticated envelopes protected by a device-bound Android Keystore AES-256 key. AES-GCM authenticates each record identity or attachment chunk position as associated data. Keystore-generated IVs are stored with the ciphertext. The database can expose opaque identifiers, counts and ciphertext sizes. Automatic backups are disabled.

BiometricPrompt controls access to the UI when app lock is enabled. The vault key remains available to the app's background reminder worker so it can schedule private notifications while the UI is locked. Protect the device itself with a screen lock. Explicit encrypted exports use PBKDF2-HMAC-SHA256 with 600,000 iterations and an independent random 128-bit salt, plus AES-256-GCM with a separate random 96-bit nonce and authenticated format header. Restore verifies the container before opening a merge transaction. Existing record IDs are preserved on merge.

Use synthetic files in debug builds and reports. To report a security issue, contact the project maintainer privately with a synthetic reproduction.
