package com.mizuq.app.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.app.ui.theme.MizuqThemeMode
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.SettingsRepository
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Resolves startup onboarding state and reactively observes appearance and security preferences. */
data class AppStartupState(
    val isLoading: Boolean = true,
    val needsOnboarding: Boolean = false,
    val themeMode: MizuqThemeMode = MizuqThemeMode.SYSTEM,
    val appLockEnabled: Boolean = false,
    val flagSecureEnabled: Boolean = false,
)

@HiltViewModel
class AppStartupViewModel
    @Inject
    constructor(
        private val categoryRepository: Lazy<CategoryRepository>,
        private val accountRepository: Lazy<AccountRepository>,
        private val settingsRepository: Lazy<SettingsRepository>,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(AppStartupState())
        val state: StateFlow<AppStartupState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val settings = settingsRepository.get()
                    categoryRepository.get().upsertCategories(BuiltinCategories.all)
                    val completed =
                        settings.getBoolean(SettingsKeys.ONBOARDING_COMPLETED, defaultValue = false)
                    val hasAccounts =
                        accountRepository
                            .get()
                            .observeAccounts(includeArchived = true)
                            .first()
                            .isNotEmpty()
                    val initialTheme = MizuqThemeMode.fromStored(settings.getString(SettingsKeys.THEME_MODE))
                    val initialLock = settings.getBoolean(SettingsKeys.APP_LOCK_ENABLED, defaultValue = false)
                    val initialSecure = settings.getBoolean(SettingsKeys.FLAG_SECURE_ENABLED, defaultValue = false)
                    mutableState.value =
                        AppStartupState(
                            isLoading = false,
                            needsOnboarding = !completed && !hasAccounts,
                            themeMode = initialTheme,
                            appLockEnabled = initialLock,
                            flagSecureEnabled = initialSecure,
                        )
                    combine(
                        settings.observeString(SettingsKeys.THEME_MODE),
                        settings.observeBoolean(SettingsKeys.APP_LOCK_ENABLED, defaultValue = false),
                        settings.observeBoolean(SettingsKeys.FLAG_SECURE_ENABLED, defaultValue = false),
                    ) { themeRaw, lockEnabled, secureEnabled ->
                        StartupPrefs(
                            themeMode = MizuqThemeMode.fromStored(themeRaw),
                            lockEnabled = lockEnabled,
                            secureEnabled = secureEnabled,
                        )
                    }.collect { prefs ->
                        mutableState.update {
                            it.copy(
                                themeMode = prefs.themeMode,
                                appLockEnabled = prefs.lockEnabled,
                                flagSecureEnabled = prefs.secureEnabled,
                            )
                        }
                    }
                } catch (_: Exception) {
                    mutableState.update { it.copy(isLoading = false, needsOnboarding = false) }
                }
            }
        }

        fun markOnboardingComplete() {
            mutableState.update { it.copy(isLoading = false, needsOnboarding = false) }
        }

        fun resetToOnboarding() {
            mutableState.update { it.copy(isLoading = false, needsOnboarding = true) }
        }

        private data class StartupPrefs(
            val themeMode: MizuqThemeMode,
            val lockEnabled: Boolean,
            val secureEnabled: Boolean,
        )
    }
