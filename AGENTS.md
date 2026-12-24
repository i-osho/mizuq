# AGENTS.md

Guidance for AI coding agents (and human contributors) working in this repository.
Read this file fully before making changes.

Working name: mizuq

---

## 1. Project summary

A fully local, privacy-first personal finance tracker for Android, in the spirit of Ivy Wallet, built for everyday users in India. Written in Kotlin with Jetpack Compose.

- Multiple accounts (bank, cash, wallet, card) with balances and transfers between them.
- Automatic capture from bank and UPI SMS is the **primary source of transactions** and is requested during onboarding.
- **Manual entry is first-class**: a quick-add action is always one tap away (cash payments, missed messages, corrections), and any transaction can be edited or deleted.
- **Gmail is an opt-in secondary source** (read-only access, off by default) for finding spend information in bank and merchant emails. It exists only in the `gmail` build flavor (see section 12).
- Available from the first launch: account balances, monthly spend, income and net, and category spending views.
- **Advanced statistics** (month-over-month change, top places, time patterns, trends, subscriptions) are **opt-in**, enabled by the user from the Statistics screen or Settings.
- Encrypted backup file the user can restore on a new phone.
- No cloud, no app accounts, no analytics. The default `standard` build declares **no INTERNET permission**. The optional `gmail` build adds network access for the Gmail feature only.

### Goals
- Zero-effort capture: a new transaction SMS appears within seconds.
- Ivy-style multi-account model with correct balances.
- Fast, flexible manual entry, so the ledger stays correct even when messages are missed.
- Accurate parsing across many Indian banks, extensible through data files.
- Correct totals: one payment seen in several messages is counted once.
- Useful, correct statistics with clearly defined formulas.
- Safe phone migration through a passphrase-encrypted backup.
- Production quality: tested, signed releases, documented, crash-safe.

### Non-goals (do not build unless explicitly requested)
- Desktop, web, iOS, or cross-platform UI frameworks
- Cloud sync, user accounts, any server component, any network call (the only exception is the opt-in Gmail feature in the `gmail` flavor)
- Bank account linking, Account Aggregator, open banking
- Reading Gmail beyond transaction-related emails from allowlisted senders; sending, modifying or deleting email; other mail providers
- Budgets, bill payments, investments, multi-currency conversion
- Telemetry, crash reporters that upload data, ads
- ML or LLM features

---

## 2. Tech stack

Versions change quickly: check current stable versions and maintenance status of every library before adding it, and pin versions in the Gradle version catalog.

