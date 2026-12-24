package com.mizuq.app.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.ledger.ManualEntryDraft
import com.mizuq.domain.ledger.ManualEntryRules
import com.mizuq.domain.ledger.ManualEntryValidation
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.repository.TransactionLookupRepository
import com.mizuq.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

/** One-shot events emitted by [EntryViewModel] for undo snackbars and sheet dismissal. */
sealed interface EntryUiEvent {
    data object Saved : EntryUiEvent

    data class Deleted(
        val transaction: Transaction,
    ) : EntryUiEvent

    data class Error(
        val message: String,
    ) : EntryUiEvent
}

/** UI state backing the shared manual quick-add / edit / repeat / transfer sheet. */
data class EntrySheetState(
    val isOpen: Boolean = false,
    val editingTransaction: Transaction? = null,
    val draft: ManualEntryDraft =
        ManualEntryDraft(
            kind = TxKind.EXPENSE,
            amountInput = "",
            accountId = null,
            transferAccountId = null,
            categoryId = null,
            merchantInput = "",
            occurredAtMillis = 0L,
            noteInput = "",
        ),
    val validation: ManualEntryValidation = ManualEntryValidation(null, emptyList(), emptyList()),
    val accounts: List<Account> = emptyList(),
    val suggestedCategories: List<Category> = emptyList(),
    val merchantSuggestions: List<String> = emptyList(),
    val isSaving: Boolean = false,
)

