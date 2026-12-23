# Adding a Bank Rule File

Bank message templates live in `rules/<bank>.toml` (packaged into both `:app` and `:gmail-addon` assets as a single source of truth).

## Rules & Safety

1. **One bank per file**: never edit one bank's file to fix another bank's alert format.
2. **RE2/J regex syntax only**: patterns execute on linear-time RE2/J (`com.google.re2j`), so **no lookahead (`(?=...)`), lookbehind (`(?<=...)`), or backreferences (`\1`)**.
3. **Named capture groups** use RE2 syntax: `(?P<name>...)`.
   - Recognized groups: `amount`, `account`, `merchant`, `ref`, `date`, `balance`.
4. **Keep lazy captures bounded**: avoid making a trailing `Ref` group optional right after `(?P<merchant>[^.\n]+?)` when the outer suffix allows whitespace (`\s|$`), or RE2 will stop at the first space in a multi-word merchant name. Use a `*_ref` template first and a no-ref fallback template second.
5. **Corpus requirement**: every new or changed template must include at least **3 anonymized positive samples** and **1 near-miss negative** in `testdata/sms/<bank>.txt` and `testdata/sms/<bank>.expected.json`. Never commit real messages, names, account digits, or phone numbers.

## Example `rules/examplebank.toml`

```toml
id = "examplebank"
sender_patterns = [
    "^(?:[A-Z]{2}-)?EXMPBK(?:-[A-Z0-9]+)?$",
]
email_senders = ["alerts@examplebank.example"]

[[templates]]
name = "upi_debit_ref"
channel = "sms" # "sms" (default) or "email"
direction = "debit" # "debit" or "credit"
pattern = '''(?is)(?:Rs\.?|INR|₹)\s*(?P<amount>[\d,]+\.?\d*)\s+debited\s+from\s+A/[Cc]\s+(?:X+|\*+)?(?P<account>\d{4}).*?\s+to\s+(?P<merchant>[^.\n]+?)\s+Ref(?:\s+No\.?)?\s*[:\-]?\s*(?P<ref>[A-Za-z0-9]{9,18})'''
date_formats = ["dd-MM-yy", "dd-MMM-yy"]
```

## Notes on Indian DLT Headers & Email

- Telecom operators often append `-S`, `-T`, `-P`, or `-G` suffixes (e.g., `AD-HDFCBK-S`), and occasionally omit the 2-letter prefix. Use `^(?:[A-Z]{2}-)?HEADER(?:-[A-Z0-9]+)?$`.
- `email_senders` entries are matched literally (full address or exact domain) by both `MessageParser` and `:gmail-addon`'s `GmailQueryBuilder`. Only use real domains you intend to allowlist (or `.example` placeholders for tests).

## Generating an Anonymized Sample in the App

Use **Settings → SMS capture & allowlist → Report unparsed message** to paste an unparsed alert locally, redact amounts/digits/dates/references/handles in memory, scrub any merchant or person names manually, and share the redacted sample via Android's share sheet.

## Verify Your Rule

```bash
./gradlew :domain:test :tools:evalCorpus
```

Acceptance target: at least **95%** overall accuracy and **zero** false positives on OTP/promo/declined negatives (currently `133/133`, `100.0%`, `0` FP).
