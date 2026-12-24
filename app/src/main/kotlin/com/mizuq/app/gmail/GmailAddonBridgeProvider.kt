package com.mizuq.app.gmail

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import com.mizuq.data.MizuqDataStore
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.model.Source
import com.mizuq.domain.repository.IngestResult
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking

/**
 * Signature-protected IPC receiver for the optional `com.mizuq.addon.gmail` companion APK.
 *
 * Only accepts structured [ParsedTxn] fields (`source = EMAIL`, `forceInbox = true` so unverified
 * email alerts always land in Inbox first unless they merge with an existing SMS reference).
 * Never receives or stores raw email bodies, subjects, sender addresses, or OAuth tokens.
 */
class GmailAddonBridgeProvider : ContentProvider() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BridgeEntryPoint {
        fun dataStore(): MizuqDataStore

        fun normalizer(): MerchantNormalizer

        fun categorizer(): Categorizer
    }

    override fun onCreate(): Boolean = true

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle {
        val ctx = context ?: return Bundle().apply { putString(KEY_RESULT, "error") }
        if (!isAuthorizedCaller(ctx.packageManager, ctx.packageName)) {
            return Bundle().apply { putString(KEY_RESULT, "unauthorized") }
        }
        val entryPoint = EntryPointAccessors.fromApplication(ctx.applicationContext, BridgeEntryPoint::class.java)
        return when (method) {
            METHOD_INGEST_PARSED -> handleIngestParsed(entryPoint, extras)
            METHOD_CLEAR_EMAIL_DATA -> handleClearEmailData(entryPoint)
            else -> Bundle().apply { putString(KEY_RESULT, "unknown_method") }
        }
    }

    private fun handleIngestParsed(
        entryPoint: BridgeEntryPoint,
        extras: Bundle?,
    ): Bundle {
        val parsed = extras?.toParsedEmailTxn() ?: return Bundle().apply { putString(KEY_RESULT, "invalid_payload") }
        val authVerified = extras.getBoolean(KEY_AUTH_VERIFIED, false)
        val store = entryPoint.dataStore()
        val outcome =
            runBlocking {
                val overrides = store.categories.getAllOverrides().associate { it.merchant to it.categoryId }
                val normalizedMerchant = entryPoint.normalizer().normalize(parsed.merchantRaw)
                val cat = entryPoint.categorizer().categorize(normalizedMerchant, parsed.merchantRaw, overrides)
                store.transactions.ingestParsed(
                    parsed = parsed,
                    normalizedMerchant = normalizedMerchant,
                    resolvedCategoryId = cat.categoryId,
                    // Unauthenticated emails still land in Inbox first; verified .bank.in/allowlisted mail auto-routes.
                    forceInbox = !authVerified,
                    nowEpochMillis = System.currentTimeMillis(),
                )
            }
        val resultName =
            when (outcome) {
                is IngestResult.Inserted -> "inserted"
                is IngestResult.Merged -> "merged"
                is IngestResult.FlaggedPossibleDuplicate -> "flagged"
                is IngestResult.QueuedPending -> "pending"
                IngestResult.DuplicateSkipped -> "duplicate"
                IngestResult.SuppressedSkipped -> "suppressed"
            }
        return Bundle().apply { putString(KEY_RESULT, resultName) }
    }

    private fun handleClearEmailData(entryPoint: BridgeEntryPoint): Bundle {
        runBlocking { entryPoint.dataStore().accountMaintenance.deleteEmailImportedTransactions() }
        return Bundle().apply { putString(KEY_RESULT, "cleared") }
    }

    private fun isAuthorizedCaller(
        pm: PackageManager,
        selfPackage: String,
    ): Boolean {
        val callingUid = Binder.getCallingUid()
        if (callingUid == android.os.Process.myUid()) return true
        val callerPackages = pm.getPackagesForUid(callingUid) ?: return false
        return callerPackages.any { pkg ->
            pkg == ADDON_PACKAGE && pm.checkSignatures(selfPackage, pkg) == PackageManager.SIGNATURE_MATCH
        }
    }

    private fun Bundle.toParsedEmailTxn(): ParsedTxn? {
        val direction =
            when (getString(KEY_DIRECTION)) {
                "debit" -> Direction.DEBIT
                "credit" -> Direction.CREDIT
                else -> return null
            }
        val amountPaise = getLong(KEY_AMOUNT_PAISE, -1L).takeIf { it > 0L } ?: return null
        val occurredAt = getLong(KEY_OCCURRED_AT, 0L).takeIf { it > 0L } ?: return null
        val rawTextHash = getString(KEY_RAW_TEXT_HASH)?.takeIf { it.isNotBlank() } ?: return null
        val tail = getString(KEY_ACCOUNT_TAIL)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        val balance = if (containsKey(KEY_BALANCE_PAISE)) getLong(KEY_BALANCE_PAISE) else null
        return ParsedTxn(
            direction = direction,
            amountPaise = amountPaise,
            occurredAt = occurredAt,
            bank = getString(KEY_BANK)?.takeIf { it.isNotBlank() },
            accountTail = tail,
            merchantRaw = getString(KEY_MERCHANT_RAW)?.takeIf { it.isNotBlank() },
            reference = getString(KEY_REFERENCE)?.takeIf { it.isNotBlank() },
            balancePaise = balance,
            rawTextHash = rawTextHash,
            source = Source.EMAIL,
            isCreditCard = getBoolean(KEY_IS_CREDIT_CARD, false),
        )
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val ADDON_PACKAGE = "com.mizuq.addon.gmail"
        const val METHOD_INGEST_PARSED = "ingest_parsed"
        const val METHOD_CLEAR_EMAIL_DATA = "clear_email_data"
        const val KEY_RESULT = "result"
        const val KEY_DIRECTION = "direction"
        const val KEY_AMOUNT_PAISE = "amount_paise"
        const val KEY_OCCURRED_AT = "occurred_at"
        const val KEY_BANK = "bank"
        const val KEY_ACCOUNT_TAIL = "account_tail"
        const val KEY_MERCHANT_RAW = "merchant_raw"
        const val KEY_REFERENCE = "reference"
        const val KEY_BALANCE_PAISE = "balance_paise"
        const val KEY_RAW_TEXT_HASH = "raw_text_hash"
        const val KEY_IS_CREDIT_CARD = "is_credit_card"
        const val KEY_AUTH_VERIFIED = "auth_verified"
    }
}
