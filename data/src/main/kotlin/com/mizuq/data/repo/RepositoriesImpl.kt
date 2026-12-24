package com.mizuq.data.repo

import androidx.room.withTransaction
import com.mizuq.data.db.CategoryOverrideEntity
import com.mizuq.data.db.MetaEntity
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.db.SettingEntity
import com.mizuq.data.db.SuppressedKeyEntity
import com.mizuq.domain.dedupe.DedupeEngine
import com.mizuq.domain.dedupe.DedupeMatch
import com.mizuq.domain.dedupe.IncomingCandidate
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryOverride
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.repository.AccountMaintenanceRepository
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.IngestResult
import com.mizuq.domain.repository.MetaRepository
import com.mizuq.domain.repository.PendingLinkRequest
import com.mizuq.domain.repository.PendingTransactionRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.repository.TransactionLookupRepository
import com.mizuq.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID

class AccountRepositoryImpl(
    private val db: MizuqDatabase,
) : AccountRepository {
    private val accountDao = db.accountDao()

    override fun observeAccounts(includeArchived: Boolean): Flow<List<Account>> =
        accountDao.observeAll(if (includeArchived) 1 else 0).map { list -> list.map { it.toDomain() } }

    override fun observeBalances(includeArchived: Boolean): Flow<List<AccountBalance>> =
        combine(
            observeAccounts(includeArchived),
            accountDao.observeOutgoingAndCashflowTotals(),
            accountDao.observeTransferInTotals(),
        ) { accounts, movementRows, transferInRows ->
            val movements = movementRows.associateBy { it.accountId }
            val transfersIn = transferInRows.associateBy { it.accountId }
            accounts.map { account ->
                val mov = movements[account.id.value]
                val inTotal = transfersIn[account.id.value]?.transfersInPaise ?: 0L
                AccountBalance.compute(
                    account = account,
                    incomePaise = mov?.incomePaise ?: 0L,
                    expensePaise = mov?.expensePaise ?: 0L,
                    transfersInPaise = inTotal,
                    transfersOutPaise = mov?.transfersOutPaise ?: 0L,
                )
            }
        }

    override suspend fun getAccount(id: AccountId): Account? = accountDao.getById(id.value)?.toDomain()

    override suspend fun findByBankAndTail(
        bank: String,
        accountTail: String,
    ): Account? = accountDao.findActiveByBank(bank).firstOrNull { it.accountTail == accountTail }?.toDomain()

    override suspend fun upsertAccount(account: Account) {
        accountDao.upsert(account.toEntity())
    }

    override suspend fun setArchived(
        id: AccountId,
        archived: Boolean,
        updatedAt: Long,
    ) {
        accountDao.setArchived(id.value, if (archived) 1 else 0, updatedAt)
    }

    override suspend fun computeBalances(includeArchived: Boolean): List<AccountBalance> {
        val accounts = accountDao.getAll(if (includeArchived) 1 else 0).map { it.toDomain() }
        val movements = accountDao.getOutgoingAndCashflowTotals().associateBy { it.accountId }
        val transfersIn = accountDao.getTransferInTotals().associateBy { it.accountId }
        return accounts.map { account ->
            val mov = movements[account.id.value]
            val inTotal = transfersIn[account.id.value]?.transfersInPaise ?: 0L
            AccountBalance.compute(
                account = account,
                incomePaise = mov?.incomePaise ?: 0L,
                expensePaise = mov?.expensePaise ?: 0L,
                transfersInPaise = inTotal,
                transfersOutPaise = mov?.transfersOutPaise ?: 0L,
            )
        }
    }
}

