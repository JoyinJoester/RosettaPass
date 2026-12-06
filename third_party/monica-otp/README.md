# Monica OTP migration format

OtpQrCodec.kt adapts the migration field mapping, Base32 conversion, account label
normalization and bounded wire reader from Monica Android's
`app/src/main/java/takagi/ru/monica/util/TotpUriParser.kt`, inspected 2026-12-06.
GPL-3.0-or-later, see LICENSE.txt. Source SHA-256 is in upstream-sha256.txt.

RosettaPass adds immutable multi-QR batch collection (Monica rejects multi-QR
batches), strict duplicate/overflow checks, safe error messages, standard-URI
validation and conversion into the existing VaultBundle model.

QR decoding uses ZXing core 3.5.3 and JourneyApps BarcodeView 4.3.0, both Apache-2.0.
The optional camera preview is lifecycle controlled. No ML model, Play Services
scanner, network permission or protobuf runtime is added.
