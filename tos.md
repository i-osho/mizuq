# Terms of Service — mizuq

**Effective date:** December 22, 2026  
**Repository:** [https://github.com/i-osho/mizuq](https://github.com/i-osho/mizuq)  
**Apps covered:** `mizuq` (`com.mizuq.app`) and the optional companion addon `mizuq Gmail Addon` (`com.mizuq.addon.gmail`)

By installing or using mizuq or the optional mizuq Gmail Addon (together, the "Software"), you agree to these Terms of Service.

---

## 1. Description of the Software

mizuq is an open-source, local-only personal finance tracking application for Android. It helps you organize accounts, record and categorize transactions, view spending statistics, create passphrase-encrypted local backups, and optionally parse bank and UPI transaction notifications from SMS or (via the separately installed companion addon) read-only Gmail access.

The Software does **not** connect to bank servers, move money, pay bills, provide cloud synchronization, or offer financial, tax, accounting, or legal advice.

---

## 2. License

The Software is distributed under the **Apache License, Version 2.0**. You may use, modify, and redistribute it in accordance with the terms of the `LICENSE` file in the repository at [https://github.com/i-osho/mizuq](https://github.com/i-osho/mizuq).

---

## 3. Optional Gmail Addon & Google Account Access

- Use of the `mizuq Gmail Addon` is completely optional and disabled unless you install and authorize it.
- By connecting your Google Account, you authorize the addon to access Gmail messages strictly on a **read-only** basis (`https://www.googleapis.com/auth/gmail.readonly`) directly from your device, in accordance with our [Privacy Policy](privacy-policy.md) and the Google API Services User Data Policy.
- Your use of Gmail and Google's services remains subject to Google's applicable Terms of Service.
- You may disconnect the addon at any time inside the app and revoke access at [https://myaccount.google.com/permissions](https://myaccount.google.com/permissions).

---

## 4. User Responsibilities

You are responsible for:

- **Accuracy of records:** Automatic parsing of SMS and email notifications is provided for convenience and may miss messages, misclassify transactions, or misread formats when banks change alert templates. Always verify balances, due dates, credit card statements, and totals against official bank statements.
- **Backups and passphrases:** Because mizuq stores no data on any cloud server and disables Android Auto Backup, **we cannot recover lost devices, deleted databases, or forgotten backup passphrases**. You are solely responsible for creating and safeguarding your `.mizuqbak` backups and passphrases.
- **Unencrypted exports:** If you choose to export data as plain-text CSV, you assume responsibility for protecting the resulting unencrypted file.
- **Lawful use:** You agree to use the Software only in compliance with applicable laws and only on devices and email accounts you own or are authorized to access.

---

## 5. Privacy

Please review our [Privacy Policy](privacy-policy.md), which explains how the Software accesses and handles local SMS data, optional Gmail read-only data, and encrypted on-device storage.

---

## 6. Disclaimer of Warranties

THE SOFTWARE IS PROVIDED **"AS IS"**, WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE, ACCURACY, RELIABILITY, OR NON-INFRINGEMENT.

Without limiting the foregoing, we do not warrant that parsed transactions, merchant names, categories, recurring payment detections, credit card billing-cycle calculations, or statistics will be error-free or complete, or that the Software will operate uninterrupted across all Android versions, devices, or third-party bank message formats.

---

## 7. Limitation of Liability

To the maximum extent permitted by applicable law and consistent with the Apache License, Version 2.0, the contributors and maintainers of mizuq shall not be liable for any direct, indirect, incidental, special, consequential, or exemplary damages—including missed payments, late fees, overdrafts, inaccurate financial tracking, or loss of data—arising out of or relating to your use of or inability to use the Software.

---

## 8. Changes and Termination

- You may stop using the Software at any time by disconnecting any linked Gmail access and uninstalling the app(s).
- We may update these Terms from time to time by publishing a revised version with a new effective date at [https://github.com/i-osho/mizuq](https://github.com/i-osho/mizuq). Continued use of the Software after changes are posted constitutes acceptance of the revised Terms.

---

## 9. Contact

For questions or issues regarding these Terms, please open an issue on GitHub:  
[https://github.com/i-osho/mizuq/issues](https://github.com/i-osho/mizuq/issues)