class CategoryRepositoryImpl(
    private val db: MizuqDatabase,
) : CategoryRepository {
    private val dao = db.categoryDao()

    override fun observeCategories(includeArchived: Boolean): Flow<List<Category>> =
        dao.observeAll(if (includeArchived) 1 else 0).map { list -> list.map { it.toDomain() } }

    override suspend fun getCategory(id: CategoryId): Category? = dao.getById(id.value)?.toDomain()

    override suspend fun upsertCategory(category: Category) {
        dao.upsert(category.toEntity())
    }

    override suspend fun upsertCategories(categories: List<Category>) {
        dao.upsertAll(categories.map { it.toEntity() })
    }

    override suspend fun setArchived(
        id: CategoryId,
        archived: Boolean,
    ) {
        dao.setArchived(id.value, if (archived) 1 else 0)
    }

    override suspend fun getOverride(merchant: String): CategoryOverride? = dao.getOverride(merchant)?.toDomain()

    override suspend fun getAllOverrides(): List<CategoryOverride> = dao.getAllOverrides().map { it.toDomain() }

    override suspend fun setOverride(override: CategoryOverride) {
        dao.upsertOverride(override.toEntity())
    }

    override suspend fun deleteOverride(merchant: String) {
        dao.deleteOverride(merchant)
    }
}

