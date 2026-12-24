package com.mizuq.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.ledger.CreditCardCycle
import com.mizuq.domain.ledger.CreditCardStatementStatus
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.MetaKeys
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.MetaRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.repository.TransactionLookupRepository
import com.mizuq.domain.repository.TransactionRepository
import com.mizuq.domain.stats.DateRange
import com.mizuq.domain.stats.GetBasicStatsUseCase
import com.mizuq.domain.stats.StatsQuery
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class HomeUiState(
    val isReady: Boolean = false,
    val totalBalancePaise: Long = 0L,
    val accountBalances: List<AccountBalance> = emptyList(),
    val cardStatuses: Map<AccountId, CreditCardStatementStatus> = emptyMap(),
    val reminderCards: List<Pair<Account, CreditCardStatementStatus>> = emptyList(),
    val accountsById: Map<String, Account> = emptyMap(),
    val categoriesById: Map<CategoryId, Category> = emptyMap(),
    val monthIncomePaise: Long = 0L,
    val monthExpensePaise: Long = 0L,
    val monthNetPaise: Long = 0L,
    val monthTxnCount: Long = 0L,
    val recentTransactions: List<Transaction> = emptyList(),
    val possibleDuplicateCount: Int = 0,
    val showBackupReminder: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val accountRepository: Lazy<AccountRepository>,
        private val categoryRepository: Lazy<CategoryRepository>,
        private val transactionRepository: Lazy<TransactionRepository>,
        private val transactionLookupRepository: Lazy<TransactionLookupRepository>,
        private val basicStatsUseCase: Lazy<GetBasicStatsUseCase>,
        private val metaRepository: Lazy<MetaRepository>,
        private val settingsRepository: Lazy<SettingsRepository>,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(HomeUiState())
        val state: StateFlow<HomeUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val catRepo = categoryRepository.get()
                    val accRepo = accountRepository.get()
                    val txRepo = transactionRepository.get()
                    val lookupRepo = transactionLookupRepository.get()
                    catRepo.upsertCategories(BuiltinCategories.all)

                    combine(
                        accRepo.observeBalances(includeArchived = false),
                        catRepo.observeCategories(includeArchived = true),
                        txRepo.observeTransactions(limit = CARD_HISTORY_LIMIT),
                        lookupRepo.observePossibleDuplicates(),
                    ) { balances, categories, allRecent, duplicates ->
                        HomeSnapshot(balances, categories, allRecent, duplicates.size)
                    }.collect { snapshot -> publishSnapshot(snapshot) }
                } catch (_: Exception) {
                    mutableState.update {
                        it.copy(isReady = true, errorMessage = "Could not open encrypted storage.")
                    }
                }
            }
        }

        private suspend fun publishSnapshot(snapshot: HomeSnapshot) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val month = YearMonth.from(today)
            val stats =
                basicStatsUseCase.get().invoke(
                    query =
                        StatsQuery(
                            range = DateRange(month.atDay(1), month.plusMonths(1).atDay(1)),
                            accountIds = null,
                            zone = zone,
                            today = today,
                        ),
                )
            val cardStatuses =
                snapshot.balances
                    .filter { it.account.kind == AccountKind.CREDIT_CARD }
                    .mapNotNull { bal ->
                        CreditCardCycle
                            .computeStatus(bal.account, snapshot.allRecent, today, zone)
                            ?.let { bal.account.id to it }
                    }.toMap()
            val reminders =
                snapshot.balances
                    .mapNotNull { bal ->
                        val st = cardStatuses[bal.account.id]
                        if (st != null && st.shouldRemind) bal.account to st else null
                    }
            val meta = metaRepository.get()
            val now = System.currentTimeMillis()
            val firstLaunch =
                meta.getValue(MetaKeys.FIRST_LAUNCH_AT)?.toLongOrNull()
                    ?: now.also { meta.setValue(MetaKeys.FIRST_LAUNCH_AT, it.toString()) }
            val lastBackup = meta.getValue(MetaKeys.LAST_BACKUP_AT)?.toLongOrNull()
            val reminderDays =
                settingsRepository
                    .get()
                    .getString(SettingsKeys.BACKUP_REMINDER_DAYS)
                    ?.toIntOrNull() ?: DEFAULT_BACKUP_REMINDER_DAYS
            val baseline = lastBackup ?: firstLaunch
            val dueForBackup =
                reminderDays > 0 &&
                    snapshot.allRecent.isNotEmpty() &&
                    (now - baseline >= reminderDays * MILLIS_PER_DAY)

            mutableState.value =
                HomeUiState(
                    isReady = true,
                    totalBalancePaise = snapshot.balances.sumOf { it.balancePaise },
                    accountBalances = snapshot.balances,
                    cardStatuses = cardStatuses,
                    reminderCards = reminders,
                    accountsById = snapshot.balances.associate { it.account.id.value to it.account },
                    categoriesById = snapshot.categories.associateBy { it.id },
                    monthIncomePaise = stats.overview.totalIncomePaise,
                    monthExpensePaise = stats.overview.totalExpensePaise,
                    monthNetPaise = stats.overview.netPaise,
                    monthTxnCount = stats.overview.txnCount,
                    recentTransactions = snapshot.allRecent.take(RECENT_LIST_LIMIT),
                    possibleDuplicateCount = snapshot.duplicateCount,
                    showBackupReminder = dueForBackup,
                )
        }

        fun neverRemindBackup() {
            mutableState.update { it.copy(showBackupReminder = false) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.get().setString(SettingsKeys.BACKUP_REMINDER_DAYS, "0")
            }
        }

        private data class HomeSnapshot(
            val balances: List<AccountBalance>,
            val categories: List<Category>,
            val allRecent: List<Transaction>,
            val duplicateCount: Int,
        )

        private companion object {
            const val CARD_HISTORY_LIMIT = 5_000
            const val RECENT_LIST_LIMIT = 10
            const val DEFAULT_BACKUP_REMINDER_DAYS = 15
            const val MILLIS_PER_DAY = 86_400_000L
        }
    }