@HiltViewModel
class EntryViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val transactionRepository: TransactionRepository,
        private val transactionLookupRepository: TransactionLookupRepository,
        private val settingsRepository: SettingsRepository,
        private val normalizer: MerchantNormalizer,
        private val categorizer: Categorizer,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(EntrySheetState())
        val state: StateFlow<EntrySheetState> = mutableState.asStateFlow()

        private val mutableEvents = MutableSharedFlow<EntryUiEvent>(extraBufferCapacity = 4)
        val events: SharedFlow<EntryUiEvent> = mutableEvents.asSharedFlow()

        private var allCategories: List<Category> = emptyList()
        private var allMerchants: List<String> = emptyList()
        private var overridesMap: Map<String, CategoryId> = emptyMap()
        private var recentByKind: Map<TxKind, List<CategoryId>> = emptyMap()
        private val zone: ZoneId get() = ZoneId.systemDefault()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                accountRepository.observeAccounts(includeArchived = false).collect { accounts ->
                    mutableState.update { it.copy(accounts = accounts) }
                }
            }
            viewModelScope.launch(Dispatchers.IO) {
                categoryRepository.observeCategories(includeArchived = false).collect { categories ->
                    allCategories = categories
                    refreshSuggestions()
                }
            }
        }

        fun openNew(
            kind: TxKind = TxKind.EXPENSE,
            preselectedAccountId: AccountId? = null,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                loadLookups()
                val accounts = mutableState.value.accounts
                val lastUsed = settingsRepository.getString(SettingsKeys.LAST_USED_ACCOUNT_ID)?.let(::AccountId)
                val sourceAccount =
                    preselectedAccountId?.takeIf { id -> accounts.any { it.id == id } }
                        ?: lastUsed?.takeIf { id -> accounts.any { it.id == id } }
                        ?: accounts.firstOrNull()?.id
                val destination =
                    if (kind == TxKind.TRANSFER) {
                        accounts.firstOrNull { it.id != sourceAccount }?.id
                    } else {
                        null
                    }
                val now = System.currentTimeMillis()
                val draft =
                    ManualEntryDraft(
                        kind = kind,
                        amountInput = "",
                        accountId = sourceAccount,
                        transferAccountId = destination,
                        categoryId = null,
                        merchantInput = "",
                        occurredAtMillis = now,
                        noteInput = "",
                    )
                openWithDraft(editing = null, draft = draft, now = now)
            }
        }

        fun openPayBill(
            creditCardAccountId: AccountId,
            pendingAmountPaise: Long,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                loadLookups()
                val accounts = mutableState.value.accounts
                val sourceAccount =
                    accounts
                        .firstOrNull {
                            it.id != creditCardAccountId &&
                                it.kind != com.mizuq.domain.model.AccountKind.CREDIT_CARD
                        }?.id
                        ?: accounts.firstOrNull { it.id != creditCardAccountId }?.id
                val now = System.currentTimeMillis()
                val draft =
                    ManualEntryDraft(
                        kind = TxKind.TRANSFER,
                        amountInput = paiseToInput(pendingAmountPaise),
                        accountId = sourceAccount,
                        transferAccountId = creditCardAccountId,
                        categoryId = null,
                        merchantInput = "",
                        occurredAtMillis = now,
                        noteInput = "Credit card bill repayment",
                    )
                openWithDraft(editing = null, draft = draft, now = now)
            }
        }

        fun openEdit(transaction: Transaction) {
            viewModelScope.launch(Dispatchers.IO) {
                loadLookups()
                val now = System.currentTimeMillis()
                val draft =
                    ManualEntryDraft(
                        kind = transaction.kind,
                        amountInput = paiseToInput(transaction.amountPaise),
                        accountId = transaction.accountId,
                        transferAccountId = transaction.transferAccountId,
                        categoryId = transaction.categoryId,
                        merchantInput = transaction.merchant ?: transaction.merchantRaw.orEmpty(),
                        occurredAtMillis = transaction.occurredAt,
                        noteInput = transaction.note.orEmpty(),
                    )
                openWithDraft(editing = transaction, draft = draft, now = now)
            }
        }

        fun openRepeat(transaction: Transaction) {
            viewModelScope.launch(Dispatchers.IO) {
                loadLookups()
                val now = System.currentTimeMillis()
                val draft =
                    ManualEntryDraft(
                        kind = transaction.kind,
                        amountInput = paiseToInput(transaction.amountPaise),
                        accountId = transaction.accountId,
                        transferAccountId = transaction.transferAccountId,
                        categoryId = transaction.categoryId,
                        merchantInput = transaction.merchant ?: transaction.merchantRaw.orEmpty(),
                        occurredAtMillis = now,
                        noteInput = transaction.note.orEmpty(),
                    )
                openWithDraft(editing = null, draft = draft, now = now)
            }
        }

        fun dismiss() {
            mutableState.update { it.copy(isOpen = false, editingTransaction = null, isSaving = false) }
        }

        fun updateDraft(transform: (ManualEntryDraft) -> ManualEntryDraft) {
            val now = System.currentTimeMillis()
            mutableState.update { current ->
                val updated = transform(current.draft)
                val normalized =
                    if (updated.kind == TxKind.TRANSFER && updated.transferAccountId == null) {
                        updated.copy(
                            transferAccountId = current.accounts.firstOrNull { it.id != updated.accountId }?.id,
                        )
                    } else {
                        updated
                    }
                current.copy(
                    draft = normalized,
                    validation = ManualEntryRules.validateEntry(normalized, now, zone),
                    suggestedCategories = buildCategorySuggestions(normalized),
                    merchantSuggestions = filterMerchants(normalized.merchantInput),
                )
            }
        }

        fun save() {
            val snapshot = mutableState.value
            val now = System.currentTimeMillis()
            val validation = ManualEntryRules.validateEntry(snapshot.draft, now, zone)
            val amountPaise = validation.parsedAmountPaise
            if (!validation.isValid || amountPaise == null) {
                mutableState.update { it.copy(validation = validation) }
                return
            }
            mutableState.update { it.copy(isSaving = true) }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val tx =
                        ManualEntryRules.buildTransaction(
                            draft = snapshot.draft,
                            amountPaise = amountPaise,
                            existing = snapshot.editingTransaction,
                            normalizer = normalizer,
                            nowEpochMillis = now,
                            newId = TxId(UUID.randomUUID().toString()),
                        )
                    if (snapshot.editingTransaction == null) {
                        transactionRepository.insertManual(tx)
                    } else {
                        transactionRepository.updateTransaction(tx)
                    }
                    settingsRepository.setString(SettingsKeys.LAST_USED_ACCOUNT_ID, tx.accountId.value)
                    val merchant = tx.merchant
                    val categoryId = tx.categoryId
                    if (snapshot.draft.applyCategoryToAllFromMerchant && merchant != null && categoryId != null) {
                        transactionRepository.applyCategoryOverrideToMerchant(merchant, categoryId, now)
                    }
                    mutableState.update { it.copy(isOpen = false, editingTransaction = null, isSaving = false) }
                    mutableEvents.emit(EntryUiEvent.Saved)
                } catch (_: Exception) {
                    mutableState.update { it.copy(isSaving = false) }
                    mutableEvents.emit(EntryUiEvent.Error("Could not save transaction."))
                }
            }
        }

        fun deleteEditing() {
            val target = mutableState.value.editingTransaction ?: return
            val now = System.currentTimeMillis()
            viewModelScope.launch(Dispatchers.IO) {
                val suppress = target.source == Source.SMS || target.source == Source.EMAIL
                val deleted = transactionRepository.deleteTransaction(target.id, suppress, now)
                mutableState.update { it.copy(isOpen = false, editingTransaction = null, isSaving = false) }
                if (deleted != null) {
                    mutableEvents.emit(EntryUiEvent.Deleted(deleted))
                }
            }
        }

        fun undoDelete(transaction: Transaction) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val unsuppress = transaction.source == Source.SMS || transaction.source == Source.EMAIL
                    transactionRepository.restoreDeletedTransaction(transaction, unsuppress)
                } catch (_: Exception) {
                    mutableEvents.emit(EntryUiEvent.Error("Could not restore transaction."))
                }
            }
        }

        private suspend fun loadLookups() {
            allMerchants = transactionLookupRepository.getDistinctMerchants(limit = 200)
            overridesMap = categoryRepository.getAllOverrides().associate { it.merchant to it.categoryId }
            recentByKind =
                mapOf(
                    TxKind.EXPENSE to transactionLookupRepository.getRecentCategoryIds(TxKind.EXPENSE, limit = 5),
                    TxKind.INCOME to transactionLookupRepository.getRecentCategoryIds(TxKind.INCOME, limit = 5),
                )
        }

        private fun openWithDraft(
            editing: Transaction?,
            draft: ManualEntryDraft,
            now: Long,
        ) {
            mutableState.update { current ->
                current.copy(
                    isOpen = true,
                    editingTransaction = editing,
                    draft = draft,
                    validation = ManualEntryRules.validateEntry(draft, now, zone),
                    suggestedCategories = buildCategorySuggestions(draft),
                    merchantSuggestions = filterMerchants(draft.merchantInput),
                    isSaving = false,
                )
            }
        }

        private fun refreshSuggestions() {
            mutableState.update { current ->
                if (!current.isOpen) {
                    current
                } else {
                    current.copy(suggestedCategories = buildCategorySuggestions(current.draft))
                }
            }
        }

        private fun buildCategorySuggestions(draft: ManualEntryDraft): List<Category> =
            ManualEntryRules.orderSuggestedCategories(
                kind = draft.kind,
                merchantInput = draft.merchantInput,
                categories = allCategories,
                recentCategoryIds = recentByKind[draft.kind].orEmpty(),
                categorizer = categorizer,
                overrides = overridesMap,
            )

        private fun filterMerchants(input: String): List<String> {
            val query = input.trim().lowercase()
            return if (query.isEmpty()) {
                allMerchants.take(6)
            } else {
                allMerchants
                    .filter { it.lowercase().contains(query) && !it.equals(input.trim(), ignoreCase = true) }
                    .take(6)
            }
        }
    }