class TransactionRepositoryImpl(
    private val db: MizuqDatabase,
) : TransactionRepository {
    private val accountDao = db.accountDao()
    private val txDao = db.transactionDao()
    private val pendingDao = db.pendingTransactionDao()
    private val suppressedDao = db.suppressedKeyDao()
    private val categoryDao = db.categoryDao()

    override fun observeTransactions(
        accountId: AccountId?,
        categoryId: CategoryId?,
        limit: Int,
    ): Flow<List<Transaction>> =
        txDao.observeFiltered(accountId?.value, categoryId?.value, limit).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getTransaction(id: TxId): Transaction? = txDao.getById(id.value)?.toDomain()

    override suspend fun insertManual(transaction: Transaction) {
        require(transaction.source == Source.MANUAL) { "insertManual requires Source.MANUAL." }
        txDao.insert(transaction.toEntity())
    }

    override suspend fun updateTransaction(transaction: Transaction) {
        txDao.update(transaction.toEntity())
    }

    override suspend fun restoreDeletedTransaction(
        transaction: Transaction,
        unsuppressAutoKeys: Boolean,
    ) {
        db.withTransaction {
            txDao.insert(transaction.toEntity())
            if (unsuppressAutoKeys) {
                val keys =
                    listOfNotNull(transaction.rawTextHash, transaction.dedupeKey)
                        .filter { it.isNotBlank() }
                        .distinct()
                if (keys.isNotEmpty()) {
                    suppressedDao.deleteKeys(keys)
                }
            }
        }
    }

    override suspend fun deleteTransaction(
        id: TxId,
        suppressRescan: Boolean,
        nowEpochMillis: Long,
    ): Transaction? =
        db.withTransaction {
            val existing = txDao.getById(id.value)?.toDomain() ?: return@withTransaction null
            txDao.deleteById(id.value)
            if (suppressRescan && (existing.source == Source.SMS || existing.source == Source.EMAIL)) {
                val keys =
                    listOfNotNull(existing.rawTextHash, existing.dedupeKey)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .map { SuppressedKeyEntity(key = it, createdAt = nowEpochMillis) }
                if (keys.isNotEmpty()) {
                    suppressedDao.insertAll(keys)
                }
            }
            existing
        }

    override suspend fun ingestParsed(
        parsed: ParsedTxn,
        normalizedMerchant: String?,
        resolvedCategoryId: CategoryId?,
        forceInbox: Boolean,
        nowEpochMillis: Long,
    ): IngestResult =
        db.withTransaction {
            if (isSuppressedInDb(parsed.rawTextHash, parsed.reference)) {
                return@withTransaction IngestResult.SuppressedSkipped
            }
            if (matchesPendingInDb(parsed.rawTextHash, parsed.reference)) {
                return@withTransaction IngestResult.DuplicateSkipped
            }

            val matchedAccount =
                if (!forceInbox && !parsed.bank.isNullOrBlank()) {
                    resolveTargetAccount(parsed)
                } else {
                    null
                }

            val candidate =
                IncomingCandidate(
                    accountId = matchedAccount?.id,
                    kind = parsed.direction.toTxKind(),
                    amountPaise = parsed.amountPaise,
                    occurredAt = parsed.occurredAt,
                    dedupeKey = parsed.reference?.takeIf { it.isNotBlank() },
                    rawTextHash = parsed.rawTextHash,
                    merchantRaw = parsed.merchantRaw,
                    merchant = normalizedMerchant,
                    categoryId = resolvedCategoryId?.value,
                )

            val match = DedupeEngine.findMatch(candidate, loadCandidateTransactions(candidate))
            when (match) {
                is DedupeMatch.ExactDuplicate -> {
                    IngestResult.DuplicateSkipped
                }

                is DedupeMatch.MergeInto -> {
                    val merged = DedupeEngine.mergeIntoExisting(match.existing, candidate, nowEpochMillis)
                    txDao.update(merged.toEntity())
                    IngestResult.Merged(merged)
                }

                is DedupeMatch.PossibleDuplicateOfManual -> {
                    if (matchedAccount == null) {
                        queuePending(parsed, nowEpochMillis)
                    } else {
                        val tx =
                            buildNewTransaction(
                                matchedAccount.id,
                                parsed,
                                normalizedMerchant,
                                resolvedCategoryId,
                                nowEpochMillis,
                                match.manual.id,
                            )
                        txDao.insert(tx.toEntity())
                        IngestResult.FlaggedPossibleDuplicate(tx, match.manual.id)
                    }
                }

                DedupeMatch.InsertNew -> {
                    if (matchedAccount == null) {
                        queuePending(parsed, nowEpochMillis)
                    } else {
                        val tx =
                            buildNewTransaction(
                                matchedAccount.id,
                                parsed,
                                normalizedMerchant,
                                resolvedCategoryId,
                                nowEpochMillis,
                                null,
                            )
                        txDao.insert(tx.toEntity())
                        IngestResult.Inserted(tx)
                    }
                }
            }
        }

    override suspend fun applyCategoryOverrideToMerchant(
        merchant: String,
        categoryId: CategoryId,
        nowEpochMillis: Long,
    ) {
        db.withTransaction {
            categoryDao.upsertOverride(CategoryOverrideEntity(merchant, categoryId.value, nowEpochMillis))
            txDao.applyOverrideToMerchant(merchant, categoryId.value, nowEpochMillis)
        }
    }

    override suspend fun mergePossibleDuplicateIntoManual(
        autoTxId: TxId,
        nowEpochMillis: Long,
    ) {
        db.withTransaction {
            val auto = txDao.getById(autoTxId.value)?.toDomain() ?: return@withTransaction
            val manualId = auto.possibleDuplicateOf ?: return@withTransaction
            val manual = txDao.getById(manualId.value)?.toDomain() ?: return@withTransaction
            val enriched =
                manual.copy(
                    dedupeKey = manual.dedupeKey ?: auto.dedupeKey,
                    rawTextHash = manual.rawTextHash ?: auto.rawTextHash,
                    merchantRaw = manual.merchantRaw ?: auto.merchantRaw,
                    merchant = manual.merchant ?: auto.merchant,
                    updatedAt = maxOf(manual.updatedAt, nowEpochMillis),
                )
            txDao.deleteById(auto.id.value)
            txDao.update(enriched.toEntity())
        }
    }

    override suspend fun keepBothPossibleDuplicate(
        autoTxId: TxId,
        nowEpochMillis: Long,
    ) {
        txDao.clearPossibleDuplicate(autoTxId.value, nowEpochMillis)
    }

    private suspend fun resolveTargetAccount(parsed: ParsedTxn): com.mizuq.data.db.AccountEntity? {
        val bank = parsed.bank?.takeIf { it.isNotBlank() } ?: return null
        val activeForBank = accountDao.findActiveByBank(bank)
        val tail = parsed.accountTail
        if (!tail.isNullOrBlank()) {
            activeForBank.firstOrNull { it.accountTail == tail }?.let { return it }
        }
        if (parsed.isCreditCard) {
            val creditCards = activeForBank.filter { it.kind == "credit_card" }
            if (creditCards.size == 1) return creditCards.single()
        }
        return if (activeForBank.size == 1) activeForBank.single() else null
    }

    private suspend fun isSuppressedInDb(
        rawTextHash: String?,
        reference: String?,
    ): Boolean {
        val keys = listOfNotNull(rawTextHash, reference).filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty()) return false
        return suppressedDao.findExisting(keys).isNotEmpty()
    }

    private suspend fun matchesPendingInDb(
        rawTextHash: String?,
        reference: String?,
    ): Boolean {
        val byHash = !rawTextHash.isNullOrBlank() && pendingDao.findByRawTextHash(rawTextHash) != null
        val byRef = !reference.isNullOrBlank() && pendingDao.findByDedupeKey(reference) != null
        return byHash || byRef
    }

    private suspend fun loadCandidateTransactions(candidate: IncomingCandidate): List<Transaction> {
        val out = linkedMapOf<String, Transaction>()
        candidate.rawTextHash?.takeIf { it.isNotBlank() }?.let { hash ->
            txDao.findByRawTextHash(hash)?.toDomain()?.let { out[it.id.value] = it }
        }
        candidate.dedupeKey?.takeIf { it.isNotBlank() }?.let { key ->
            txDao.findByDedupeKey(key)?.toDomain()?.let { out[it.id.value] = it }
        }
        val windowStart = candidate.occurredAt - DedupeEngine.MANUAL_DUPLICATE_WINDOW_MILLIS
        val windowEnd = candidate.occurredAt + DedupeEngine.MANUAL_DUPLICATE_WINDOW_MILLIS
        txDao
            .findCandidates(windowStart, windowEnd, candidate.amountPaise, candidate.kind.toDb())
            .forEach { entity -> out[entity.id] = entity.toDomain() }
        return out.values.toList()
    }

    private suspend fun queuePending(
        parsed: ParsedTxn,
        nowEpochMillis: Long,
    ): IngestResult.QueuedPending {
        val pending =
            PendingTransaction(
                id = TxId(UUID.randomUUID().toString()),
                bank = parsed.bank,
                accountTail = parsed.accountTail,
                kind = parsed.direction.toTxKind(),
                amountPaise = parsed.amountPaise,
                occurredAt = parsed.occurredAt,
                merchantRaw = parsed.merchantRaw,
                dedupeKey = parsed.reference?.takeIf { it.isNotBlank() },
                rawTextHash = parsed.rawTextHash,
                source = parsed.source,
                createdAt = nowEpochMillis,
            )
        pendingDao.insert(pending.toEntity())
        return IngestResult.QueuedPending(pending)
    }

    private fun buildNewTransaction(
        accountId: String,
        parsed: ParsedTxn,
        normalizedMerchant: String?,
        resolvedCategoryId: CategoryId?,
        nowEpochMillis: Long,
        possibleDuplicateOf: TxId?,
    ): Transaction =
        Transaction(
            id = TxId(UUID.randomUUID().toString()),
            accountId = AccountId(accountId),
            kind = parsed.direction.toTxKind(),
            amountPaise = parsed.amountPaise,
            occurredAt = parsed.occurredAt,
            transferAccountId = null,
            dedupeKey = parsed.reference?.takeIf { it.isNotBlank() },
            merchantRaw = parsed.merchantRaw,
            merchant = normalizedMerchant,
            categoryId = resolvedCategoryId,
            categorySource = CategorySource.RULE,
            source = parsed.source,
            rawTextHash = parsed.rawTextHash,
            note = null,
            userEdited = false,
            possibleDuplicateOf = possibleDuplicateOf,
            createdAt = nowEpochMillis,
            updatedAt = nowEpochMillis,
        )
}

