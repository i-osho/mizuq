# Privacy & Security Model

mizuq is built to keep personal financial records strictly on the user's device.

## Permission Matrix

Verified automatically by `scripts/check-manifest-permissions.sh` against merged release manifests:

| APK | Permissions | Notes |
|---|---|---|
| `com.mizuq.app` (`standardRelease`) | `READ_SMS`, `RECEIVE_SMS`, `USE_BIOMETRIC`, `USE_FINGERPRINT` | **Zero network permissions**. `USE_FINGERPRINT` is pulled transitively by `androidx.biometric`. `allowBackup="false"`. |
| `com.mizuq.addon.gmail` (`release`) | `INTERNET`, `ACCESS_NETWORK_STATE`, `com.mizuq.permission.GMAIL_ADDON_IPC` | **Zero SMS or storage permissions**. `cleartextTrafficPermitted="false"`. Optional separate install. |

## What Is Never Stored or Logged

- Raw SMS bodies, raw email bodies, email subjects, sender addresses, full account/card numbers, OTPs, PINs, or CVVs.
- Only last 4 account/card digits, parsed fields, and a SHA-256 `rawTextHash` (for idempotent dedupe) are persisted.
- Google OAuth access tokens and refresh tokens are never persisted by our code.
- `Log.d` and `Log.v` are stripped from both release APKs by R8 `-assumenosideeffects`.
- Android Auto Backup and device-to-device transfer are disabled (`android:allowBackup="false"` and exclusion rules).

## Optional Gmail Addon Data Flow

1. The user explicitly installs `mizuq-gmail-addon` (signed with the same key as `com.mizuq.app`).
2. `GmailAuthHelper` uses Google Identity Services `AuthorizationClient` requesting **only** `https://www.googleapis.com/auth/gmail.readonly` — no send, modify, compose, or delete scopes.
3. `GmailQueryBuilder` restricts searches to allowlisted bank `email_senders` from `rules/*.toml` with `-in:spam -in:trash` and a 1-day checkpoint overlap.
4. `HttpsGmailTransport` enforces HTTPS and exact host `gmail.googleapis.com` with redirects disabled.
5. `GmailSyncRunner` drops messages labeled `SPAM`/`TRASH`, non-allowlisted `From` headers, or failed `Authentication-Results` (`spf`/`dkim`/`dmarc` `fail`/`softfail`/`permerror`).
6. HTML is converted to plain text locally (`EmailHtmlToText`), parsed in memory with RE2/J, and immediately discarded.
7. Only structured `ParsedTxn` fields cross `com.mizuq.app.gmailbridge` (protected by `protectionLevel="signature"` + `checkSignatures`), entering `com.mizuq.app` with `forceInbox = true`.
8. Disconnecting clears the addon checkpoint and optionally deletes all `Source.EMAIL` transactions and pending inbox items.

> Distributing the Gmail addon broadly beyond testers requires Google restricted-scope OAuth verification (`gmail.readonly`), a published privacy policy URL, and compliance with the Google API Services User Data Policy (Limited Use).

## Other Protections

- **ReDoS safety**: bank patterns run on RE2/J (linear-time engine; no lookarounds or backreferences).
- **App lock & `FLAG_SECURE`**: optional biometric/device-credential UI gate relocking on `ON_STOP`, plus optional screenshot/recents blocking.
- **Unencrypted CSV export**: RFC-4180 escaping with spreadsheet formula neutralization (`=`, `+`, `-`, `@`, `\t`, `\r`) and a **mandatory 10-second countdown warning dialog every time**.
- **Delete all data**: requires typing `DELETE` before atomically clearing every table including `meta` and `settings`.
- **Report unparsed message**: `SampleAnonymizer` runs strictly in memory, clears raw input after generating the redacted draft, and relies on the user reviewing and sharing manually via Android's share sheet.
