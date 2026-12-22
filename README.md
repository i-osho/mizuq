# mizuq

A fully local, privacy-first personal finance tracker for Android, built in Kotlin and Jetpack Compose for everyday banking and UPI in India.

- **Website:** [mizuq.oshoraj.in](https://mizuq.oshoraj.in)
- **Privacy Policy:** [mizuq.oshoraj.in/privacy-policy](https://mizuq.oshoraj.in/privacy-policy)
- **Terms of Service:** [mizuq.oshoraj.in/tos](https://mizuq.oshoraj.in/tos)
- **License:** [Apache-2.0](LICENSE)

---

## Download

> Signed APKs will be published under [GitHub Releases](https://github.com/i-osho/mizuq/releases) once releases are uploaded.

| App | Package | Purpose | Link |
|---|---|---|---|
| **mizuq** (core, offline) | `com.mizuq.app` | Main app — **zero `INTERNET` permission** | [Latest release](https://github.com/i-osho/mizuq/releases/latest) |
| **mizuq Gmail Addon** (optional) | `com.mizuq.addon.gmail` | Read-only companion addon for allowlisted bank/merchant emails | [Latest release](https://github.com/i-osho/mizuq/releases/latest) |

### Installation notes
- Install **`mizuq`** first; it works completely offline on its own.
- Only install **`mizuq Gmail Addon`** if you want optional email transaction alerts. Both APKs must come from the same release (shared signing key) so the signature-protected local IPC bridge can connect.
- Requires **Android 8.0 (API 26)** or newer. Optical liquid-glass refraction uses AGSL `RuntimeShader` on **Android 13+ (API 33+)** with a frosted fallback on older versions.

---

## Features

- **Offline core APK (`com.mizuq.app`):** declares no network permissions — no cloud sync, no accounts, no ads, no analytics, no telemetry.
- **Multi-account ledger:** bank, cash, wallet, card, and **credit card** accounts with exact `Long` paise integer arithmetic, computed balances, and transfers.
- **Credit card billing cycles:** configurable cycle start day (1–28), resettable displayed cycle spend without deleting history, transfer-based repayments (no double-counting), due/overdue badges, and configurable repayment reminders (default 15 days after cycle end).
- **Automatic SMS capture:** linear-time RE2/J bank templates match allowlisted headers in memory (raw SMS text is never persisted). Supports credit-card keyword routing, single-bank fallback when account digits are missing, and grouped one-tap bulk linking in the Inbox.
- **First-class manual entry:** fast add/edit/repeat/delete with undo, duplicate detection against manual entries, merchant normalization, categories with user overrides, and instant search/filters.
- **Optional read-only Gmail addon (`com.mizuq.addon.gmail`):** separate install requesting only `https://www.googleapis.com/auth/gmail.readonly` for allowlisted financial senders with SPF/DKIM/DMARC verification, in-memory HTML-to-text parsing, zero token persistence, and signature-protected local IPC.
- **Statistics:** basic overview, category breakdown, and account balances from day one; opt-in advanced statistics (savings rate, MoM deltas, top merchants, extremes, weekday/hour patterns, 12-month trend, recurring detection) gated in `:domain`.
- **Encrypted storage & backups:** Room (schema v3) encrypted with SQLCipher using a 256-bit key wrapped by Android Keystore (`android:allowBackup="false"`), plus passphrase-encrypted `.mizuqbak` backups (`MIZUQBK1`, Argon2id + XChaCha20-Poly1305) inside Backup & restore alongside unencrypted CSV export (formula-neutralized, mandatory 10-second safety countdown every time).
- **UI & privacy polish:** monochrome Paper and Dark themes (plus System default), dynamic launcher icon switched on exit, water-ripple theme transition, truly floating icons-only navbar with horizontal swipe navigation, opt-in **Glass UI** with optical refraction, biometric/device-credential app lock, `FLAG_SECURE`, and an in-memory anonymized sample reporter.

---

## Permissions

| APK | Permissions | Notes |
|---|---|---|
| `com.mizuq.app` (`standardRelease`) | `READ_SMS`, `RECEIVE_SMS`, `USE_BIOMETRIC`, `USE_FINGERPRINT` | Zero network permissions. SMS is optional; manual entry works without it. |
| `com.mizuq.addon.gmail` (`release`) | `INTERNET`, `ACCESS_NETWORK_STATE`, `com.mizuq.permission.GMAIL_ADDON_IPC` | Zero SMS or storage permissions. HTTPS only to `gmail.googleapis.com`. |

---

## Modules

| Module | Role |
|---|---|
| `:domain` | Pure Kotlin/JVM module (explicit API mode): models, `Long` paise money math, credit card cycle logic, RE2/J parser, `SampleAnonymizer`, merchant normalizer, categorizer, recurring detection, statistics, backup codec, CSV exporter |
| `:data` | Android library: Room v3 + SQLCipher (`MIGRATION_1_2`, `MIGRATION_2_3`, covering index `idx_tx_stats_cover`), Keystore key wrapping, repositories, Lazysodium/JNA backup crypto |
| `:sms` | Android library: `SmsReceiver`, batched `SmsInboxImporter`, `SmsIngestionCoordinator`, `JobScheduler` reconciler (`SmsReconcileJobService`) |
| `:app` | Core offline Android app (`com.mizuq.app`): Compose UI, ViewModels, Hilt wiring, AGSL liquid-glass shader, `HorizontalPager` navigation, signature-protected `GmailAddonBridgeProvider` |
| `:gmail-addon` | Optional companion APK (`com.mizuq.addon.gmail`): `AuthorizationClient` (`gmail.readonly` only), HTTPS `gmail.googleapis.com` client, HTML-to-text, SPF/DKIM/DMARC check |
| `:tools` | JVM tools: `:tools:evalCorpus` parser accuracy evaluator and synthetic data generator |
| `rules/` | Data-driven bank rule files (Axis, HDFC, ICICI, Kotak, PNB, SBI, slice), `_reject.toml`, and `merchants.toml` |
| `testdata/` | Anonymized SMS, email, and golden backup fixtures (`v1.mizuqbak`) |

---

## Build & Verify

```bash
./gradlew spotlessCheck detekt
./gradlew :domain:test :gmail-addon:testDebugUnitTest
./gradlew :tools:evalCorpus
./gradlew lint assembleStandardDebug assembleStandardRelease :gmail-addon:assembleDebug :gmail-addon:assembleRelease
bash scripts/check-manifest-permissions.sh
```

Device instrumented tests (unlocked Android device or emulator via `adb`):

```bash
./gradlew :data:connectedDebugAndroidTest
```

Release signing reads `MIZUQ_KEYSTORE_PATH`, `MIZUQ_KEYSTORE_PASSWORD`, `MIZUQ_KEY_ALIAS`, and `MIZUQ_KEY_PASSWORD` so both APKs share the same signing certificate required for `com.mizuq.permission.GMAIL_ADDON_IPC`. See [`.github/workflows/release.yml`](.github/workflows/release.yml).

---

## Documentation

- [Architecture](docs/architecture.md)
- [Privacy & Security Model](docs/privacy.md)
- [Encrypted Backup Format (`MIZUQBK1`)](docs/backup-format.md)
- [Adding a Bank Rule File](docs/adding-a-bank.md)

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