class TransactionLookupRepositoryImpl(
    db: MizuqDatabase,
) : TransactionLookupRepository {
    private val lookupDao = db.transactionLookupDao()

    override fun observePossibleDuplicates(): Flow<List<Transaction>> =
        lookupDao.observePossibleDuplicates().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getTransactionsByIds(ids: List<TxId>): List<Transaction> =
        if (ids.isEmpty()) emptyList() else lookupDao.getByIds(ids.map { it.value }).map { it.toDomain() }

    override suspend fun getDistinctMerchants(limit: Int): List<String> = lookupDao.getDistinctMerchants(limit)

    override suspend fun getRecentCategoryIds(
        kind: com.mizuq.domain.model.TxKind,
        limit: Int,
    ): List<CategoryId> = lookupDao.getRecentCategoryIds(kind.toDb(), limit).map(::CategoryId)
}

class PendingTransactionRepositoryImpl(
    private val db: MizuqDatabase,
) : PendingTransactionRepository {
    private val pendingDao = db.pendingTransactionDao()
    private val accountDao = db.accountDao()
    private val txDao = db.transactionDao()
    private val suppressedDao = db.suppressedKeyDao()

    override fun observePending(): Flow<List<PendingTransaction>> =
        pendingDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getPending(id: TxId): PendingTransaction? = pendingDao.getById(id.value)?.toDomain()

    override suspend fun linkToAccount(
        pendingId: TxId,
        accountId: AccountId,
        normalizedMerchant: String?,
        categoryId: CategoryId?,
        alwaysLinkBankTail: Boolean,
        nowEpochMillis: Long,
    ): IngestResult =
        db.withTransaction {
            val pending =
                pendingDao.getById(pendingId.value)?.toDomain()
                    ?: return@withTransaction IngestResult.DuplicateSkipped

            if (alwaysLinkBankTail && !pending.bank.isNullOrBlank() && !pending.accountTail.isNullOrBlank()) {
                accountDao.updateBankLink(
                    id = accountId.value,
                    bank = pending.bank.orEmpty(),
                    accountTail = pending.accountTail.orEmpty(),
                    updatedAt = nowEpochMillis,
                )
            }

            pendingDao.deleteById(pending.id.value)

            val candidate =
                IncomingCandidate(
                    accountId = accountId.value,
                    kind = pending.kind,
                    amountPaise = pending.amountPaise,
                    occurredAt = pending.occurredAt,
                    dedupeKey = pending.dedupeKey,
                    rawTextHash = pending.rawTextHash,
                    merchantRaw = pending.merchantRaw,
                    merchant = normalizedMerchant,
                    categoryId = categoryId?.value,
                )
            val candidates = mutableListOf<Transaction>()
            pending.rawTextHash?.let { hash -> txDao.findByRawTextHash(hash)?.toDomain()?.let(candidates::add) }
            pending.dedupeKey?.let { key -> txDao.findByDedupeKey(key)?.toDomain()?.let(candidates::add) }
            txDao
                .findCandidates(
                    pending.occurredAt - DedupeEngine.MANUAL_DUPLICATE_WINDOW_MILLIS,
                    pending.occurredAt + DedupeEngine.MANUAL_DUPLICATE_WINDOW_MILLIS,
                    pending.amountPaise,
                    pending.kind.toDb(),
                ).forEach { entity ->
                    if (candidates.none { it.id.value == entity.id }) {
                        candidates += entity.toDomain()
                    }
                }

            when (val match = DedupeEngine.findMatch(candidate, candidates)) {
                is DedupeMatch.ExactDuplicate -> {
                    IngestResult.DuplicateSkipped
                }

                is DedupeMatch.MergeInto -> {
                    val merged = DedupeEngine.mergeIntoExisting(match.existing, candidate, nowEpochMillis)
                    txDao.update(merged.toEntity())
                    IngestResult.Merged(merged)
                }

                is DedupeMatch.PossibleDuplicateOfManual -> {
                    val tx =
                        pendingToTx(pending, accountId, normalizedMerchant, categoryId, nowEpochMillis, match.manual.id)
                    txDao.insert(tx.toEntity())
                    IngestResult.FlaggedPossibleDuplicate(tx, match.manual.id)
                }

                DedupeMatch.InsertNew -> {
                    val tx = pendingToTx(pending, accountId, normalizedMerchant, categoryId, nowEpochMillis, null)
                    txDao.insert(tx.toEntity())
                    IngestResult.Inserted(tx)
                }
            }
        }

    override suspend fun linkBatchToAccount(
        items: List<PendingLinkRequest>,
        accountId: AccountId,
        alwaysLinkBankTail: Boolean,
        nowEpochMillis: Long,
    ): Int {
        var linkedCount = 0
        db.withTransaction {
            items.forEachIndexed { idx, req ->
                val result =
                    linkToAccount(
                        pendingId = req.pendingId,
                        accountId = accountId,
                        normalizedMerchant = req.normalizedMerchant,
                        categoryId = req.categoryId,
                        alwaysLinkBankTail = alwaysLinkBankTail && idx == 0,
                        nowEpochMillis = nowEpochMillis,
                    )
                if (result !is IngestResult.DuplicateSkipped && result !is IngestResult.SuppressedSkipped) {
                    linkedCount++
                }
            }
        }
        return linkedCount
    }

    override suspend fun dismissPending(
        pendingId: TxId,
        nowEpochMillis: Long,
    ) {
        db.withTransaction {
            val pending = pendingDao.getById(pendingId.value) ?: return@withTransaction
            pendingDao.deleteById(pendingId.value)
            val keys =
                listOfNotNull(pending.rawTextHash, pending.dedupeKey)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .map { SuppressedKeyEntity(key = it, createdAt = nowEpochMillis) }
            if (keys.isNotEmpty()) {
                suppressedDao.insertAll(keys)
            }
        }
    }

    private fun pendingToTx(
        pending: PendingTransaction,
        accountId: AccountId,
        normalizedMerchant: String?,
        categoryId: CategoryId?,
        nowEpochMillis: Long,
        possibleDuplicateOf: TxId?,
    ): Transaction =
        Transaction(
            id = TxId(UUID.randomUUID().toString()),
            accountId = accountId,
            kind = pending.kind,
            amountPaise = pending.amountPaise,
            occurredAt = pending.occurredAt,
            transferAccountId = null,
            dedupeKey = pending.dedupeKey,
            merchantRaw = pending.merchantRaw,
            merchant = normalizedMerchant,
            categoryId = categoryId,
            categorySource = CategorySource.RULE,
            source = pending.source,
            rawTextHash = pending.rawTextHash,
            note = null,
            userEdited = false,
            possibleDuplicateOf = possibleDuplicateOf,
            createdAt = nowEpochMillis,
            updatedAt = nowEpochMillis,
        )
}

