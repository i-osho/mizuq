package com.mizuq.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.ledger.AccountDraft
import com.mizuq.domain.ledger.AccountValidation
import com.mizuq.domain.ledger.ManualEntryRules
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Steps in the first-launch onboarding flow. */
enum class OnboardingStep {
    PRIVACY,
    FIRST_ACCOUNT,
    SMS_READY,
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.PRIVACY,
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
    val availableBanks: List<String> = emptyList(),
    val isSaving: Boolean = false,
)

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val accountRepository: AccountRepository,
        private val categoryRepository: CategoryRepository,
        private val settingsRepository: SettingsRepository,
        ruleBundle: RuleBundle,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                OnboardingUiState(availableBanks = ruleBundle.banks.map { it.id }.sorted()),
            )
        val state: StateFlow<OnboardingUiState> = mutableState.asStateFlow()

        fun nextFromPrivacy() {
            mutableState.update { it.copy(step = OnboardingStep.FIRST_ACCOUNT) }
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

        fun createFirstAccount() {
            val current = mutableState.value
            val validation = ManualEntryRules.validateAccount(current.draft)
            val openingPaise = validation.parsedOpeningBalancePaise
            if (!validation.isValid || openingPaise == null) {
                mutableState.update { it.copy(validation = validation) }
                return
            }
            mutableState.update { it.copy(isSaving = true) }
            viewModelScope.launch(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                categoryRepository.upsertCategories(BuiltinCategories.all)
                val account =
                    ManualEntryRules.buildAccount(
                        draft = current.draft,
                        openingBalancePaise = openingPaise,
                        normalizedTail = validation.normalizedTail,
                        existing = null,
                        sortOrder = 0,
                        nowEpochMillis = now,
                        newId = AccountId(UUID.randomUUID().toString()),
                    )
                accountRepository.upsertAccount(account)
                settingsRepository.setString(SettingsKeys.LAST_USED_ACCOUNT_ID, account.id.value)
                mutableState.update { it.copy(isSaving = false, step = OnboardingStep.SMS_READY) }
            }
        }

        fun skipAccountForNow() {
            mutableState.update { it.copy(step = OnboardingStep.SMS_READY) }
        }

        fun finishOnboarding(onComplete: () -> Unit) {
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.ONBOARDING_COMPLETED, true)
                onComplete()
            }
        }
    }
