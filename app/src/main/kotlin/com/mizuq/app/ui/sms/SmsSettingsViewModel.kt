package com.mizuq.app.ui.sms

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.sms.SmsAllowlist
import com.mizuq.sms.SmsInboxImporter
import com.mizuq.sms.SmsPermissionHelper
import com.mizuq.sms.SmsReconcileJobService
import com.mizuq.sms.SmsRuntimeProvider
import com.mizuq.sms.SmsScanProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SmsSettingsUiState(
    val hasReadPermission: Boolean = false,
    val hasReceivePermission: Boolean = false,
    val isPaused: Boolean = false,
    val bundledBanks: List<String> = emptyList(),
    val customSenders: Set<String> = emptySet(),
    val customInput: String = "",
    val customInputError: String? = null,
    val isScanning: Boolean = false,
    val scanProgress: SmsScanProgress? = null,
)

@HiltViewModel
class SmsSettingsViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settingsRepository: SettingsRepository,
        ruleBundle: RuleBundle,
    ) : ViewModel() {
        private val mutableState =
            MutableStateFlow(
                SmsSettingsUiState(
                    hasReadPermission = SmsPermissionHelper.hasReadSmsPermission(context),
                    hasReceivePermission = SmsPermissionHelper.hasReceiveSmsPermission(context),
                    bundledBanks = ruleBundle.banks.map { it.id }.sorted(),
                ),
            )
        val state: StateFlow<SmsSettingsUiState> = mutableState.asStateFlow()

        init {
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository
                    .observeBoolean(SettingsKeys.SMS_CAPTURE_PAUSED, defaultValue = false)
                    .collect { paused -> mutableState.update { it.copy(isPaused = paused) } }
            }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.observeString(SettingsKeys.SMS_ALLOWLIST_EXTRA).collect { raw ->
                    mutableState.update { it.copy(customSenders = SmsAllowlist.parseStoredExtras(raw)) }
                }
            }
        }

        fun refreshPermissions() {
            val hasRead = SmsPermissionHelper.hasReadSmsPermission(context)
            val hasReceive = SmsPermissionHelper.hasReceiveSmsPermission(context)
            mutableState.update { it.copy(hasReadPermission = hasRead, hasReceivePermission = hasReceive) }
            if (hasRead) {
                SmsReconcileJobService.schedulePeriodic(context.applicationContext)
            }
        }

        fun setPaused(paused: Boolean) {
            mutableState.update { it.copy(isPaused = paused) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setBoolean(SettingsKeys.SMS_CAPTURE_PAUSED, paused)
            }
        }

        fun updateCustomInput(value: String) {
            mutableState.update { it.copy(customInput = value, customInputError = null) }
        }

        fun addCustomSender() {
            val normalized = SmsAllowlist.normalizeCustomSender(mutableState.value.customInput)
            if (normalized == null) {
                mutableState.update {
                    it.copy(customInputError = "Enter a 3–16 char alphanumeric header (no phone numbers).")
                }
                return
            }
            val updated = mutableState.value.customSenders + normalized
            mutableState.update { it.copy(customSenders = updated, customInput = "", customInputError = null) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setString(SettingsKeys.SMS_ALLOWLIST_EXTRA, SmsAllowlist.serializeExtras(updated))
            }
        }

        fun removeCustomSender(sender: String) {
            val updated = mutableState.value.customSenders - sender
            mutableState.update { it.copy(customSenders = updated) }
            viewModelScope.launch(Dispatchers.IO) {
                settingsRepository.setString(SettingsKeys.SMS_ALLOWLIST_EXTRA, SmsAllowlist.serializeExtras(updated))
            }
        }

        fun startScan(fullImport: Boolean) {
            val provider = context.applicationContext as? SmsRuntimeProvider ?: return
            if (!SmsPermissionHelper.hasReadSmsPermission(context)) return
            mutableState.update { it.copy(isScanning = true, scanProgress = SmsScanProgress()) }
            viewModelScope.launch(Dispatchers.IO) {
                val result =
                    SmsInboxImporter(context.applicationContext, provider.provideSmsRuntime())
                        .scanInbox(fullImport = fullImport) { progress ->
                            mutableState.update { it.copy(scanProgress = progress) }
                        }
                mutableState.update { it.copy(isScanning = false, scanProgress = result) }
            }
        }
    }
