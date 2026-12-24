package com.mizuq.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.app.ui.security.AppLockManager
import com.mizuq.app.ui.theme.MizuqThemeMode
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.repository.AccountMaintenanceRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val themeMode: MizuqThemeMode = MizuqThemeMode.SYSTEM,
    val advancedStatsEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val flagSecureEnabled: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settingsRepository: SettingsRepository,
        private val categoryRepository: CategoryRepository,
        private val maintenanceRepository: AccountMaintenanceRepository,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(SettingsUiState())
        val state: StateFlow<SettingsUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    settingsRepository.observeString(SettingsKeys.THEME_MODE),
                    settingsRepository.observeBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, defaultValue = false),
                    settingsRepository.observeBoolean(SettingsKeys.APP_LOCK_ENABLED, defaultValue = false),
                    settingsRepository.observeBoolean(SettingsKeys.FLAG_SECURE_ENABLED, defaultValue = false),
                ) { themeRaw, adv, lock, secure ->
                    SettingsSnapshot(MizuqThemeMode.fromStored(themeRaw), adv, lock, secure)
                }.collect { snap ->
                    mutableState.update {
                        it.copy(
                            themeMode = snap.themeMode,
                            advancedStatsEnabled = snap.advanced,
                            appLockEnabled = snap.appLock,
                            flagSecureEnabled = snap.flagSecure,
                        )
                    }
                }
            }
        }

        fun setThemeMode(mode: MizuqThemeMode) {
            mutableState.update { it.copy(themeMode = mode) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setString(SettingsKeys.THEME_MODE, mode.storedValue)
            }
        }

        fun setAdvancedStatsEnabled(enabled: Boolean) {
            mutableState.update { it.copy(advancedStatsEnabled = enabled) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, enabled)
            }
        }

        fun setAppLockEnabled(enabled: Boolean) {
            if (enabled && !AppLockManager.canAuthenticate(context)) {
                mutableState.update {
                    it.copy(errorMessage = "Set a screen lock or biometric on your phone first.")
                }
                return
            }
            mutableState.update { it.copy(appLockEnabled = enabled, errorMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.APP_LOCK_ENABLED, enabled)
            }
        }

        fun setFlagSecureEnabled(enabled: Boolean) {
            mutableState.update { it.copy(flagSecureEnabled = enabled) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.FLAG_SECURE_ENABLED, enabled)
            }
        }

        fun deleteAllData(onComplete: () -> Unit) {
            viewModelScope.launch(Dispatchers.IO) {
                maintenanceRepository.wipeAllData()
                categoryRepository.upsertCategories(BuiltinCategories.all)
                onComplete()
            }
        }

        private data class SettingsSnapshot(
            val themeMode: MizuqThemeMode,
            val advanced: Boolean,
            val appLock: Boolean,
            val flagSecure: Boolean,
        )
    }
