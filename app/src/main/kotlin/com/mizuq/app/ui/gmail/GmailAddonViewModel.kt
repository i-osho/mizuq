package com.mizuq.app.ui.gmail

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.app.gmail.AddonEmailTransactionSource
import com.mizuq.domain.email.EmailSourceState
import com.mizuq.domain.email.EmailTransactionSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GmailAddonUiState(
    val sourceState: EmailSourceState = EmailSourceState.NotInstalled,
    val addonVersion: String? = null,
    val statusMessage: String? = null,
    val isWorking: Boolean = false,
)

@HiltViewModel
class GmailAddonViewModel
    @Inject
    constructor(
        private val emailSource: EmailTransactionSource,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(GmailAddonUiState())
        val state: StateFlow<GmailAddonUiState> = mutableState.asStateFlow()

        init {
            refresh()
        }

        fun refresh() {
            viewModelScope.launch(Dispatchers.IO) {
                val current = emailSource.state()
                val version = (emailSource as? AddonEmailTransactionSource)?.installedAddonVersion()
                mutableState.update { it.copy(sourceState = current, addonVersion = version) }
            }
        }

        fun launchAddonIntent(): Intent? = (emailSource as? AddonEmailTransactionSource)?.createLaunchIntent()

        fun disconnect(removeImportedTransactions: Boolean) {
            mutableState.update { it.copy(isWorking = true, statusMessage = null) }
            viewModelScope.launch(Dispatchers.IO) {
                emailSource.disconnect(removeImportedTransactions)
                val next = emailSource.state()
                val msg =
                    if (removeImportedTransactions) {
                        "Disconnected and removed email-imported transactions."
                    } else {
                        "Disconnected Gmail addon."
                    }
                mutableState.update { it.copy(sourceState = next, isWorking = false, statusMessage = msg) }
            }
        }
    }
