package com.mizuq.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.stats.AdvancedStats
import com.mizuq.domain.stats.BasicStats
import com.mizuq.domain.stats.DateRange
import com.mizuq.domain.stats.GetAdvancedStatsUseCase
import com.mizuq.domain.stats.GetBasicStatsUseCase
import com.mizuq.domain.stats.StatsQuery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Date range presets available on the Statistics screen. */
enum class StatsPreset(
    val label: String,
) {
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    LAST_3_MONTHS("3M"),
    LAST_6_MONTHS("6M"),
    LAST_12_MONTHS("12M"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    fun toDateRange(today: LocalDate): DateRange =
        when (this) {
            THIS_MONTH -> DateRange.thisMonth(today)
            LAST_MONTH -> DateRange.lastMonth(today)
            LAST_3_MONTHS -> DateRange.lastMonths(today, 3L)
            LAST_6_MONTHS -> DateRange.lastMonths(today, 6L)
            LAST_12_MONTHS -> DateRange.lastMonths(today, 12L)
            THIS_YEAR -> DateRange.thisYear(today)
            ALL_TIME -> DateRange.allTime(today)
        }
}

data class StatsUiState(
    val isLoading: Boolean = true,
    val preset: StatsPreset = StatsPreset.THIS_MONTH,
    val selectedAccountId: AccountId? = null,
    val accounts: List<Account> = emptyList(),
    val categoriesById: Map<CategoryId, Category> = emptyMap(),
    val basicStats: BasicStats? = null,
    val advancedEnabled: Boolean = false,
    val advancedStats: AdvancedStats? = null,
)

@HiltViewModel
class StatsViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val settingsRepository: SettingsRepository,
        private val basicStatsUseCase: GetBasicStatsUseCase,
        private val advancedStatsUseCase: GetAdvancedStatsUseCase,
    ) : ViewModel() {
        private val presetFlow = MutableStateFlow(StatsPreset.THIS_MONTH)
        private val accountFilterFlow = MutableStateFlow<AccountId?>(null)
        private val mutableState = MutableStateFlow(StatsUiState())
        val state: StateFlow<StatsUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    presetFlow,
                    accountFilterFlow,
                    accountRepository.observeBalances(includeArchived = false),
                    categoryRepository.observeCategories(includeArchived = true),
                    settingsRepository.observeBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, defaultValue = false),
                ) { preset, accountId, balances, categories, advEnabled ->
                    StatsTrigger(
                        preset = preset,
                        accountId = accountId,
                        accounts = balances.map { it.account },
                        categories = categories,
                        advancedEnabled = advEnabled,
                    )
                }.collect { trigger ->
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val query =
                        StatsQuery(
                            range = trigger.preset.toDateRange(today),
                            accountIds = trigger.accountId?.let { setOf(it) },
                            zone = zone,
                            today = today,
                        )
                    val basic = basicStatsUseCase(query)
                    val advanced = advancedStatsUseCase(query).getOrNull()
                    mutableState.value =
                        StatsUiState(
                            isLoading = false,
                            preset = trigger.preset,
                            selectedAccountId = trigger.accountId,
                            accounts = trigger.accounts,
                            categoriesById = trigger.categories.associateBy { it.id },
                            basicStats = basic,
                            advancedEnabled = trigger.advancedEnabled,
                            advancedStats = advanced,
                        )
                }
            }
        }

        fun selectPreset(preset: StatsPreset) {
            presetFlow.value = preset
        }

        fun selectAccount(accountId: AccountId?) {
            accountFilterFlow.value = accountId
        }

        fun setAdvancedEnabled(enabled: Boolean) {
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, enabled)
            }
        }

        private data class StatsTrigger(
            val preset: StatsPreset,
            val accountId: AccountId?,
            val accounts: List<Account>,
            val categories: List<Category>,
            val advancedEnabled: Boolean,
        )
    }
