# Architecture

mizuq separates pure business logic, encrypted storage, SMS ingestion, Compose UI, and the optional Gmail companion APK across strict Gradle module boundaries.

## Module Dependency Graph

```mermaid
flowchart TD
    app[":app (com.mizuq.app, offline)"] --> data[":data (Room + SQLCipher)"]
    app --> sms[":sms (receiver + importer)"]
    app --> domain[":domain (pure Kotlin/JVM)"]
    sms --> data
    sms --> domain
    data --> domain
    addon[":gmail-addon (com.mizuq.addon.gmail)"] --> domain
    addon -. "Signature IPC (ParsedTxn only)" .-> app
    tools[":tools (evalCorpus / data gen)"] --> domain
```

- Dependency arrows never reverse. `:domain` has zero Android dependencies and enforces Kotlin explicit API mode.
- ViewModels and Composables hold presentation state only; parsing, dedupe, categorization, recurring detection, statistics, CSV escaping, backup serialization, and sample anonymization live in `:domain`.

## Storage & Schema v3

- Database: Room 2.8.5 backed by SQLCipher (`net.zetetic:sqlcipher-android`) in WAL mode with `PRAGMA foreign_keys = ON`.
- Key wrapping: random 256-bit DB key generated on first launch, wrapped by a non-exportable AES-256-GCM key in Android Keystore (not auth-bound so the SMS receiver can run while locked), stored in `noBackupFilesDir`.
- Invariants: SQLite `BEFORE INSERT`/`BEFORE UPDATE` triggers reject negative `amount_paise`, transfers without `transfer_account_id`, non-transfers with `transfer_account_id`, and self-transfers.
- Migrations: non-destructive only. `MIGRATION_1_2` adds covering index `idx_tx_stats_cover(occurred_at, account_id, kind, amount_paise)` so monthly trend, kind totals, and account spend execute as index-only scans (validated by `MigrationTestHelper` in `MizuqDatabaseTest`). `MIGRATION_2_3` adds credit card billing cycle metadata and repayment reminder columns.
- Balances are always computed (`opening + income - expense + transfersIn - transfersOut`), never persisted.

## Automatic Capture & Dedupe

1. **SMS (`:sms`)**:
   - `SmsReceiver` reassembles multipart messages in memory and runs under `goAsync()` with an 8-second timeout.
   - `SmsInboxImporter` checks `SmsAllowlist` on `ADDRESS` before reading `BODY`, then tracks separate counts for `inserted`, `merged`, `pending`, `ignored`, `unrecognized`, and `duplicates`.
   - `SmsReconcileJobService` uses platform `JobScheduler` (avoiding WorkManager's extra merged permissions).
   - User-added custom sender headers pass `matchAllBanks = true` to `MessageParser` after passing `SmsAllowlist`.
2. **Optional Gmail Addon (`:gmail-addon`)**:
   - Distributed as a separate APK (`com.mizuq.addon.gmail`) to keep `com.mizuq.app` free of `INTERNET` and Google Play Services.
   - Both APKs share the custom signature-level permission `com.mizuq.permission.GMAIL_ADDON_IPC` and verify caller signing certificates via `PackageManager.checkSignatures`.
   - The addon parses emails in memory with `MessageParser(channel = EMAIL)` and sends only structured `ParsedTxn` fields to `GmailAddonBridgeProvider` (`forceInbox = true` so new email transactions land in Inbox first unless merged with an existing SMS reference).
3. **Dedupe**:
   - Runs atomically inside a DB transaction across `transactions` and `pending_transactions`.
   - Primary key: `dedupeKey` (UPI RRN / bank reference); exact `rawTextHash` prevents duplicate re-scans; `suppressed_keys` stops deleted auto-transactions from resurrecting; manual entries are never silently merged (flagged via `possibleDuplicateOf`).

## UI & Navigation

- Single `MainActivity` extending `FragmentActivity` (for `BiometricPrompt` app lock) with reactive `FLAG_SECURE`.
- Top-level shell (`MizuqRoute.kt`) hosts a 5-page `HorizontalPager` (`home`, `accounts`, `transactions`, `stats`, `settings`) synchronized with the floating icon pill navbar, centered lowercase top bar (transparent `水` mark on `home`), Inbox dot badge, and quick-add FAB (`home` and `transactions` only).
- Modular Bento Dashboard (`BentoPrimitives.kt`, `WalletAccountCard.kt`) uses the Ink + Jade/Vermilion/Amber Gold palette with refined AGSL frosted Liquid Glass overlays (`LiquidGlass.kt`) and automatic highest display refresh rate.
- Theme switching (`System` / `Paper` / `Dark`) renders a `PixelCopy`-backed expanding water-ripple overlay (`WaterRippleThemeTransition.kt`) and syncs `.LauncherDark` / `.LauncherLight` launcher aliases when exiting the app.
