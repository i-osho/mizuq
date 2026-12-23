<p align="center">
  <img src="site/assets/banner.png" alt="mizuq — private local ledger for Android" width="100%" />
</p>

<h1 align="center">mizuq (水)</h1>

<p align="center">
  A fully local, privacy-first personal finance tracker for Android, built in Kotlin and Jetpack Compose for everyday banking, credit cards, and UPI in India.
</p>

<p align="center">
  <a href="https://mizuq.oshoraj.in">Website</a> ·
  <a href="https://github.com/i-osho/mizuq/releases">Releases</a> ·
  <a href="https://mizuq.oshoraj.in/about">About</a> ·
  <a href="https://mizuq.oshoraj.in/privacy-policy">Privacy Policy</a> ·
  <a href="https://mizuq.oshoraj.in/tos">Terms of Service</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

---

## Showcase

<p align="center">
  <img src="site/assets/mockup-showcase.png" alt="mizuq Modular Bento Dashboard across Dark and Washi Paper themes" width="100%" />
</p>

<p align="center">
  <img src="site/assets/mockup-stats.png" alt="mizuq opt-in analytics, monthly trends, top places, and credit card billing cycles" width="100%" />
</p>

<sub>All screenshots above are captured directly from the running Android app using anonymized sample data.</sub>

### Dark & Paper screens

| Home (Dark) | Accounts & Credit Cycle | Transactions (Dark) | Stats · Categories |
| :---: | :---: | :---: | :---: |
| <img src="site/assets/screen-home-dark.png" width="210" alt="Home screen in Dark mode" /> | <img src="site/assets/screen-accounts-dark.png" width="210" alt="Accounts screen with credit card cycle" /> | <img src="site/assets/screen-tx-dark.png" width="210" alt="Transactions screen in Dark mode" /> | <img src="site/assets/screen-stats-dark.png" width="210" alt="Stats category donut screen" /> |

| Home (Paper) | Accounts (Paper) | Stats · Flow & Recurring | Settings & Glass UI |
| :---: | :---: | :---: | :---: |
| <img src="site/assets/screen-home-paper.png" width="210" alt="Home screen in Paper mode" /> | <img src="site/assets/screen-accounts-paper.png" width="210" alt="Accounts screen in Paper mode" /> | <img src="site/assets/screen-flow-dark.png" width="210" alt="Monthly trend and recurring subscriptions" /> | <img src="site/assets/screen-settings-paper.png" width="210" alt="Settings screen with appearance thumbnails" /> |

---

## Download

> Signed APKs are published under [GitHub Releases](https://github.com/i-osho/mizuq/releases) once a release tag is cut.

| App | Package | Purpose | Link |
|---|---|---|---|
| **mizuq** (core, offline) | `com.mizuq.app` | Main app — **zero `INTERNET` permission** | [Latest release](https://github.com/i-osho/mizuq/releases/latest) |
| **mizuq Gmail Addon** (optional) | `com.mizuq.addon.gmail` | Read-only companion addon for allowlisted bank/merchant emails | [Latest release](https://github.com/i-osho/mizuq/releases/latest) |

### Installation notes
- Install **`mizuq`** first; it runs completely offline on its own.
- Only install **`mizuq Gmail Addon`** if you want optional email transaction alerts. Both APKs must come from the same release (shared signing certificate) so the signature-protected local IPC bridge (`com.mizuq.permission.GMAIL_ADDON_IPC`) can connect.
- Requires **Android 8.0 (API 26)** or newer. Optical liquid-glass refraction uses AGSL `RuntimeShader` on **Android 13+ (API 33+)** with a frosted fallback on older releases.

---

## Features

- **Offline core APK (`com.mizuq.app`):** declares zero network permissions — no cloud sync, no app accounts, no ads, no analytics, no telemetry.
- **Modular Bento Dashboard:** **Ink + Jade & Vermilion + Amber Gold** palette across OLED **Dark** and warm washi **Paper** themes (plus System default), split rupee/paise typography, dynamic launcher icon switched on exit, water-ripple theme transition, floating icons-only pill navbar with swipe navigation, automatic highest display refresh rate, and opt-in **Glass UI** with real optical light refraction.
- **Multi-account ledger:** bank, cash, wallet, card, and **credit card** accounts with exact `Long` paise integer arithmetic, computed balances, and transfers.
- **Credit card billing cycles:** configurable start day (1–28), resettable displayed cycle spend without deleting history, transfer-based bill repayments (never double-counted), due/overdue ribbons on Home & Accounts, and configurable repayment reminders (default 15 days after cycle end).
- **Automatic SMS capture:** linear-time Google RE2/J bank templates match allowlisted headers strictly in memory (raw SMS text is never persisted). Supports credit-card keyword routing, single-bank fallback when account digits are missing, and grouped one-tap bulk linking in the Inbox.
- **First-class manual entry:** fast add/edit/repeat/delete with undo, duplicate detection against manual entries, merchant normalization, categories with user overrides, and instant search & filters.
- **Optional read-only Gmail addon (`com.mizuq.addon.gmail`):** separate APK requesting only `https://www.googleapis.com/auth/gmail.readonly` for allowlisted financial senders (including `bank.in` domains) with SPF/DKIM/DMARC verification, in-memory HTML-to-text parsing, zero token persistence, and signature-protected local IPC.
- **Tiered statistics:** basic overview, category donut breakdown, and account balances from day one; opt-in advanced statistics (savings rate, MoM deltas, top places, extremes, weekday/hour/day-of-month patterns, 12-month trend, recurring subscription detection) gated in `:domain`.
- **Encrypted storage & backups:** Room (schema **v3**) encrypted with SQLCipher using a 256-bit key wrapped by Android Keystore (`android:allowBackup="false"`), plus passphrase-encrypted `.mizuqbak` backups (`MIZUQBK1`, Argon2id + XChaCha20-Poly1305) inside Backup & restore alongside formula-neutralized CSV export behind a mandatory 10-second safety countdown every time.
- **Privacy controls:** optional biometric/device-credential app lock, `FLAG_SECURE` screenshot blocking, and an in-memory anonymized SMS/email sample reporter.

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
| `:data` | Android library: Room **v3** + SQLCipher (`MIGRATION_1_2`, `MIGRATION_2_3`, covering index `idx_tx_stats_cover`), Keystore key wrapping, repositories, Lazysodium/JNA backup crypto |
| `:sms` | Android library: `SmsReceiver`, batched `SmsInboxImporter`, `SmsIngestionCoordinator`, `JobScheduler` reconciler (`SmsReconcileJobService`) |
| `:app` | Core offline Android app (`com.mizuq.app`, v`0.1.0`): Compose Modular Bento UI, ViewModels, Hilt wiring, AGSL liquid-glass shader, `HorizontalPager` navigation, signature-protected `GmailAddonBridgeProvider` |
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