class SettingsRepositoryImpl(
    db: MizuqDatabase,
) : SettingsRepository {
    private val dao = db.settingsDao()

    override fun observeBoolean(
        key: String,
        defaultValue: Boolean,
    ): Flow<Boolean> = dao.observeValue(key).map { it?.toBooleanStrictOrNull() ?: defaultValue }

    override suspend fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Boolean = dao.getValue(key)?.toBooleanStrictOrNull() ?: defaultValue

    override suspend fun setBoolean(
        key: String,
        value: Boolean,
    ) {
        dao.upsert(SettingEntity(key = key, value = value.toString()))
    }

    override fun observeString(key: String): Flow<String?> = dao.observeValue(key)

    override suspend fun getString(key: String): String? = dao.getValue(key)

    override suspend fun setString(
        key: String,
        value: String,
    ) {
        dao.upsert(SettingEntity(key = key, value = value))
    }

    override suspend fun getAllSettings(): Map<String, String> = dao.getAll().associate { it.key to it.value }
}

class MetaRepositoryImpl(
    db: MizuqDatabase,
) : MetaRepository {
    private val dao = db.metaDao()

    override suspend fun getValue(key: String): String? = dao.getValue(key)

    override suspend fun setValue(
        key: String,
        value: String,
    ) {
        dao.upsert(MetaEntity(key = key, value = value))
    }
}

class AccountMaintenanceRepositoryImpl(
    private val db: MizuqDatabase,
) : AccountMaintenanceRepository {
    private val maintenanceDao = db.accountMaintenanceDao()
    private val clearDao = db.backupClearDao()

    override suspend fun countTransactionsForAccount(accountId: AccountId): Long =
        maintenanceDao.countTransactionsForAccount(accountId.value)

    override suspend fun deleteAccountAndTransactions(accountId: AccountId) {
        db.withTransaction {
            maintenanceDao.deleteTransactionsForAccount(accountId.value)
            maintenanceDao.deleteAccountById(accountId.value)
        }
    }

    override suspend fun deleteEmailImportedTransactions() {
        db.withTransaction {
            maintenanceDao.deleteEmailPending()
            maintenanceDao.deleteEmailTransactions()
        }
    }

    override suspend fun wipeAllData() {
        db.withTransaction {
            clearDao.clearPending()
            clearDao.clearTransactions()
            clearDao.clearCategoryOverrides()
            clearDao.clearSuppressedKeys()
            clearDao.clearCategories()
            clearDao.clearAccounts()
            clearDao.clearSettings()
            clearDao.clearMeta()
        }
    }
}
