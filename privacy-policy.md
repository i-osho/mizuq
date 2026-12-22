# Privacy Policy — mizuq

**Effective date:** December 22, 2026  
**Repository:** [https://github.com/i-osho/mizuq](https://github.com/i-osho/mizuq)  
**Apps covered:** `mizuq` (`com.mizuq.app`) and the optional companion addon `mizuq Gmail Addon` (`com.mizuq.addon.gmail`)

mizuq is a local-first, privacy-focused personal finance tracker for Android. We do **not** operate any backend servers, cloud storage, user accounts, advertising SDKs, analytics, or telemetry. Your financial data stays on your device.

---

## 1. Summary

- **Main app (`com.mizuq.app`):** Declares **no network permissions** (`INTERNET` is not present in the merged manifest). All parsing, storage, categorization, statistics, and encrypted backups happen locally on your device.
- **Optional Gmail addon (`com.mizuq.addon.gmail`):** Installed separately only if you choose to enable Gmail transaction scanning. It connects directly from your device to Google's Gmail API (`https://gmail.googleapis.com`) using read-only access (`https://www.googleapis.com/auth/gmail.readonly`).
- **No developer access to your data:** We never collect, receive, transmit to our servers, sell, rent, or share your emails, SMS messages, transactions, balances, or Google account information with anyone.

---

## 2. Data Accessed and How It Is Used

### 2.1 Optional Gmail Addon (`gmail.readonly`)

If you install and connect the optional `mizuq Gmail Addon`, it requests the single Google OAuth scope:

- `https://www.googleapis.com/auth/gmail.readonly` (read-only access to Gmail messages)

The addon does **not** request permission to send, compose, modify, label, or delete emails.

How Gmail data is processed strictly on your device:

1. **Allowlisted senders only:** Queries sent to `https://gmail.googleapis.com` are filtered to bank and merchant notification addresses listed in mizuq's bundled allowlist, excluding spam and trash (`-in:spam -in:trash`).
2. **Sender authenticity checks:** Messages in `SPAM`/`TRASH`, messages whose `From` address is not on the allowlist, and messages failing SPF/DKIM/DMARC authentication checks (`fail`, `softfail`, or `permerror`) are discarded.
3. **In-memory parsing only:** HTML email content is converted to plain text and parsed **in memory** on your device using linear-time regular expressions (RE2/J) to extract structured transaction details: direction (debit/credit), amount, timestamp, bank identifier, last 4 digits of the account/card (if present), merchant text, bank/UPI reference, optional reported balance, and a SHA-256 hash of the message text (`rawTextHash`) for duplicate detection.
4. **Immediate discard:** Raw email bodies, HTML, email subjects, sender addresses, full account/card numbers, OTPs, PINs, and CVVs are **never stored** and **never logged**.
5. **No token persistence:** Google OAuth access tokens and refresh tokens are **never written to disk** by mizuq or the addon.
6. **Signature-protected local transfer:** Extracted transaction fields are passed directly to `com.mizuq.app` over a signature-protected local `ContentProvider` (`com.mizuq.permission.GMAIL_ADDON_IPC`) and placed in the Inbox for your review rather than automatically modifying an account.
7. **HTTPS only:** Network requests are restricted to `https://gmail.googleapis.com` with cleartext HTTP disabled and redirects disallowed.

### 2.2 Google API Services User Data Policy — Limited Use Disclosure

mizuq's use and transfer to any other app of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the **Limited Use** requirements:

- Gmail data is used solely to provide user-facing personal transaction tracking features inside mizuq on your own device.
- Gmail data is **never** transferred to third parties, sold, used for advertising or retargeting, used to assess creditworthiness or lending, or used to train generalized AI/ML models.
- Because all processing occurs locally on your device, no human (including the developer) reads your Gmail data.

### 2.3 SMS Messages (Main App Only)

If you grant `READ_SMS` and `RECEIVE_SMS` permissions to `com.mizuq.app`:

- Only messages matching bundled or user-added bank sender headers are inspected.
- Personal messages are ignored and never parsed or stored.
- Parsing happens locally in memory. Raw SMS bodies are **never persisted**. Only structured transaction fields, last 4 account/card digits, and a SHA-256 `rawTextHash` (for deduplication) are saved locally.
- SMS permissions are optional; manual entry works fully without them.

### 2.4 Data Stored Locally

All data you create or import is stored inside a Room SQLite database encrypted with **SQLCipher** using a randomly generated 256-bit key wrapped by a non-exportable AES-256-GCM key in the **Android Keystore**:

- Accounts (name, type, opening balance, bank identifier, last 4 digits, optional credit card cycle/reminder preferences)
- Transactions, pending inbox items, categories, merchant rules/overrides, and deduplication suppression hashes
- App preferences (theme, Glass UI, app lock, screenshot protection, advanced statistics toggle, backup reminder setting) and sync checkpoints

Android system cloud backup and device-to-device transfer are disabled (`android:allowBackup="false"` with full exclusion rules). Moving data to a new phone requires creating a passphrase-encrypted backup file (`.mizuqbak`), which stays under your control.

---

## 3. Data Sharing, Retention, and Deletion

- **Third-party sharing:** None. mizuq contains no third-party analytics, crash-reporting, or advertising services.
- **Retention:** Data stays on your device inside the encrypted database until you delete it or uninstall the app.
- **Revoking Gmail access:**
  1. Open **Settings → Gmail addon** in mizuq and tap **Disconnect**. You can also remove all email-sourced transactions and pending inbox items during disconnection.
  2. Revoke mizuq's OAuth permission in your Google Account at [https://myaccount.google.com/permissions](https://myaccount.google.com/permissions).
  3. Optionally uninstall the `mizuq Gmail Addon` app from Android Settings.
- **Deleting all app data:**
  - In mizuq, open **Settings → Delete all data** and confirm by typing `DELETE` to atomically erase all tables, preferences, and checkpoints.
  - Uninstalling `com.mizuq.app` (and `com.mizuq.addon.gmail`, if installed) permanently removes all local app data and Android Keystore keys.

---

## 4. Security

- SQLCipher encryption at rest with Android Keystore key wrapping.
- Optional biometric / device-credential App Lock and `FLAG_SECURE` screenshot/recents blocking.
- Passphrase-encrypted backups (`.mizuqbak`) controlled solely by you.
- Unencrypted CSV exports include spreadsheet formula neutralization and require confirming a mandatory 10-second safety warning every time.
- Debug/verbose logs are stripped from release builds.
- The **Report unparsed message** tool runs strictly in memory to redact sensitive values and only shares text if you explicitly confirm via Android's share sheet.

---

## 5. Children's Privacy

mizuq is not directed at children under 13 and does not knowingly collect personal information from anyone, including children.

---

## 6. Changes to This Policy

If this policy is updated, the revised version and updated effective date will be published in the project repository at [https://github.com/i-osho/mizuq](https://github.com/i-osho/mizuq).

---

## 7. Contact

For privacy questions, security concerns, or bug reports, please open an issue on GitHub:  
[https://github.com/i-osho/mizuq/issues](https://github.com/i-osho/mizuq/issues)
