package com.mizuq.app.ui.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mizuq.domain.email.EmailSourceState
import com.mizuq.domain.email.EmailTransactionSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AboutViewModel
    @Inject
    constructor(
        private val emailSource: EmailTransactionSource,
    ) : ViewModel() {
        private val mutableGmailActive = MutableStateFlow(false)
        val isGmailActive: StateFlow<Boolean> = mutableGmailActive.asStateFlow()

        init {
            refresh()
        }

        fun refresh() {
            viewModelScope.launch(Dispatchers.IO) {
                mutableGmailActive.value = emailSource.state() is EmailSourceState.Connected
            }
        }
    }
