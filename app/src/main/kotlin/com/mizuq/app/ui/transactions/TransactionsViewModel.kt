package com.mizuq.app.ui.transactions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.ledger.ManualEntryRules
import com.mizuq.domain.ledger.PossibleDuplicatePair
import com.mizuq.domain.ledger.TransactionFilter
import com.mizuq.domain.ledger.TxDatePreset
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.TransactionLookupRepository
import com.mizuq.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class TransactionsUiState(
    val filter: TransactionFilter = TransactionFilter(),
    val transactions: List<Transaction> = emptyList(),
    val possibleDuplicatePairs: List<PossibleDuplicatePair> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val accountsById: Map<String, Account> = emptyMap(),
    val categories: List<Category> = emptyList(),
    val categoriesById: Map<CategoryId, Category> = emptyMap(),
)

@HiltViewModel
class TransactionsViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val transactionRepository: TransactionRepository,
        private val transactionLookupRepository: TransactionLookupRepository,
    ) : ViewModel() {
        private val filterFlow = MutableStateFlow(TransactionFilter())
        private val mutableState = MutableStateFlow(TransactionsUiState())
        val state: StateFlow<TransactionsUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    transactionRepository.observeTransactions(limit = 500),
                    transactionLookupRepository.observePossibleDuplicates(),
                    accountRepository.observeAccounts(includeArchived = true),
                    categoryRepository.observeCategories(includeArchived = true),
                    filterFlow,
                ) { allTxns, flaggedDupes, accounts, categories, filter ->
                    TxBundle(allTxns, flaggedDupes, accounts, categories, filter)
                }.collect { bundle ->
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val filtered = ManualEntryRules.filterTransactions(bundle.allTxns, bundle.filter, today, zone)
                    val manualIds = bundle.flaggedDupes.mapNotNull { it.possibleDuplicateOf }.distinct()
                    val manualsById =
                        if (manualIds.isEmpty()) {
                            emptyMap()
                        } else {
                            transactionLookupRepository.getTransactionsByIds(manualIds).associateBy { it.id }
                        }
                    val duplicatePairs = ManualEntryRules.pairPossibleDuplicates(bundle.flaggedDupes, manualsById)
                    mutableState.value =
                        TransactionsUiState(
                            filter = bundle.filter,
                            transactions = filtered,
                            possibleDuplicatePairs = duplicatePairs,
                            accounts = bundle.accounts,
                            accountsById = bundle.accounts.associateBy { it.id.value },
                            categories = bundle.categories,
                            categoriesById = bundle.categories.associateBy { it.id },
                        )
                }
            }
        }

        fun updateSearch(query: String) {
            filterFlow.update { it.copy(searchQuery = query) }
        }

        fun applyAccountFilter(accountId: AccountId?) {
            filterFlow.update { it.copy(accountId = accountId) }
        }

        fun applyCategoryFilter(categoryId: CategoryId?) {
            filterFlow.update { it.copy(categoryId = categoryId) }
        }

        fun updateFilter(transform: (TransactionFilter) -> TransactionFilter) {
            filterFlow.update(transform)
        }

        fun clearFilters() {
            filterFlow.update { TransactionFilter(searchQuery = it.searchQuery) }
        }

        fun setKind(kind: TxKind?) {
            filterFlow.update { it.copy(kind = kind) }
        }

        fun setSource(source: Source?) {
            filterFlow.update { it.copy(source = source) }
        }

        fun setDatePreset(preset: TxDatePreset) {
            filterFlow.update { it.copy(datePreset = preset) }
        }

        fun mergePossibleDuplicate(autoTxId: TxId) {
            viewModelScope.launch(Dispatchers.IO) {
                transactionRepository.mergePossibleDuplicateIntoManual(autoTxId, System.currentTimeMillis())
            }
        }

        fun keepBothPossibleDuplicate(autoTxId: TxId) {
            viewModelScope.launch(Dispatchers.IO) {
                transactionRepository.keepBothPossibleDuplicate(autoTxId, System.currentTimeMillis())
            }
        }

        private data class TxBundle(
            val allTxns: List<Transaction>,
            val flaggedDupes: List<Transaction>,
            val accounts: List<Account>,
            val categories: List<Category>,
            val filter: TransactionFilter,
        )
    }
