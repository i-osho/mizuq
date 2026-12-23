# Encrypted Backup Format (`MIZUQBK1`)

Encrypted backups (`.mizuqbak`) are the sole migration path between phones because SQLCipher database keys are wrapped by non-exportable Android Keystore keys.

## Wire Layout

All multi-byte integers are **big-endian**. The entire 59-byte header is passed verbatim as AEAD Associated Data (AAD), making header fields tamper-evident.

| Offset | Length | Field | Value / Notes |
|---|---|---|---|
| `0` | 8 B | `magic` | ASCII `"MIZUQBK1"` |
| `8` | 2 B | `format_version` | `u16`, currently `1` |
| `10` | 1 B | `kdf_id` | `u8`, `1` = Argon2id (parallelism fixed at `1`) |
| `11` | 4 B | `memory_kib` | `u32`, default `65536` (64 MiB); accepted bounds `8192..524288` |
| `15` | 4 B | `iterations` | `u32`, default `3`; accepted bounds `1..20` |
| `19` | 16 B | `salt` | Cryptographically random per backup |
| `35` | 24 B | `nonce` | Cryptographically random XChaCha20-Poly1305 nonce |
| `59` | var | `ciphertext` | `XChaCha20-Poly1305(key, nonce, gzip(jsonPayload), aad=header[0..59])` including 16-byte Poly1305 tag |

Implementation: `BackupFormat.kt` and `BackupCodec.kt` in `:domain`, plus native libsodium via Lazysodium/JNA in `:data`.

## Payload Contents

The decrypted, decompressed payload is versioned `kotlinx.serialization` JSON (`BackupSnapshot`):

- **Included**: accounts, categories, transactions, category overrides, suppressed keys, settings (including `advanced_stats_enabled` and theme preference), and optionally pending inbox items.
- **Excluded**: database encryption key, Android Keystore material, raw SMS/email text, Google credentials, Gmail checkpoint, and runtime app-lock state.

## Passphrase Policy

- Minimum length: **8 characters**; recommended: **12+ characters** (strength meter in Backup UI).
- **No recovery exists**: losing the passphrase makes the backup permanently unreadable.
- Passphrases are handled as `CharArray` and zeroed after derivation in a `finally` block (best effort on the JVM).

## Restore Behavior

1. Validates header magic, bounds, and `format_version`. Newer versions fail explicitly with `UnsupportedNewerVersion`.
2. Wrong passphrase, truncated bytes, tampered header, or corrupted ciphertext all return the same generic `InvalidBackup` error.
3. Shows a preview (account count, transaction count, date range) before applying.
4. User picks **Replace** (wipe and load) or **Merge** (match by `id`, skip existing rows).
5. Runs inside a **single database transaction** — any failure rolls back completely.

## Golden Fixtures

- `testdata/backups/v1.mizuqbak` (documented in `testdata/backups/README.md`) is tested on every `:data:connectedDebugAndroidTest` run to guarantee backward compatibility.
- Device benchmark (`CPH2651`): 50,000 encrypted transactions compress and encrypt to ~743 KiB.