| Layer | Choice |
|---|---|
| Language | Kotlin (JVM target for pure modules) |
| UI | Jetpack Compose, Material 3, Navigation Compose |
| Architecture | MVVM: ViewModel + StateFlow, coroutines and Flow, unidirectional data flow |
| DI | Hilt (KSP) |
| Database | Room on top of SQLCipher (`net.zetetic:sqlcipher-android` via Room's `SupportOpenHelperFactory`) |
| Key protection | Android Keystore (AES-256-GCM wrapping of the DB key) |
| Gmail (opt-in, `gmail` flavor only) | Google Identity Services Authorization API for Android (`gmail.readonly` scope) plus the Gmail REST API over OkHttp or the Google API client library; check the current recommended approach |
| Regex for parsing | RE2/J (`com.google.re2j`), linear-time, safe against ReDoS |
| Rule files | TOML (`ktoml` or `tomlj`, pick one after checking maintenance) |
| Backup crypto | Preferred: libsodium via Lazysodium-android (Argon2id `crypto_pwhash` + XChaCha20-Poly1305). Fallback: Bouncy Castle Argon2 + Tink `subtle.XChaCha20Poly1305`. Decide after the crypto spike (section 19). |
| Serialization | `kotlinx.serialization` (JSON) for backup payloads |
| Compression | `java.util.zip` GZIP (no extra dependency) |
| Time and money | `java.time` (minSdk 26 supports it natively); money as `Long` paise |
| Charts | Compose Canvas or a small Compose chart library (keep dependencies minimal) |
| Testing | JUnit 5 or 4 for JVM, kotest-property for property tests, Turbine for Flow tests, Compose UI tests, AndroidX instrumented tests |
| Quality | Spotless (ktlint), Detekt, Android Lint, Kotlin explicit API mode in `:domain` |
| CI | GitHub Actions |

minSdk 26. targetSdk: latest stable. Build with Gradle Kotlin DSL and a version catalog (`libs.versions.toml`).

---

## 3. Repository layout

```
paisa/
├─ AGENTS.md
├─ settings.gradle.kts
├─ gradle/libs.versions.toml
├─ domain/                    pure Kotlin/JVM module, NO Android dependencies
│  └─ src/{main,test}/        models, money, parser, merchant normalization, categorizer,
│                             recurring detection, stats functions, backup format and snapshot logic
├─ data/                      Android library: Room + SQLCipher, DAOs, repositories, Keystore,
│                             backup crypto implementation, SAF helpers, settings
├─ sms/                       Android library: SMS receiver, inbox importer, reconciler, allowlist
├─ gmail/                     Android library, `gmail` flavor only: authorization, Gmail API client, email fetch and sync (the ONLY module allowed to use the network)
├─ app/                       Compose UI, ViewModels, navigation, Hilt wiring, manifest
├─ rules/                     bank templates (one TOML per bank), merchants.toml, _reject.toml
│                             (packaged into app assets and used as test resources)
├─ testdata/
│  ├─ sms/                    ANONYMIZED messages + expected outputs
│  ├─ statements/             anonymized CSV samples
│  ├─ emails/                 ANONYMIZED bank/merchant emails (HTML and plain text) + expected outputs
│  └─ backups/                golden backup files, one per format version
├─ tools/                     JVM tasks: parser corpus eval, synthetic data generator
├─ scripts/                   CI helpers (e.g. merged-manifest permission check)
└─ docs/                      architecture, privacy model, backup format, adding-a-bank
```

Dependency direction (never reverse): `app` -> `data`, `sms`, `domain`, and `gmail` (gmail flavor only). `sms` -> `data`, `domain`. `gmail` -> `data`, `domain`. `data` -> `domain`. `domain` depends on no Android code and no other module.

Rules:
- All business logic (parsing, dedupe rules, categorization, statistics, recurring detection, backup snapshot and format logic) lives in `:domain` as pure, testable Kotlin.
- `:data` implements interfaces declared in `:domain` (repositories, `BackupCrypto`, key provider).
- `:domain` declares an `EmailTransactionSource` interface. The `standard` flavor binds a no-op implementation; the `gmail` flavor binds the real one from `:gmail`. Hilt bindings live in flavor-specific source sets.
- Composables and ViewModels contain no business rules, only presentation state.

---

## 4. Commands

```bash
# Quality
./gradlew spotlessCheck detekt lint

# Tests
./gradlew :domain:test                       # fast, pure JVM
./gradlew testDebugUnitTest                  # all JVM unit tests
./gradlew connectedDebugAndroidTest          # Room/SQLCipher, receiver, Compose UI (device or emulator)

# Parser corpus evaluation (prints per-bank accuracy, fails below the target)
./gradlew :tools:evalCorpus

# Synthetic data for performance checks
./gradlew :tools:generateData --args="--txns 50000"

# Build
./gradlew assembleStandardDebug assembleGmailDebug
./gradlew assembleStandardRelease assembleGmailRelease
./scripts/check-manifest-permissions.sh      # standard: fails on INTERNET or any network permission; gmail: allows only INTERNET and ACCESS_NETWORK_STATE beyond the base set
```

A task is not done until spotless, detekt, lint, unit tests, and (when `data`, `sms` or `app` change) the relevant instrumented tests pass.

---

## 5. Domain model

```kotlin
@JvmInline value class AccountId(val value: String)
@JvmInline value class TxId(val value: String)
@JvmInline value class CategoryId(val value: String)

data class Account(
    val id: AccountId,
    val name: String,
    val kind: AccountKind,            // BANK, CASH, WALLET, CARD, OTHER
    val currency: String = "INR",     // stored for future use; v1 is INR only
    val openingBalancePaise: Long,
    val bank: String?,                // rule-file id, used to auto-link SMS (e.g. "hdfc")
    val accountTail: String?,         // last 4 digits only
    val color: String?,
    val icon: String?,
    val sortOrder: Int,
    val archived: Boolean,
    val createdAt: Long,              // epoch millis UTC
    val updatedAt: Long,
)

data class Transaction(
    val id: TxId,
    val accountId: AccountId,
    val kind: TxKind,                 // EXPENSE, INCOME, TRANSFER
    val amountPaise: Long,            // always >= 0
    val occurredAt: Long,             // epoch millis UTC
    val transferAccountId: AccountId?,// destination, only when kind == TRANSFER
    val dedupeKey: String?,           // UPI RRN / bank reference when present
    val merchantRaw: String?,
    val merchant: String?,            // normalized
    val categoryId: CategoryId?,
    val categorySource: CategorySource, // RULE, USER_OVERRIDE, MANUAL
    val source: Source,               // SMS, EMAIL, CSV_IMPORT, MANUAL
    val rawTextHash: String?,         // hash of the source SMS or email, for exact-duplicate detection
    val note: String?,
    val userEdited: Boolean,          // true once the user changes any field; automatic sources never overwrite edited fields
    val possibleDuplicateOf: TxId?,   // set when an automatic transaction resembles a manual one; the user resolves it
    val createdAt: Long,
    val updatedAt: Long,
)

/** Parser output, not yet stored. Direction DEBIT maps to EXPENSE and CREDIT to INCOME by default. */
data class ParsedTxn(
    val direction: Direction,
    val amountPaise: Long,
    val occurredAt: Long,
    val bank: String?,
    val accountTail: String?,
    val merchantRaw: String?,
    val reference: String?,
    val balancePaise: Long?,
    val rawTextHash: String,
    val source: Source,               // SMS or EMAIL
)
```

Balance of an account = `openingBalance + income - expense + transfersIn - transfersOut`. It is **computed**, never stored. SMS-reported balances are optional hints and never overwrite the computed balance.

Rules:
- Money is `Long` paise everywhere. Never `Float` or `Double` for money. Ratios and percentages may be `Double`.
- Timestamps are epoch millis UTC. Local-time logic (month boundaries, weekdays, hours) uses the device `ZoneId`, passed into domain functions as a parameter (never read from a global inside `:domain`).
- Never store full account or card numbers, OTPs or PINs. Last 4 digits only.
- Raw SMS text is **never persisted**. Store only `rawTextHash`.
- Transfers are excluded from income and expense statistics. They only affect balances.
- Invariants (`amountPaise >= 0`, `transferAccountId != null` iff kind is TRANSFER) are enforced in the domain and repository layer, and by DB triggers added in migration SQL where practical (Room annotations cannot express CHECK constraints).

---

## 6. Parser engine

Input: message text (SMS body, or email converted to plain text), sender (SMS sender ID or email address), received timestamp, and channel (`SMS` or `EMAIL`). Output: `ParseResult.Parsed(ParsedTxn)`, `ParseResult.Ignored(reason)`, or `ParseResult.Unrecognized`. It must never throw on arbitrary input and never guess.

### Pipeline
1. **Reject layer** (`rules/_reject.toml`): OTPs, promos, balance-only alerts, login alerts, bill reminders, credit-limit messages.
2. **Sender match**: select candidate bank files by sender ID pattern (e.g. `^[A-Z]{2}-HDFCBK$`). For email, match the From address against the literal `email_senders` list.
3. **Template match**: try templates whose `channel` matches, in file order; first match wins.
4. **Extract and normalize**: amount (strip commas, `Rs.`, `INR`), date formats, account tail, merchant, reference, balance.
5. **Emit** `Parsed`, `Ignored`, or `Unrecognized`.

### Regex safety
Rule patterns are executed with **RE2/J**, not `java.util.regex`, so no pattern can cause catastrophic backtracking. Consequences for rule authors: no lookahead, lookbehind or backreferences. Named groups use `(?P<name>...)`.

### Rule file format (`rules/<bank>.toml`)
```toml
id = "examplebank"
sender_patterns = ["^[A-Z]{2}-EXMPBK$"]
email_senders = ["alerts@examplebank.example"]   # literal addresses or domains; used only by the optional Gmail source

[[templates]]
name = "upi_debit"
channel = "sms"                 # "sms" (default) or "email"
direction = "debit"
# Recognized named groups: amount, account, merchant, ref, date, balance
pattern = '''(?i)Rs\.?\s?(?P<amount>[\d,]+\.?\d*)\s+debited\s+from\s+A/c\s+(?:XX|\*+)(?P<account>\d{4}).*?(?:to|trf to)\s+(?P<merchant>.+?)\s+Ref\s+No\s+(?P<ref>\d{9,12})'''
date_formats = ["dd-MM-yy", "ddMMMyy"]
```

Editing rules:
- Every new or changed template ships with at least 3 anonymized positive samples and 1 near-miss negative in `testdata/sms/`.
- Keep one bank per file. Do not edit one bank's file to fix another bank's message.
- Parsing runs off the main thread.

### Acceptance targets
- `:tools:evalCorpus` reports at least 95% correct on the labelled corpus and zero false positives on OTP and promo messages.
- Property tests with random and adversarial input: no exceptions, bounded runtime.

---

## 7. Accounts, SMS linking, and the Inbox

- Each account may carry `bank` and `accountTail`. A parsed SMS with a matching (bank, tail) goes straight into that account.
- If no account matches, the parsed transaction goes into a **pending inbox** (`pending_transactions` table), not into any account. The user links it to an existing account or creates one. An option "always link this bank and tail to this account" saves the mapping on the account.
- Dedupe runs across both `transactions` and `pending_transactions`.
- Email-sourced transactions (gmail flavor) also land in the Inbox first by default, flagged with their source, because email senders can be forged.
- Transfers between own accounts are created manually in v1. A later suggestion feature may flag matching debit/credit pairs, but never auto-convert without confirmation.

---

## 8. Dedupe, merchants, categories, recurring

### Dedupe
- Primary: `dedupeKey` (UPI RRN or bank reference). Same key means same payment: merge, do not insert twice. Keep the record with more populated fields and the earliest `occurredAt`. Runs inside a single database transaction.
- Fallback without a reference: same (amount, kind, account tail, merchant similarity) within a 5-minute window.
- Same `rawTextHash` is always a duplicate. This also makes SMS and email re-scans idempotent.
- The same payment often arrives by SMS and by email. They share the reference number, so `dedupeKey` merges them into one transaction. Merging may fill empty fields (for example a fuller merchant name) but never overwrites populated or user-edited fields.
- **Manual entries are never silently merged.** If an incoming SMS or email resembles a manual transaction (same account, kind and amount, within 24 hours), store it with `possibleDuplicateOf` set and show a resolve card: Merge into the manual entry, or Keep both.
- Keys in `suppressed_keys` (from deleted automatic transactions) are skipped entirely.

### Merchant normalization
Strip noise (order IDs, trailing digits, `*`, UPI handles such as `@ybl`) and map aliases to canonical names via `rules/merchants.toml`. Pure function, table-driven tests, idempotent.

### Categorization (in order)
1. User override (merchant -> category) wins and applies to future transactions.
2. Alias table default category.
3. Keyword rules.
4. Otherwise `Uncategorized`. Never invent a category.

Changing a category offers "apply to all from this merchant" and persists the override.

### Recurring detection (Advanced tier; runs only when advanced statistics are enabled)
Group by normalized merchant. Intervals near 7, 30 (28 to 31) or 365 days, amount tolerance 10%, minimum 3 occurrences. Output: merchant, typical amount, cadence, next expected date.

---

## 9. Statistics spec

All statistics are pure functions in `:domain`. Aggregation is done in SQL by Room DAO queries (`GROUP BY`, indexed) that return small aggregate rows; `:domain` assembles and derives results from them. Percentages and ratios are `Double`; the UI rounds (1 decimal) for display.

### Query
```kotlin
data class StatsQuery(
    val range: DateRange,                  // inclusive start, exclusive end, local time
    val accountIds: Set<AccountId>?,       // null = all non-archived accounts
    val zone: ZoneId,
)
```
Presets: this month, last month, last 3 / 6 / 12 months, this year, all time, custom.
Transfers are excluded from all income and expense stats.

### Tiers and the opt-in

- **Basic** statistics are available from the first launch with no setup: monthly income, expense and net, transaction count, daily average, category breakdown (amount, share, count, drill-down), and account balances.
- **Advanced** statistics are **opt-in**. Setting key `advanced_stats_enabled`, default `false`. The user enables it from an explanatory card on the Statistics screen or from Settings, and can disable it again at any time.
- Gating is enforced in the domain use cases, not in the UI: advanced stat use cases return `Result.failure(FeatureDisabledException)` while the flag is off, so the rule is testable. While disabled, no advanced computation runs, including recurring detection.
- Disabling deletes nothing; advanced stats simply stop being computed. The flag is included in backups and restored.

### Required statistics (each item is tagged with its tier)

1. **Overview** [Basic, except `savingsRate`, which is Advanced]
   - `totalIncome`, `totalExpense`, `net = income - expense`, `txnCount`.
   - `savingsRate = net / income` when `income > 0`, else `null`.
   - `dailyAvgExpense = totalExpense / daysInRange`, where for the current month `daysInRange` is days elapsed so far (including today).

2. **Month-over-month change** (income, expense, and per category) [Advanced]
   - `changePct = (current - previous) / previous * 100`. If `previous == 0`, return `null` (UI shows "N/A", never infinity).
   - Two modes:
     - `FULL_MONTH`: complete month vs complete previous month (for finished months).
     - `MONTH_TO_DATE`: current month so far vs the same number of days in the previous month (clamped if the previous month is shorter). Default for the current month, so mid-month numbers are not misleading.

3. **Category breakdown** (expense and income separately) [Basic, except the per-category MoM change, which is Advanced]
   - Per category: amount, `sharePct` of total, txn count, MoM change.
   - Sorted descending. Drill-down returns the underlying transactions. UI groups beyond top N into "Other".

4. **Top places (merchants)** [Advanced]
   - Top N by transaction count and by total amount; include average spend per visit.
   - `mostVisited` = merchant with the highest expense txn count; ties broken by higher total amount.
   - Exclude transactions with no merchant.

5. **Extremes and averages** [Advanced]
   - Biggest single expense and biggest single income (with date and merchant).
   - Average and median expense size.

6. **Time patterns** [Advanced]
   - Spend by weekday (total and average per occurrence of that weekday), by day of month, and by hour bucket (SMS-sourced and manual entries with real times only; skip CSV imports without times).
   - Number of no-spend days and longest no-spend streak within the range.

7. **Trend** [Advanced]
   - Monthly series (up to 12 months): income, expense, net.

8. **Accounts** [Basic]
   - Balance per account, total net worth (sum of non-archived account balances), share of spending per account.

9. **Recurring and subscriptions** [Advanced]
   - From section 8 detection: list with cadence, typical amount, next expected date, and an estimate of total monthly commitment.

Insight sentences ("You spent 18.2% more than last month") are generated in the UI from structured results. No generated prose in `:domain`.

### Performance target
With 50,000 transactions on a mid-range phone, any single stats screen loads in under 100 ms. Verify with an instrumented `StatsPerfTest` in `:data` using generated data, and keep a regression threshold in CI where practical.

---

## 10. Storage

- Room database encrypted with SQLCipher. The DB key is a random 256-bit value generated on first launch.
- Key protection: generate a non-exportable AES-256-GCM key in the **Android Keystore**, use it to wrap the DB key, and store the wrapped blob in `Context.noBackupFilesDir`. At launch, unwrap the key, open the database, then overwrite the key bytes (best effort on the JVM).
- The Keystore key is **not** user-authentication-bound, because the SMS receiver must open the DB when the app is closed and the phone is locked. The optional app lock is a UI gate only.
- Consequence by design: the DB cannot be moved between phones directly. Encrypted backup (section 11) is the only migration path.
- Android system backup and device transfer must be disabled for app data: `android:allowBackup="false"` and data extraction rules excluding everything.
- Schema migrations are explicit, tested with Room's migration testing against exported schemas, and never destructive (`fallbackToDestructiveMigration` is forbidden).
- All SQL lives in Room DAOs in `:data`. Nothing outside `:data` touches the database.

Schema reference (Room entities must produce an equivalent schema, including the indices):
```sql
CREATE TABLE accounts (
  id TEXT PRIMARY KEY, name TEXT NOT NULL,
  kind TEXT NOT NULL,
  currency TEXT NOT NULL DEFAULT 'INR',
  opening_balance_paise INTEGER NOT NULL DEFAULT 0,
  bank TEXT, account_tail TEXT, color TEXT, icon TEXT,
  sort_order INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
);

CREATE TABLE categories (
  id TEXT PRIMARY KEY, name TEXT NOT NULL,
  kind TEXT NOT NULL,                       -- 'expense' | 'income'
  icon TEXT, color TEXT, builtin INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE transactions (
  id TEXT PRIMARY KEY,
  account_id TEXT NOT NULL REFERENCES accounts(id),
  kind TEXT NOT NULL,                       -- 'expense' | 'income' | 'transfer'
  amount_paise INTEGER NOT NULL,
  occurred_at INTEGER NOT NULL,
  transfer_account_id TEXT REFERENCES accounts(id),
  dedupe_key TEXT, merchant_raw TEXT, merchant TEXT,
  category_id TEXT REFERENCES categories(id),
  category_source TEXT NOT NULL DEFAULT 'rule',
  source TEXT NOT NULL, raw_text_hash TEXT, note TEXT,
  user_edited INTEGER NOT NULL DEFAULT 0,
  possible_duplicate_of TEXT,
  created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
);
CREATE UNIQUE INDEX idx_tx_dedupe ON transactions(dedupe_key);   -- NULLs are allowed multiple times in SQLite
CREATE INDEX idx_tx_time ON transactions(occurred_at);
CREATE INDEX idx_tx_account_time ON transactions(account_id, occurred_at);
CREATE INDEX idx_tx_merchant ON transactions(merchant);
CREATE INDEX idx_tx_category ON transactions(category_id);

CREATE TABLE pending_transactions (
  id TEXT PRIMARY KEY, bank TEXT, account_tail TEXT,
  kind TEXT NOT NULL, amount_paise INTEGER NOT NULL, occurred_at INTEGER NOT NULL,
  merchant_raw TEXT, dedupe_key TEXT, raw_text_hash TEXT,
  source TEXT NOT NULL DEFAULT 'sms',
  created_at INTEGER NOT NULL
);

CREATE TABLE category_overrides (merchant TEXT PRIMARY KEY, category_id TEXT NOT NULL, updated_at INTEGER NOT NULL);
CREATE TABLE suppressed_keys (key TEXT PRIMARY KEY, created_at INTEGER NOT NULL);   -- rawTextHash or dedupeKey of deleted automatic transactions, so re-scans do not resurrect them
CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);   -- includes advanced_stats_enabled, gmail_enabled
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);       -- schema info, last_backup_at, last_sms_scan_checkpoint, gmail_checkpoint
```

---

## 11. Encrypted backup and restore

Purpose: move to a new phone, or recover after reinstall. Entirely local. The user stores the file wherever they like (Drive, email to self, pen drive) through the system share sheet or file picker; the app itself never touches the network.

### What is backed up
Accounts, categories, transactions, category overrides, suppressed keys, settings. Not included: the DB key, Keystore material, raw SMS or email text, Google account credentials and the Gmail checkpoint (the `gmail_enabled` setting is restored as off; reconnect Gmail if wanted), the pending inbox (optional flag), app lock state.

### File format (`paisa-backup-YYYY-MM-DD.paisabak`)
```
magic            8 bytes   "PAISABK1"
format_version   u16
kdf_id           u8        1 = Argon2id
kdf_params       mem_kib u32, iterations u32   (parallelism fixed at 1)
salt             16 bytes  random
nonce            24 bytes  random
ciphertext       XChaCha20-Poly1305( gzip( payload ) )
                 AAD = all header bytes above (tamper-evident)
```
- `payload` is a versioned logical snapshot (kotlinx.serialization JSON) with its own `schemaVersion`. Back up logical data, not the raw SQLite file, so backups survive schema changes and are independent of the SQLCipher version.
- Argon2id defaults: memory 64 MiB, 3 iterations. Parameters are in the header so they can be raised later. Benchmark on a low-end device.
- `:domain` owns the format, snapshot building and restore logic behind a `BackupCrypto` interface; `:data` provides the libsodium (or fallback) implementation.
- Minimum passphrase length 8 with a strength meter; recommend 12 or more. **There is no recovery.** The UI must say so clearly before the first backup is created.
- Handle the passphrase as `CharArray`/`ByteArray` and zero it after use (best effort on the JVM; do not log or keep it in state longer than needed).

### Backup flow
1. User taps Backup, chooses a passphrase (entered twice).
2. Domain builds the snapshot, compresses, encrypts, and returns bytes.
3. Write through `ACTION_CREATE_DOCUMENT` (Storage Access Framework). No storage permission needed.
4. Record `last_backup_at`. Show an in-app banner when the last backup is older than a user-set number of days. No notification permission needed.

### Restore flow
1. User picks a file (`ACTION_OPEN_DOCUMENT`) and enters the passphrase.
2. Validate magic and version, derive the key, decrypt. Wrong passphrase and corruption return the same generic error.
3. Reject files from a **newer** format version with a clear "update the app" message. Migrate older versions forward.
4. Show a preview: account count, transaction count, date range.
5. User chooses **Replace** (wipe then load) or **Merge** (match by `id`, skip existing, never overwrite silently).
6. The whole restore runs in one database transaction. Any failure leaves existing data untouched.

### Backup tests
- Round-trip (including property-based) with random data.
- Wrong passphrase, truncated file, flipped bits in header and ciphertext, tampered header all fail cleanly.
- Newer-version file is rejected; older golden files in `testdata/backups/` still restore after every format change.
- Restore is atomic (inject a failure mid-restore and verify nothing changed).
- Large dataset (50,000 txns) backs up and restores within reasonable time and memory.

### Optional plain export
CSV export of transactions via SAF. This file is **unencrypted**; the UI must warn before saving it.

---

## 12. Android app

### Screens
- **Onboarding**: privacy explainer, create first account, then the SMS permission request with a plain-language rationale (SMS is the app's main data source). If the user declines, the app still works with manual entry and offers a gentle way to enable SMS later.
- **Home**: total balance, account carousel, month summary, recent transactions.
- **Accounts**: list, add, edit, archive, transfer between accounts, per-account history.
- **Transactions**: list with search and filters (account, category, date, amount, source), add, edit and delete with undo. Possible-duplicate cards appear here.
- **Quick add**: a floating action button on Home, Accounts and Transactions opens the manual entry sheet (see Manual entry below).
- **Categories**: manage categories; category spending view with drill-down.
- **Statistics**: the Basic tier (monthly summary, category breakdown, balances) is shown immediately. The Advanced tier shows an explanation card with an Enable button until the user opts in; after that all section 9 items appear, with charts.
- **Inbox**: pending SMS transactions waiting to be linked to an account.
- **Settings**: SMS capture status (pause or resume) and sender allowlist, advanced statistics toggle, Gmail connection (gmail build only), optional app lock (biometric/device credential), backup and restore, CSV export, theme, delete all data.

### Manual entry (first-class)

Manual entry is a core path, not a fallback. It must work offline, with every permission denied, and for every account.

- **Entry points**: a quick-add floating action button on Home, Accounts and Transactions; "edit before saving" on Inbox items; "repeat" on any existing transaction; long-press to edit.
- **Fields**: amount (numeric keypad first, live Indian-grouping preview), kind toggle (Expense / Income / Transfer), account (defaults to the last used), destination account (transfers only), category (recent and merchant-based suggestions first), merchant or payee (autocomplete from history), date and time (default now, editable), note.
- **Validation**: amount greater than zero; a transfer needs two different accounts; warn (do not block) on dates far in the future.
- **Saving** sets `source = MANUAL`, `categorySource = MANUAL`, `dedupeKey = null`. Saving a category for a merchant offers "apply to all from this merchant".
- **Editing an SMS- or email-sourced transaction** sets `userEdited = true`. Later automatic merges may fill empty fields but never overwrite populated or edited ones.
- **Deleting** shows an undo snackbar. Deleting an automatic transaction stores its `rawTextHash` and `dedupeKey` in `suppressed_keys` so a later SMS or email re-scan does not bring it back.
- **Manual entries are never silently merged** with incoming automatic transactions (see section 8, dedupe).

### SMS capture (core feature)
- SMS is the primary source of transactions, so the permission is requested during onboarding after a plain-language rationale screen. Android still requires the user to grant it at runtime (`READ_SMS` and `RECEIVE_SMS`).
- If declined or later revoked, the app keeps working with manual entry and shows a non-intrusive prompt to enable SMS capture.
- Manifest-registered `BroadcastReceiver` for `android.provider.Telephony.SMS_RECEIVED`. It reassembles multipart messages (`Telephony.Sms.Intents.getMessagesFromIntent`), checks the sender allowlist, parses, and stores the result using `goAsync()` with a short coroutine. It must finish within the broadcast time limit, so keep it light.
- **Never pass SMS text through WorkManager `Data`, the intent queue, or any other persisted store.** That would write raw message text to disk.
- **Reconciler**: on app start and from a periodic WorkManager job that carries no SMS content, re-scan the SMS provider from the last checkpoint (`last_sms_scan_checkpoint`) to catch messages the receiver missed (process killed, DB busy). Dedupe by reference and `rawTextHash` makes re-scans safe.
- One-time inbox import on first enable: batched, resumable, with progress.
- **Sender allowlist**: defaults to the sender patterns from the bundled bank rule files; the user can add or remove entries. Personal conversations are never read, parsed or stored.
- A Settings control lets the user pause capture at any time; while paused the receiver ignores messages. Revoking the permission itself is done through system settings.
- Battery optimization on some OEMs kills receivers: show a one-time guide, and test on at least two vendors' devices.

### Gmail source (opt-in, `gmail` flavor only)

Purpose: find spend information in bank and merchant emails (e-receipts, card and UPI alerts sent by email) as a **secondary** source. It is off by default, never required, and SMS plus manual entry work fully without it.

#### Build flavors
- `standard`: does not include `:gmail`, declares **no INTERNET permission**, binds a no-op `EmailTransactionSource`. This is the default offline build (GitHub and F-Droid).
- `gmail`: includes `:gmail`, adds `INTERNET` and `ACCESS_NETWORK_STATE`, and shows the Gmail section in Settings. The feature stays off until the user connects an account.
- Why two flavors: `INTERNET` is an install-time permission and cannot be toggled at runtime. A single build with Gmail inside would lose the verifiable claim that the APK has no network permission.
- Both flavors share all code except `:gmail` and the flavor-specific Hilt bindings (`app/src/standard`, `app/src/gmail`). CI builds and tests both.

#### Google requirements (check current Google documentation before building; these change)
- Reading message bodies needs `https://www.googleapis.com/auth/gmail.readonly`, a **restricted** scope. Never request a broader scope, and never send, modify, compose or delete mail.
- Distributing an app with a restricted scope publicly requires Google's restricted-scope OAuth verification (Google's FAQ estimates about 6 weeks), a published privacy policy and homepage, and compliance with the Google API Services User Data Policy, including its Limited Use rules. Exceptions exist for personal use and development or testing. A third-party security assessment applies when restricted data is stored or transmitted on servers; this app has no servers, but confirm during verification.
- Until verified, expect an "unverified app" warning and the OAuth user cap shown in the Google Cloud Console. In testing mode, tokens may expire quickly (check the current policy), so design a smooth "Reconnect" prompt.
- Practical plan: ship the `gmail` flavor to yourself and testers first, and decide on public verification later.

#### Authorization
- Use Google's Authorization API for Android (Identity Services) to request the scope. No client secret in the app; configure an Android OAuth client in Google Cloud Console (package name plus signing certificate SHA-1). Check the current docs for the recommended flow.
- Do not store refresh tokens or long-lived credentials yourself. Obtain access tokens from the authorization client as needed; if consent is required again, show "Reconnect".
- The connect screen states exactly what is read: only emails from allowlisted bank and merchant senders, only to extract amount, date, merchant and reference. Nothing leaves the phone except requests to Google.
- **Disconnect** revokes access, deletes local credentials and the sync checkpoint, and offers "Also remove transactions imported from Gmail" (filter `source = EMAIL`). The settings screen also links to the Google Account permissions page.

#### Fetching and parsing
- Build the Gmail search query from the literal `email_senders` entries in the bundled rule files: `from:(a@bank.example OR b@shop.example) after:<checkpoint>`, excluding spam. Keep a one-day overlap on the checkpoint; dedupe makes the overlap harmless.
- List message ids, skip ones already processed (by id and `rawTextHash`), then fetch each remaining message in full. Extract `text/plain`, or convert `text/html` to plain text (strip tags, decode entities, collapse whitespace; use a small, well-maintained HTML library inside `:gmail`), then pass it to the domain parser with `channel = EMAIL`.
- Discard the body immediately after parsing. Persist only parsed fields and `rawTextHash`. Never store subjects, bodies, sender addresses or message content.
- **Anti-spoofing**: anyone can forge a bank-looking email. Ignore messages that fail the sender allowlist or that Gmail marks as spam, and check the `Authentication-Results` header (SPF/DKIM pass for the sender domain) when present. Email-sourced transactions that do not match an existing one go to the **Inbox first** for one-tap confirmation; an optional per-bank "auto-add" setting can relax this.
- **SMS and email overlap**: the same payment often arrives by both. Matching by reference merges them into one transaction. Email can enrich an SMS transaction (for example a fuller merchant name) by filling empty fields only.
- Sync runs from a periodic WorkManager job (network-connected constraint, backoff on 429 and 5xx), on app open, and from a "Sync now" button. A failure never affects SMS capture or manual entry.

#### Network containment
- Only `:gmail` may use the network. Enforce with a host allowlist in the HTTP client (Gmail API and Google OAuth endpoints only), a network security config that forbids cleartext traffic, and a CI check that no other module depends on networking libraries.
- No analytics, no third-party endpoints, no logging of email content, addresses or message ids alongside content.
- Document the data flow in `docs/privacy.md` and in the privacy policy page used for Google verification.

### Architecture rules
- ViewModels expose `StateFlow` UI state and call domain use cases or repositories. No business rules in composables.
- Domain use cases are plain Kotlin classes in `:domain`; repository interfaces are declared in `:domain` and implemented in `:data`.
- Database and crypto calls run on `Dispatchers.IO`; parsing and stats assembly run on `Dispatchers.Default`.
- Errors are modeled as sealed types or `Result`; never surface raw exception messages that could contain user data.

### UI conventions
- Format amounts with **Indian digit grouping** (e.g. 1,23,456.78) and the INR symbol; cover with unit tests since formatter behavior varies by platform.
- Dark and light themes. Accessible tap targets and content descriptions.
- Optional `FLAG_SECURE` setting to block screenshots and recents thumbnails.

### Manifest and privacy hard rules
- Allowed permissions: `READ_SMS`, `RECEIVE_SMS` (runtime, requested during onboarding), `USE_BIOMETRIC` (optional app lock). Nothing else without an explicit decision.
- **`standard` flavor: no `INTERNET` permission.** CI inspects the merged manifest of `standardRelease` and fails if `android.permission.INTERNET` (or other network permissions) appears, since a dependency could add one through manifest merging.
- **`gmail` flavor**: `INTERNET` and `ACCESS_NETWORK_STATE` are the only added permissions, and only `:gmail` may use the network. CI checks the permission set of `gmailRelease` and the module dependency rule.
- `allowBackup="false"`, with data extraction rules excluding all app data.
- Release builds use R8 with keep rules verified for Room, kotlinx.serialization and the crypto library. No debug logging in release.

### Distribution
GitHub Releases (signed APK) and optionally F-Droid. Google Play heavily restricts SMS permissions; re-check current policy before planning a Play listing.

---

## 13. Test data and privacy rules (strict)

- **Never commit real SMS or emails, real names, phone numbers, email addresses, account digits, or identifying amounts.** Anonymize every sample first.
- SMS samples live in `testdata/sms/<bank>.txt` with expected output in `<bank>.expected.json`.
- Do not paste real user messages into issues, logs, tests or comments.
- Logs never contain message text, merchant names with amounts, or account digits. Log event types and counts only, and strip logging from release builds.
- No analytics and no crash upload. The `standard` flavor makes no network calls at all; the `gmail` flavor's only network traffic is to Google's Gmail and OAuth endpoints, from `:gmail`. Do not add dependencies that phone home or request network access.

---

## 14. Coding conventions

- Kotlin official style, enforced by Spotless (ktlint) and Detekt. Explicit API mode in `:domain`.
- Prefer immutable data classes, sealed hierarchies for states and results, and exhaustive `when`.
- No `!!` in production code. Handle nullability explicitly.
- No blocking calls on the main thread; no `GlobalScope`.
- Public items in `:domain` get KDoc. Modules keep a short header doc on their responsibility.
- Commit messages: imperative, scoped (`domain:`, `data:`, `sms:`, `app:`, `rules:`, `docs:`).
- Each new dependency is justified, checked for maintenance and license, and pinned in the version catalog.

---

## 15. Testing requirements

- **Parser**: positive, near-miss negative and expected-output assertions per template; property tests (no exceptions, amount parsing round-trips) with kotest-property; adversarial input tests (very long strings, odd Unicode).
- **Store (instrumented)**: migrations, dedupe (reference, fallback window, exact hash, across pending and stored), computed balances, transfer invariants.
- **Stats**: table-driven tests for every statistic in section 9, including edge cases: previous period zero (null), partial month vs shorter previous month, ties in top merchants, empty ranges, timezone-correct month boundaries, transfers excluded.
- **Advanced-stats gating**: advanced use cases fail with `FeatureDisabledException` while `advanced_stats_enabled` is false and work after it is enabled; basic stats work in both states; no advanced computation runs while disabled.
- **Backup**: see section 11.
- **SMS**: instrumented test for the receiver path with a fake SMS; multipart handling; reconciler idempotency; allowlist enforcement; permission-denied path keeps manual entry fully usable.
- **Manual entry**: validation (amount above zero, transfer needs two different accounts); editing an automatic transaction sets `userEdited`; automatic merges never overwrite edited fields; delete and undo; deleted automatic transactions are not resurrected by SMS or email re-scans (`suppressed_keys`); possible-duplicate flow; works with all permissions denied.
- **Gmail (gmail flavor)**: email templates with anonymized HTML and plain-text samples; HTML-to-text extraction; sender allowlist and spoofed-sender rejection; checkpoint and overlap idempotency; SMS and email merge by reference; Inbox-first behavior; disconnect clears credentials and checkpoint; API errors (401, 403, 429, 5xx, offline) degrade gracefully. Use a fake Gmail API server in tests, never a real mailbox in CI.
- **UI**: ViewModel tests with Turbine; Compose UI smoke test per screen.
- CI manifest checks for both flavors, and a module dependency check that only `:gmail` uses networking libraries.

---

## 16. Task list (ordered, no dates)

Complete in order; do not start a step until the previous step's acceptance criteria pass.

1. **Project setup and CI**: Gradle multi-module project (`domain`, `data`, `sms`, `app`, `tools`), version catalog, Spotless, Detekt, GitHub Actions, license, README skeleton.
2. **Domain types**: models, enums, money helpers, with tests.
3. **Test corpus**: anonymized SMS for at least 5 banks, expected JSON, plus OTP, promo and balance-only negatives.
4. **Rule format and loader**: TOML schema, RE2/J compilation, validation, helpful errors.
5. **Parser pipeline**: reject, sender match, template match, extraction, normalization.
6. **Bank templates** until the 95% eval target is met.
7. **Parser hardening**: property tests and adversarial inputs.
8. **Eval tool**: `:tools:evalCorpus` with per-bank accuracy output.
9. **Data layer**: Room + SQLCipher spike on a real device first, then schema, migrations, DAOs, repositories, dedupe, computed balances.
10. **Merchant normalization, categorizer, overrides.**
11. **Recurring detection.**
12. **Statistics** (Basic and Advanced tiers) with edge-case tests, gating use cases, and `StatsPerfTest`.
13. **Backup**: crypto spike (libsodium via Lazysodium vs fallback) on a real low-end device, then format, snapshot, restore (Replace and Merge), golden fixtures, failure tests.
14. **App scaffold**: Hilt, Compose theme, navigation, Keystore key wrapping, database open, manifest permission CI check.
15. **Core screens**: onboarding, accounts (add, edit, archive, transfer), transactions (list, search, filters), **manual quick-add, edit, delete with undo, suppressed keys, possible-duplicate resolution**, categories.
16. **Statistics screens** and charts: Basic tier immediately, Advanced tier behind the opt-in card and the Settings toggle.
17. **SMS capture (core)**: onboarding permission flow, receiver, inbox import, reconciler, sender allowlist, pause control, pending Inbox screen, account auto-linking.
18. **Backup and restore UI**: SAF create and open, passphrase entry and strength meter, restore preview, Replace/Merge, last-backup banner.
19. **Settings and extras**: app lock, FLAG_SECURE option, CSV export, delete all data, battery optimization guide.
20. **Gmail source (opt-in, gmail flavor)**: set up the product flavors and the no-op `EmailTransactionSource` binding first and keep `standard` building clean; then a Google Cloud project and OAuth client (testing mode), the `:gmail` module, authorization flow, sender-allowlist query, HTML-to-text, email templates in the rule files, Inbox-first handling, merge with SMS by reference, sync job, disconnect and revoke, network containment checks, fake-API tests.
21. **Release engineering**: signed APKs for both flavors in CI, versioning, R8 keep rules verified on release builds, both manifest checks, release notes.
22. **Docs**: README with screenshots and demo GIF, `docs/architecture.md`, `docs/privacy.md` (including the Gmail data flow), `docs/backup-format.md`, `docs/adding-a-bank.md`. If the `gmail` flavor will be distributed beyond testers, also prepare the Google restricted-scope verification: privacy policy page, homepage, consent screen, demo video.
23. **Feedback loop**: in-app "report unparsed message" that produces an anonymized sample the user reviews and shares manually through the share sheet (works for SMS and email).

---

## 17. Definition of done (any change)

- Spotless, Detekt, lint and unit tests pass; relevant instrumented tests pass when `data`, `sms` or `app` is touched.
- New logic has tests; new templates have corpus entries; new stats have edge-case tests.
- No real personal data in the diff.
- No new permission, network-capable dependency, or telemetry without an explicit note in the PR.
- Docs updated if behavior, rule format, backup format, or schema changed.
- Backup format or schema changes include a migration and a golden fixture.

---

## 18. Things agents must not do

- Do not commit real SMS, financial data, keystores, signing keys, or `.env` files.
- Do not add the INTERNET permission to the `standard` flavor, and do not use the network anywhere outside `:gmail`. No analytics or crash upload in any flavor.
- Do not request any Gmail scope beyond `gmail.readonly`; never send, modify or delete email.
- Do not store Google refresh tokens or credentials yourself.
- Do not auto-trust email-sourced transactions from unauthenticated senders.
- Do not use `Float` or `Double` for money.
- Do not persist raw SMS or email text (bodies, subjects, sender addresses) anywhere (database, WorkManager data, logs, files) or log message contents.
- Do not use `java.util.regex` for bank rule patterns; use RE2/J.
- Do not put parsing, stats, or business logic in composables, ViewModels, or the data layer.
- Do not read SMS from non-allowlisted senders.
- Do not weaken encryption: no hardcoded keys, no skipping Keystore wrapping, no reducing Argon2 parameters below the documented defaults.
- Do not enable Android auto-backup for app data.
- Do not use destructive Room migrations; do not change the schema or backup format without a migration and tests.
- Do not expand into the non-goals in section 1.
- If requirements are ambiguous, ask or document the assumption; do not guess about financial correctness.

---

## 19. Known risks

- **Crypto library choice for backups.** Lazysodium-android (JNA-based libsodium) gives Argon2id and XChaCha20-Poly1305 in one place, but check its current maintenance, APK size impact and R8 behavior. Fallback is Bouncy Castle Argon2 plus Tink's XChaCha20-Poly1305; pure-Java Argon2 at 64 MiB can be slow on low-end phones, so benchmark before committing. Do this spike early (task 13).
- **Room + SQLCipher setup.** Confirm the current recommended artifact and `SupportOpenHelperFactory` usage, and verify on a real device (task 9).
- **Bank SMS formats drift.** Data-driven templates and the "report unparsed message" flow are the mitigation.
- **OEM battery optimization** may delay or kill the SMS receiver; the reconciler is the safety net.
- **Play Store SMS policy**: assume sideload and F-Droid distribution.
- **Passphrase loss** means unrecoverable backups. This is intentional; the UI must communicate it.
- **SMS permission denied or revoked**: manual entry must stay fully usable, and this path needs its own test.
- **RE2/J syntax limits** (no lookarounds or backreferences) constrain rule authoring; document this in `docs/adding-a-bank.md`.
- **Gmail restricted scope.** Public distribution needs Google verification (weeks) and policy compliance; until then there is a user cap, an unverified-app warning, and possibly short-lived tokens in testing mode. Check current Google policy before planning release. The `gmail` flavor can go to testers first.
- **Email spoofing.** Anyone can forge a bank-looking email. Inbox-first confirmation and sender authentication checks are the mitigation.
- **Email formats are messy** (HTML, promotional variants), so expect more template churn than with SMS.
- **Network permission trade-off.** The `gmail` flavor can no longer claim "no network permission"; that claim applies to `standard` only. Keep the two builds clearly named and documented.
