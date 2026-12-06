# Monica backup compatibility

`MonicaBackupCrypto.kt` is adapted from Monica Android's
`app/src/main/java/takagi/ru/monica/utils/PortableBackupCrypto.kt` and
`data/BackupEncryptionFormat.kt`. The package/object names were changed and the
two-value format enum was colocated; the cryptographic wire format is unchanged.
The accompanying license notice is in `LICENSE.txt` (GPL-3.0-or-later).

The synthetic public test fixture `monica-backup-encryption-vectors.json` was
copied from Monica Android's `app/src/test/resources/portable-backup-encryption-vectors.json`.
It contains no user data. Its fixed salts and nonces are used only by tests.

The archive adapter was written against these Monica Android sources:

- `transfer/DatabaseArchiveExporter.kt`: portable ZIP paths and record schemas.
- `utils/WebDavHelper.kt`: cloud backup paths, legacy CSV fallback and restoration.
- `utils/PortableSecretExportPolicy.kt`: portable plaintext versus installation-bound ciphertext.
- `data/model/SecureItemModels.kt` and `util/CsvPasswordData.kt`: secure-item and legacy payloads.
- `docs/storage/PORTABLE-BACKUP-ENCRYPTION-V2.md`: encrypted-envelope contract.

Reference checkout inspected on 2026-12-05,
using the upstream repository's `Monica for Android` directory.
The implementation and tests do not depend on that checkout at build or runtime.

V1 uses `MONICA_ENC_V1`, a 32-byte salt, 12-byte nonce, PBKDF2-HMAC-SHA256
(100,000 iterations), and AES-256-GCM with a 16-byte suffix tag. V2 uses
`MONICA_ENC_V2`, fixed KDF/cipher/flags bytes, big-endian iteration and length
fields, 600,000 iterations, and authenticates the full 68-byte header as AAD.
Both preserve password whitespace and Unicode without normalization. Export
uses V1 for compatibility; import accepts V1 and V2 and rejects unknown profiles.

No MDBX engine, native database library or additional runtime dependency is included.
