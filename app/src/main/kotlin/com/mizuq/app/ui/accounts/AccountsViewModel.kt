package com.mizuq.app.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.app.ui.components.paiseToInput
import com.mizuq.domain.ledger.AccountDraft
import com.mizuq.domain.ledger.AccountValidation
import com.mizuq.domain.ledger.CreditCardCycle
import com.mizuq.domain.ledger.CreditCardStatementStatus
import com.mizuq.domain.ledger.DEFAULT_CYCLE_START_DAY
import com.mizuq.domain.ledger.DEFAULT_DUE_DAYS_AFTER_END
import com.mizuq.domain.ledger.DEFAULT_REMINDER_DAYS_BEFORE
import com.mizuq.domain.ledger.ManualEntryRules
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.domain.repository.AccountMaintenanceRepository
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.TransactionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

data class AccountsUiState(
    val balances: List<AccountBalance> = emptyList(),
    val cardStatuses: Map<AccountId, CreditCardStatementStatus> = emptyMap(),
    val showArchived: Boolean = false,
    val totalNetWorthPaise: Long = 0L,
    val availableBanks: List<String> = emptyList(),
    val isSheetOpen: Boolean = false,
    val editingAccount: Account? = null,
    val pendingDeleteCount: Long? = null,
    val draft: AccountDraft =
        AccountDraft(
            name = "",
            kind = AccountKind.BANK,
            openingBalanceInput = "",
            bank = null,
            accountTailInput = "",
            color = "#64B5F6",
        ),
    val validation: AccountValidation = AccountValidation(0L, null, emptyList()),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountsViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepository,
        private val transactionRepository: TransactionRepository,
        private val maintenanceRepository: AccountMaintenanceRepository,
        ruleBundle: RuleBundle,
    ) : ViewModel() {
        private val showArchivedFlow = MutableStateFlow(false)
        private val mutableState =
            MutableStateFlow(
                AccountsUiState(availableBanks = ruleBundle.banks.map { it.id }.sorted()),
            )
        val state: StateFlow<AccountsUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                showArchivedFlow
                    .flatMapLatest { includeArchived ->
                        combine(
                            accountRepository.observeBalances(includeArchived = includeArchived),
                            transactionRepository.observeTransactions(limit = 5_000),
                        ) { list, txns -> list to txns }
                    }.collect { (list, txns) ->
                        val zone = ZoneId.systemDefault()
                        val today = LocalDate.now(zone)
                        val cardStatuses =
                            list
                                .filter { it.account.kind == AccountKind.CREDIT_CARD }
                                .mapNotNull { bal ->
                                    CreditCardCycle
                                        .computeStatus(bal.account, txns, today, zone)
                                        ?.let { bal.account.id to it }
                                }.toMap()
                        val activeNetWorth = list.filter { !it.account.archived }.sumOf { it.balancePaise }
                        mutableState.update {
                            it.copy(
                                balances = list,
                                cardStatuses = cardStatuses,
                                totalNetWorthPaise = activeNetWorth,
                            )
                        }
                    }
            }
        }

        fun toggleShowArchived() {
            val next = !showArchivedFlow.value
            showArchivedFlow.value = next
            mutableState.update { it.copy(showArchived = next) }
        }

        fun openNew() {
            val draft =
                AccountDraft(
                    name = "",
                    kind = AccountKind.BANK,
                    openingBalanceInput = "",
                    bank = null,
                    accountTailInput = "",
                    color = "#64B5F6",
                )
            mutableState.update {
                it.copy(
                    isSheetOpen = true,
                    editingAccount = null,
                    draft = draft,
                    validation = ManualEntryRules.validateAccount(draft),
                )
            }
        }

        fun openEdit(account: Account) {
            val draft =
                AccountDraft(
                    name = account.name,
                    kind = account.kind,
                    openingBalanceInput = paiseToInput(account.openingBalancePaise),
                    bank = account.bank,
                    accountTailInput = account.accountTail.orEmpty(),
                    color = account.color ?: "#64B5F6",
                    billingCycleStartDayInput = (account.billingCycleStartDay ?: DEFAULT_CYCLE_START_DAY).toString(),
                    dueDaysAfterCycleEndInput = (account.dueDaysAfterCycleEnd ?: DEFAULT_DUE_DAYS_AFTER_END).toString(),
                    repaymentReminderEnabled = account.repaymentReminderEnabled,
                    repaymentReminderDaysBeforeInput =
                        (account.repaymentReminderDaysBefore ?: DEFAULT_REMINDER_DAYS_BEFORE).toString(),
                )
            mutableState.update {
                it.copy(
                    isSheetOpen = true,
                    editingAccount = account,
                    draft = draft,
                    validation = ManualEntryRules.validateAccount(draft),
                )
            }
        }

        fun dismissSheet() {
            mutableState.update { it.copy(isSheetOpen = false, editingAccount = null, pendingDeleteCount = null) }
        }

        fun requestDeleteEditing() {
            val target = mutableState.value.editingAccount ?: return
            viewModelScope.launch(Dispatchers.IO) {
                val count = maintenanceRepository.countTransactionsForAccount(target.id)
                mutableState.update { it.copy(pendingDeleteCount = count) }
            }
        }

        fun cancelDelete() {
            mutableState.update { it.copy(pendingDeleteCount = null) }
        }

        fun confirmDeleteEditing() {
            val target = mutableState.value.editingAccount ?: return
            viewModelScope.launch(Dispatchers.IO) {
                maintenanceRepository.deleteAccountAndTransactions(target.id)
                mutableState.update { it.copy(isSheetOpen = false, editingAccount = null, pendingDeleteCount = null) }
            }
        }

        fun updateDraft(transform: (AccountDraft) -> AccountDraft) {
            mutableState.update { current ->
                val updated = transform(current.draft)
                current.copy(
                    draft = updated,
                    validation = ManualEntryRules.validateAccount(updated),
                )
            }
        }

        fun saveAccount() {
            val current = mutableState.value
            val validation = ManualEntryRules.validateAccount(current.draft)
            val openingPaise = validation.parsedOpeningBalancePaise
            if (!validation.isValid || openingPaise == null) {
                mutableState.update { it.copy(validation = validation) }
                return
            }
            viewModelScope.launch(Dispatchers.IO) {
                val account =
                    ManualEntryRules.buildAccount(
                        draft = current.draft,
                        openingBalancePaise = openingPaise,
                        normalizedTail = validation.normalizedTail,
                        existing = current.editingAccount,
                        sortOrder = current.balances.size,
                        nowEpochMillis = System.currentTimeMillis(),
                        newId = AccountId(UUID.randomUUID().toString()),
                    )
                accountRepository.upsertAccount(account)
                mutableState.update { it.copy(isSheetOpen = false, editingAccount = null) }
            }
        }

        fun setArchived(
            account: Account,
            archived: Boolean,
        ) {
            viewModelScope.launch(Dispatchers.IO) {
                accountRepository.setArchived(account.id, archived, System.currentTimeMillis())
            }
        }
    }
